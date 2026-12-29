package com.moxi.marketing.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

import java.math.BigDecimal;

/** 新建/修改提成规则。 */
@Data
public class CommissionRuleRequest {
    private Long storeId;
    @NotBlank(message = "规则名称不能为空")
    private String ruleName;
    private String roleCode = "THERAPIST";
    /** PROJECT / CARD / GOODS / ALL */
    @NotBlank(message = "业务类型不能为空")
    private String bizType;
    /** 为空表示该业务类型全部适用。 */
    private Long targetId;
    /** RATE / FIXED */
    @NotBlank(message = "计算方式不能为空")
    private String calcType;
    private BigDecimal rate = BigDecimal.ZERO;
    private BigDecimal fixedAmount = BigDecimal.ZERO;
    private Integer priority = 0;
    private Integer status = 1;
}
