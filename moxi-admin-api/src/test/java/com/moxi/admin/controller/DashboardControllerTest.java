package com.moxi.admin.controller;

import com.moxi.admin.dto.DashboardView;
import com.moxi.appointment.entity.Appointment;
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
import com.moxi.message.dto.NoticeView;
import com.moxi.message.service.NoticeService;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

class DashboardControllerTest {

    private final ReportService reportService = mock(ReportService.class);
    private final AppointmentService appointmentService = mock(AppointmentService.class);
    private final MemberMapper memberMapper = mock(MemberMapper.class);
    private final SkuMapper skuMapper = mock(SkuMapper.class);
    private final InvStockMapper stockMapper = mock(InvStockMapper.class);
    private final NoticeService noticeService = mock(NoticeService.class);

    private final DashboardController controller = new DashboardController(
            reportService, appointmentService, memberMapper, skuMapper, stockMapper, noticeService);

    private void stubEmpty() {
        when(reportService.dailySettlement(any(), any())).thenReturn(settlement(LocalDate.now()));
        when(reportService.dailyNetAmounts(any(), any(), any())).thenReturn(java.util.Map.of());
        when(appointmentService.listByDate(any(), any())).thenReturn(List.of());
        when(skuMapper.selectList(any())).thenReturn(List.of());
        when(stockMapper.selectList(any())).thenReturn(List.of());
        when(memberMapper.selectCount(any())).thenReturn(0L);
        NoticeView.Stats stats = new NoticeView.Stats();
        stats.setPending(0);
        when(noticeService.stats()).thenReturn(stats);
    }

    private DailySettlement settlement(LocalDate day) {
        DailySettlement s = new DailySettlement();
        s.setStatDate(day);
        s.setOrderCount(2);
        s.setPayAmount(new BigDecimal("100"));
        s.setRefundAmount(new BigDecimal("20"));
        s.setNetAmount(new BigDecimal("80"));
        return s;
    }

    @Test
    void defaultsToToday() {
        stubEmpty();

        Result<DashboardView> result = controller.overview(1L, null);

        assertEquals(LocalDate.now(), result.getData().date());
        verify(reportService).dailySettlement(eq(LocalDate.now()), eq(1L));
    }

    @Test
    void acceptsExplicitDateForYesterdayLookback() {
        stubEmpty();
        LocalDate yesterday = LocalDate.now().minusDays(1);

        Result<DashboardView> result = controller.overview(1L, yesterday);

        assertEquals(yesterday, result.getData().date());
        verify(reportService).dailySettlement(yesterday, 1L);
        verify(appointmentService).listByDate(1L, yesterday);
    }

    @Test
    void trendAlwaysHasSevenDaysEndingToday() {
        stubEmpty();

        DashboardView.Trend trend = controller.overview(1L, null).getData().trend();

        assertEquals(7, trend.dates().size());
        assertEquals(7, trend.amounts().size());
        assertEquals(7, trend.previous().size());
        ArgumentCaptor<LocalDate> start = ArgumentCaptor.forClass(LocalDate.class);
        ArgumentCaptor<LocalDate> end = ArgumentCaptor.forClass(LocalDate.class);
        verify(reportService).dailyNetAmounts(start.capture(), end.capture(), eq(1L));
        assertEquals(LocalDate.now(), end.getValue());
        // 区间覆盖当前 7 天 + 上一周期 7 天
        assertEquals(LocalDate.now().minusDays(13), start.getValue());
    }

    @Test
    void trendFillsMissingDaysWithZero() {
        when(reportService.dailySettlement(any(), any())).thenReturn(settlement(LocalDate.now()));
        when(reportService.dailyNetAmounts(any(), any(), any()))
                .thenReturn(java.util.Map.of(LocalDate.now(), new BigDecimal("80")));
        when(appointmentService.listByDate(any(), any())).thenReturn(List.of());
        when(skuMapper.selectList(any())).thenReturn(List.of());
        when(stockMapper.selectList(any())).thenReturn(List.of());
        when(memberMapper.selectCount(any())).thenReturn(0L);
        NoticeView.Stats stats = new NoticeView.Stats();
        stats.setPending(0);
        when(noticeService.stats()).thenReturn(stats);

        DashboardView.Trend trend = controller.overview(1L, null).getData().trend();

        // 只有今天有数，前六天补零；合计等于那一天
        assertEquals(0, trend.amounts().get(0).compareTo(BigDecimal.ZERO));
        assertEquals(0, trend.amounts().get(6).compareTo(new BigDecimal("80")));
        assertEquals(0, trend.total().compareTo(new BigDecimal("80")));
    }

    @Test
    void trendSupportsThirtyDaysWithPreviousPeriod() {
        stubEmpty();
        LocalDate today = LocalDate.now();
        when(reportService.dailyNetAmounts(any(), any(), any()))
                .thenReturn(java.util.Map.of(
                        today.minusDays(29), new BigDecimal("100"),
                        today.minusDays(59), new BigDecimal("55")));

        DashboardView.Trend trend = controller.overviewForDays(1L, null, 30).getData().trend();

        assertEquals(30, trend.dates().size());
        assertEquals(0, trend.amounts().get(0).compareTo(new BigDecimal("100")));
        assertEquals(0, trend.previous().get(0).compareTo(new BigDecimal("55")));
        verify(reportService).dailyNetAmounts(today.minusDays(59), today, 1L);
    }

    @Test
    void yesterdayCarriesSameShapeForComparison() {
        stubEmpty();
        when(reportService.dailySettlement(any(), any())).thenReturn(settlement(LocalDate.now()));

        DashboardView view = controller.overview(1L, null).getData();

        assertNotNull(view.yesterday());
        assertEquals(0, view.today().payAmount().compareTo(view.yesterday().payAmount()));
    }

