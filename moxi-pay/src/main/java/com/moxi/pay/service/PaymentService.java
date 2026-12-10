package com.moxi.pay.service;

import com.moxi.pay.entity.Payment;

import java.math.BigDecimal;

public interface PaymentService {

    /**
     * 发起支付：生成支付单，返回给前端调起支付。
     * 同一订单重复发起会复用仍处于待支付的支付单，避免重复扣款。
     */
    Payment createPayment(Long orderId, String payType, BigDecimal amount);

    Payment findByNo(String payNo);

    /**
     * 处理第三方支付回调。
     * 幂等保证：pay_callback_log 的 (pay_type, transaction_id) 唯一索引 + 支付单状态条件更新。
     *
     * @return true 表示本次真正推进了状态；false 表示重复回调已忽略
     */
    boolean handleCallback(String payType, String payNo, String transactionId, String rawBody);
}
