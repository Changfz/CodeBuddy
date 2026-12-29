package com.moxi.marketing.service;

import com.moxi.common.BusinessException;
import com.moxi.marketing.dto.CommissionRuleRequest;
import com.moxi.marketing.dto.StaffPerformance;
import com.moxi.marketing.entity.CommissionRecord;
import com.moxi.marketing.entity.CommissionRule;
import com.moxi.marketing.entity.CommissionSettlement;
import com.moxi.marketing.mapper.CommissionRecordMapper;
import com.moxi.marketing.mapper.CommissionRuleMapper;
import com.moxi.marketing.mapper.CommissionSettlementMapper;
import com.moxi.marketing.service.impl.CommissionServiceImpl;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DuplicateKeyException;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class CommissionServiceTest {

    @Mock
    private CommissionRuleMapper ruleMapper;
    @Mock
    private CommissionSettlementMapper settlementMapper;
    @Mock
    private CommissionRecordMapper recordMapper;

    private CommissionServiceImpl service;

    @BeforeEach
    void setUp() {
        service = spy(new CommissionServiceImpl(ruleMapper, settlementMapper));
        lenient().doReturn(recordMapper).when(service).getBaseMapper();
        lenient().doReturn(true).when(service).save(any(CommissionRecord.class));
    }

    private CommissionRule rule(String calcType, String rate, String fixed) {
        CommissionRule r = new CommissionRule();
        r.setId(1L);
        r.setRuleName("测试规则");
        r.setCalcType(calcType);
        r.setRate(new BigDecimal(rate));
        r.setFixedAmount(new BigDecimal(fixed));
        return r;
    }

    // ---------- 计提 ----------

    @Test
    void rateRuleCalculatesPercentage() {
        when(ruleMapper.matchRule(1L, "PROJECT", 1L))
                .thenReturn(rule("RATE", "0.15", "0"));

        CommissionRecord record = service.accrue(1L, "CHECKOUT", "HS001", 10L,
                "PROJECT", 1L, "艾灸调理", 2L, "李技师", 100L,
                new BigDecimal("256.00"), 2, LocalDateTime.now());

        assertNotNull(record);
        // 基数由调用方算好（128 × 2 = 256），15% = 38.40
        assertEquals(new BigDecimal("38.40"), record.getCommissionAmount());
        assertEquals(new BigDecimal("256.00"), record.getBaseAmount());
        assertEquals(0, record.getStatus());
    }

    @Test
    void fixedRuleMultipliesByQuantity() {
        when(ruleMapper.matchRule(1L, "GOODS", 5L))
                .thenReturn(rule("FIXED", "0", "5.00"));

        CommissionRecord record = service.accrue(1L, "ORDER", "MO001", 20L,
                "GOODS", 5L, "艾条", 3L, "王技师", null,
                new BigDecimal("90.00"), 3, LocalDateTime.now());

        assertNotNull(record);
        // 固定 5 元 × 3 件 = 15.00
        assertEquals(new BigDecimal("15.00"), record.getCommissionAmount());
    }

    @Test
    void noRuleMeansNoCommission() {
        when(ruleMapper.matchRule(1L, "PROJECT", 9L)).thenReturn(null);

        CommissionRecord record = service.accrue(1L, "CHECKOUT", "HS002", 11L,
                "PROJECT", 9L, "未知项目", 2L, "李技师", 100L,
                new BigDecimal("100.00"), 1, LocalDateTime.now());

        assertNull(record);
        verify(service, never()).save(any());
    }

    @Test
    void missingStaffSkipsAccrual() {
        CommissionRecord record = service.accrue(1L, "CHECKOUT", "HS003", 12L,
                "PROJECT", 1L, "艾灸", null, null, 100L,
                new BigDecimal("128.00"), 1, LocalDateTime.now());

        assertNull(record);
        verifyNoInteractions(ruleMapper);
    }

    @Test
    void duplicateAccrualReturnsExistingRecord() {
        when(ruleMapper.matchRule(anyLong(), anyString(), anyLong()))
                .thenReturn(rule("RATE", "0.15", "0"));
        doThrow(new DuplicateKeyException("uk_comm_record_biz"))
                .when(service).save(any(CommissionRecord.class));
        CommissionRecord existing = new CommissionRecord();
        existing.setId(99L);
        doReturn(existing).when(service).getOne(any());

        CommissionRecord record = service.accrue(1L, "CHECKOUT", "HS004", 13L,
                "PROJECT", 1L, "艾灸", 2L, "李技师", 100L,
                new BigDecimal("128.00"), 1, LocalDateTime.now());

        assertNotNull(record);
        assertEquals(99L, record.getId());
    }

    @Test
    void zeroCommissionIsNotRecorded() {
        when(ruleMapper.matchRule(anyLong(), anyString(), anyLong()))
                .thenReturn(rule("RATE", "0.15", "0"));

        CommissionRecord record = service.accrue(1L, "CHECKOUT", "HS005", 14L,
                "PROJECT", 1L, "赠送项目", 2L, "李技师", 100L,
                BigDecimal.ZERO, 1, LocalDateTime.now());

        assertNull(record);
        verify(service, never()).save(any());
    }

    // ---------- 结算 ----------

    private CommissionRecord record(long id, String amount) {
        CommissionRecord r = new CommissionRecord();
        r.setId(id);
        r.setStoreId(1L);
        r.setStaffId(2L);
        r.setStaffName("李技师");
        r.setItemType("PROJECT");
        r.setItemId(1L);
        r.setCommissionAmount(new BigDecimal(amount));
        r.setStatus(0);
        return r;
    }

    @Test
    void settleMarksRecordsAndSumsAmount() {
        doReturn(List.of(record(1L, "38.40"), record(2L, "19.20")))
                .when(service).list(any(com.baomidou.mybatisplus.core.conditions.Wrapper.class));
        when(recordMapper.settle(any(), eq(2L), anyList(), any(), any())).thenReturn(2);

        CommissionSettlement settlement = service.settle(2L,
                LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 7), "admin", "周结");

        assertEquals(new BigDecimal("57.60"), settlement.getTotalAmount());
        assertEquals(2, settlement.getRecordCount());
        assertEquals(1, settlement.getStatus());
        assertTrue(settlement.getSettleNo().startsWith("CS"));
        verify(settlementMapper).insert(any(CommissionSettlement.class));
    }

    @Test
    void settleWithoutPendingRecordsFails() {
        doReturn(List.of()).when(service).list(any(com.baomidou.mybatisplus.core.conditions.Wrapper.class));

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.settle(2L, LocalDate.of(2026, 12, 1),
                        LocalDate.of(2026, 12, 7), "admin", null));
        assertTrue(ex.getMessage().contains("没有待结算"));
    }

    @Test
    void settleRejectsInvertedRange() {
        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.settle(2L, LocalDate.of(2026, 12, 7),
                        LocalDate.of(2026, 12, 1), "admin", null));
        assertTrue(ex.getMessage().contains("结束日期"));
    }

    @Test
    void settleFailsWhenUpdatedCountMismatches() {
        doReturn(List.of(record(1L, "10.00"), record(2L, "20.00"))).when(service).list(any(com.baomidou.mybatisplus.core.conditions.Wrapper.class));
        // 只更新到 1 条，说明期间有并发结算，必须回滚
        when(recordMapper.settle(any(), eq(2L), anyList(), any(), any())).thenReturn(1);

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.settle(2L, LocalDate.of(2026, 12, 1),
                        LocalDate.of(2026, 12, 7), "admin", null));
        assertTrue(ex.getMessage().contains("不一致"));
    }

    @Test
    void unsettleRestoresRecords() {
        CommissionSettlement settlement = new CommissionSettlement();
        settlement.setId(7L);
        settlement.setStatus(1);
        when(settlementMapper.selectById(7L)).thenReturn(settlement);

        CommissionSettlement result = service.unsettle(7L, "admin", "算错了");

        assertEquals(2, result.getStatus());
        verify(recordMapper).unsettle(7L);
    }

    @Test
    void unsettleRejectsAlreadyVoided() {
        CommissionSettlement settlement = new CommissionSettlement();
        settlement.setId(8L);
        settlement.setStatus(2);
        when(settlementMapper.selectById(8L)).thenReturn(settlement);

        assertThrows(BusinessException.class, () -> service.unsettle(8L, "admin", "x"));
    }

    // ---------- 规则校验 ----------

    private CommissionRuleRequest rateRequest(String rate) {
        CommissionRuleRequest req = new CommissionRuleRequest();
        req.setRuleName("规则");
        req.setBizType("PROJECT");
        req.setCalcType("RATE");
        req.setRate(new BigDecimal(rate));
        return req;
    }

    @Test
    void createRuleRejectsRateAboveOne() {
        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.createRule(rateRequest("1.5")));
        assertTrue(ex.getMessage().contains("0 到 1"));
    }

    @Test
    void createRuleRejectsFixedRuleWithoutAmount() {
        CommissionRuleRequest req = new CommissionRuleRequest();
        req.setRuleName("规则");
        req.setBizType("GOODS");
        req.setCalcType("FIXED");
        req.setFixedAmount(BigDecimal.ZERO);

        assertThrows(BusinessException.class, () -> service.createRule(req));
    }

    @Test
    void createRuleAcceptsValidRate() {
        service.createRule(rateRequest("0.15"));
        ArgumentCaptor<CommissionRule> captor = ArgumentCaptor.forClass(CommissionRule.class);
        verify(ruleMapper).insert(captor.capture());
        assertEquals("RATE", captor.getValue().getCalcType());
        assertEquals(0, captor.getValue().getRate().compareTo(new BigDecimal("0.15")));
    }

    @Test
    void disableRuleSetsStatusZero() {
        CommissionRule rule = rule("RATE", "0.15", "0");
        when(ruleMapper.selectById(1L)).thenReturn(rule);

        service.disableRule(1L);

        ArgumentCaptor<CommissionRule> captor = ArgumentCaptor.forClass(CommissionRule.class);
        verify(ruleMapper).updateById(captor.capture());
        assertEquals(0, captor.getValue().getStatus());
    }

    @Test
    void summarizePassesHalfOpenRange() {
        when(recordMapper.summarizeByStaff(eq(1L), any(), any())).thenReturn(List.of());

        service.summarize(LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 7), 1L);

        ArgumentCaptor<LocalDateTime> start = ArgumentCaptor.forClass(LocalDateTime.class);
        ArgumentCaptor<LocalDateTime> end = ArgumentCaptor.forClass(LocalDateTime.class);
        verify(recordMapper).summarizeByStaff(eq(1L), start.capture(), end.capture());
        assertEquals(LocalDateTime.of(2026, 12, 1, 0, 0), start.getValue());
        // 右端点取次日 00:00，保证 12-07 全天都算在内
        assertEquals(LocalDateTime.of(2026, 12, 8, 0, 0), end.getValue());
    }
}
