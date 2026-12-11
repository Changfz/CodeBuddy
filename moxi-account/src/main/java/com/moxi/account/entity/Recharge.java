package com.moxi.account.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 充值记录：一张单 = 充值金额 + 赠送金额。
 * 建单时先记「待确认」，确认后把 amount + giftAmount 一次性充进储值卡。
 */
@Data
@TableName("acc_recharge")
public class Recharge {
    private Long id;
    private String rechargeNo;
    private Long storeId;
    private Long memberId;
    /** 下单时的手机号快照，方便按手机号查历史。 */
    private String memberPhone;
    /** 实际入账的储值卡，确认后回填。 */
    private Long memberCardId;
    private BigDecimal amount;
    private BigDecimal giftAmount;
    private BigDecimal paidAmount;
    /** 扫码 / 手动 / 现金。 */
    private String payMethod;
    /** 1 已完成 / 2 待确认 / 3 已作废。 */
    private Integer status;
    /** 命中的充值规则。 */
    private Long ruleId;
    private String remark;
    private String operator;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;
}
