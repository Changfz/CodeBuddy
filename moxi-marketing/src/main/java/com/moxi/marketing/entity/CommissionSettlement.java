package com.moxi.marketing.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDate;

/** 提成结算单：一次把某人某区间的未结算记录打成一批。 */
@Data
@TableName("comm_settlement")
public class CommissionSettlement {
    private Long id;
    private String settleNo;
    private Long storeId;
    private Long staffId;
    private String staffName;
    private LocalDate periodStart;
    private LocalDate periodEnd;
    private Integer recordCount;
    private BigDecimal totalAmount;
    /** 1 已结算 / 2 已撤销 */
    private Integer status;
    private String operator;
    private String remark;
}
