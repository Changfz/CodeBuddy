package com.moxi.marketing.service;

import com.moxi.marketing.dto.DailySettlement;
import com.moxi.marketing.dto.ProjectSales;
import com.moxi.marketing.dto.StockTurnover;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

/** 经营报表。全部为只读聚合，供后台看板与日结使用。 */
public interface ReportService {

    /** 日结：某天的收款、退款、支付方式分布与开卡情况。 */
    DailySettlement dailySettlement(LocalDate date, Long storeId);

    /** 区间日结明细，按天拆分。 */
    List<DailySettlement> dailySettlementRange(LocalDate start, LocalDate end, Long storeId);

    /** 区间每日净收入，趋势图用；缺的日期不在返回的 Map 里，由调用方补零。 */
    Map<LocalDate, java.math.BigDecimal> dailyNetAmounts(LocalDate start, LocalDate end, Long storeId);

    /** 项目销量排行。 */
    List<ProjectSales> projectSales(LocalDate start, LocalDate end, Long storeId);

    /** 库存周转：结存、区间出库、周转天数。 */
    List<StockTurnover> stockTurnover(LocalDate start, LocalDate end, Long storeId);
}
