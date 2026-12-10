package com.moxi.admin.controller;

import com.moxi.common.Result;
import com.moxi.order.dto.CreateOrderRequest;
import com.moxi.order.entity.Order;
import com.moxi.order.service.OrderService;
import com.moxi.pay.entity.Payment;
import com.moxi.pay.service.PaymentService;
import jakarta.validation.Valid;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.util.HashMap;
import java.util.Map;

/** 收银台：下单 → 发起支付 → 确认收款。 */
@RestController
@RequestMapping("/admin/cashier")
public class CashierController {

    private final OrderService orderService;
    private final PaymentService paymentService;

    public CashierController(OrderService orderService, PaymentService paymentService) {
        this.orderService = orderService;
        this.paymentService = paymentService;
    }

    /** 下单，返回订单（状态待支付）。 */
    @PostMapping("/orders")
    public Result<Order> create(@Valid @RequestBody CreateOrderRequest request,
                                Authentication authentication) {
        if (request.getCashier() == null) {
            request.setCashier(authentication.getName());
        }
        return Result.ok(orderService.createOrder(request));
    }

    /** 发起支付，返回支付单供前端调起微信/支付宝。 */
    @PostMapping("/orders/{orderId}/pay")
    public Result<Payment> pay(@PathVariable Long orderId,
                               @RequestParam String payType,
                               @RequestParam(required = false) BigDecimal amount) {
        return Result.ok(paymentService.createPayment(orderId, payType, amount));
    }

    /**
     * 现金/刷卡等线下收款确认：直接推进订单状态。
     * 微信/支付宝必须走第三方回调，不能由收银台自行确认。
     */
    @PostMapping("/orders/{orderId}/confirm-offline")
    public Result<Map<String, Object>> confirmOffline(@PathVariable Long orderId,
                                                      @RequestParam String payType,
                                                      @RequestParam BigDecimal amount) {
        if (!"CASH".equals(payType) && !"CARD".equals(payType) && !"BALANCE".equals(payType)) {
            return Result.fail(400, "该支付方式需走第三方回调确认");
        }
        boolean advanced = orderService.markPaid(orderId, amount, payType);
        Map<String, Object> data = new HashMap<>();
        data.put("advanced", advanced);
        data.put("order", orderService.findById(orderId));
        return Result.ok(data);
    }

    @GetMapping("/orders/{id}")
    public Result<Order> detail(@PathVariable Long id) {
        return Result.ok(orderService.findById(id));
    }

    /** 退款。 */
    @PostMapping("/orders/{orderId}/refund")
    public Result<Order> refund(@PathVariable Long orderId,
                                @RequestParam BigDecimal amount,
                                @RequestParam(required = false) String remark) {
        return Result.ok(orderService.refund(orderId, amount, remark));
    }
}
