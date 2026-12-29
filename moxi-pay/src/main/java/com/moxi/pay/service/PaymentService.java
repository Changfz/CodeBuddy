package com.moxi.pay.service;

import com.moxi.pay.dto.PaymentQrView;
import com.moxi.pay.entity.Payment;

import java.math.BigDecimal;
import java.util.Map;

/** 支付服务：支付单创建、扫码支付、回调处理与查单补偿。 */
public interface PaymentService {

    /**
     * 发起支付：生成支付单，返回给前端调起支付。
     * 同一订单重复发起会复用仍处于待支付的支付单，避免重复扣款。
     */
    Payment createPayment(Long orderId, String payType, BigDecimal amount);

    /** 按支付单号查询。 */
    Payment findByNo(String payNo);

    /**
     * 发起扫码支付：预下单后返回二维码内容，顾客用支付宝扫。
     * 同时返回手机网站收银台链接，给扫不了码的设备（如 iOS 无沙箱钱包）用。
     * 只有支付宝当面付支持；未配置支付宝时抛业务异常而不是静默失败。
     */
    PaymentQrView createQrPayment(Long orderId, String payType, BigDecimal amount);

    /**
     * 按支付单号现算手机网站收银台链接。
     * 与 createQrPayment 分开是因为顾客可能在页面停留后刷新，
     * 每次重新签名能避免链接过期。
     *
     * @param payNo     支付单号
     * @param returnUrl 顾客付完款后跳回的地址，可为空
     * @return 可直接在浏览器打开的支付宝收银台 URL；支付单已成功时返回 null
     */
    String checkoutUrl(String payNo, String returnUrl);

    /**
     * 处理支付宝异步通知。
     *
     * @param params 支付宝 POST 过来的表单参数
     * @return 给支付宝的应答体；必须原样返回 "success"，否则支付宝会重试 8 次
     */
    String handleAlipayNotify(Map<String, String> params);

    /**
     * 主动查单并推进状态：本地开发没有公网回调地址时用它把结果拉回来。
     * 生产也可作为回调丢失的补偿手段。
     *
     * @return true 表示本次真正推进了状态
     */
    boolean syncFromAlipay(String payNo);

    /**
     * 处理第三方支付回调。
     * 幂等保证：pay_callback_log 的 (pay_type, transaction_id) 唯一索引 + 支付单状态条件更新。
     *
     * @return true 表示本次真正推进了状态；false 表示重复回调已忽略
     */
    boolean handleCallback(String payType, String payNo, String transactionId, String rawBody);
}
