package com.moxi.admin.controller;

import com.moxi.common.BusinessException;
import com.moxi.common.ErrorCode;
import com.moxi.goods.entity.InvStock;
import com.moxi.goods.entity.InvTransaction;
import com.moxi.goods.entity.Sku;
import com.moxi.goods.mapper.InvStockMapper;
import com.moxi.goods.mapper.InvTransactionMapper;
import com.moxi.goods.mapper.SkuMapper;
import com.moxi.goods.service.StockService;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

/** 库存总览、流水与盘点。 */
class InventoryControllerTest {

    private final InvStockMapper stockMapper = mock(InvStockMapper.class);
    private final InvTransactionMapper transactionMapper = mock(InvTransactionMapper.class);
    private final SkuMapper skuMapper = mock(SkuMapper.class);
    private final StockService stockService = mock(StockService.class);

    private final InventoryController controller = new InventoryController(
            stockMapper, transactionMapper, skuMapper, stockService);

    private Sku sku(Long id, String name, String cost, Integer warn) {
        Sku s = new Sku();
        s.setId(id);
        s.setSkuName(name);
        s.setCostPrice(cost == null ? null : new BigDecimal(cost));
        s.setWarnStock(warn);
        s.setStatus(1);
        return s;
    }

    /* ---------- 库存总览 ---------- */

    @Test
    void skuWithoutStockRowStillAppears() {
        // 从没入过库的商品恰恰最需要被看见，不能因为 join 不上就消失
        when(skuMapper.selectList(any())).thenReturn(List.of(sku(3L, "艾条 10 支装", "20", 10)));
        when(stockMapper.selectList(any())).thenReturn(List.of());

        var rows = controller.stocks(1L, null).getData();

        assertEquals(1, rows.size());
        assertEquals(0, new BigDecimal("0").compareTo((BigDecimal) rows.get(0).get("quantity")));
        assertEquals(0, new BigDecimal("0").compareTo((BigDecimal) rows.get(0).get("available")));
    }

    @Test
    void availableSubtractsLocked() {
        when(skuMapper.selectList(any())).thenReturn(List.of(sku(3L, "艾条", "20", 0)));

        InvStock st = new InvStock();
        st.setSkuId(3L);
        st.setQuantity(new BigDecimal("10"));
        st.setLockedQuantity(new BigDecimal("3"));
        when(stockMapper.selectList(any())).thenReturn(List.of(st));

        var row = controller.stocks(1L, null).getData().get(0);

        // 锁定的是下单未出库的部分，不能让收银员重复卖
        assertEquals(0, new BigDecimal("7").compareTo((BigDecimal) row.get("available")));
        assertEquals(0, new BigDecimal("10").compareTo((BigDecimal) row.get("quantity")));
    }

    @Test
    void stockValueUsesCostNotPrice() {
        when(skuMapper.selectList(any())).thenReturn(List.of(sku(3L, "艾条", "20", 0)));

        InvStock st = new InvStock();
        st.setSkuId(3L);
        st.setQuantity(new BigDecimal("5"));
        st.setLockedQuantity(BigDecimal.ZERO);
        when(stockMapper.selectList(any())).thenReturn(List.of(st));

        var row = controller.stocks(1L, null).getData().get(0);

        // 20 成本 × 5 = 100，不是售价
        assertEquals(0, new BigDecimal("100").compareTo((BigDecimal) row.get("stockValue")));
    }

