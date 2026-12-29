package com.moxi.account.service;

import com.moxi.account.entity.MemberCard;
import com.moxi.account.entity.Recharge;
import com.moxi.account.entity.RechargeRule;
import com.moxi.account.enums.MemberCardStatus;
import com.moxi.account.enums.RechargeStatus;
import com.moxi.account.mapper.RechargeMapper;
import com.moxi.account.service.impl.RechargeServiceImpl;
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
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class RechargeServiceTest {

    @Mock
    private RechargeRuleService rechargeRuleService;
    @Mock
    private MemberCardService memberCardService;
    @Mock
    private RechargeMapper rechargeMapper;

    private RechargeServiceImpl service;

    @BeforeEach
    void setUp() {
        service = spy(new RechargeServiceImpl(rechargeRuleService, memberCardService));
        lenient().doReturn(rechargeMapper).when(service).getBaseMapper();
    }

    private MemberCard storedCard(String balance) {
        MemberCard mc = new MemberCard();
        mc.setId(200L);
        mc.setStoreId(1L);
        mc.setMemberId(9L);
        mc.setCardType("STORED");
        mc.setRemainingTimes(0);
        mc.setBalance(new BigDecimal(balance));
        mc.setStatus(MemberCardStatus.ACTIVE.getCode());
        return mc;
    }

    private RechargeRule rule(Long id, String threshold, String gift) {
        RechargeRule r = new RechargeRule();
        r.setId(id);
        r.setStoreId(1L);
        r.setThresholdAmount(new BigDecimal(threshold));
        r.setGiftAmount(new BigDecimal(gift));
        r.setStatus(1);
        return r;
    }

    @Test
    void createUsesRuleGiftWhenGiftOmitted() {
        when(memberCardService.listByMember(9L, 1)).thenReturn(List.of(storedCard("0")));
        when(rechargeRuleService.matchByAmount(1L, new BigDecimal("1000.00")))
                .thenReturn(rule(5L, "1000.00", "150.00"));

        Recharge r = service.create(9L, "13800000000", new BigDecimal("1000.00"), null,
                "扫码", RechargeStatus.DONE.getCode(), null, "admin");

        assertEquals(0, new BigDecimal("150.00").compareTo(r.getGiftAmount()));
        assertEquals(5L, r.getRuleId());
        assertEquals(RechargeStatus.DONE.getCode(), r.getStatus());
        assertTrue(r.getRechargeNo().startsWith("MR"));
        // 充值金额与赠送金额分两条流水入账，对账时能区分「收的钱」与「送的钱」
        verify(memberCardService).deposit(eq(200L), eq(new BigDecimal("1000.00")),
                anyString(), eq("admin"), anyString());
        verify(memberCardService).deposit(eq(200L), eq(new BigDecimal("150.00")),
                anyString(), eq("admin"), anyString());
        verify(rechargeMapper).insert(any(Recharge.class));
    }

    @Test
    void createKeepsExplicitGiftAndSkipsRuleLookup() {
        when(memberCardService.listByMember(9L, 1)).thenReturn(List.of(storedCard("0")));

        Recharge r = service.create(9L, "13800000000", new BigDecimal("2000.00"),
                new BigDecimal("600.00"), "手动", RechargeStatus.DONE.getCode(), null, "admin");

        assertEquals(0, new BigDecimal("600.00").compareTo(r.getGiftAmount()));
        assertNull(r.getRuleId(), "手工指定赠送金额时不该再挂规则");
        verify(rechargeRuleService, never()).matchByAmount(any(), any());
        verify(memberCardService).deposit(eq(200L), eq(new BigDecimal("2000.00")),
                anyString(), anyString(), anyString());
        verify(memberCardService).deposit(eq(200L), eq(new BigDecimal("600.00")),
                anyString(), anyString(), anyString());
    }

    @Test
    void createPendingDoesNotCreditCard() {
        when(memberCardService.listByMember(9L, 1)).thenReturn(List.of(storedCard("0")));
        when(rechargeRuleService.matchByAmount(any(), any())).thenReturn(null);

        Recharge r = service.create(9L, "13800000000", new BigDecimal("500.00"), null,
                "扫码", RechargeStatus.PENDING.getCode(), null, "admin");

        assertEquals(RechargeStatus.PENDING.getCode(), r.getStatus());
        assertEquals(0, BigDecimal.ZERO.compareTo(r.getGiftAmount()), "没有命中规则应赠送 0");
        verify(memberCardService, never()).deposit(any(), any(), any(), any(), any());
        verify(rechargeMapper).insert(any(Recharge.class));
    }

    @Test
    void createRejectsMemberWithoutStoredCard() {
        MemberCard times = storedCard("0");
        times.setCardType("TIMES");
        when(memberCardService.listByMember(9L, 1)).thenReturn(List.of(times));

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.create(9L, "13800000000", new BigDecimal("1000.00"), null,
                        "手动", RechargeStatus.DONE.getCode(), null, "admin"));
        assertTrue(ex.getMessage().contains("储值卡"));
        verify(rechargeMapper, never()).insert(any(Recharge.class));
    }

    @Test
    void createRejectsNonPositiveAmount() {
        assertThrows(BusinessException.class,
                () -> service.create(9L, "13800000000", BigDecimal.ZERO, null,
                        "手动", RechargeStatus.DONE.getCode(), null, "admin"));
        verifyNoInteractions(memberCardService);
    }

    @Test
    void confirmCreditsCardAndMarksDone() {
        Recharge pending = new Recharge();
        pending.setId(7L);
        pending.setMemberId(9L);
        pending.setAmount(new BigDecimal("1000.00"));
        pending.setGiftAmount(new BigDecimal("150.00"));
        pending.setStatus(RechargeStatus.PENDING.getCode());
        pending.setRechargeNo("MR202601010000000001");
        pending.setOperator("admin");

        doReturn(pending).when(service).findById(7L);
        when(memberCardService.listByMember(9L, 1)).thenReturn(List.of(storedCard("0")));

        Recharge done = service.confirm(7L, null, "admin");

        assertEquals(RechargeStatus.DONE.getCode(), done.getStatus());
        assertEquals(200L, done.getMemberCardId());
        verify(memberCardService).deposit(eq(200L), eq(new BigDecimal("1000.00")),
                anyString(), anyString(), anyString());
        verify(memberCardService).deposit(eq(200L), eq(new BigDecimal("150.00")),
                anyString(), anyString(), anyString());
        verify(rechargeMapper).updateById(any(Recharge.class));
    }

    @Test
    void confirmRejectsAlreadyDoneOrder() {
        Recharge done = new Recharge();
        done.setId(8L);
        done.setStatus(RechargeStatus.DONE.getCode());
        doReturn(done).when(service).findById(8L);

        assertThrows(BusinessException.class, () -> service.confirm(8L, null, "admin"));
        verify(memberCardService, never()).deposit(any(), any(), any(), any(), any());
    }

    @Test
    void voidDoneRechargePullsMoneyBackFromCard() {
        Recharge done = new Recharge();
        done.setId(9L);
        done.setMemberCardId(200L);
        done.setAmount(new BigDecimal("1000.00"));
        done.setGiftAmount(new BigDecimal("150.00"));
        done.setStatus(RechargeStatus.DONE.getCode());
        done.setRechargeNo("MR202601010000000002");

        doReturn(done).when(service).findById(9L);
        when(memberCardService.findById(200L)).thenReturn(storedCard("1150.00"));

        Recharge v = service.voidRecharge(9L, "admin", "顾客反悔");

        assertEquals(RechargeStatus.VOID.getCode(), v.getStatus());
        // 充 1000 送 150，作废要把 1150 全部冲回，否则作废单白送余额
        verify(memberCardService).consumeBalance(eq(200L), eq(new BigDecimal("1150.00")),
                eq("MR202601010000000002"), eq("admin"));
        assertTrue(v.getRemark().contains("顾客反悔"));
        verify(rechargeMapper).updateById(any(Recharge.class));
    }

    @Test
    void voidDoneRechargeRefusesWhenBalanceAlreadySpent() {
        Recharge done = new Recharge();
        done.setId(10L);
        done.setMemberCardId(200L);
        done.setAmount(new BigDecimal("1000.00"));
        done.setGiftAmount(new BigDecimal("0"));
        done.setStatus(RechargeStatus.DONE.getCode());

        doReturn(done).when(service).findById(10L);
        when(memberCardService.findById(200L)).thenReturn(storedCard("300.00"));

        assertThrows(BusinessException.class, () -> service.voidRecharge(10L, "admin", "反悔"));
        verify(memberCardService, never()).consumeBalance(any(), any(), any(), any());
        verify(rechargeMapper, never()).updateById(any(Recharge.class));
    }

    @Test
    void voidPendingRechargeOnlyFlipsStatus() {
        Recharge pending = new Recharge();
        pending.setId(11L);
        pending.setAmount(new BigDecimal("500.00"));
        pending.setGiftAmount(BigDecimal.ZERO);
        pending.setStatus(RechargeStatus.PENDING.getCode());

        doReturn(pending).when(service).findById(11L);

        Recharge v = service.voidRecharge(11L, "admin", null);

        assertEquals(RechargeStatus.VOID.getCode(), v.getStatus());
        verifyNoInteractions(memberCardService);
        verify(rechargeMapper).updateById(any(Recharge.class));
    }

    @Test
    void statsReadsSummaryAndUnconsumedBalance() {
        RechargeMapper.RechargeSummary sum = new RechargeMapper.RechargeSummary();
        sum.setRechargeCount(31);
        sum.setAmount(new BigDecimal("28600.00"));
        sum.setGiftAmount(new BigDecimal("4150.00"));
        sum.setScanCount(24);
        sum.setManualCount(7);
        when(rechargeMapper.summary(eq(1L), any(), any())).thenReturn(sum);
        when(rechargeMapper.unconsumedBalance(1L)).thenReturn(new BigDecimal("36820.00"));

        RechargeService.RechargeStats stats = service.stats(null);

        assertEquals(0, new BigDecimal("28600.00").compareTo(stats.getMonthAmount()));
        assertEquals(31, stats.getMonthCount());
        assertEquals(24, stats.getScanCount());
        assertEquals(7, stats.getManualCount());
        assertEquals(0, new BigDecimal("4150.00").compareTo(stats.getMonthGift()));
        assertEquals(0, new BigDecimal("36820.00").compareTo(stats.getUnconsumed()));
    }

    @Test
    void statsToleratesEmptySummary() {
        when(rechargeMapper.summary(any(), any(), any())).thenReturn(null);
        when(rechargeMapper.unconsumedBalance(any())).thenReturn(null);

        RechargeService.RechargeStats stats = service.stats(null);

        assertEquals(0, stats.getMonthCount());
        assertEquals(0, BigDecimal.ZERO.compareTo(stats.getMonthAmount()));
        assertEquals(0, BigDecimal.ZERO.compareTo(stats.getUnconsumed()));
    }
}
