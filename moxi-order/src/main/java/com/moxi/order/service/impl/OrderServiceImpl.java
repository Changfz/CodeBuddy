package com.moxi.order.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.moxi.account.service.MemberCardService;
import com.moxi.account.service.MemberLevelService;
import com.moxi.account.service.PointsService;
import com.moxi.common.BusinessException;
import com.moxi.common.ErrorCode;
import com.moxi.goods.entity.Card;
import com.moxi.goods.entity.Project;
import com.moxi.goods.entity.Sku;
import com.moxi.goods.enums.InvBizType;
import com.moxi.goods.mapper.SkuMapper;
import com.moxi.goods.service.CardService;
import com.moxi.goods.service.ProjectService;
import com.moxi.goods.service.StockService;
import com.moxi.marketing.service.CommissionService;
import com.moxi.order.dto.CreateOrderRequest;
import com.moxi.order.dto.OrderView;
import com.moxi.order.entity.Order;
import com.moxi.order.entity.OrderItem;
import com.moxi.order.enums.OrderStatus;
import com.moxi.order.mapper.OrderItemMapper;
import com.moxi.order.mapper.OrderMapper;
import com.moxi.order.mapper.OrderQueryMapper;
import com.moxi.order.service.OrderService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

/**
 * 订单核心服务：下单、支付推进、取消与退款。
 * 收款成功后的开卡、提成、积分、商品出库统一挂在 markPaid 上，
 * 依赖订单状态机条件更新保证重复回调不重复执行。
 */
@Service
public class OrderServiceImpl extends ServiceImpl<OrderMapper, Order> implements OrderService {

    private static final org.slf4j.Logger log =
            org.slf4j.LoggerFactory.getLogger(OrderServiceImpl.class);

    private static final DateTimeFormatter NO_FMT = DateTimeFormatter.ofPattern("yyyyMMddHHmmss");

    private final OrderItemMapper orderItemMapper;
    private final ProjectService projectService;
    private final CardService cardService;
    private final SkuMapper skuMapper;
    private final CommissionService commissionService;
    private final MemberCardService memberCardService;
    private final PointsService pointsService;
    private final MemberLevelService memberLevelService;
    private final OrderQueryMapper orderQueryMapper;
    private final StockService stockService;

    public OrderServiceImpl(OrderItemMapper orderItemMapper,
                            ProjectService projectService,
                            CardService cardService,
                            SkuMapper skuMapper,
                            CommissionService commissionService,
                            MemberCardService memberCardService,
                            PointsService pointsService,
                            MemberLevelService memberLevelService,
                            OrderQueryMapper orderQueryMapper,
                            StockService stockService) {
        this.orderItemMapper = orderItemMapper;
        this.projectService = projectService;
        this.cardService = cardService;
        this.skuMapper = skuMapper;
        this.commissionService = commissionService;
        this.memberCardService = memberCardService;
        this.pointsService = pointsService;
        this.memberLevelService = memberLevelService;
        this.orderQueryMapper = orderQueryMapper;
        this.stockService = stockService;
    }

    /** 创建待支付订单：校验库存并按服务端价格计算明细与应付金额。 */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public Order createOrder(CreateOrderRequest request) {
        if (request == null || request.getItems() == null || request.getItems().isEmpty()) {
            throw new BusinessException(ErrorCode.PARAM_ERROR, "订单明细不能为空");
        }

        Order order = new Order();
        order.setOrderNo(generateOrderNo());
        order.setStoreId(request.getStoreId() == null ? 1L : request.getStoreId());
        order.setMemberId(request.getMemberId());
        order.setOrderType(request.getOrderType());
        order.setPayType(request.getPayType());
        order.setCashier(request.getCashier());
        order.setSellerId(request.getSellerId());
        order.setSellerName(request.getSellerName());
        order.setRemark(request.getRemark());
        order.setStatus(OrderStatus.UNPAID.getCode());
        order.setPaidAmount(BigDecimal.ZERO);
        order.setRefundAmount(BigDecimal.ZERO);
        order.setDiscountAmount(request.getDiscountAmount() == null
                ? BigDecimal.ZERO : request.getDiscountAmount());
        order.setVersion(0);
        order.setDeleted(0);

        BigDecimal total = BigDecimal.ZERO;
        this.save(order);

        for (CreateOrderRequest.Item reqItem : request.getItems()) {
            OrderItem item = buildItem(order.getId(), reqItem);
            checkStock(order.getStoreId(), item);
            total = total.add(item.getAmount());
            orderItemMapper.insert(item);
        }

        order.setTotalAmount(total);
        BigDecimal payable = total.subtract(order.getDiscountAmount());
        if (payable.compareTo(BigDecimal.ZERO) < 0) {
            payable = BigDecimal.ZERO;
        }
        order.setPayAmount(payable);
        this.updateById(order);

        log.info("下单成功 orderNo={} orderType={} memberId={} totalAmount={} payAmount={}",
                order.getOrderNo(), order.getOrderType(), order.getMemberId(),
                order.getTotalAmount(), order.getPayAmount());
        return order;
    }

