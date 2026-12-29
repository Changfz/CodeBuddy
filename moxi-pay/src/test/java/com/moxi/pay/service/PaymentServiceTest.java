package com.moxi.pay.service;

import com.moxi.common.BusinessException;
import com.moxi.common.ErrorCode;
import com.moxi.order.entity.Order;
import com.moxi.order.enums.OrderStatus;
import com.moxi.order.service.OrderService;
import com.moxi.pay.dto.PaymentQrView;
import com.moxi.pay.entity.CallbackLog;
import com.moxi.pay.entity.Payment;
import com.moxi.pay.enums.PaymentStatus;
import com.moxi.pay.gateway.AlipayGateway;
import com.moxi.pay.mapper.CallbackLogMapper;
import com.moxi.pay.mapper.PaymentMapper;
import com.moxi.pay.service.impl.PaymentServiceImpl;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DuplicateKeyException;

import java.math.BigDecimal;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class PaymentServiceTest {

    @Mock
    private OrderService orderService;
    @Mock
    private CallbackLogMapper callbackLogMapper;
    @Mock
    private PaymentMapper paymentMapper;
    @Mock
    private AlipayGateway alipayGateway;

    private PaymentServiceImpl service;

    @BeforeEach
    void setUp() {
        service = spy(new PaymentServiceImpl(orderService, callbackLogMapper, alipayGateway));
        lenient().doReturn(paymentMapper).when(service).getBaseMapper();
        lenient().doReturn(true).when(service).save(any(Payment.class));
    }

    private Order unpaidOrder() {
        Order o = new Order();
        o.setId(10L);
        o.setOrderNo("MO202612100001");
        o.setStoreId(1L);
        o.setMemberId(9L);
        o.setStatus(OrderStatus.UNPAID.getCode());
        o.setPayAmount(new BigDecimal("128.00"));
        return o;
    }

    @Test
    void createPaymentUsesOrderAmountByDefault() {
        when(orderService.findById(10L)).thenReturn(unpaidOrder());

        Payment p = service.createPayment(10L, "WECHAT", null);

        assertEquals(0, new BigDecimal("128.00").compareTo(p.getAmount()));
        assertEquals("WECHAT", p.getPayType());
        assertEquals(PaymentStatus.PENDING.getCode(), p.getStatus());
        assertEquals("MO202612100001", p.getOrderNo());
        assertTrue(p.getPayNo().startsWith("MP"));
    }

    @Test
    void createPaymentReusesPendingPayment() {
        when(orderService.findById(10L)).thenReturn(unpaidOrder());
        Payment existing = new Payment();
        existing.setId(77L);
        existing.setPayNo("MP-EXIST");
        doReturn(existing).when(service).getOne(any());

        Payment p = service.createPayment(10L, "WECHAT", null);

        assertEquals("MP-EXIST", p.getPayNo());
        verify(service, never()).save(any(Payment.class));
    }

    @Test
    void createPaymentRejectsPaidOrder() {
        Order paid = unpaidOrder();
        paid.setStatus(OrderStatus.PAID.getCode());
        when(orderService.findById(10L)).thenReturn(paid);

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.createPayment(10L, "WECHAT", null));
        assertTrue(ex.getMessage().contains("不是待支付状态"));
    }

    @Test
    void createPaymentRejectsMissingOrder() {
        when(orderService.findById(404L)).thenReturn(null);
        assertThrows(BusinessException.class, () -> service.createPayment(404L, "CASH", null));
    }

    @Test
    void callbackAdvancesOrderOnce() {
        when(callbackLogMapper.insert(any(CallbackLog.class))).thenReturn(1);
        Payment p = new Payment();
        p.setId(55L);
        p.setPayNo("MP-1");
        p.setOrderId(10L);
        p.setAmount(new BigDecimal("128.00"));
        p.setPayType("WECHAT");
        p.setStatus(PaymentStatus.PENDING.getCode());
        doReturn(p).when(service).findByNo("MP-1");
        when(paymentMapper.markSuccess(eq(55L), eq("TX-1"), any())).thenReturn(1);
        when(orderService.markPaid(eq(10L), any(), eq("WECHAT"))).thenReturn(true);

        boolean advanced = service.handleCallback("WECHAT", "MP-1", "TX-1", "{\"ok\":true}");

        assertTrue(advanced);
        verify(orderService).markPaid(10L, new BigDecimal("128.00"), "WECHAT");
        verify(callbackLogMapper).updateById(any(CallbackLog.class));
    }

    @Test
    void duplicateCallbackIsIgnoredByUniqueIndex() {
        // 同一 transactionId 第二次进来会被唯一索引挡住
        when(callbackLogMapper.insert(any(CallbackLog.class)))
                .thenThrow(new DuplicateKeyException("uk_callback_tx"));

        boolean advanced = service.handleCallback("WECHAT", "MP-1", "TX-1", "{}");

        assertFalse(advanced);
        // 关键：重复回调不得再推进订单
        verify(orderService, never()).markPaid(any(), any(), any());
        verify(paymentMapper, never()).markSuccess(any(), any(), any());
    }

    @Test
    void callbackIsIdempotentWhenPaymentAlreadySucceeded() {
        when(callbackLogMapper.insert(any(CallbackLog.class))).thenReturn(1);
        Payment p = new Payment();
        p.setId(55L);
        p.setPayNo("MP-1");
        p.setStatus(PaymentStatus.SUCCESS.getCode());
        doReturn(p).when(service).findByNo("MP-1");
        // 支付单已是成功态，条件更新影响 0 行
        when(paymentMapper.markSuccess(any(), any(), any())).thenReturn(0);

        boolean advanced = service.handleCallback("WECHAT", "MP-1", "TX-2", "{}");

        assertFalse(advanced);
        verify(orderService, never()).markPaid(any(), any(), any());
    }

    @Test
    void callbackRejectsMissingPayNo() {
        assertThrows(BusinessException.class,
                () -> service.handleCallback("WECHAT", null, "TX-1", "{}"));
        verify(callbackLogMapper, never()).insert(any(CallbackLog.class));
    }

    @Test
    void callbackForUnknownPaymentLogsFailure() {
        when(callbackLogMapper.insert(any(CallbackLog.class))).thenReturn(1);
        doReturn(null).when(service).findByNo("MP-GHOST");

        assertThrows(BusinessException.class,
                () -> service.handleCallback("WECHAT", "MP-GHOST", "TX-9", "{}"));
        verify(callbackLogMapper).updateById(any(CallbackLog.class));
        verify(orderService, never()).markPaid(any(), any(), any());
    }

    // ---------- 扫码支付（支付宝当面付） ----------

    @Test
    void qrPaymentRejectsNonAlipayType() {
        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.createQrPayment(10L, "WECHAT", null));
        assertTrue(ex.getMessage().contains("只支持支付宝"));
        verify(alipayGateway, never()).precreate(any(), any(), any());
    }

    @Test
    void qrPaymentFailsFastWhenAlipayNotConfigured() {
        when(alipayGateway.usable()).thenReturn(false);

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.createQrPayment(10L, "ALIPAY", null));
        assertTrue(ex.getMessage().contains("未配置"));
        verify(alipayGateway, never()).precreate(any(), any(), any());
    }

    @Test
    void qrPaymentReturnsQrCodeFromGateway() {
        when(alipayGateway.usable()).thenReturn(true);
        when(orderService.findById(10L)).thenReturn(unpaidOrder());
        when(alipayGateway.precreate(any(), eq(new BigDecimal("128.00")), any()))
                .thenReturn("https://qr.alipay.com/sandbox-abc");

        PaymentQrView view = service.createQrPayment(10L, "ALIPAY", null);

        assertEquals("https://qr.alipay.com/sandbox-abc", view.getQrCode());
        assertEquals("ALIPAY", view.getPayType());
        assertEquals(0, new BigDecimal("128.00").compareTo(view.getAmount()));
        assertEquals(300, view.getExpireSeconds());
        assertTrue(view.getPayNo().startsWith("MP"));
    }

    @Test
    void qrPaymentAlsoReturnsCashierUrlForIos() {
        when(alipayGateway.usable()).thenReturn(true);
        when(orderService.findById(10L)).thenReturn(unpaidOrder());
        when(alipayGateway.precreate(any(), any(), any())).thenReturn("https://qr.alipay.com/abc");
        when(alipayGateway.pagePayUrl(any(), any(), any(), any()))
                .thenReturn("https://openapi-sandbox.dl.alipaydev.com/gateway.do?sign=x");

        PaymentQrView view = service.createQrPayment(10L, "ALIPAY", null);

        // iOS 扫不了码时前端用这个链接直接在浏览器里付款
        assertEquals("https://openapi-sandbox.dl.alipaydev.com/gateway.do?sign=x", view.getPayUrl());
        assertEquals("https://qr.alipay.com/abc", view.getQrCode());
    }

    @Test
    void qrPaymentStillWorksWhenCashierUrlFails() {
        when(alipayGateway.usable()).thenReturn(true);
        when(orderService.findById(10L)).thenReturn(unpaidOrder());
        when(alipayGateway.precreate(any(), any(), any())).thenReturn("https://qr.alipay.com/abc");
        when(alipayGateway.pagePayUrl(any(), any(), any(), any()))
                .thenThrow(new BusinessException(ErrorCode.INTERNAL, "支付宝收银台链接生成失败"));

        PaymentQrView view = service.createQrPayment(10L, "ALIPAY", null);

        // 备用通道挂了不能把主路径（二维码）一起拖垮
        assertEquals("https://qr.alipay.com/abc", view.getQrCode());
        assertNull(view.getPayUrl());
    }

    @Test
    void paidPaymentSkipsBothQrAndCashierUrl() {
        when(alipayGateway.usable()).thenReturn(true);
        Payment paid = new Payment();
        paid.setId(88L);
        paid.setPayNo("MP-PAID");
        paid.setOrderId(10L);
        paid.setPayType("ALIPAY");
        paid.setAmount(new BigDecimal("128.00"));
        paid.setStatus(PaymentStatus.SUCCESS.getCode());
        doReturn(paid).when(service).createPayment(10L, "ALIPAY", null);

        PaymentQrView view = service.createQrPayment(10L, "ALIPAY", null);

        assertNull(view.getQrCode());
        assertNull(view.getPayUrl());
        verify(alipayGateway, never()).precreate(any(), any(), any());
        verify(alipayGateway, never()).pagePayUrl(any(), any(), any(), any());
    }

    @Test
    void notifyRejectsBadSignature() {
        when(alipayGateway.parseNotify(any())).thenReturn(null);

        String ack = service.handleAlipayNotify(Map.of("out_trade_no", "MP-1"));

        // 验签失败不能回 success，否则支付宝停止重试、订单永远不推进
        assertEquals("failure", ack);
        verify(orderService, never()).markPaid(any(), any(), any());
    }

    @Test
    void notifyIgnoresNonSuccessTradeStatus() {
        when(alipayGateway.parseNotify(any())).thenReturn(
                new AlipayGateway.AlipayNotify("MP-1", "T1", new BigDecimal("128.00"), false));

        String ack = service.handleAlipayNotify(Map.of("out_trade_no", "MP-1"));

        assertEquals("success", ack);
        verify(orderService, never()).markPaid(any(), any(), any());
    }

    @Test
    void notifyRejectsAmountMismatch() {
        when(alipayGateway.parseNotify(any())).thenReturn(
                new AlipayGateway.AlipayNotify("MP-1", "T1", new BigDecimal("0.01"), true));
        Payment p = new Payment();
        p.setPayNo("MP-1");
        p.setAmount(new BigDecimal("128.00"));
        p.setStatus(PaymentStatus.PENDING.getCode());
        doReturn(p).when(service).findByNo("MP-1");

        String ack = service.handleAlipayNotify(Map.of("out_trade_no", "MP-1"));

        // 1 分钱的通知不能推进 128 元的订单
        assertEquals("failure", ack);
        verify(orderService, never()).markPaid(any(), any(), any());
    }

    @Test
    void notifyAdvancesOrderOnValidCallback() {
        when(alipayGateway.parseNotify(any())).thenReturn(
                new AlipayGateway.AlipayNotify("MP-1", "T1", new BigDecimal("128.00"), true));
        Payment p = new Payment();
        p.setId(55L);
        p.setPayNo("MP-1");
        p.setOrderId(10L);
        p.setAmount(new BigDecimal("128.00"));
        p.setPayType("ALIPAY");
        p.setStatus(PaymentStatus.PENDING.getCode());
        doReturn(p).when(service).findByNo("MP-1");
        when(callbackLogMapper.insert(any(CallbackLog.class))).thenReturn(1);
        when(paymentMapper.markSuccess(eq(55L), eq("T1"), any())).thenReturn(1);
        when(orderService.markPaid(eq(10L), any(), eq("ALIPAY"))).thenReturn(true);

        String ack = service.handleAlipayNotify(Map.of("out_trade_no", "MP-1"));

        assertEquals("success", ack);
        verify(orderService).markPaid(10L, new BigDecimal("128.00"), "ALIPAY");
    }

    @Test
    void syncAdvancesOnlyWhenAlipaySaysSuccess() {
        Payment p = new Payment();
        p.setId(55L);
        p.setPayNo("MP-1");
        p.setOrderId(10L);
        p.setAmount(new BigDecimal("128.00"));
        p.setPayType("ALIPAY");
        p.setStatus(PaymentStatus.PENDING.getCode());
        doReturn(p).when(service).findByNo("MP-1");

        when(alipayGateway.queryTradeStatus("MP-1")).thenReturn("WAIT_BUYER_PAY");
        assertFalse(service.syncFromAlipay("MP-1"));
        verify(orderService, never()).markPaid(any(), any(), any());

        when(alipayGateway.queryTradeStatus("MP-1")).thenReturn("TRADE_SUCCESS");
        when(callbackLogMapper.insert(any(CallbackLog.class))).thenReturn(1);
        when(paymentMapper.markSuccess(any(), any(), any())).thenReturn(1);
        when(orderService.markPaid(any(), any(), any())).thenReturn(true);

        assertTrue(service.syncFromAlipay("MP-1"));
    }

    @Test
    void syncIsNoopForAlreadyPaidPayment() {
        Payment p = new Payment();
        p.setPayNo("MP-1");
        p.setOrderId(10L);
        p.setAmount(new BigDecimal("128.00"));
        p.setPayType("ALIPAY");
        p.setStatus(PaymentStatus.SUCCESS.getCode());
        doReturn(p).when(service).findByNo("MP-1");
        when(orderService.markPaid(any(), any(), any())).thenReturn(false);

        assertFalse(service.syncFromAlipay("MP-1"));
        verify(alipayGateway, never()).queryTradeStatus(any());
        // 支付单已成功、订单也已推进时，只补一次幂等推进，不再查单
        verify(orderService).markPaid(10L, new BigDecimal("128.00"), "ALIPAY");
    }

    /**
     * 支付单成功但订单还停在待支付（回调里订单侧抛异常、或人工改库）时，
     * 再点「我查一下」必须把订单补推进，否则这一单永远卡在未支付。
     */
    @Test
    void syncRepairsOrderWhenPaymentSucceededButOrderDidNot() {
        Payment p = new Payment();
        p.setPayNo("MP-1");
        p.setOrderId(10L);
        p.setAmount(new BigDecimal("128.00"));
        p.setPayType("ALIPAY");
        p.setStatus(PaymentStatus.SUCCESS.getCode());
        doReturn(p).when(service).findByNo("MP-1");
        when(orderService.markPaid(any(), any(), any())).thenReturn(true);

        assertTrue(service.syncFromAlipay("MP-1"));
        verify(orderService).markPaid(10L, new BigDecimal("128.00"), "ALIPAY");
        verify(alipayGateway, never()).queryTradeStatus(any());
    }

    @Test
    void checkoutUrlPassesReturnUrlThrough() {
        Payment p = new Payment();
        p.setPayNo("MP-1");
        p.setOrderNo("MO-1");
        p.setAmount(new BigDecimal("128.00"));
        p.setStatus(PaymentStatus.PENDING.getCode());
        doReturn(p).when(service).findByNo("MP-1");
        when(alipayGateway.usable()).thenReturn(true);
        when(alipayGateway.pagePayUrl(any(), any(), any(), any())).thenReturn("https://gw?sign=x");

        String url = service.checkoutUrl("MP-1", "http://10.83.64.20:8081/pay/checkout/MP-1/done");

        assertEquals("https://gw?sign=x", url);
        // 付完款要能回到自己的结果页，returnUrl 必须原样透传给支付宝
        verify(alipayGateway).pagePayUrl(eq("MP-1"), any(), any(),
                eq("http://10.83.64.20:8081/pay/checkout/MP-1/done"));
    }

    @Test
    void checkoutUrlRefusesWhenAlipayNotConfigured() {
        Payment p = new Payment();
        p.setPayNo("MP-1");
        p.setStatus(PaymentStatus.PENDING.getCode());
        doReturn(p).when(service).findByNo("MP-1");
        when(alipayGateway.usable()).thenReturn(false);

        BusinessException e = assertThrows(BusinessException.class, () -> service.checkoutUrl("MP-1", null));

        // 未配置时要明确报错，不能让顾客拿到一个打不开的链接
        assertTrue(e.getMessage().contains("支付宝支付未配置"));
        verify(alipayGateway, never()).pagePayUrl(any(), any(), any(), any());
    }

    @Test
    void checkoutUrlReturnsNullForPaidPayment() {
        Payment p = new Payment();
        p.setPayNo("MP-1");
        p.setStatus(PaymentStatus.SUCCESS.getCode());
        doReturn(p).when(service).findByNo("MP-1");

        assertNull(service.checkoutUrl("MP-1", null));
        verify(alipayGateway, never()).pagePayUrl(any(), any(), any(), any());
    }
}
