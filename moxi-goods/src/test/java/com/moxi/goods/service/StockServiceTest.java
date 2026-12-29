package com.moxi.goods.service;

import com.moxi.common.BusinessException;
import com.moxi.goods.entity.InvStock;
import com.moxi.goods.entity.InvTransaction;
import com.moxi.goods.mapper.InvStockMapper;
import com.moxi.goods.mapper.InvTransactionMapper;
import com.moxi.goods.service.impl.StockServiceImpl;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class StockServiceTest {

    @Mock
    private InvStockMapper invStockMapper;
    @Mock
    private InvTransactionMapper invTransactionMapper;
    @InjectMocks
    private StockServiceImpl stockService;

    private InvStock stockOf(String qty) {
        InvStock s = new InvStock();
        s.setId(1L);
        s.setStoreId(1L);
        s.setSkuId(10L);
        s.setQuantity(new BigDecimal(qty));
        s.setVersion(0);
        return s;
    }

    @Test
    void deductRejectsNonPositiveQuantity() {
        assertThrows(BusinessException.class,
                () -> stockService.deduct(1L, 10L, BigDecimal.ZERO,
                        "SERVICE_CONSUME", "N1", "admin", null));
        verify(invStockMapper, never()).deductWithGuard(any(), any(), any());
    }

    @Test
    void deductThrowsWhenStockRecordMissing() {
        when(invStockMapper.selectOne(any())).thenReturn(null);

        BusinessException ex = assertThrows(BusinessException.class,
                () -> stockService.deduct(1L, 10L, BigDecimal.ONE,
                        "SERVICE_CONSUME", "N1", "admin", null));
        assertTrue(ex.getMessage().contains("库存记录不存在"));
    }

    @Test
    void deductThrowsWhenGuardUpdateAffectsNoRow() {
        when(invStockMapper.selectOne(any())).thenReturn(stockOf("2.000"));
        when(invStockMapper.deductWithGuard(eq(1L), eq(10L), any())).thenReturn(0);

        BusinessException ex = assertThrows(BusinessException.class,
                () -> stockService.deduct(1L, 10L, new BigDecimal("5.000"),
                        "SERVICE_CONSUME", "N1", "admin", null));
        assertTrue(ex.getMessage().contains("库存不足"));
        verify(invTransactionMapper, never()).insert(any(InvTransaction.class));
    }

    @Test
    void deductWritesTransactionWithBeforeAndAfter() {
        when(invStockMapper.selectOne(any())).thenReturn(stockOf("10.000"));
        when(invStockMapper.deductWithGuard(eq(1L), eq(10L), any())).thenReturn(1);

        stockService.deduct(1L, 10L, new BigDecimal("3.000"),
                "SERVICE_CONSUME", "HS-001", "admin", "核销扣料");

        ArgumentCaptor<InvTransaction> captor = ArgumentCaptor.forClass(InvTransaction.class);
        verify(invTransactionMapper).insert(captor.capture());
        InvTransaction tx = captor.getValue();
        assertEquals("SERVICE_CONSUME", tx.getBizType());
        assertEquals("HS-001", tx.getBizNo());
        assertEquals(0, new BigDecimal("-3.000").compareTo(tx.getChangeQty()));
        assertEquals(0, new BigDecimal("10.000").compareTo(tx.getBeforeQty()));
        assertEquals(0, new BigDecimal("7.000").compareTo(tx.getAfterQty()));
    }

    @Test
    void increaseCreatesStockRowWhenAbsent() {
        when(invStockMapper.selectOne(any())).thenReturn(null);

        stockService.increase(1L, 10L, new BigDecimal("50.000"),
                "PURCHASE_IN", "PO-1", "admin", null);

        verify(invStockMapper).insert(any(InvStock.class));
        ArgumentCaptor<InvTransaction> captor = ArgumentCaptor.forClass(InvTransaction.class);
        verify(invTransactionMapper).insert(captor.capture());
        assertEquals(0, new BigDecimal("50.000").compareTo(captor.getValue().getAfterQty()));
    }
}
