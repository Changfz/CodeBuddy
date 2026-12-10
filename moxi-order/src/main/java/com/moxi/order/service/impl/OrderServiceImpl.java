package com.moxi.order.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.moxi.common.BusinessException;
import com.moxi.common.ErrorCode;
import com.moxi.goods.entity.Card;
import com.moxi.goods.entity.Project;
import com.moxi.goods.entity.Sku;
import com.moxi.goods.mapper.SkuMapper;
import com.moxi.goods.service.CardService;
import com.moxi.goods.service.ProjectService;
import com.moxi.order.dto.CreateOrderRequest;
import com.moxi.order.entity.Order;
import com.moxi.order.entity.OrderItem;
import com.moxi.order.enums.OrderStatus;
import com.moxi.order.mapper.OrderItemMapper;
import com.moxi.order.mapper.OrderMapper;
import com.moxi.order.service.OrderService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

@Service
public class OrderServiceImpl extends ServiceImpl<OrderMapper, Order> implements OrderService {

    private static final DateTimeFormatter NO_FMT = DateTimeFormatter.ofPattern("yyyyMMddHHmmss");

    private final OrderItemMapper orderItemMapper;
    private final ProjectService projectService;
    private final CardService cardService;
    private final SkuMapper skuMapper;

    public OrderServiceImpl(OrderItemMapper orderItemMapper,
                            ProjectService projectService,
                            CardService cardService,
                            SkuMapper skuMapper) {
        this.orderItemMapper = orderItemMapper;
        this.projectService = projectService;
        this.cardService = cardService;
        this.skuMapper = skuMapper;
    }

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

        return order;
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

    @Override
    public boolean markPaid(Long orderId, BigDecimal paidAmount, String payType) {
        BigDecimal amount = paidAmount == null ? BigDecimal.ZERO : paidAmount;
        return getBaseMapper().markPaid(orderId, amount, payType) > 0;
    }

    @Override
    public boolean cancel(Long orderId) {
        return getBaseMapper().cancel(orderId) > 0;
    }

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
            throw new BusinessException(ErrorCode.PARAM_ERROR, "订单当前状态不支持退款");
        }
        BigDecimal refunded = order.getRefundAmount() == null ? BigDecimal.ZERO : order.getRefundAmount();
        if (refunded.add(amount).compareTo(order.getPaidAmount()) > 0) {
            throw new BusinessException(ErrorCode.PARAM_ERROR,
                    "退款金额超出可退上限，已退 " + refunded.toPlainString()
                            + "，实付 " + order.getPaidAmount().toPlainString());
        }
        if (getBaseMapper().addRefund(orderId, amount) == 0) {
            throw new BusinessException(ErrorCode.INTERNAL, "退款失败，订单状态已变更");
        }
        return findById(orderId);
    }

    /** 单号：MO + 时间戳 + 4 位随机，足够区分且便于人工识别。 */
    private String generateOrderNo() {
        return "MO" + LocalDateTime.now().format(NO_FMT)
                + String.format("%04d", ThreadLocalRandom.current().nextInt(10000));
    }

    /** 查询订单明细，供收银小票与核销使用。 */
    public List<OrderItem> listItems(Long orderId) {
        return orderItemMapper.selectList(
                new LambdaQueryWrapper<OrderItem>().eq(OrderItem::getOrderId, orderId));
    }
}
