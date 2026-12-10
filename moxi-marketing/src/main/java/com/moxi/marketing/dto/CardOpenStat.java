package com.moxi.marketing.dto;

import lombok.Data;

import java.math.BigDecimal;

/** 开卡统计。 */
@Data
public class CardOpenStat {
    private Integer cnt;
    private BigDecimal amount;
}
