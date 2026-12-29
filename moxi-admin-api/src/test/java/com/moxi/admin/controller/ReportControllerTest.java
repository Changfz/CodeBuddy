package com.moxi.admin.controller;

import com.moxi.common.BusinessException;
import com.moxi.marketing.service.ReportService;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class ReportControllerTest {

    private final ReportService reportService = mock(ReportService.class);
    private final ReportController controller = new ReportController(reportService);

    @Test
    void projectSalesDefaultsToCurrentMonth() {
        controller.projectSales(null, null, null);

        ArgumentCaptor<LocalDate> start = ArgumentCaptor.forClass(LocalDate.class);
        ArgumentCaptor<LocalDate> end = ArgumentCaptor.forClass(LocalDate.class);
        verify(reportService).projectSales(start.capture(), end.capture(), any());
        assertEquals(LocalDate.now().withDayOfMonth(1), start.getValue());
        assertEquals(LocalDate.now(), end.getValue());
    }

    @Test
    void stockTurnoverDefaultsToCurrentMonth() {
        controller.stockTurnover(null, null, null);

        ArgumentCaptor<LocalDate> start = ArgumentCaptor.forClass(LocalDate.class);
        verify(reportService).stockTurnover(start.capture(), any(), any());
        assertEquals(LocalDate.now().withDayOfMonth(1), start.getValue());
    }

    @Test
    void dailyRangeDefaultsToCurrentMonth() {
        controller.dailyRange(null, null, null);

        ArgumentCaptor<LocalDate> start = ArgumentCaptor.forClass(LocalDate.class);
        verify(reportService).dailySettlementRange(start.capture(), any(), any());
        assertEquals(LocalDate.now().withDayOfMonth(1), start.getValue());
    }

    @Test
    void onlyStartGivenUsesTodayAsEnd() {
        controller.projectSales(LocalDate.of(2026, 1, 5), null, null);

        verify(reportService).projectSales(LocalDate.of(2026, 1, 5), LocalDate.now(), null);
    }

    @Test
    void onlyEndGivenStartsAtThatMonthFirstDay() {
        controller.projectSales(null, LocalDate.of(2026, 3, 20), null);

        verify(reportService).projectSales(LocalDate.of(2026, 3, 1), LocalDate.of(2026, 3, 20), null);
    }

    @Test
    void invertedRangeIsRejected() {
        // 起止倒置必须报错，不能静默返回空列表让前端以为「没数据」
        BusinessException ex = assertThrows(BusinessException.class,
                () -> controller.projectSales(LocalDate.of(2026, 5, 1), LocalDate.of(2026, 4, 1), null));
        assertTrue(ex.getMessage().contains("开始日期不能晚于结束日期"));
        verify(reportService, never()).projectSales(any(), any(), any());
    }

    @Test
    void storeIdIsPassedThrough() {
        controller.stockTurnover(LocalDate.of(2026, 1, 1), LocalDate.of(2026, 1, 31), 7L);

        verify(reportService).stockTurnover(LocalDate.of(2026, 1, 1), LocalDate.of(2026, 1, 31), 7L);
    }
}
