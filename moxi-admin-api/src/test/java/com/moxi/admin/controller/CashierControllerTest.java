package com.moxi.admin.controller;

import com.moxi.order.entity.Order;
import com.moxi.order.service.OrderService;
import com.moxi.pay.dto.PaymentQrView;
import com.moxi.pay.entity.Payment;
import com.moxi.pay.service.PaymentService;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class CashierControllerTest {

    private final OrderService orderService = mock(OrderService.class);
    private final PaymentService paymentService = mock(PaymentService.class);
    private final CashierController controller = new CashierController(orderService, paymentService);

    @Test
    void offlineConfirmAcceptsQrCode() {
        // 顾客扫门店静态码后由收银员确认，没有第三方回调，必须放行
        when(orderService.markPaid(5L, new BigDecimal("88.00"), "QRCODE")).thenReturn(true);

        var result = controller.confirmOffline(5L, "QRCODE", new BigDecimal("88.00"));

        assertEquals(0, result.getCode());
        verify(orderService).markPaid(5L, new BigDecimal("88.00"), "QRCODE");
    }

    @Test
    void offlineConfirmRejectsThirdPartyTypes() {
        // 微信/支付宝有真实回调，不能让收银台自己点一下就核销
        var result = controller.confirmOffline(5L, "ALIPAY", new BigDecimal("88.00"));

        assertNotEquals(0, result.getCode());
        verify(orderService, never()).markPaid(any(), any(), any());
    }

    @Test
    void payQrDefaultsToAlipay() {
        PaymentQrView view = new PaymentQrView();
        view.setQrCode("https://qr.alipay.com/x");
        when(paymentService.createQrPayment(eq(5L), eq("ALIPAY"), isNull())).thenReturn(view);

        var result = controller.payQr(5L, "ALIPAY", null);

        assertEquals(0, result.getCode());
        assertEquals("https://qr.alipay.com/x", result.getData().getQrCode());
    }

    @Test
    void syncReturnsWhetherStatusAdvanced() {
        Payment p = new Payment();
        p.setPayNo("MP-1");
        when(paymentService.syncFromAlipay("MP-1")).thenReturn(true);
        when(paymentService.findByNo("MP-1")).thenReturn(p);

        var result = controller.sync("MP-1");

        assertEquals(0, result.getCode());
        assertEquals(true, result.getData().get("advanced"));
        assertEquals(p, result.getData().get("payment"));
    }

    @Test
    void payDelegatesToService() {
        Payment p = new Payment();
        p.setPayNo("MP-2");
        when(paymentService.createPayment(7L, "WECHAT", null)).thenReturn(p);

        var result = controller.pay(7L, "WECHAT", null);

        assertEquals(p, result.getData());
    }
}
