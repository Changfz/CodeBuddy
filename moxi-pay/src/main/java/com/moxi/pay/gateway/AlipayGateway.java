package com.moxi.pay.gateway;

import java.math.BigDecimal;
import java.util.Map;

/**
 * 支付宝当面付网关。
 * 抽成接口是为了让 PaymentService 的测试不依赖真实网络与密钥；
 * 生产实现是 {@link AlipayGatewayImpl}。
 */
public interface AlipayGateway {

    /** 配置是否齐全，未配置时调用方应给出可读提示而不是抛签名异常。 */
    boolean usable();

    /**
     * 预下单，返回给顾客扫的二维码内容（qr_code）。
     *
     * @param payNo   商户侧支付单号，作为 out_trade_no
     * @param amount  金额，单位元
     * @param subject 订单标题，展示在顾客的支付宝账单里
     */
    String precreate(String payNo, BigDecimal amount, String subject);

    /**
     * 生成手机网站收银台链接（alipay.trade.wap.pay）。
     * 给不方便扫码的场景用：iOS 没有 Android 沙箱钱包时，直接在 Safari 里打开这个链接
     * 就能用支付宝账号 + 支付密码付款，全程不装 App。
     *
     * @param payNo     商户侧支付单号，作为 out_trade_no
     * @param amount    金额，单位元
     * @param subject   订单标题
     * @param returnUrl 付款完成后跳回的地址，为空则用支付宝默认页
     * @return 可直接 window.open 的完整 URL
     */
    String pagePayUrl(String payNo, BigDecimal amount, String subject, String returnUrl);

    /**
     * 验签并解析异步通知。
     *
     * @return 解析结果；验签失败返回 null，调用方必须按失败处理，不能放行
     */
    AlipayNotify parseNotify(Map<String, String> params);

    /**
     * 主动查单，返回支付宝侧交易状态（WAIT_BUYER_PAY / TRADE_SUCCESS / TRADE_CLOSED 等）。
     * 本地开发没有公网回调地址时，用它把状态拉回来。
     *
     * @return 交易状态；订单在支付宝侧不存在时返回 null
     */
    String queryTradeStatus(String payNo);

    /** 支付宝异步通知的关键字段。 */
    record AlipayNotify(String payNo, String tradeNo, BigDecimal amount, boolean success) {
    }
}
