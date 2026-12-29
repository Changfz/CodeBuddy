package com.moxi.pay.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

/** 支付回调幂等日志：同一 (pay_type, transaction_id) 只能有一条。 */
@Data
@TableName("pay_callback_log")
public class CallbackLog {
    private Long id;
    private String payType;
    private String transactionId;
    private String payNo;
    private String rawBody;
    /** 0 待处理 / 1 已处理 / 2 处理失败 */
    private Integer processStatus;
    private String errorMsg;
}
