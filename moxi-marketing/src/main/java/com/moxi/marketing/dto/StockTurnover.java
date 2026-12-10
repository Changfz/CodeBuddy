package com.moxi.marketing.dto;

import lombok.Data;

import java.math.BigDecimal;

/** 库存周转：某 SKU 在区间内的出库量、结存与周转天数。 */
@Data
public class StockTurnover {
    private Long skuId;
    private String skuName;
    private String spuName;
    /** 期初结存。 */
    private BigDecimal openingQuantity;
    /** 区间出库总量（取绝对值）。 */
    private BigDecimal outQuantity;
    /** 区间入库总量。 */
    private BigDecimal inQuantity;
    /** 当前结存。 */
    private BigDecimal closingQuantity;
    /** 日均出库。 */
    private BigDecimal dailyOut;
    /** 周转天数 = 结存 / 日均出库；无出库时为 null。 */
    private BigDecimal turnoverDays;
}
