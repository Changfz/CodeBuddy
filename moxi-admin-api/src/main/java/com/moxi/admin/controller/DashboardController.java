package com.moxi.admin.controller;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.moxi.admin.dto.DashboardView;
import com.moxi.appointment.entity.Appointment;
import com.moxi.appointment.enums.AppointmentStatus;
import com.moxi.appointment.service.AppointmentService;
import com.moxi.common.Result;
import com.moxi.goods.entity.InvStock;
import com.moxi.goods.entity.Sku;
import com.moxi.goods.mapper.InvStockMapper;
import com.moxi.goods.mapper.SkuMapper;
import com.moxi.marketing.dto.DailySettlement;
import com.moxi.marketing.service.ReportService;
import com.moxi.member.entity.Member;
import com.moxi.member.mapper.MemberMapper;
import com.moxi.message.service.NoticeService;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 首页概览。把报表、预约、库存、消息四个模块的「今天」合成一个响应，
 * 省得首页开四个请求、四个页面各算一遍。
 *
 * <p>全部只读，不写库；门店早上开门先看这一屏，细节再点进各页。
 */
@RestController
@RequestMapping("/admin/dashboard")
public class DashboardController {

    private static final DateTimeFormatter MONTH_DAY = DateTimeFormatter.ofPattern("MM-dd");

    private final ReportService reportService;
    private final AppointmentService appointmentService;
    private final MemberMapper memberMapper;
    private final SkuMapper skuMapper;
    private final InvStockMapper stockMapper;
    private final NoticeService noticeService;

    public DashboardController(ReportService reportService,
                               AppointmentService appointmentService,
                               MemberMapper memberMapper,
                               SkuMapper skuMapper,
                               InvStockMapper stockMapper,
                               NoticeService noticeService) {
        this.reportService = reportService;
        this.appointmentService = appointmentService;
        this.memberMapper = memberMapper;
        this.skuMapper = skuMapper;
        this.stockMapper = stockMapper;
        this.noticeService = noticeService;
    }

    /**
     * 概览数据。date 缺省为今天，允许指定是为了让店长回看昨天的场面。
     */
    @GetMapping
    public Result<DashboardView> overview(@RequestParam(defaultValue = "1") Long storeId,
                                          @RequestParam(required = false)
                                          @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
                                          @RequestParam(defaultValue = "7") Integer days) {
        return buildOverview(storeId, date, days);
    }

    /** 兼容旧调用：不带 days 时按 7 天。 */
    public Result<DashboardView> overview(Long storeId, LocalDate date) {
        return buildOverview(storeId, date, 7);
    }

    /** 带天数区间的入口（7 或 30 天），测试与内部复用。 */
    public Result<DashboardView> overviewForDays(Long storeId, LocalDate date, Integer days) {
        return buildOverview(storeId, date, days);
    }

    private Result<DashboardView> buildOverview(Long storeId, LocalDate date, Integer days) {
        LocalDate day = date == null ? LocalDate.now() : date;
        int span = days != null && days >= 30 ? 30 : 7;

        DailySettlement settlement = reportService.dailySettlement(day, storeId);
        List<Appointment> appointments = appointmentService.listByDate(storeId, day);
        List<Map<String, Object>> stocks = lowStocks(storeId);
        Long members = memberMapper.selectCount(new LambdaQueryWrapper<Member>());
        int memberCount = members == null ? 0 : members.intValue();
        Integer pending = noticeService.stats().getPending();
        int pendingNotice = pending == null ? 0 : pending;

        DashboardView.Today today = DashboardView.Today.of(
                settlement,
                appointments.size(),
                arrivedCount(appointments),
                memberCount,
                pendingNotice,
                stocks.size());

        // 昨日同口径，供页面算「较昨日」；查询多一次但只在打开概览时发生
        LocalDate prevDay = day.minusDays(1);
        DailySettlement prevSettlement = reportService.dailySettlement(prevDay, storeId);
        List<Appointment> prevAppointments = appointmentService.listByDate(storeId, prevDay);
        DashboardView.Today yesterday = DashboardView.Today.of(
                prevSettlement,
                prevAppointments.size(),
                arrivedCount(prevAppointments),
                memberCount,
                pendingNotice,
                stocks.size());

        return Result.ok(new DashboardView(
                day,
                today,
                yesterday,
                trend(storeId, day, span),
                appointmentLines(appointments),
                stockLines(stocks),
                noticeLines(pendingNotice)));
    }

    /** 已到店与已完成都算「人来了」。 */
    private int arrivedCount(List<Appointment> list) {
        int arrived = AppointmentStatus.ARRIVED.getCode();
        int completed = AppointmentStatus.COMPLETED.getCode();
        return (int) list.stream()
                .filter(a -> a.getStatus() != null
                        && (a.getStatus() == arrived || a.getStatus() == completed))
                .count();
    }