    /**
     * 下单时先校验商品库存：收银台前端拦了「已无库存」，
     * 但接口必须自己拦一遍——前端能改，接口不能指望前端。
     * 这里只查不扣，真正的扣减在收款成功时做，未付款的单不该占着库存。
     */
    private void checkStock(Long storeId, OrderItem item) {
        if (!"GOODS".equals(item.getItemType())) {
            return;
        }
        BigDecimal need = BigDecimal.valueOf(item.getQuantity() == null ? 1 : item.getQuantity());
        BigDecimal available = stockService.availableQuantity(storeId, item.getItemId());
        if (available.compareTo(need) < 0) {
            log.warn("下单库存不足 itemName={} itemId={} storeId={} available={} need={}",
                    item.getItemName(), item.getItemId(), storeId,
                    available.toPlainString(), need.toPlainString());
            throw new BusinessException(ErrorCode.PARAM_ERROR,
                    "「" + item.getItemName() + "」库存不足，当前可用 "
                            + available.toPlainString() + "，需要 " + need.toPlainString());
        }
    }

    /** 明细价格以服务端商品库为准，防止前端篡改；只有显式传入 price 才采用改价。 */
    private OrderItem buildItem(Long orderId, CreateOrderRequest.Item reqItem) {
        if (reqItem.getItemId() == null || reqItem.getItemType() == null) {
            throw new BusinessException(ErrorCode.PARAM_ERROR, "明细缺少 itemType 或 itemId");
        }
        int quantity = reqItem.getQuantity() == null ? 1 : reqItem.getQuantity();
        if (quantity <= 0) {
            throw new BusinessException(ErrorCode.PARAM_ERROR, "明细数量必须大于 0");
        }

        OrderItem item = new OrderItem();
        item.setOrderId(orderId);
        item.setItemType(reqItem.getItemType());
        item.setItemId(reqItem.getItemId());
        item.setQuantity(quantity);

        BigDecimal unitPrice;
        switch (reqItem.getItemType()) {
            case "PROJECT" -> {
                Project p = projectService.findById(reqItem.getItemId());
                if (p == null) {
                    throw new BusinessException(ErrorCode.NOT_FOUND, "项目不存在，id=" + reqItem.getItemId());
                }
                item.setItemName(p.getName());
                unitPrice = reqItem.getPrice() != null ? reqItem.getPrice() : p.getPrice();
            }
            case "CARD" -> {
                Card c = cardService.findById(reqItem.getItemId());
                if (c == null) {
                    throw new BusinessException(ErrorCode.NOT_FOUND, "卡项不存在，id=" + reqItem.getItemId());
                }
                item.setItemName(c.getName());
                unitPrice = reqItem.getPrice() != null ? reqItem.getPrice() : c.getPrice();
            }
            case "GOODS" -> {
                Sku s = skuMapper.selectById(reqItem.getItemId());
                if (s == null) {
                    throw new BusinessException(ErrorCode.NOT_FOUND, "商品不存在，id=" + reqItem.getItemId());
                }
                item.setItemName(s.getSkuName());
                unitPrice = reqItem.getPrice() != null ? reqItem.getPrice() : s.getPrice();
            }
            default -> throw new BusinessException(ErrorCode.PARAM_ERROR,
                    "不支持的明细类型：" + reqItem.getItemType());
        }

        if (unitPrice == null || unitPrice.compareTo(BigDecimal.ZERO) < 0) {
            throw new BusinessException(ErrorCode.PARAM_ERROR, "明细单价不合法");
        }
        item.setPrice(unitPrice);
        item.setAmount(unitPrice.multiply(BigDecimal.valueOf(quantity)));
        return item;
    }

    @Override
    public Order findByNo(String orderNo) {
        return this.getOne(new LambdaQueryWrapper<Order>()
                .eq(Order::getOrderNo, orderNo)
                .eq(Order::getDeleted, 0));
    }

    @Override
    public Order findById(Long id) {
        return this.getOne(new LambdaQueryWrapper<Order>()
                .eq(Order::getId, id)
                .eq(Order::getDeleted, 0));
    }

