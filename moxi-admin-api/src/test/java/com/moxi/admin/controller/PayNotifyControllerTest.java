package com.moxi.admin.controller;

import com.moxi.pay.service.PaymentService;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.*;

class PayNotifyControllerTest {

    private final PaymentService paymentService = mock(PaymentService.class);
    private final PayNotifyController controller = new PayNotifyController(paymentService);

    private MockHttpServletRequest requestWithParams() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setParameter("out_trade_no", "MP-1");
        request.setParameter("trade_status", "TRADE_SUCCESS");
        request.setParameter("total_amount", "128.00");
        request.setParameter("trade_no", "T1");
        return request;
    }

    @Test
    void passesFormParamsThroughToService() {
        when(paymentService.handleAlipayNotify(any())).thenReturn("success");

        String ack = controller.alipay(requestWithParams());

        assertEquals("success", ack);
        // 验签需要原始参数，不能被包装或改名
        verify(paymentService).handleAlipayNotify(argThat((Map<String, String> m) ->
                "MP-1".equals(m.get("out_trade_no"))
                        && "TRADE_SUCCESS".equals(m.get("trade_status"))
                        && "128.00".equals(m.get("total_amount"))));
    }

    @Test
    void returnsServiceAckVerbatim() {
        // 支付宝只认纯文本 "success"，包成 JSON 会被判定失败并重试 8 次
        when(paymentService.handleAlipayNotify(any())).thenReturn("failure");

        assertEquals("failure", controller.alipay(new MockHttpServletRequest()));
    }
}
