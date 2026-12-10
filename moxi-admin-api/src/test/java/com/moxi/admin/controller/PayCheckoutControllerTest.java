package com.moxi.admin.controller;

import com.moxi.common.BusinessException;
import com.moxi.common.ErrorCode;
import com.moxi.pay.config.CheckoutProperties;
import com.moxi.pay.entity.Payment;
import com.moxi.pay.enums.PaymentStatus;
import com.moxi.pay.service.PaymentService;
import jakarta.servlet.http.HttpServletRequest;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

/** 顾客手机端收银台：付款页、结果页、二维码图片。 */
class PayCheckoutControllerTest {

    private final PaymentService paymentService = mock(PaymentService.class);
    private final HttpServletRequest request = mock(HttpServletRequest.class);

    private PayCheckoutController controller(String baseUrl) {
        CheckoutProperties props = new CheckoutProperties();
        props.setBaseUrl(baseUrl);
        when(request.getScheme()).thenReturn("http");
        when(request.getServerName()).thenReturn("127.0.0.1");
        when(request.getServerPort()).thenReturn(8081);
        return new PayCheckoutController(paymentService, props);
    }

    private Payment payment(int status) {
        Payment p = new Payment();
        p.setPayNo("MP-1");
        p.setOrderNo("MO-1");
        p.setAmount(new BigDecimal("128.00"));
        p.setStatus(status);
        return p;
    }

    @Test
    void rendersPayButtonWithAmount() {
        when(paymentService.findByNo("MP-1")).thenReturn(payment(PaymentStatus.PENDING.getCode()));
        when(paymentService.checkoutUrl(eq("MP-1"), anyString()))
                .thenReturn("https://openapi.sandbox/gateway.do?sign=x");

        ResponseEntity<String> resp = controller(null).checkout("MP-1", request);

        assertEquals(200, resp.getStatusCode().value());
        String html = resp.getBody();
        assertNotNull(html);
        assertTrue(html.contains("128.00"));
        assertTrue(html.contains("https://openapi.sandbox/gateway.do?sign=x"));
        assertTrue(html.contains("立即付款"));
    }

    /**
     * 付完款必须能回到自己的结果页，否则顾客停在支付宝页面不知道钱付没付成。
     * 本地联调时服务跑在 localhost，手机访问不到，所以要用配置的对外地址。
     */
    @Test
    void returnUrlUsesConfiguredPublicBaseUrl() {
        when(paymentService.findByNo("MP-1")).thenReturn(payment(PaymentStatus.PENDING.getCode()));
        when(paymentService.checkoutUrl(eq("MP-1"), anyString())).thenReturn("https://openapi.sandbox/gateway.do?sign=x");

        controller("http://10.83.64.20:8081").checkout("MP-1", request);

        verify(paymentService).checkoutUrl("MP-1", "http://10.83.64.20:8081/pay/checkout/MP-1/done");
    }

    @Test
    void returnUrlFallsBackToRequestHostWhenNotConfigured() {
        when(paymentService.findByNo("MP-1")).thenReturn(payment(PaymentStatus.PENDING.getCode()));
        when(paymentService.checkoutUrl(eq("MP-1"), anyString())).thenReturn("https://openapi.sandbox/gateway.do?sign=x");

        controller("  ").checkout("MP-1", request);

        verify(paymentService).checkoutUrl("MP-1", "http://127.0.0.1:8081/pay/checkout/MP-1/done");
    }

    @Test
    void unknownPayNoReturns404() {
        when(paymentService.findByNo("MP-GHOST")).thenReturn(null);

        ResponseEntity<String> resp = controller(null).checkout("MP-GHOST", request);

        assertEquals(404, resp.getStatusCode().value());
        assertTrue(resp.getBody().contains("支付单不存在"));
        verify(paymentService, never()).checkoutUrl(any(), any());
    }

    @Test
    void paidPaymentDoesNotRenderButton() {
        when(paymentService.findByNo("MP-1")).thenReturn(payment(PaymentStatus.SUCCESS.getCode()));

        ResponseEntity<String> resp = controller(null).checkout("MP-1", request);

        assertEquals(200, resp.getStatusCode().value());
        assertTrue(resp.getBody().contains("已支付"));
        // 已付过的单不能再引导付一次
        assertFalse(resp.getBody().contains("立即付款"));
        verify(paymentService, never()).checkoutUrl(any(), any());
    }