    /** 近 N 天（含当天）净收入，按时间正序，前端从左往右画；上一周期同日放 previous。 */
    private DashboardView.Trend trend(Long storeId, LocalDate day, int span) {
        LocalDate start = day.minusDays(span - 1L);
        LocalDate prevStart = start.minusDays(span);
        Map<LocalDate, BigDecimal> byDate = reportService.dailyNetAmounts(prevStart, day, storeId);
        if (byDate == null) {
            byDate = Map.of();
        }

        List<String> dates = new ArrayList<>(span);
        List<BigDecimal> amounts = new ArrayList<>(span);
        List<BigDecimal> previous = new ArrayList<>(span);
        BigDecimal total = BigDecimal.ZERO;
        for (int i = 0; i < span; i++) {
            LocalDate d = start.plusDays(i);
            BigDecimal amount = byDate.getOrDefault(d, BigDecimal.ZERO);
            BigDecimal prev = byDate.getOrDefault(d.minusDays(span), BigDecimal.ZERO);
            dates.add(d.format(MONTH_DAY));
            amounts.add(amount);
            previous.add(prev);
            total = total.add(amount);
        }
        return new DashboardView.Trend(dates, amounts, previous, total);
    }

    /**
     * 低于预警线的商品。只取前六条——首页是提示，不是库存页，
     * 全量清单在库存页看。
     */
    private List<Map<String, Object>> lowStocks(Long storeId) {
        List<Sku> skus = skuMapper.selectList(new LambdaQueryWrapper<Sku>()
                .eq(Sku::getStatus, 1)
                .eq(Sku::getDeleted, 0));
        if (skus.isEmpty()) {
            return List.of();
        }
        Map<Long, InvStock> bySku = stockMapper.selectList(new LambdaQueryWrapper<InvStock>()
                        .eq(InvStock::getStoreId, storeId)).stream()
                .collect(Collectors.toMap(InvStock::getSkuId, Function.identity(), (a, b) -> a));

        List<Map<String, Object>> rows = new ArrayList<>();
        for (Sku s : skus) {
            int warn = s.getWarnStock() == null ? 0 : s.getWarnStock();
            if (warn <= 0) {
                continue;
            }
            InvStock st = bySku.get(s.getId());
            BigDecimal qty = st == null || st.getQuantity() == null
                    ? BigDecimal.ZERO : st.getQuantity();
            if (qty.compareTo(BigDecimal.valueOf(warn)) <= 0) {
                rows.add(Map.of("skuId", s.getId(), "skuName", s.getSkuName(),
                        "quantity", qty, "warnStock", warn));
            }
        }
        rows.sort(Comparator.comparing(a -> String.valueOf(a.get("skuName"))));
        return rows.size() > 6 ? rows.subList(0, 6) : rows;
    }

    /** 当天的预约按开始时间排，前台照着时间轴接客。 */
    private List<DashboardView.AppointmentLine> appointmentLines(List<Appointment> list) {
        Map<Long, String> phones = phoneMap(list);
        return list.stream()
                .sorted(Comparator.comparing(Appointment::getStartTime,
                        Comparator.nullsLast(Comparator.naturalOrder())))
                .map(a -> new DashboardView.AppointmentLine(
                        a.getId(),
                        // 散客预约没有 memberId；Map.of() 是只读实现，get(null) 会直接抛
                        // NPE，所以先判空再取
                        a.getMemberId() == null ? null : phones.get(a.getMemberId()),
                        a.getProjectName(),
                        a.getTherapistName(),
                        a.getStartTime() == null ? null : a.getStartTime().toString(),
                        a.getEndTime() == null ? null : a.getEndTime().toString(),
                        a.getStatus()))
                .toList();
    }

    private Map<Long, String> phoneMap(List<Appointment> list) {
        List<Long> ids = list.stream()
                .map(Appointment::getMemberId)
                .filter(java.util.Objects::nonNull)
                .distinct()
                .toList();
        if (ids.isEmpty()) {
            return Map.of();
        }
        return memberMapper.selectBatchIds(ids).stream()
                .collect(Collectors.toMap(Member::getId,
                        m -> m.getPhone() == null ? "" : m.getPhone(),
                        (a, b) -> a));
    }

    private List<DashboardView.StockLine> stockLines(List<Map<String, Object>> rows) {
        return rows.stream()
                .map(r -> new DashboardView.StockLine(
                        (Long) r.get("skuId"),
                        (String) r.get("skuName"),
                        (BigDecimal) r.get("quantity"),
                        (Integer) r.get("warnStock")))
                .toList();
    }

    /** 还没发出去的消息，首页只提示「有几条待发」，正文在消息页看。 */
    private List<DashboardView.NoticeLine> noticeLines(int pending) {
        if (pending <= 0) {
            return List.of();
        }
        return noticeService.listViews(newPendingQuery()).stream()
                .limit(5)
                .map(v -> new DashboardView.NoticeLine(
                        v.getId(), v.getMemberPhone(), v.getTitle(), v.getNoticeType()))
                .toList();
    }

    private com.moxi.message.dto.NoticeView.Query newPendingQuery() {
        com.moxi.message.dto.NoticeView.Query q = new com.moxi.message.dto.NoticeView.Query();
        q.setSendStatus(-1);
        q.setLimit(5);
        return q;
    }
}
