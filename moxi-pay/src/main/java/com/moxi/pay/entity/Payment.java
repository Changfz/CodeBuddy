package com.moxi.pay.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/** 支付单：一个订单可有多条（分次支付 / 混合支付）。 */
@Data
@TableName("pay_payment")
public class Payment {
    private Long id;
    private String payNo;
    private Long orderId;
    private String orderNo;
    private Long storeId;
    private Long memberId;
    /** WECHAT / ALIPAY / CASH / BALANCE / CARD */
    private String payType;
    private BigDecimal amount;
    /** 0 待支付 / 1 成功 / 2 失败 / 3 已退款 */
    private Integer status;
    private String transactionId;
    private LocalDateTime callbackTime;
}
