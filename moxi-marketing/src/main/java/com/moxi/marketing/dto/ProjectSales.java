package com.moxi.marketing.dto;

import lombok.Data;

import java.math.BigDecimal;

/** 项目销量统计。 */
@Data
public class ProjectSales {
    private Long projectId;
    private String projectName;
    /** 核销次数。 */
    private Integer checkoutCount;
    /** 累计次数。 */
    private Integer totalTimes;
    /** 按项目单价估算的营业额。 */
    private BigDecimal amount;
    /** 服务过的不同会员数。 */
    private Integer memberCount;
}
