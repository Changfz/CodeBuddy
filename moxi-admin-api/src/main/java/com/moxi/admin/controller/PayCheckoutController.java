package com.moxi.admin.controller;

import com.moxi.pay.config.CheckoutProperties;
import com.moxi.pay.entity.Payment;
import com.moxi.pay.enums.PaymentStatus;
import com.moxi.pay.service.PaymentService;
import com.moxi.pay.support.QrCodePng;
import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;

/**
 * 手机浏览器收银台（顾客侧）。
 *
 * <p>存在的理由：iOS 用户装不了 Android 沙箱钱包，扫码后跳转支付宝 App 会失败。
 * 这条链路把顾客留在 Safari 里，走手机网站支付（alipay.trade.wap.pay），
 * 用支付宝账号 + 支付密码完成付款。
 *
 * <p>不需要登录：顾客手机上没有收银员 JWT。安全边界靠 payNo 本身——
 * 它是「MP + 时间戳 + 随机数」，猜到别人的单也只能替别人付钱。
 */
@RestController
@RequestMapping("/pay/checkout")
public class PayCheckoutController {

    private static final Logger log = LoggerFactory.getLogger(PayCheckoutController.class);

    private final PaymentService paymentService;
    private final CheckoutProperties checkoutProperties;

    public PayCheckoutController(PaymentService paymentService, CheckoutProperties checkoutProperties) {
        this.paymentService = paymentService;
        this.checkoutProperties = checkoutProperties;
    }

    /**
     * 顾客付款页：显示金额 + 「立即付款」按钮。
     * 用 HTML 而不是 302 直跳，是为了让顾客先看到金额再付款，避免被静默重定向吓到。
     */
    @GetMapping(value = "/{payNo}", produces = MediaType.TEXT_HTML_VALUE)
    public ResponseEntity<String> checkout(@PathVariable String payNo, HttpServletRequest request) {
        Payment payment = paymentService.findByNo(payNo);
        if (payment == null) {
            return html(404, page("支付单不存在", "请回到收银台重新发起支付。", null, null, null));
        }
        if (isPaid(payment)) {
            return html(200, page("已支付", "这笔订单已经付过了，无需重复支付。", payment.getAmount(), null, null));
        }

        String payUrl;
        try {
            // 付完款让支付宝把顾客送回 /done，否则顾客停在支付宝页面不知道该干什么
            payUrl = paymentService.checkoutUrl(payNo, baseUrl(request) + "/pay/checkout/" + payNo + "/done");
        } catch (RuntimeException e) {
            log.error("生成收银台支付链接失败 payNo={}", payNo, e);
            // 顾客手机上只看到白屏就完了，这里必须降级成一页可读的提示
            return html(500, page("暂时无法付款", "收银台链接生成失败，请改用扫码支付或联系店员。", null, null, null));
        }
        if (payUrl == null || payUrl.isBlank()) {
            return html(500, page("暂时无法付款", "收银台链接生成失败，请改用扫码支付或联系店员。", null, null, null));
        }
        return html(200, page("确认付款", null, payment.getAmount(), payUrl,
                "点击后进入支付宝收银台，可用账号 + 支付密码付款，无需安装 App。"));
    }

    /**
     * 付款完成后的落地页。
     *
     * <p>支付宝回跳只说明「用户在支付宝点完了」，不等于钱到账——
     * 真正的到账依据是异步通知或查单。所以这里主动 sync 一次把状态拉回来，
     * 顾客看到的就是真实结果，而不是一句安慰话。
     */
    @GetMapping(value = "/{payNo}/done", produces = MediaType.TEXT_HTML_VALUE)
    public ResponseEntity<String> done(@PathVariable String payNo) {
        Payment payment = paymentService.findByNo(payNo);
        if (payment == null) {
            return html(404, page("支付单不存在", "请回到收银台重新发起支付。", null, null, null));
        }
        if (!isPaid(payment)) {
            // 回调可能还没到；主动查一次，查到了就直接算付款成功
            try {
                paymentService.syncFromAlipay(payNo);
            } catch (RuntimeException e) {
                log.warn("主动查单同步支付宝支付状态失败 payNo={}", payNo, e);
                // 查单失败不影响页面展示，下面按当前状态如实告诉顾客
            }
            payment = paymentService.findByNo(payNo);
        }
        if (isPaid(payment)) {
            return html(200, page("付款成功", "款项已到账，请把此页面给店员看。", payment.getAmount(), null, null));
        }
        return html(200, page("尚未到账", "如果已付款，请稍等片刻后刷新；未付款可返回重新支付。", payment.getAmount(), null, null));
    }

