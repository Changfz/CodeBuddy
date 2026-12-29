package com.moxi.marketing.service.impl;

import com.moxi.common.BusinessException;
import com.moxi.common.ErrorCode;
import com.moxi.marketing.dto.CardOpenStat;
import com.moxi.marketing.dto.DailySettlement;
import com.moxi.marketing.dto.ProjectSales;
import com.moxi.marketing.dto.StockFlow;
import com.moxi.marketing.dto.StockTurnover;
import com.moxi.marketing.mapper.ReportMapper;
import com.moxi.marketing.service.ReportService;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 经营报表实现：只读聚合查询及内存派生指标，不写库、不打业务日志。
 */
@Service
public class ReportServiceImpl implements ReportService {

    private final ReportMapper reportMapper;

    public ReportServiceImpl(ReportMapper reportMapper) {
        this.reportMapper = reportMapper;
    }

    /** 某天日结，并补充当天开卡数量与金额。 */
    @Override
    public DailySettlement dailySettlement(LocalDate date, Long storeId) {
        if (date == null) {
            throw new BusinessException(ErrorCode.PARAM_ERROR, "统计日期不能为空");
        }
        return buildDaily(date, storeId == null ? 1L : storeId);
    }

    /** 区间日结明细，按天逐日构建。 */
    @Override
    public List<DailySettlement> dailySettlementRange(LocalDate start, LocalDate end, Long storeId) {
        requireRange(start, end);
        Long sid = storeId == null ? 1L : storeId;
        List<DailySettlement> result = new ArrayList<>();
        for (LocalDate d = start; !d.isAfter(end); d = d.plusDays(1)) {
            result.add(buildDaily(d, sid));
        }
        return result;
    }

    /** 区间每日净收入 Map，缺失日期不返回。 */
    @Override
    public Map<LocalDate, BigDecimal> dailyNetAmounts(LocalDate start, LocalDate end, Long storeId) {
        requireRange(start, end);
        Long sid = storeId == null ? 1L : storeId;
        Map<LocalDate, BigDecimal> out = new HashMap<>();
        List<DailySettlement> rows = reportMapper.dailyNetAmounts(sid,
                start.atStartOfDay(), end.plusDays(1).atStartOfDay());
        if (rows == null) {
            return out;
        }
        for (DailySettlement row : rows) {
            if (row.getStatDate() != null) {
                out.put(row.getStatDate(),
                        row.getNetAmount() == null ? BigDecimal.ZERO : row.getNetAmount());
            }
        }
        return out;
    }

    private DailySettlement buildDaily(LocalDate date, Long storeId) {
        LocalDateTime from = date.atStartOfDay();
        LocalDateTime to = date.plusDays(1).atStartOfDay();

        DailySettlement stat = reportMapper.dailySettlement(storeId, from, to);
        if (stat == null) {
            stat = new DailySettlement();
        }
        stat.setStatDate(date);

        CardOpenStat cardStat = reportMapper.cardOpenStat(storeId, from, to);
        stat.setMemberCardOpenCount(cardStat == null || cardStat.getCnt() == null ? 0 : cardStat.getCnt());
        stat.setMemberCardOpenAmount(cardStat == null || cardStat.getAmount() == null
                ? BigDecimal.ZERO : cardStat.getAmount());
        return stat;
    }

    /** 项目销量排行。 */
    @Override
    public List<ProjectSales> projectSales(LocalDate start, LocalDate end, Long storeId) {
        requireRange(start, end);
        return reportMapper.projectSales(storeId == null ? 1L : storeId,
                start.atStartOfDay(), end.plusDays(1).atStartOfDay());
    }

    /** 库存周转：按期初期末与区间出入库计算日均出库和周转天数。 */
    @Override
    public List<StockTurnover> stockTurnover(LocalDate start, LocalDate end, Long storeId) {
        requireRange(start, end);
        Long sid = storeId == null ? 1L : storeId;
        LocalDateTime from = start.atStartOfDay();
        LocalDateTime to = end.plusDays(1).atStartOfDay();

        Map<Long, StockFlow> flows = new HashMap<>();
        for (StockFlow f : reportMapper.stockFlow(sid, from, to)) {
            flows.put(f.getSkuId(), f);
        }

        long days = ChronoUnit.DAYS.between(start, end) + 1;
        List<StockTurnover> result = reportMapper.skuWithStock(sid);
        for (StockTurnover t : result) {
            StockFlow f = flows.get(t.getSkuId());
            BigDecimal out = f == null || f.getOutQuantity() == null ? BigDecimal.ZERO : f.getOutQuantity();
            BigDecimal in = f == null || f.getInQuantity() == null ? BigDecimal.ZERO : f.getInQuantity();
            BigDecimal closing = t.getClosingQuantity() == null ? BigDecimal.ZERO : t.getClosingQuantity();
            t.setOutQuantity(out);
            t.setInQuantity(in);
            t.setClosingQuantity(closing);
            // 期初 = 期末 - 入库 + 出库，避免依赖历史快照
            t.setOpeningQuantity(closing.subtract(in).add(out));

            BigDecimal dailyOut = out.divide(BigDecimal.valueOf(days), 3, RoundingMode.HALF_UP);
            t.setDailyOut(dailyOut);
            // 日均出库为 0 时周转天数无意义，留空由前端显示「—」
            t.setTurnoverDays(dailyOut.compareTo(BigDecimal.ZERO) > 0
                    ? closing.divide(dailyOut, 1, RoundingMode.HALF_UP)
                    : null);
        }
        return result;
    }

    private void requireRange(LocalDate start, LocalDate end) {
        if (start == null || end == null) {
            throw new BusinessException(ErrorCode.PARAM_ERROR, "起止日期不能为空");
        }
        if (end.isBefore(start)) {
            throw new BusinessException(ErrorCode.PARAM_ERROR, "结束日期不能早于开始日期");
        }
        // 用天数差判断会把边界放宽一天：between 比「含首尾的天数」少 1，
        // 于是 2025-12-09 ~ 2026-12-10（含 367 天）能过校验，与提示文案不符。
        if (ChronoUnit.DAYS.between(start, end) >= 366) {
            throw new BusinessException(ErrorCode.PARAM_ERROR, "统计区间不能超过 366 天");
        }
    }
}
