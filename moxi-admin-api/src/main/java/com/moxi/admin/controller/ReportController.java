package com.moxi.admin.controller;

import com.moxi.common.BusinessException;
import com.moxi.common.ErrorCode;
import com.moxi.common.Result;
import com.moxi.marketing.dto.DailySettlement;
import com.moxi.marketing.dto.ProjectSales;
import com.moxi.marketing.dto.StockTurnover;
import com.moxi.marketing.service.ReportService;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.List;

/** 经营报表：日结、项目销量、库存周转。 */
@RestController
@RequestMapping("/admin/report")
public class ReportController {

    private final ReportService reportService;

    public ReportController(ReportService reportService) {
        this.reportService = reportService;
    }

    /** 单日结账，默认今天。 */
    @GetMapping("/daily")
    public Result<DailySettlement> daily(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
            @RequestParam(required = false) Long storeId) {
        return Result.ok(reportService.dailySettlement(
                date == null ? LocalDate.now() : date, storeId));
    }

    /** 区间日结，逐天返回，便于前端画趋势。缺省为当月 1 号到今天。 */
    @GetMapping("/daily/range")
    public Result<List<DailySettlement>> dailyRange(
            @RequestParam(required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate start,
            @RequestParam(required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate end,
            @RequestParam(required = false) Long storeId) {
        LocalDate[] range = normalize(start, end);
        return Result.ok(reportService.dailySettlementRange(range[0], range[1], storeId));
    }

    /** 项目销量。缺省为当月。 */
    @GetMapping("/projects")
    public Result<List<ProjectSales>> projectSales(
            @RequestParam(required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate start,
            @RequestParam(required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate end,
            @RequestParam(required = false) Long storeId) {
        LocalDate[] range = normalize(start, end);
        return Result.ok(reportService.projectSales(range[0], range[1], storeId));
    }

    /** 库存周转。缺省为当月。 */
    @GetMapping("/stock-turnover")
    public Result<List<StockTurnover>> stockTurnover(
            @RequestParam(required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate start,
            @RequestParam(required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate end,
            @RequestParam(required = false) Long storeId) {
        LocalDate[] range = normalize(start, end);
        return Result.ok(reportService.stockTurnover(range[0], range[1], storeId));
    }

    /**
     * 报表区间缺省为当月；起止倒置直接报错而不是返回空列表，
     * 免得前端把「查错了」当成「没数据」。
     */
    private LocalDate[] normalize(LocalDate start, LocalDate end) {
        LocalDate realEnd = end == null ? LocalDate.now() : end;
        LocalDate realStart = start == null ? realEnd.withDayOfMonth(1) : start;
        if (realStart.isAfter(realEnd)) {
            throw new BusinessException(ErrorCode.PARAM_ERROR, "开始日期不能晚于结束日期");
        }
        return new LocalDate[]{realStart, realEnd};
    }
}
