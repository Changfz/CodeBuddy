package com.moxi.pay.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * 支付宝当面付配置。
 * 全部从环境变量注入，密钥不落代码库；未配置时 enabled=false，
 * 调用方会收到「支付宝未配置」而不是启动失败——本地开发不需要支付也能跑。
 */
@Data
@Component
@ConfigurationProperties(prefix = "moxi.pay.alipay")
public class AlipayProperties {

    /** 沙箱与正式环境只有网关地址不同，其余字段一致。 */
    private boolean enabled = false;
    private String appId;
    /** 应用私钥（PKCS8，一行字符串，不带 PEM 头尾）。 */
    private String privateKey;
    /** 支付宝公钥，用于验签回调。 */
    private String alipayPublicKey;
    private String gatewayUrl = "https://openapi-sandbox.dl.alipaydev.com/gateway.do";
    /** 回调地址，必须是公网可达的 https/http；本地联调用内网穿透填这里。 */
    private String notifyUrl;
    private String signType = "RSA2";

    /** 配置齐全才允许发起真实请求，避免半配置状态下报难懂的签名错误。 */
    public boolean usable() {
        return enabled
                && notBlank(appId)
                && notBlank(privateKey)
                && notBlank(alipayPublicKey);
    }

    private static boolean notBlank(String s) {
        return s != null && !s.isBlank();
    }
}