    /** 标记订单已支付并触发收款后的开卡、提成、积分与商品出库；重复推进返回 false。 */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public boolean markPaid(Long orderId, BigDecimal paidAmount, String payType) {
        BigDecimal amount = paidAmount == null ? BigDecimal.ZERO : paidAmount;
        if (getBaseMapper().markPaid(orderId, amount, payType) == 0) {
            // 状态已推进过（重复回调或并发），不再重复计提
            return false;
        }
        log.info("订单支付推进成功 orderId={} paidAmount={} payType={}", orderId, amount, payType);
        openCards(orderId);
        accrueCommission(orderId);
        grantPoints(orderId);
        deductGoods(orderId);
        return true;
    }

    /**
     * 商品明细收款即出库：钱收了货才算真的卖出去，所以挂在这里。
     * 与开卡同理，靠 markPaid 的状态机幂等防重复扣减。
     *
     * <p>这里**不吞异常**：库存不够就不该把订单标成已付，
     * 整笔回滚让收银员重来，比事后对账补库存便宜得多。
     */
    private void deductGoods(Long orderId) {
        Order order = findById(orderId);
        if (order == null) {
            return;
        }
        List<OrderItem> items = orderItemMapper.selectList(
                new LambdaQueryWrapper<OrderItem>().eq(OrderItem::getOrderId, orderId));
        for (OrderItem item : items) {
            if (!"GOODS".equals(item.getItemType())) {
                continue;
            }
            int quantity = item.getQuantity() == null ? 1 : item.getQuantity();
            stockService.deduct(order.getStoreId(), item.getItemId(),
                    BigDecimal.valueOf(quantity), InvBizType.SALE_OUT.name(),
                    order.getOrderNo(), order.getCashier(),
                    "销售出库：" + item.getItemName());
        }
    }

    /**
     * 全额退款把商品退回库存。部分退款不处理——退几件说不清，
     * 强行按金额比例折算件数只会造出半件商品。
     */
    private void restoreGoods(Order order) {
        List<OrderItem> items = orderItemMapper.selectList(
                new LambdaQueryWrapper<OrderItem>().eq(OrderItem::getOrderId, order.getId()));
        for (OrderItem item : items) {
            if (!"GOODS".equals(item.getItemType())) {
                continue;
            }
            int quantity = item.getQuantity() == null ? 1 : item.getQuantity();
            try {
                stockService.increase(order.getStoreId(), item.getItemId(),
                        BigDecimal.valueOf(quantity), InvBizType.REFUND_IN.name(),
                        order.getOrderNo(), order.getCashier(),
                        "退货入库：" + item.getItemName());
            } catch (RuntimeException e) {
                // 库存记录被删等极端情况，不该让退款回滚：钱已经退出去了
                log.warn("订单 {} 商品退回库存失败：{}", order.getOrderNo(), e.getMessage());
            }
        }
    }

    /**
     * 收款即为卡项明细开卡：会员付了钱，卡包必须立刻能看到。
     * 放在 markPaid 里是因为它自带状态机幂等（重复回调返回 false 不会走到这），
     * 不必再单独做开卡去重。金额按实收分摊，退差价时业绩与卡面值才对得上。
     */
    private void openCards(Long orderId) {
        Order order = findById(orderId);
        if (order == null) {
            return;
        }
        List<OrderItem> items = orderItemMapper.selectList(
                new LambdaQueryWrapper<OrderItem>().eq(OrderItem::getOrderId, orderId));
        for (OrderItem item : items) {
            if (!"CARD".equals(item.getItemType())) {
                continue;
            }
            int quantity = item.getQuantity() == null ? 1 : item.getQuantity();
            BigDecimal unitPaid = item.getAmount() == null
                    ? null
                    : item.getAmount().divide(BigDecimal.valueOf(quantity), 2,
                            java.math.RoundingMode.HALF_UP);
            for (int i = 0; i < quantity; i++) {
                memberCardService.openCard(order.getMemberId(), item.getItemId(),
                        order.getId(), unitPaid);
            }
        }
    }

