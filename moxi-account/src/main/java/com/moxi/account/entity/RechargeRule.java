package com.moxi.account.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/** 充值规则：充多少送多少，按充值金额等额命中。 */
@Data
@TableName("acc_recharge_rule")
public class RechargeRule {
    private Long id;
    private Long storeId;
    /** 充值金额（命中门槛）。 */
    private BigDecimal thresholdAmount;
    /** 赠送金额。 */
    private BigDecimal giftAmount;
    /** 适用范围说明，例如「全店通用」。 */
    private String scope;
    private String remark;
    /** 1 启用 / 0 停用。 */
    private Integer status;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;
}
