package com.moxi.marketing.dto;

import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDate;

/** 日结报表：一天的收款、退款、净收入与支付方式分布。 */
@Data
public class DailySettlement {
    private LocalDate statDate;
    private Integer orderCount;
    private BigDecimal payAmount;
    private BigDecimal refundAmount;
    private BigDecimal netAmount;
    private BigDecimal cashAmount;
    private BigDecimal wechatAmount;
    private BigDecimal alipayAmount;
    private BigDecimal balanceAmount;
    /** 顾客扫门店静态收款码、收银员人工确认的金额。 */
    private BigDecimal qrCodeAmount;
    private BigDecimal cardAmount;
    private Integer memberCardOpenCount;
    private BigDecimal memberCardOpenAmount;
}
