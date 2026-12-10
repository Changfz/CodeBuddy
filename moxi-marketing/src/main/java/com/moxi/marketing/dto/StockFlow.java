package com.moxi.marketing.dto;

import lombok.Data;

import java.math.BigDecimal;

/** 区间库存流水汇总。 */
@Data
public class StockFlow {
    private Long skuId;
    private BigDecimal outQuantity;
    private BigDecimal inQuantity;
}
