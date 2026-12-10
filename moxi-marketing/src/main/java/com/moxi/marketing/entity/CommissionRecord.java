package com.moxi.marketing.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/** 提成明细。一条业务单据对一个人只产生一条记录。 */
@Data
@TableName("comm_record")
public class CommissionRecord {
    private Long id;
    private Long storeId;
    /** CHECKOUT / ORDER */
    private String bizType;
    private String bizNo;
    private Long bizId;
    private Long ruleId;
    private Long memberId;
    private Long staffId;
    private String staffName;
    /** PROJECT / CARD / GOODS，与 itemId 一起唯一标识计提对象。 */
    private String itemType;
    private Long itemId;
    /** 计提对象名称快照（项目名、卡项名或 SKU 名）。 */
    private String projectName;
    private BigDecimal baseAmount;
    private String calcType;
    private BigDecimal rate;
    private BigDecimal commissionAmount;
    private Long settleId;
    /** 0 未结算 / 1 已结算 / 2 已作废 */
    private Integer status;
    private LocalDateTime bizTime;
    private String remark;
}
