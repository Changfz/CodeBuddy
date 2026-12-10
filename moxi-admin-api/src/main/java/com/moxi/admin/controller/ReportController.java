package com.moxi.admin.controller;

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

    /** 区间日结，逐天返回，便于前端画趋势。 */
    @GetMapping("/daily/range")
    public Result<List<DailySettlement>> dailyRange(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate start,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate end,
            @RequestParam(required = false) Long storeId) {
        return Result.ok(reportService.dailySettlementRange(start, end, storeId));
    }

    @GetMapping("/projects")
    public Result<List<ProjectSales>> projectSales(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate start,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate end,
            @RequestParam(required = false) Long storeId) {
        return Result.ok(reportService.projectSales(start, end, storeId));
    }

    @GetMapping("/stock-turnover")
    public Result<List<StockTurnover>> stockTurnover(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate start,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate end,
            @RequestParam(required = false) Long storeId) {
        return Result.ok(reportService.stockTurnover(start, end, storeId));
    }
}
