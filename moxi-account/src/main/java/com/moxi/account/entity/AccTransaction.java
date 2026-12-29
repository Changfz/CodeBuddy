package com.moxi.account.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/** 账户流水：次卡扣次 / 储值扣款 / 充值 / 退款，全部留痕。 */
@Data
@TableName("acc_transaction")
public class AccTransaction {
    private Long id;
    private Long storeId;
    private Long memberId;
    private Long memberCardId;
    /** CARD_CONSUME / DEPOSIT / CONSUME_BALANCE / REFUND / ADJUST */
    private String bizType;
    private Integer changeTimes;
    private BigDecimal changeAmount;
    private Integer beforeTimes;
    private Integer afterTimes;
    private BigDecimal beforeAmount;
    private BigDecimal afterAmount;
    private String bizNo;
    private String remark;
    private String operator;
    /** 流水时间，由数据库默认值填充，Java 侧不设值。 */
    private LocalDateTime createTime;
}
