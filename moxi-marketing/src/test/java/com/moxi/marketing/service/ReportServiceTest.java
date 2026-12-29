package com.moxi.marketing.service;

import com.moxi.common.BusinessException;
import com.moxi.marketing.dto.StockFlow;
import com.moxi.marketing.dto.StockTurnover;
import com.moxi.marketing.mapper.ReportMapper;
import com.moxi.marketing.service.impl.ReportServiceImpl;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class ReportServiceTest {

    @Mock
    private ReportMapper reportMapper;

    private ReportServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new ReportServiceImpl(reportMapper);
    }

    @Test
    void maxAllowedRangeIs366DaysInclusive() {
        // 含首尾 366 天 → between 得 365，正好在上限内，应放行
        LocalDate start = LocalDate.of(2025, 12, 26);
        LocalDate end = LocalDate.of(2026, 12, 26);
        assertEquals(365, java.time.temporal.ChronoUnit.DAYS.between(start, end));

        when(reportMapper.projectSales(any(), any(), any())).thenReturn(List.of());
        assertDoesNotThrow(() -> service.projectSales(start, end, 1L));
    }

    @Test
    void rangeOf367DaysInclusiveIsRejected() {
        // 含首尾 367 天 → between 得 366。旧实现用 > 366 判断，
        // 正好把这个区间放过，与「不能超过 366 天」的提示不符
        LocalDate start = LocalDate.of(2025, 12, 9);
        LocalDate end = LocalDate.of(2026, 12, 10);
        assertEquals(366, java.time.temporal.ChronoUnit.DAYS.between(start, end));

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.projectSales(start, end, 1L));
        assertTrue(ex.getMessage().contains("366"));
        verify(reportMapper, never()).projectSales(any(), any(), any());
    }

    @Test
    void invertedRangeIsRejected() {
        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.projectSales(LocalDate.of(2026, 5, 1), LocalDate.of(2026, 4, 1), 1L));
        assertTrue(ex.getMessage().contains("结束日期不能早于开始日期"));
    }

    @Test
    void nullDatesAreRejected() {
        assertThrows(BusinessException.class, () -> service.projectSales(null, LocalDate.now(), 1L));
        assertThrows(BusinessException.class, () -> service.projectSales(LocalDate.now(), null, 1L));
    }

    @Test
    void stockTurnoverLeavesDaysNullWhenNothingShipped() {
        // 区间内没有出库，日均出库为 0，周转天数无意义——留 null 让前端显示「未出库」，
        // 不能塞 0 假装「当天就卖完」
        StockTurnover t = new StockTurnover();
        t.setSkuId(1L);
        t.setClosingQuantity(new BigDecimal("40"));
        when(reportMapper.stockFlow(any(), any(), any())).thenReturn(List.of());
        when(reportMapper.skuWithStock(any())).thenReturn(List.of(t));

        var rows = service.stockTurnover(LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 10), 1L);

        assertNull(rows.get(0).getTurnoverDays());
        assertEquals(0, BigDecimal.ZERO.compareTo(rows.get(0).getDailyOut()));
    }

    @Test
    void stockTurnoverComputesDaysAndOpening() {
        StockTurnover t = new StockTurnover();
        t.setSkuId(1L);
        t.setClosingQuantity(new BigDecimal("40"));

        StockFlow f = new StockFlow();
        f.setSkuId(1L);
        f.setOutQuantity(new BigDecimal("20"));
        f.setInQuantity(new BigDecimal("10"));

        when(reportMapper.stockFlow(any(), any(), any())).thenReturn(List.of(f));
        when(reportMapper.skuWithStock(any())).thenReturn(List.of(t));

        var row = service.stockTurnover(LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 10), 1L).get(0);

        // 区间 10 天，日均出库 20/10 = 2，周转 40/2 = 20 天
        assertEquals(0, new BigDecimal("2").compareTo(row.getDailyOut()));
        assertEquals(0, new BigDecimal("20.0").compareTo(row.getTurnoverDays()));
        // 期初 = 期末 - 入 + 出 = 40 - 10 + 20 = 50
        assertEquals(0, new BigDecimal("50").compareTo(row.getOpeningQuantity()));
    }
}
