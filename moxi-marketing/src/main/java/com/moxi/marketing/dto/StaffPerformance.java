package com.moxi.marketing.dto;

import lombok.Data;

import java.math.BigDecimal;

/** 员工业绩：服务次数、业绩金额、提成金额。 */
@Data
public class StaffPerformance {
    private Long staffId;
    private String staffName;
    /** 服务/销售笔数。 */
    private Integer bizCount;
    /** 业绩金额（核销按项目价，订单按实收）。 */
    private BigDecimal performanceAmount;
    /** 应得提成。 */
    private BigDecimal commissionAmount;
    /** 已结算提成。 */
    private BigDecimal settledAmount;
    /** 未结算提成。 */
    private BigDecimal unsettledAmount;
}