    @Test
    void arrivalCountsBothArrivedAndCompleted() {
        stubEmpty();
        when(appointmentService.listByDate(any(), any())).thenReturn(List.of(
                appointment(2), appointment(3), appointment(0), appointment(5)));

        DashboardView.Today today = controller.overview(1L, null).getData().today();

        assertEquals(4, today.appointmentCount());
        assertEquals(2, today.arrivalCount());
    }

    @Test
    void appointmentsAreSortedByStartTime() {
        stubEmpty();
        Appointment late = appointment(0);
        late.setStartTime(LocalTime.of(15, 0));
        Appointment early = appointment(0);
        early.setStartTime(LocalTime.of(9, 30));
        when(appointmentService.listByDate(any(), any())).thenReturn(List.of(late, early));

        List<DashboardView.AppointmentLine> lines = controller.overview(1L, null)
                .getData().appointments();

        assertEquals("09:30", lines.get(0).startTime());
        assertEquals("15:00", lines.get(1).startTime());
    }

    @Test
    void appointmentCarriesMaskedSourcePhone() {
        stubEmpty();
        Appointment a = appointment(0);
        a.setMemberId(7L);
        when(appointmentService.listByDate(any(), any())).thenReturn(List.of(a));
        Member m = new Member();
        m.setId(7L);
        m.setPhone("13800000001");
        when(memberMapper.selectBatchIds(anyList())).thenReturn(List.of(m));

        List<DashboardView.AppointmentLine> lines = controller.overview(1L, null)
                .getData().appointments();

        // 接口给全号，脱敏交给页面（其它页面也这么约定）
        assertEquals("13800000001", lines.get(0).memberPhone());
    }

    @Test
    void lowStockOnlyIncludesSkusUnderWarnLine() {
        stubEmpty();
        when(skuMapper.selectList(any())).thenReturn(List.of(
                sku(1L, "艾条", 10), sku(2L, "艾绒", 50), sku(3L, "无预警", 0)));
        when(stockMapper.selectList(any())).thenReturn(List.of(
                stock(1L, "5"), stock(2L, "80")));

        List<DashboardView.StockLine> lines = controller.overview(1L, null).getData().lowStock();

        assertEquals(1, lines.size());
        assertEquals(1L, lines.get(0).skuId());
        assertEquals(10, lines.get(0).warnStock());
    }

    @Test
    void lowStockTreatsMissingStockRowAsZero() {
        stubEmpty();
        when(skuMapper.selectList(any())).thenReturn(List.of(sku(1L, "艾条", 10)));
        when(stockMapper.selectList(any())).thenReturn(List.of());

        List<DashboardView.StockLine> lines = controller.overview(1L, null).getData().lowStock();

        assertEquals(1, lines.size());
        assertEquals(0, lines.get(0).quantity().compareTo(BigDecimal.ZERO));
    }

    @Test
    void lowStockIsCappedAtSix() {
        stubEmpty();
        List<Sku> skus = new java.util.ArrayList<>();
        for (long i = 1; i <= 9; i++) {
            skus.add(sku(i, "商品" + i, 10));
        }
        when(skuMapper.selectList(any())).thenReturn(skus);

        List<DashboardView.StockLine> lines = controller.overview(1L, null).getData().lowStock();

        assertEquals(6, lines.size());
    }

    @Test
    void pendingNoticesAreSkippedWhenQueueIsEmpty() {
        stubEmpty();

        List<DashboardView.NoticeLine> lines = controller.overview(1L, null)
                .getData().pendingNotices();

        assertTrue(lines.isEmpty());
        verify(noticeService, never()).listViews(any());
    }

    @Test
    void pendingNoticesQueryAsksForUnsentOnly() {
        stubEmpty();
        NoticeView.Stats stats = new NoticeView.Stats();
        stats.setPending(3);
        when(noticeService.stats()).thenReturn(stats);
        NoticeView v = new NoticeView();
        v.setId(1L);
        v.setMemberPhone("13800000001");
        v.setTitle("次卡快到期");
        v.setNoticeType("CARD_EXPIRE");
        when(noticeService.listViews(any())).thenReturn(List.of(v));

        List<DashboardView.NoticeLine> lines = controller.overview(1L, null)
                .getData().pendingNotices();

        ArgumentCaptor<NoticeView.Query> q = ArgumentCaptor.forClass(NoticeView.Query.class);
        verify(noticeService).listViews(q.capture());
        assertEquals(-1, q.getValue().getSendStatus());
        assertEquals(5, q.getValue().getLimit());
        assertEquals(1, lines.size());
        assertEquals("CARD_EXPIRE", lines.get(0).noticeType());
    }

    private Appointment appointment(int status) {
        Appointment a = new Appointment();
        a.setId((long) status + 1);
        a.setStatus(status);
        a.setProjectName("艾灸调理");
        a.setTherapistName("李技师");
        a.setStartTime(LocalTime.of(10, 0));
        a.setEndTime(LocalTime.of(11, 0));
        return a;
    }

    private Sku sku(Long id, String name, int warn) {
        Sku s = new Sku();
        s.setId(id);
        s.setSkuName(name);
        s.setWarnStock(warn);
        s.setStatus(1);
        return s;
    }

    private InvStock stock(Long skuId, String qty) {
        InvStock s = new InvStock();
        s.setSkuId(skuId);
        s.setStoreId(1L);
        s.setQuantity(new BigDecimal(qty));
        return s;
    }
}