    /**
     * 支付成功即计提销售提成：卡项按实收金额、商品按金额（FIXED 规则按件数）。
     * 项目提成放到核销时按技师计提，避免同一笔业绩算两次。
     * 计提失败不影响收款，异常仅记录，由对账补偿。
     */
    private void accrueCommission(Long orderId) {
        Order order = findById(orderId);
        if (order == null || order.getSellerId() == null) {
            return;
        }
        List<OrderItem> items = orderItemMapper.selectList(
                new LambdaQueryWrapper<OrderItem>().eq(OrderItem::getOrderId, orderId));
        for (OrderItem item : items) {
            if ("PROJECT".equals(item.getItemType())) {
                continue;
            }
            commissionService.accrue(order.getStoreId(), "ORDER", order.getOrderNo(),
                    order.getId(), item.getItemType(), item.getItemId(), item.getItemName(),
                    order.getSellerId(), order.getSellerName(), order.getMemberId(),
                    item.getAmount(), item.getQuantity() == null ? 1 : item.getQuantity(),
                    order.getPayTime() == null ? LocalDateTime.now() : order.getPayTime());
        }
    }

    /**
     * 收款即送积分并按累计消费升档。
     * 与提成一样放在 markPaid 里，靠状态机的幂等性防重复送分。
     * 送分出任何问题都不该让收款失败，所以只记录不抛。
     */
    private void grantPoints(Long orderId) {
        Order order = findById(orderId);
        if (order == null || order.getMemberId() == null || order.getMemberId() <= 0) {
            return;
        }
        try {
            pointsService.gainOnConsume(order.getMemberId(), order.getPaidAmount(),
                    order.getOrderNo(), "消费送积分", order.getCashier());
            BigDecimal cumulative = getBaseMapper().sumPaidByMember(order.getMemberId());
            memberLevelService.upgradeIfHigher(order.getMemberId(), cumulative);
        } catch (RuntimeException e) {
            // 积分是增值服务，失败不回滚收款；由对账或人工补录
            log.warn("订单 {} 送积分/升档失败：{}", order.getOrderNo(), e.getMessage());
        }
    }

    /** 取消待支付订单；只有仍处于待支付状态的订单会成功。 */
    @Override
    public boolean cancel(Long orderId) {
        boolean cancelled = getBaseMapper().cancel(orderId) > 0;
        if (cancelled) {
            log.info("订单已取消 orderId={}", orderId);
        } else {
            log.warn("订单取消失败，订单不是待支付状态或不存在 orderId={}", orderId);
        }
        return cancelled;
    }

