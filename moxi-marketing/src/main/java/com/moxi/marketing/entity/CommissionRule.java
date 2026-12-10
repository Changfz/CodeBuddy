package com.moxi.marketing.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;

/**
 * 提成规则。同一 (bizType, targetId) 可配置多条，按 priority 择优命中。
 * targetId 为 NULL 表示该业务类型下全部对象适用。
 */
@Data
@TableName("comm_rule")
public class CommissionRule {
    private Long id;
    private Long storeId;
    private String ruleName;
    /** THERAPIST / CASHIER */
    private String roleCode;
    /** PROJECT / CARD / GOODS / ALL */
    private String bizType;
    private Long targetId;
    /** RATE / FIXED */
    private String calcType;
    private BigDecimal rate;
    private BigDecimal fixedAmount;
    private Integer priority;
    private Integer status;
    private Integer deleted;
}
