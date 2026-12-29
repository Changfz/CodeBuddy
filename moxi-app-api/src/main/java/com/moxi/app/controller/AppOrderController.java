package com.moxi.app.controller;

import com.moxi.account.entity.MemberCard;
import com.moxi.account.service.MemberCardService;
import com.moxi.common.BusinessException;
import com.moxi.common.ErrorCode;
import com.moxi.common.Result;
import com.moxi.order.dto.CreateOrderRequest;
import com.moxi.order.dto.OrderView;
import com.moxi.order.entity.Order;
import com.moxi.order.service.OrderService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 小程序自助下单。
 *
 * <p>与管理端收银台的区别只有两点：会员号强制取登录态，价格强制取服务端——
 * 小程序里任何「请求体里带的价」都不能信，否则顾客改一下请求就能一元买卡。
 */
@RestController
@RequestMapping("/app/orders")
public class AppOrderController {

    private static final Long DEFAULT_STORE = 1L;
    private static final Logger log = LoggerFactory.getLogger(AppOrderController.class);

    private final OrderService orderService;
    private final MemberCardService memberCardService;

    public AppOrderController(OrderService orderService, MemberCardService memberCardService) {
        this.orderService = orderService;
        this.memberCardService = memberCardService;
    }

    /**
     * 下单：只允许买卡项与商品，不支持自选项目——项目要走预约，
     * 直接下单会绕开技师排班。
     */
    @PostMapping
    public Result<OrderView> create(@AuthenticationPrincipal Long memberId,
                                    @RequestBody CreateOrderRequest request) {
        if (request.getItems() == null || request.getItems().isEmpty()) {
            throw new BusinessException(ErrorCode.PARAM_ERROR, "请先选择商品");
        }
        for (CreateOrderRequest.Item item : request.getItems()) {
            String type = item.getItemType();
            if (!"GOODS".equals(type) && !"CARD".equals(type)) {
                throw new BusinessException(ErrorCode.PARAM_ERROR, "小程序不支持购买该类型商品");
            }
            // 前端传价一律清空，交给服务端按商品库定价
            item.setPrice(null);
            if (item.getQuantity() == null || item.getQuantity() <= 0) {
                item.setQuantity(1);
            }
        }

        CreateOrderRequest req = new CreateOrderRequest();
        req.setStoreId(DEFAULT_STORE);
        req.setMemberId(memberId);
        req.setOrderType(resolveOrderType(request.getItems()));
        req.setCashier("小程序自助");
        req.setRemark(request.getRemark());
        req.setDiscountAmount(BigDecimal.ZERO);
        req.setItems(request.getItems());

        Order order = orderService.createOrder(req);
        return Result.ok(orderService.detail(order.getId()));
    }

    /** 我的订单，倒序。status 可空表示全部。 */
    @GetMapping
    public Result<List<OrderView>> list(@AuthenticationPrincipal Long memberId,
                                        @RequestParam(required = false) Integer status,
                                        @RequestParam(defaultValue = "20") int limit,
                                        @RequestParam(defaultValue = "0") int offset) {
        return Result.ok(orderService.listByMember(memberId, status, limit, offset));
    }

    /** 订单详情，越权统一 404，不暴露单号是否存在。 */
    @GetMapping("/{id}")
    public Result<OrderView> detail(@AuthenticationPrincipal Long memberId, @PathVariable Long id) {
        Order order = orderService.findById(id);
        if (order == null || !memberId.equals(order.getMemberId())) {
            return Result.fail(404, "订单不存在");
        }
        return Result.ok(orderService.detail(id));
    }

    /**
     * 余额支付：先扣储值卡再推进订单，与收银台同一顺序。
     *
     * <p>bizNo 用订单号，万一下一步失败还能凭单号人工对账；
     * 卡号也由服务端按会员自己名下的卡反查，不接受前端指定——
     * 否则传别人的卡号就能花别人的钱。
     */
    @PostMapping("/{id}/pay-balance")
    public Result<Map<String, Object>> payBalance(@AuthenticationPrincipal Long memberId,
                                                  @PathVariable Long id) {
        Order order = orderService.findById(id);
        if (order == null || !memberId.equals(order.getMemberId())) {
            return Result.fail(404, "订单不存在");
        }
        if (order.getStatus() == null || order.getStatus() != 0) {
            throw new BusinessException(ErrorCode.PARAM_ERROR, "订单不是待支付状态");
        }
        BigDecimal amount = order.getPayAmount();
        if (amount == null || amount.compareTo(BigDecimal.ZERO) <= 0) {
            throw new BusinessException(ErrorCode.PARAM_ERROR, "订单金额异常，无法支付");
        }

        MemberCard card = pickStoredCard(memberId, amount);
        memberCardService.consumeBalance(card.getId(), amount, order.getOrderNo(), "小程序自助");

        boolean advanced;
        try {
            advanced = orderService.markPaid(id, amount, "BALANCE");
        } catch (RuntimeException e) {
            log.error("余额已扣但订单状态更新失败 memberId={} orderId={} orderNo={} amount={}",
                    memberId, id, order.getOrderNo(), amount, e);
            // 余额已扣但订单没推进，必须把单号告诉顾客，否则这笔钱查不到
            throw new BusinessException(ErrorCode.INTERNAL,
                    "余额已扣 " + amount.toPlainString() + " 元，但订单状态未更新（单号 "
                            + order.getOrderNo() + "），请联系门店处理");
        }

        Map<String, Object> data = new LinkedHashMap<>();
        data.put("advanced", advanced);
        data.put("orderNo", order.getOrderNo());
        data.put("paidAmount", amount);
        data.put("cardId", card.getId());
        data.put("balance", memberCardService.findById(card.getId()).getBalance());
        return Result.ok(data);
    }

    /** 选一张余额够的储值卡；都不够就报还差多少，别只说「余额不足」。 */
    private MemberCard pickStoredCard(Long memberId, BigDecimal amount) {
        List<MemberCard> cards = memberCardService.listByMember(memberId, 1);
        BigDecimal max = BigDecimal.ZERO;
        MemberCard best = null;
        for (MemberCard c : cards) {
            if (!"STORED".equals(c.getCardType())) {
                continue;
            }
            BigDecimal balance = c.getBalance() == null ? BigDecimal.ZERO : c.getBalance();
            if (best == null || balance.compareTo(max) > 0) {
                best = c;
                max = balance;
            }
        }
        if (best == null) {
            throw new BusinessException(ErrorCode.PARAM_ERROR, "您还没有储值卡，请先充值");
        }
        if (max.compareTo(amount) < 0) {
            throw new BusinessException(ErrorCode.PARAM_ERROR,
                    "储值余额不足，当前 " + max.toPlainString() + " 元，需要 "
                            + amount.toPlainString() + " 元");
        }
        return best;
    }

    private String resolveOrderType(List<CreateOrderRequest.Item> items) {
        boolean hasCard = items.stream().anyMatch(i -> "CARD".equals(i.getItemType()));
        return hasCard ? "CARD" : "GOODS";
    }
}
