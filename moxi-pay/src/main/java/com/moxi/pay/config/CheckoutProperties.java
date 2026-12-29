package com.moxi.pay.config;

import jakarta.servlet.http.HttpServletRequest;
import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * 顾客手机端收银台的地址配置。
 *
 * <p>为什么需要单独配置：收银员在后台点「手机付款」时，服务要生成一个
 * 顾客手机能打开的绝对地址。开发机上服务跑在 localhost，手机根本访问不到，
 * 所以得显式告诉服务「对外地址是什么」。
 */
@Data
@Component
@ConfigurationProperties(prefix = "moxi.pay.checkout")
public class CheckoutProperties {

    /**
     * 顾客手机能访问到的服务地址，例如 http://10.83.64.20:8081 或 https://api.moxi.com。
     * 留空则从当前请求推导（生产走同一个域名时够用，本地联调必须显式配）。
     */
    private String baseUrl;

    /**
     * 解析出顾客手机能打开的地址。
     *
     * <p>配置优先，没配就从请求推导。收银台页面和二维码图片两处都要用它，
     * 逻辑放这里避免两边算出不一样的地址。
     */
    public String resolveBaseUrl(HttpServletRequest request) {
        String configured = baseUrl;
        if (configured != null && !configured.isBlank()) {
            String trimmed = configured.trim();
            return trimmed.endsWith("/") ? trimmed.substring(0, trimmed.length() - 1) : trimmed;
        }
        String scheme = request.getScheme();
        int port = request.getServerPort();
        boolean defaultPort = ("http".equals(scheme) && port == 80) || ("https".equals(scheme) && port == 443);
        return scheme + "://" + request.getServerName() + (defaultPort ? "" : ":" + port);
    }
}