    /** 订单退款：累加退款金额；全额退完时作废提成、会员卡、积分并退回商品库存。 */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public Order refund(Long orderId, BigDecimal amount, String remark) {
        if (amount == null || amount.compareTo(BigDecimal.ZERO) <= 0) {
            throw new BusinessException(ErrorCode.PARAM_ERROR, "退款金额必须大于 0");
        }
        Order order = findById(orderId);
        if (order == null) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "订单不存在");
        }
        if (order.getStatus() == null
                || (order.getStatus() != OrderStatus.PAID.getCode()
                && order.getStatus() != OrderStatus.PARTIAL_REFUNDED.getCode())) {
            log.warn("订单退款被拒绝，当前状态不支持退款 orderId={} orderNo={} status={}",
                    orderId, order.getOrderNo(), order.getStatus());
            throw new BusinessException(ErrorCode.PARAM_ERROR, "订单当前状态不支持退款");
        }
        BigDecimal refunded = order.getRefundAmount() == null ? BigDecimal.ZERO : order.getRefundAmount();
        if (refunded.add(amount).compareTo(order.getPaidAmount()) > 0) {
            log.warn("订单退款被拒绝，金额超出可退上限 orderNo={} amount={} refunded={} paid={}",
                    order.getOrderNo(), amount, refunded.toPlainString(),
                    order.getPaidAmount().toPlainString());
            throw new BusinessException(ErrorCode.PARAM_ERROR,
                    "退款金额超出可退上限，已退 " + refunded.toPlainString()
                            + "，实付 " + order.getPaidAmount().toPlainString());
        }
        if (getBaseMapper().addRefund(orderId, amount) == 0) {
            throw new BusinessException(ErrorCode.INTERNAL, "退款失败，订单状态已变更");
        }
        Order updated = findById(orderId);
        // 余额支付的单，钱退回扣款的那张储值卡；部分退款也退，退多少由流水封顶。
        // 这里不吞异常：钱没退回去就不该把订单标成已退款，整笔回滚重来。
        if ("BALANCE".equals(updated.getPayType()) && updated.getMemberId() != null
                && updated.getMemberId() > 0) {
            memberCardService.refundBalance(updated.getOrderNo(), amount,
                    updated.getCashier(), "订单退款");
        }
        // 全额退款：提成整单作废；部分退款保留（提成基数已按实收计提，不重复调整）
        if (updated.getStatus() != null && updated.getStatus() == OrderStatus.REFUNDED.getCode()) {
            commissionService.voidByBiz("ORDER", updated.getOrderNo(), remark);
            // 卡项单全额退款，开出去的卡必须作废，否则钱退了卡还能核销
            int voided = memberCardService.refundByOrder(updated.getId());
            if (voided > 0) {
                log.info("订单 {} 全额退款，作废会员卡 {} 张", updated.getOrderNo(), voided);
            }
            // 全额退款把这一单送的积分收回，部分退款不动
            if (updated.getMemberId() != null && updated.getMemberId() > 0) {
                try {
                    pointsService.revokeByBizNo(updated.getMemberId(),
                            updated.getOrderNo(), remark);
                } catch (RuntimeException e) {
                    log.warn("订单 {} 收回积分失败：{}", updated.getOrderNo(), e.getMessage());
                }
            }
            // 商品退回库存，与作废会员卡同一层：全额退款才退
            restoreGoods(updated);
        }
        log.info("订单退款成功 orderNo={} amount={} refundedAmount={} status={} payType={}",
                updated.getOrderNo(), amount, updated.getRefundAmount(),
                updated.getStatus(), updated.getPayType());
        return updated;
    }

    /** 单号：MO + 时间戳 + 4 位随机，足够区分且便于人工识别。 */
    private String generateOrderNo() {
        return "MO" + LocalDateTime.now().format(NO_FMT)
                + String.format("%04d", ThreadLocalRandom.current().nextInt(10000));
    }

    @Override
    public List<OrderView> listViews(OrderView.Query query) {
        OrderView.Query q = query == null ? new OrderView.Query() : query;
        int limit = q.getLimit() == null ? 50 : Math.min(Math.max(q.getLimit(), 1), 200);
        // 负数 offset 会让 MySQL 直接报语法错，这里先夹住
        int offset = q.getOffset() == null || q.getOffset() < 0 ? 0 : q.getOffset();
        return orderQueryMapper.selectViews(q, limit, offset);
    }

    @Override
    public OrderView detail(Long orderId) {
        Order order = findById(orderId);
        if (order == null) {
            return null;
        }
        OrderView view = new OrderView();
        view.setId(order.getId());
        view.setOrderNo(order.getOrderNo());
        view.setOrderType(order.getOrderType());
        view.setStatus(order.getStatus());
        view.setPayType(order.getPayType());
        view.setCashier(order.getCashier());
        view.setSellerName(order.getSellerName());
        view.setRemark(order.getRemark());
        view.setTotalAmount(order.getTotalAmount());
        view.setDiscountAmount(order.getDiscountAmount());
        view.setPayAmount(order.getPayAmount());
        view.setPaidAmount(order.getPaidAmount());
        view.setRefundAmount(order.getRefundAmount());
        view.setMemberId(order.getMemberId());
        if (order.getMemberId() != null && order.getMemberId() > 0) {
            view.setMemberPhone(orderQueryMapper.selectMemberPhone(order.getMemberId()));
        }
        view.setPayTime(order.getPayTime());
        view.setCreateTime(order.getCreateTime());
        view.setItems(listItems(orderId).stream().map(item -> {
            OrderView.Item vi = new OrderView.Item();
            vi.setItemType(item.getItemType());
            vi.setItemName(item.getItemName());
            vi.setPrice(item.getPrice());
            vi.setQuantity(item.getQuantity());
            vi.setAmount(item.getAmount());
            return vi;
        }).toList());
        return view;
    }

    @Override
    public List<OrderView> listByMember(Long memberId, Integer status, int limit, int offset) {
        int size = Math.min(Math.max(limit, 1), 50);
        int skip = Math.max(offset, 0);
        return orderQueryMapper.selectByMember(memberId, status, size, skip);
    }

    @Override
    public OrderView.Summary summary() {
        LocalDateTime todayStart = LocalDateTime.now().toLocalDate().atStartOfDay();
        LocalDateTime tomorrowStart = todayStart.plusDays(1);
        OrderView.Summary s = new OrderView.Summary();
        s.setTodayCount(orderQueryMapper.countPaidBetween(todayStart, tomorrowStart));
        BigDecimal paid = orderQueryMapper.sumPaidBetween(todayStart, tomorrowStart);
        s.setTodayPaid(paid == null ? BigDecimal.ZERO : paid);
        s.setUnpaidCount(orderQueryMapper.countUnpaid());
        return s;
    }

    /** 查询订单明细，供收银小票与核销使用。 */
    public List<OrderItem> listItems(Long orderId) {
        return orderItemMapper.selectList(
                new LambdaQueryWrapper<OrderItem>().eq(OrderItem::getOrderId, orderId));
    }
}
