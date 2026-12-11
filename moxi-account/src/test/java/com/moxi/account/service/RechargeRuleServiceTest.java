package com.moxi.account.service;

import com.moxi.account.entity.RechargeRule;
import com.moxi.account.mapper.RechargeRuleMapper;
import com.moxi.account.service.impl.RechargeRuleServiceImpl;
import com.moxi.common.BusinessException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class RechargeRuleServiceTest {

    @Mock
    private RechargeRuleMapper rechargeRuleMapper;

    private RechargeRuleServiceImpl service;

    @BeforeEach
    void setUp() {
        service = spy(new RechargeRuleServiceImpl());
        lenient().doReturn(rechargeRuleMapper).when(service).getBaseMapper();
    }

    private RechargeRule rule(Long id, String threshold, String gift, int status) {
        RechargeRule r = new RechargeRule();
        r.setId(id);
        r.setStoreId(1L);
        r.setThresholdAmount(new BigDecimal(threshold));
        r.setGiftAmount(new BigDecimal(gift));
        r.setStatus(status);
        return r;
    }

    @Test
    void createFillsDefaults() {
        doReturn(0L).when(service).count(any());
        doReturn(true).when(service).save(any(RechargeRule.class));

        RechargeRule in = new RechargeRule();
        in.setThresholdAmount(new BigDecimal("1000.00"));
        in.setGiftAmount(new BigDecimal("150.00"));

        RechargeRule out = service.create(in);

        assertEquals(1, out.getStatus(), "不传状态默认启用");
        assertEquals("全店通用", out.getScope());
        assertEquals(1L, out.getStoreId());
    }

    @Test
    void createRejectsDuplicateThreshold() {
        doReturn(1L).when(service).count(any());

        RechargeRule in = new RechargeRule();
        in.setThresholdAmount(new BigDecimal("1000.00"));
        in.setGiftAmount(new BigDecimal("200.00"));

        BusinessException ex = assertThrows(BusinessException.class, () -> service.create(in));
        assertTrue(ex.getMessage().contains("已有充值"));
        verify(service, never()).save(any(RechargeRule.class));
    }

    @Test
    void createRejectsNonPositiveThreshold() {
        RechargeRule in = new RechargeRule();
        in.setThresholdAmount(BigDecimal.ZERO);
        in.setGiftAmount(new BigDecimal("150.00"));

        assertThrows(BusinessException.class, () -> service.create(in));
        verify(service, never()).save(any(RechargeRule.class));
    }

    @Test
    void createRejectsNegativeGift() {
        RechargeRule in = new RechargeRule();
        in.setThresholdAmount(new BigDecimal("1000.00"));
        in.setGiftAmount(new BigDecimal("-1.00"));

        assertThrows(BusinessException.class, () -> service.create(in));
    }

    @Test
    void updateKeepsHistoryAndChecksDuplicate() {
        doReturn(rule(3L, "1000.00", "150.00", 1)).when(service).getById(3L);
        doReturn(0L).when(service).count(any());
        doReturn(true).when(service).updateById(any(RechargeRule.class));

        RechargeRule in = new RechargeRule();
        in.setThresholdAmount(new BigDecimal("1000.00"));
        in.setGiftAmount(new BigDecimal("200.00"));
        in.setScope("会员专享");

        RechargeRule out = service.update(3L, in);

        assertEquals(0, new BigDecimal("200.00").compareTo(out.getGiftAmount()));
        assertEquals("会员专享", out.getScope());
        assertEquals(1, out.getStatus(), "没传状态时保留原状态");
    }

    @Test
    void updateRejectsChangingIntoExistingThreshold() {
        doReturn(rule(3L, "1000.00", "150.00", 1)).when(service).getById(3L);
        doReturn(1L).when(service).count(any());

        RechargeRule in = new RechargeRule();
        in.setThresholdAmount(new BigDecimal("2000.00"));
        in.setGiftAmount(new BigDecimal("400.00"));

        assertThrows(BusinessException.class, () -> service.update(3L, in));
        verify(service, never()).updateById(any(RechargeRule.class));
    }

    @Test
    void updateRejectsMissingRule() {
        doReturn(null).when(service).getById(99L);

        RechargeRule in = new RechargeRule();
        in.setThresholdAmount(new BigDecimal("1000.00"));
        in.setGiftAmount(new BigDecimal("150.00"));

        assertThrows(BusinessException.class, () -> service.update(99L, in));
    }

    @Test
    void setStatusOnlyAcceptsZeroOrOne() {
        doReturn(rule(3L, "1000.00", "150.00", 1)).when(service).getById(3L);

        assertThrows(BusinessException.class, () -> service.setStatus(3L, 5));
        verify(service, never()).updateById(any(RechargeRule.class));
    }

    @Test
    void setStatusTogglesRule() {
        doReturn(rule(3L, "1000.00", "150.00", 1)).when(service).getById(3L);
        doReturn(true).when(service).updateById(any(RechargeRule.class));

        RechargeRule out = service.setStatus(3L, 0);

        assertEquals(0, out.getStatus());
    }

    @Test
    void deleteRejectsMissingRule() {
        doReturn(null).when(service).getById(99L);
        assertThrows(BusinessException.class, () -> service.delete(99L));
        verify(service, never()).removeById(any(Long.class));
    }

    @Test
    void statsCountsActiveAndPicksTopGift() {
        doReturn(List.of(
                rule(1L, "1000.00", "150.00", 1),
                rule(2L, "2000.00", "400.00", 1),
                rule(3L, "5000.00", "1200.00", 1),
                rule(4L, "8000.00", "3000.00", 0)))
                .when(service).list((Integer) null);

        RechargeRuleService.RuleStats stats = service.stats(null);

        assertEquals(4, stats.getTotal());
        assertEquals(3, stats.getActive());
        // 停用规则不参与「最高赠送档」
        assertEquals(0, new BigDecimal("1200.00").compareTo(stats.getTopGift()));
        assertEquals(0, new BigDecimal("5000.00").compareTo(stats.getTopThreshold()));
    }

    @Test
    void statsHandlesNoRules() {
        doReturn(List.of()).when(service).list((Integer) null);

        RechargeRuleService.RuleStats stats = service.stats(null);

        assertEquals(0, stats.getTotal());
        assertEquals(0, stats.getActive());
        assertEquals(0, BigDecimal.ZERO.compareTo(stats.getTopGift()));
    }
}
