package com.moxi.pay.service;

import com.moxi.common.BusinessException;
import com.moxi.order.entity.Order;
import com.moxi.order.enums.OrderStatus;
import com.moxi.order.service.OrderService;
import com.moxi.pay.entity.CallbackLog;
import com.moxi.pay.entity.Payment;
import com.moxi.pay.enums.PaymentStatus;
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

    private PaymentServiceImpl service;

    @BeforeEach
    void setUp() {
        service = spy(new PaymentServiceImpl(orderService, callbackLogMapper));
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
}
