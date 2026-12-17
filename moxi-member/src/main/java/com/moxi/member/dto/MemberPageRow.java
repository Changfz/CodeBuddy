package com.moxi.member.dto;

import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/** 会员管理页列表行：含储值卡余额合计（钱在卡上，不在 mbr_member.balance）。 */
@Data
public class MemberPageRow {
    private Long id;
    private String phone;
    private Long levelId;
    private Integer points;
    private BigDecimal balance;
    private BigDecimal cardBalance;
    private LocalDateTime createTime;
}