    @Test
    void gatewayFailureShowsReadablePage() {
        when(paymentService.findByNo("MP-1")).thenReturn(payment(PaymentStatus.PENDING.getCode()));
        when(paymentService.checkoutUrl(eq("MP-1"), anyString()))
                .thenThrow(new BusinessException(ErrorCode.INTERNAL, "支付宝收银台链接生成失败"));

        ResponseEntity<String> resp = controller(null).checkout("MP-1", request);

        // 页面里不能抛 500 白屏，顾客手机上看不到日志
        assertEquals(500, resp.getStatusCode().value());
        assertTrue(resp.getBody().contains("暂时无法付款"));
    }

    /**
     * 支付宝回跳只代表「用户在支付宝点完了」，钱到没到账要以查单为准。
     * 结果页必须主动 sync 一次，否则会给顾客一个假的成功或假的失败。
     */
    @Test
    void donePageSyncsAndReportsSuccess() {
        Payment pending = payment(PaymentStatus.PENDING.getCode());
        Payment paid = payment(PaymentStatus.SUCCESS.getCode());
        // 第一次读是待支付，sync 之后再读变成已支付
        when(paymentService.findByNo("MP-1")).thenReturn(pending, paid);
        when(paymentService.syncFromAlipay("MP-1")).thenReturn(true);

        ResponseEntity<String> resp = controller(null).done("MP-1");

        assertEquals(200, resp.getStatusCode().value());
        assertTrue(resp.getBody().contains("付款成功"));
        verify(paymentService).syncFromAlipay("MP-1");
    }

    @Test
    void donePageReportsPendingWhenSyncSaysNotYet() {
        Payment pending = payment(PaymentStatus.PENDING.getCode());
        when(paymentService.findByNo("MP-1")).thenReturn(pending, pending);
        when(paymentService.syncFromAlipay("MP-1")).thenReturn(false);

        ResponseEntity<String> resp = controller(null).done("MP-1");

        assertTrue(resp.getBody().contains("尚未到账"));
    }

    /** 查单接口挂掉也不能让顾客看到白屏。 */
    @Test
    void donePageSurvivesSyncFailure() {
        Payment pending = payment(PaymentStatus.PENDING.getCode());
        when(paymentService.findByNo("MP-1")).thenReturn(pending, pending);
        when(paymentService.syncFromAlipay("MP-1")).thenThrow(new BusinessException(ErrorCode.INTERNAL, "查单超时"));

        ResponseEntity<String> resp = controller(null).done("MP-1");

        assertEquals(200, resp.getStatusCode().value());
        assertTrue(resp.getBody().contains("尚未到账"));
    }

    @Test
    void alreadyPaidDonePageSkipsSync() {
        when(paymentService.findByNo("MP-1")).thenReturn(payment(PaymentStatus.SUCCESS.getCode()));

        ResponseEntity<String> resp = controller(null).done("MP-1");

        assertTrue(resp.getBody().contains("付款成功"));
        verify(paymentService, never()).syncFromAlipay(anyString());
    }

    /** 收银员把这张图给顾客扫，必须是真 PNG。 */
    @Test
    void qrEndpointReturnsPng() {
        when(paymentService.findByNo("MP-1")).thenReturn(payment(PaymentStatus.PENDING.getCode()));

        ResponseEntity<byte[]> resp = controller("http://10.83.64.20:8081").qr("MP-1", request);

        assertEquals(200, resp.getStatusCode().value());
        assertEquals(MediaType.IMAGE_PNG, resp.getHeaders().getContentType());
        byte[] png = resp.getBody();
        assertNotNull(png);
        // PNG magic number
        assertEquals((byte) 0x89, png[0]);
        assertEquals('P', png[1]);
        assertEquals('N', png[2]);
        assertEquals('G', png[3]);
        assertTrue(png.length > 200, "二维码图片不该是空图");
    }

    @Test
    void qrEndpointReturns404ForUnknownPayNo() {
        when(paymentService.findByNo("MP-GHOST")).thenReturn(null);

        ResponseEntity<byte[]> resp = controller(null).qr("MP-GHOST", request);

        assertEquals(404, resp.getStatusCode().value());
    }
}
