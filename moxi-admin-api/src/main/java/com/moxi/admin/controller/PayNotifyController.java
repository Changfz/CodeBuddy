package com.moxi.admin.controller;

import com.moxi.pay.service.PaymentService;
import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.HashMap;
import java.util.Map;

/**
 * 第三方支付异步通知入口。
 * 免登录：支付宝从公网 POST 过来，没有 JWT。安全靠验签，不靠认证。
 * 应答体必须是纯文本 "success"，包一层 Result 会让支付宝判定失败并重试。
 */
@RestController
@RequestMapping("/pay/notify")
public class PayNotifyController {

    private static final Logger log = LoggerFactory.getLogger(PayNotifyController.class);

    private final PaymentService paymentService;

    public PayNotifyController(PaymentService paymentService) {
        this.paymentService = paymentService;
    }

    @PostMapping("/alipay")
    public String alipay(HttpServletRequest request) {
        Map<String, String> params = new HashMap<>();
        request.getParameterMap().forEach((k, v) -> {
            if (v != null && v.length > 0) {
                params.put(k, v[0]);
            }
        });
        log.info("收到支付宝回调 outTradeNo={} tradeStatus={}",
                params.get("out_trade_no"), params.get("trade_status"));
        return paymentService.handleAlipayNotify(params);
    }
}
