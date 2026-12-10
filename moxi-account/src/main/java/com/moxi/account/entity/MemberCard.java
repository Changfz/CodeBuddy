package com.moxi.account.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 会员持有的卡实例。
 * 次卡看 remainingTimes，储值卡看 balance，两者互斥使用。
 */
@Data
@TableName("acc_member_card")
public class MemberCard {
    private Long id;
    private Long storeId;
    private Long memberId;
    private Long cardId;
    private String cardName;
    /** TIMES / STORED / PACKAGE */
    private String cardType;
    private Long orderId;
    private Integer totalTimes;
    private Integer remainingTimes;
    private BigDecimal balance;
    private BigDecimal totalAmount;
    /** 1 生效 / 2 已用完 / 3 已过期 / 4 已退款 */
    private Integer status;
    /** NULL 表示永久有效。 */
    private LocalDateTime expireTime;
    private Integer version;
}
