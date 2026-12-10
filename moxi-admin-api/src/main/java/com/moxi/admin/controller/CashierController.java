package com.moxi.admin.controller;

import com.moxi.common.Result;
import com.moxi.order.dto.CreateOrderRequest;
import com.moxi.order.entity.Order;
import com.moxi.order.service.OrderService;
import com.moxi.pay.dto.PaymentQrView;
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
     * 发起扫码支付：返回二维码内容，前端渲染给顾客扫。
     * 顾客扫码后支付宝回调推进订单；没有公网回调时用 sync 接口拉取。
     */
    @PostMapping("/orders/{orderId}/pay-qr")
    public Result<PaymentQrView> payQr(@PathVariable Long orderId,
                                       @RequestParam(defaultValue = "ALIPAY") String payType,
                                       @RequestParam(required = false) BigDecimal amount) {
        return Result.ok(paymentService.createQrPayment(orderId, payType, amount));
    }

    /** 主动查单：回调没到或本地联调时，手动把支付宝的成功状态拉回来。 */
    @PostMapping("/payments/{payNo}/sync")
    public Result<Map<String, Object>> sync(@PathVariable String payNo) {
        boolean advanced = paymentService.syncFromAlipay(payNo);
        Payment payment = paymentService.findByNo(payNo);
        Map<String, Object> data = new HashMap<>();
        data.put("advanced", advanced);
        data.put("payment", payment);
        // 收银台要按订单是否真的已支付来判断，只看支付单会在订单推进失败时误报成功
        if (payment != null) {
            data.put("order", orderService.findById(payment.getOrderId()));
        }
        return Result.ok(data);
    }

    /**
     * 现金/刷卡/余额/扫码等线下收款确认：直接推进订单状态。
     * 微信/支付宝必须走第三方回调，不能由收银台自行确认。
     * QRCODE 指顾客扫门店静态收款码后，收银员核对到账再点确认——
     * 没有第三方回调，靠人工确认，单列一种支付方式是为了日结能分开对账。
     */
    @PostMapping("/orders/{orderId}/confirm-offline")
    public Result<Map<String, Object>> confirmOffline(@PathVariable Long orderId,
                                                      @RequestParam String payType,
                                                      @RequestParam BigDecimal amount) {
        if (!"CASH".equals(payType) && !"CARD".equals(payType)
                && !"BALANCE".equals(payType) && !"QRCODE".equals(payType)) {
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