    /**
     * 二维码图片：收银员在后台点「手机付款」时，直接把这张图给顾客扫。
     * 返回 PNG 而不是 base64 字符串，前端一个 img 标签就能用。
     */
    @GetMapping(value = "/{payNo}/qr.png", produces = MediaType.IMAGE_PNG_VALUE)
    public ResponseEntity<byte[]> qr(@PathVariable String payNo, HttpServletRequest request) {
        Payment payment = paymentService.findByNo(payNo);
        if (payment == null) {
            return ResponseEntity.notFound().build();
        }
        String url = baseUrl(request) + "/pay/checkout/" + payNo;
        byte[] png = QrCodePng.of(url, 360);
        return ResponseEntity.ok()
                .contentType(MediaType.IMAGE_PNG)
                // 链接里带 payNo，内容稳定；但支付单可能被复用重开，缓存 1 分钟就够
                .cacheControl(CacheControl.maxAge(Duration.ofMinutes(1)))
                .body(png);
    }

    private static boolean isPaid(Payment payment) {
        return payment.getStatus() != null && payment.getStatus() == PaymentStatus.SUCCESS.getCode();
    }

    /** 顾客手机能访问到的服务地址，配置优先，没配从请求推导。 */
    private String baseUrl(HttpServletRequest request) {
        return checkoutProperties.resolveBaseUrl(request);
    }

    private static ResponseEntity<String> html(int status, String body) {
        return ResponseEntity.status(status).contentType(MediaType.TEXT_HTML).body(body);
    }

    private static String page(String title, String note, BigDecimal amount, String payUrl, String hint) {
        String amountLine = amount == null ? ""
                : "<p class=\"amount\">¥ " + amount.setScale(2, RoundingMode.HALF_UP).toPlainString() + "</p>";
        String button = payUrl == null ? ""
                : "<a class=\"btn\" href=\"" + escape(payUrl) + "\">立即付款</a>";
        String hintLine = hint == null ? "" : "<p class=\"hint\">" + escape(hint) + "</p>";
        String noteLine = note == null ? "" : "<p class=\"hint\">" + escape(note) + "</p>";
        return """
                <!doctype html>
                <html lang="zh-CN">
                <head>
                <meta charset="utf-8">
                <meta name="viewport" content="width=device-width,initial-scale=1,viewport-fit=cover">
                <title>%s · 莫西美业</title>
                <style>
                  :root { color-scheme: light; }
                  * { box-sizing: border-box; }
                  body { margin:0; min-height:100vh; display:flex; align-items:center; justify-content:center;
                         background:#f5f6f8; color:#1f2329;
                         font-family:-apple-system,BlinkMacSystemFont,"PingFang SC","Helvetica Neue",sans-serif; }
                  .card { width:min(420px,92vw); background:#fff; border-radius:16px; padding:32px 24px;
                          box-shadow:0 8px 32px rgba(31,35,41,.08); text-align:center; }
                  h1 { margin:0 0 12px; font-size:20px; font-weight:600; }
                  .amount { margin:8px 0 24px; font-size:40px; font-weight:700; letter-spacing:-1px; }
                  .btn { display:block; margin:0 0 14px; padding:15px; border-radius:12px;
                         background:#1677ff; color:#fff; font-size:17px; font-weight:600;
                         text-decoration:none; }
                  .btn:active { background:#0e5fd8; }
                  .hint { margin:0 0 8px; font-size:13px; line-height:1.6; color:#8a9099; }
                </style>
                </head>
                <body>
                  <div class="card">
                    <h1>%s</h1>
                    %s
                    %s
                    %s
                    %s
                  </div>
                </body>
                </html>
                """.formatted(escape(title), escape(title), amountLine, button, hintLine, noteLine);
    }

    private static String escape(String s) {
        return s == null ? "" : s.replace("&", "&amp;").replace("<", "&lt;")
                .replace(">", "&gt;").replace("\"", "&quot;");
    }
}