    @Test
    void belowWarnIsTrueAtOrUnderThreshold() {
        when(stockMapper.selectList(any())).thenReturn(List.of());

        // 预警线 10：库存 10 就该报（<= 而非 <）
        when(skuMapper.selectList(any())).thenReturn(List.of(sku(3L, "刚好到线", "1", 10)));
        InvStock at = new InvStock();
        at.setSkuId(3L);
        at.setQuantity(new BigDecimal("10"));
        when(stockMapper.selectList(any())).thenReturn(List.of(at));
        assertTrue((Boolean) controller.stocks(1L, null).getData().get(0).get("belowWarn"));

        reset(stockMapper);
        when(stockMapper.selectList(any())).thenReturn(List.of());
        when(skuMapper.selectList(any())).thenReturn(List.of(sku(4L, "高于线", "1", 10)));
        InvStock above = new InvStock();
        above.setSkuId(4L);
        above.setQuantity(new BigDecimal("11"));
        when(stockMapper.selectList(any())).thenReturn(List.of(above));
        assertFalse((Boolean) controller.stocks(1L, null).getData().get(0).get("belowWarn"));
    }

    @Test
    void warnStockZeroMeansNeverWarn() {
        when(skuMapper.selectList(any())).thenReturn(List.of(sku(3L, "不设预警", "1", 0)));
        when(stockMapper.selectList(any())).thenReturn(List.of());

        // 0 表示「不设预警」，不是「库存 0 就报」
        assertFalse((Boolean) controller.stocks(1L, null).getData().get(0).get("belowWarn"));
    }

    @Test
    void lowStockSortsFirst() {
        when(skuMapper.selectList(any())).thenReturn(List.of(
                sku(1L, "A 充足", "1", 10),
                sku(2L, "B 紧张", "1", 10),
                sku(3L, "C 充足", "1", 10)));

        InvStock ok = new InvStock();
        ok.setSkuId(1L);
        ok.setQuantity(new BigDecimal("50"));
        InvStock low = new InvStock();
        low.setSkuId(2L);
        low.setQuantity(new BigDecimal("2"));
        InvStock ok2 = new InvStock();
        ok2.setSkuId(3L);
        ok2.setQuantity(new BigDecimal("50"));
        when(stockMapper.selectList(any())).thenReturn(List.of(ok, low, ok2));

        var rows = controller.stocks(1L, null).getData();

        assertEquals("B 紧张", rows.get(0).get("skuName"));
    }

    @Test
    void emptySkuListSkipsStockQuery() {
        when(skuMapper.selectList(any())).thenReturn(List.of());

        assertTrue(controller.stocks(1L, null).getData().isEmpty());
        verifyNoInteractions(stockMapper);
    }

    /* ---------- 流水 ---------- */

    @Test
    void transactionsCarrySkuNames() {
        InvTransaction t = new InvTransaction();
        t.setId(1L);
        t.setSkuId(3L);
        t.setBizType("SERVICE_CONSUME");
        t.setChangeQty(new BigDecimal("-2"));
        t.setBeforeQty(new BigDecimal("100"));
        t.setAfterQty(new BigDecimal("98"));
        when(transactionMapper.selectList(any())).thenReturn(List.of(t));
        when(skuMapper.selectBatchIds(anyList()))
                .thenReturn(List.of(sku(3L, "艾条 10 支装", "20", 0)));

        var rows = controller.transactions(1L, null, null, null, null, 100).getData();

        assertEquals("艾条 10 支装", rows.get(0).get("skuName"));
        assertEquals(new BigDecimal("-2"), rows.get(0).get("changeQty"));
    }

    @Test
    void deletedSkuStillHasReadableName() {
        InvTransaction t = new InvTransaction();
        t.setId(1L);
        t.setSkuId(99L);
        when(transactionMapper.selectList(any())).thenReturn(List.of(t));
        when(skuMapper.selectBatchIds(anyList())).thenReturn(List.of());

        var rows = controller.transactions(1L, null, null, null, null, 100).getData();

        // 商品被删了，历史流水不能因此整页报错
        assertEquals("商品 99", rows.get(0).get("skuName"));
    }

    @Test
    void limitIsCappedAt500() {
        when(transactionMapper.selectList(any())).thenReturn(List.of());

        controller.transactions(1L, null, null, null, null, 5000);

        verify(transactionMapper).selectList(argThat(q -> lastSql(q).contains("limit 500")));
    }

