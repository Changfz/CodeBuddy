package com.moxi.pay.gateway;

import com.moxi.common.BusinessException;
import com.moxi.pay.config.AlipayProperties;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 只测「配置不全时的行为」与「验签失败必须拒绝」。
 * 真实下单/查单需要沙箱网络与密钥，放在联调阶段验证，不塞进单元测试。
 */
class AlipayGatewayImplTest {

    private AlipayProperties props() {
        AlipayProperties p = new AlipayProperties();
        p.setEnabled(true);
        p.setAppId("9021000174620344");
        p.setPrivateKey("not-a-real-key");
        p.setAlipayPublicKey("not-a-real-key");
        return p;
    }

    @Test
    void disabledWhenEnabledFlagOff() {
        AlipayProperties p = props();
        p.setEnabled(false);

        assertFalse(new AlipayGatewayImpl(p).usable());
    }

    @Test
    void disabledWhenKeysMissing() {
        AlipayProperties p = props();
        p.setPrivateKey("");

        assertFalse(new AlipayGatewayImpl(p).usable());
    }

    @Test
    void usableWhenFullyConfigured() {
        assertTrue(new AlipayGatewayImpl(props()).usable());
    }

    @Test
    void precreateFailsWithReadableMessageWhenNotConfigured() {
        AlipayProperties p = props();
        p.setEnabled(false);
        AlipayGateway gateway = new AlipayGatewayImpl(p);

        BusinessException ex = assertThrows(BusinessException.class,
                () -> gateway.precreate("MP-1", new BigDecimal("1.00"), "测试"));
        assertTrue(ex.getMessage().contains("未配置"));
    }

    @Test
    void parseNotifyReturnsNullWhenNotConfigured() {
        AlipayProperties p = props();
        p.setEnabled(false);

        // 未配置时绝不能返回「验签通过」，否则任何人伪造 POST 都能核销订单
        assertNull(new AlipayGatewayImpl(p).parseNotify(Map.of("out_trade_no", "MP-1")));
    }

    @Test
    void parseNotifyRejectsForgedSignature() {
        AlipayGateway gateway = new AlipayGatewayImpl(props());

        Map<String, String> forged = Map.of(
                "out_trade_no", "MP-1",
                "trade_no", "T1",
                "trade_status", "TRADE_SUCCESS",
                "total_amount", "0.01",
                "sign", "ZmFrZQ==",
                "sign_type", "RSA2");

        assertNull(gateway.parseNotify(forged));
    }

    @Test
    void queryRefusesToRunWhenNotConfigured() {
        AlipayProperties p = props();
        p.setEnabled(false);

        // 查单同样要先拦住：没密钥去问支付宝只会得到一个看不懂的网络/签名错误
        BusinessException ex = assertThrows(BusinessException.class,
                () -> new AlipayGatewayImpl(p).queryTradeStatus("MP-1"));
        assertTrue(ex.getMessage().contains("未配置"));
    }

    @Test
    void pagePayUrlRefusesToRunWhenNotConfigured() {
        AlipayProperties p = props();
        p.setEnabled(false);

        BusinessException ex = assertThrows(BusinessException.class,
                () -> new AlipayGatewayImpl(p).pagePayUrl("MP-1", new BigDecimal("1.00"), "测试", null));
        assertTrue(ex.getMessage().contains("未配置"));
    }
}