    @Test
    void nonPositiveLimitFallsBackTo100() {
        when(transactionMapper.selectList(any())).thenReturn(List.of());

        controller.transactions(1L, null, null, null, null, 0);
        verify(transactionMapper).selectList(argThat(q -> lastSql(q).contains("limit 100")));

        controller.transactions(1L, null, null, null, null, null);
        verify(transactionMapper, times(2)).selectList(argThat(q -> lastSql(q).contains("limit 100")));
    }

    @Test
    void emptyTransactionsSkipSkuQuery() {
        when(transactionMapper.selectList(any())).thenReturn(List.of());

        assertTrue(controller.transactions(1L, null, null, null, null, 100).getData().isEmpty());
        verifyNoInteractions(skuMapper);
    }

    /* ---------- 盘点 ---------- */

    @Test
    void negativeTargetQuantityIsRejected() {
        BusinessException ex = assertThrows(BusinessException.class,
                () -> controller.adjust(3L, 1L, new BigDecimal("-1"), null, null));
        assertEquals(ErrorCode.PARAM_ERROR.getCode(), ex.getCode());
        verifyNoInteractions(stockService);
    }

    @Test
    void noChangeWritesNoTransaction() {
        when(stockService.availableQuantity(1L, 3L)).thenReturn(new BigDecimal("98"));

        var out = controller.adjust(3L, 1L, new BigDecimal("98"), null, null).getData();

        assertEquals(false, out.get("changed"));
        // 数量没变就不该凭空多一条流水
        verify(stockService, never()).increase(any(), any(), any(), anyString(), any(), any(), any());
        verify(stockService, never()).deduct(any(), any(), any(), anyString(), any(), any(), any());
    }

    @Test
    void surplusGoesThroughIncreaseWithStocktakeType() {
        when(stockService.availableQuantity(1L, 3L)).thenReturn(new BigDecimal("98"));

        var out = controller.adjust(3L, 1L, new BigDecimal("100"), "月末盘点", null).getData();

        assertEquals(true, out.get("changed"));
        verify(stockService).increase(eq(1L), eq(3L), eq(new BigDecimal("2")),
                eq("STOCKTAKE"), isNull(), eq("system"), eq("月末盘点"));
    }

    @Test
    void shortageGoesThroughDeductWithAbsoluteValue() {
        when(stockService.availableQuantity(1L, 3L)).thenReturn(new BigDecimal("98"));

        controller.adjust(3L, 1L, new BigDecimal("95"), "破损", null);

        // 扣的是差额绝对值 3，不是 -3
        verify(stockService).deduct(eq(1L), eq(3L), eq(new BigDecimal("3")),
                eq("STOCKTAKE"), isNull(), eq("system"), eq("破损"));
    }

    @Test
    void blankRemarkFallsBackToDefault() {
        when(stockService.availableQuantity(1L, 3L)).thenReturn(new BigDecimal("10"));

        controller.adjust(3L, 1L, new BigDecimal("12"), "   ", null);

        verify(stockService).increase(any(), any(), any(), anyString(), any(), any(), eq("盘点调整"));
    }

    @Test
    void operatorComesFromAuthentication() {
        when(stockService.availableQuantity(1L, 3L)).thenReturn(new BigDecimal("10"));
        var auth = mock(org.springframework.security.core.Authentication.class);
        when(auth.getName()).thenReturn("admin");

        controller.adjust(3L, 1L, new BigDecimal("12"), null, auth);

        verify(stockService).increase(any(), any(), any(), anyString(), any(), eq("admin"), any());
    }

    /** lastSql 没有公开 getter，只能读字段。 */
    private static String lastSql(com.baomidou.mybatisplus.core.conditions.Wrapper<?> q) {
        try {
            var f = com.baomidou.mybatisplus.core.conditions.AbstractWrapper.class
                    .getDeclaredField("lastSql");
            f.setAccessible(true);
            var shared = (com.baomidou.mybatisplus.core.conditions.SharedString) f.get(q);
            String v = shared.getStringValue();
            return v == null ? "" : v;
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }
}
