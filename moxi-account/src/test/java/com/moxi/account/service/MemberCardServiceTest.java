package com.moxi.account.service;

import com.moxi.account.entity.AccTransaction;
import com.moxi.account.entity.MemberCard;
import com.moxi.account.enums.MemberCardStatus;
import com.moxi.account.mapper.AccTransactionMapper;
import com.moxi.account.mapper.MemberCardMapper;
import com.moxi.account.service.impl.MemberCardServiceImpl;
import com.moxi.common.BusinessException;
import com.moxi.goods.entity.Card;
import com.moxi.goods.service.CardService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class MemberCardServiceTest {

    @Mock
    private CardService cardService;
    @Mock
    private AccTransactionMapper accTransactionMapper;
    @Mock
    private MemberCardMapper memberCardMapper;

    /** ServiceImpl 的 baseMapper 由 Spring 注入，单测里手工用 spy 打桩。 */
    private MemberCardServiceImpl service;

    @BeforeEach
    void setUp() {
        service = spy(new MemberCardServiceImpl(cardService, accTransactionMapper));
        lenient().doReturn(memberCardMapper).when(service).getBaseMapper();
    }

    private Card timesCard() {
        Card c = new Card();
        c.setId(1L);
        c.setStoreId(1L);
        c.setName("艾灸 10 次卡");
        c.setCardType("TIMES");
        c.setPrice(new BigDecimal("1080.00"));
        c.setTimes(10);
        c.setValidDays(365);
        c.setStatus(1);
        return c;
    }

    private Card storedCard() {
        Card c = new Card();
        c.setId(2L);
        c.setStoreId(1L);
        c.setName("储值 1000 元");
        c.setCardType("STORED");
        c.setPrice(new BigDecimal("1000.00"));
        c.setFaceValue(new BigDecimal("1100.00"));
        c.setValidDays(0);
        c.setStatus(1);
        return c;
    }

    private MemberCard activeTimesCard(int remaining) {
        MemberCard mc = new MemberCard();
        mc.setId(100L);
        mc.setStoreId(1L);
        mc.setMemberId(9L);
        mc.setCardType("TIMES");
        mc.setRemainingTimes(remaining);
        mc.setBalance(BigDecimal.ZERO);
        mc.setStatus(MemberCardStatus.ACTIVE.getCode());
        return mc;
    }

    private MemberCard activeStoredCard(String balance) {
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

    @Test
    void openTimesCardInitialisesTimesAndExpiry() {
        when(cardService.findById(1L)).thenReturn(timesCard());
        when(memberCardMapper.insert(any(MemberCard.class))).thenReturn(1);

        MemberCard mc = service.openCard(9L, 1L, 500L, new BigDecimal("1080.00"));

        assertEquals(10, mc.getTotalTimes());
        assertEquals(10, mc.getRemainingTimes());
        assertEquals(0, BigDecimal.ZERO.compareTo(mc.getBalance()));
        assertEquals(MemberCardStatus.ACTIVE.getCode(), mc.getStatus());
        assertEquals(0, new BigDecimal("1080.00").compareTo(mc.getTotalAmount()));
        assertNotNull(mc.getExpireTime());
        assertTrue(mc.getExpireTime().isAfter(LocalDateTime.now().plusDays(364)));
        verify(accTransactionMapper).insert(any(AccTransaction.class));
    }

    @Test
    void openStoredCardCreditsFaceValueNotPrice() {
        when(cardService.findById(2L)).thenReturn(storedCard());
        when(memberCardMapper.insert(any(MemberCard.class))).thenReturn(1);

        MemberCard mc = service.openCard(9L, 2L, 501L, new BigDecimal("1000.00"));

        // 充 1000 到账 1100：余额取 faceValue，实付取 paidAmount
        assertEquals(0, new BigDecimal("1100.00").compareTo(mc.getBalance()));
        assertEquals(0, new BigDecimal("1000.00").compareTo(mc.getTotalAmount()));
        assertEquals(0, mc.getTotalTimes());
        assertNull(mc.getExpireTime(), "validDays=0 应永久有效");
    }

    @Test
    void openCardRejectsOfflineCard() {
        Card off = timesCard();
        off.setStatus(0);
        when(cardService.findById(1L)).thenReturn(off);

        assertThrows(BusinessException.class,
                () -> service.openCard(9L, 1L, null, BigDecimal.ZERO));
        verify(memberCardMapper, never()).insert(any(MemberCard.class));
    }

    @Test
    void openCardRejectsMissingCard() {
        when(cardService.findById(99L)).thenReturn(null);

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.openCard(9L, 99L, null, BigDecimal.ZERO));
        assertTrue(ex.getMessage().contains("卡项不存在"));
    }

    @Test
    void consumeTimesRejectsNonPositive() {
        assertThrows(BusinessException.class,
                () -> service.consumeTimes(100L, 0, "HS-1", "admin"));
        verify(memberCardMapper, never()).deductTimes(any(), anyInt());
    }

    @Test
    void consumeTimesThrowsWhenNoRowUpdated() {
        doReturn(activeTimesCard(2)).when(service).findById(100L);
        when(memberCardMapper.deductTimes(eq(100L), eq(5))).thenReturn(0);

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.consumeTimes(100L, 5, "HS-1", "admin"));
        assertTrue(ex.getMessage().contains("剩余次数不足"));
        verify(accTransactionMapper, never()).insert(any(AccTransaction.class));
    }

    @Test
    void consumeTimesWritesNegativeTimesTransaction() {
        MemberCard mc = activeTimesCard(10);
        doReturn(mc).when(service).findById(mc.getId());
        when(memberCardMapper.deductTimes(eq(100L), eq(1))).thenReturn(1);

        service.consumeTimes(100L, 1, "HS-20261210-001", "admin");

        ArgumentCaptor<AccTransaction> captor = ArgumentCaptor.forClass(AccTransaction.class);
        verify(accTransactionMapper).insert(captor.capture());
        AccTransaction tx = captor.getValue();
        assertEquals("CARD_CONSUME", tx.getBizType());
        assertEquals(-1, tx.getChangeTimes());
        assertEquals(10, tx.getBeforeTimes());
        assertEquals(9, tx.getAfterTimes());
        assertEquals("HS-20261210-001", tx.getBizNo());
    }

    @Test
    void consumeTimesRejectsStoredCard() {
        doReturn(activeStoredCard("500.00")).when(service).findById(200L);

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.consumeTimes(200L, 1, "HS-1", "admin"));
        assertTrue(ex.getMessage().contains("不是次卡"));
    }

    @Test
    void consumeBalanceThrowsWhenInsufficient() {
        doReturn(activeStoredCard("50.00")).when(service).findById(200L);
        when(memberCardMapper.deductBalance(eq(200L), any())).thenReturn(0);

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.consumeBalance(200L, new BigDecimal("80.00"), "HS-2", "admin"));
        assertTrue(ex.getMessage().contains("余额不足"));
    }

    @Test
    void consumeBalanceWritesAmountTransaction() {
        doReturn(activeStoredCard("500.00")).when(service).findById(200L);
        when(memberCardMapper.deductBalance(eq(200L), any())).thenReturn(1);

        service.consumeBalance(200L, new BigDecimal("128.00"), "HS-3", "admin");

        ArgumentCaptor<AccTransaction> captor = ArgumentCaptor.forClass(AccTransaction.class);
        verify(accTransactionMapper).insert(captor.capture());
        AccTransaction tx = captor.getValue();
        assertEquals("CONSUME_BALANCE", tx.getBizType());
        assertEquals(0, new BigDecimal("-128.00").compareTo(tx.getChangeAmount()));
        assertEquals(0, new BigDecimal("500.00").compareTo(tx.getBeforeAmount()));
        assertEquals(0, new BigDecimal("372.00").compareTo(tx.getAfterAmount()));
    }

    @Test
    void depositAddsToBalance() {
        doReturn(activeStoredCard("500.00")).when(service).findById(200L);
        when(memberCardMapper.addBalance(eq(200L), any())).thenReturn(1);

        service.deposit(200L, new BigDecimal("300.00"), "RC-1", "admin", null);

        ArgumentCaptor<AccTransaction> captor = ArgumentCaptor.forClass(AccTransaction.class);
        verify(accTransactionMapper).insert(captor.capture());
        AccTransaction tx = captor.getValue();
        assertEquals("DEPOSIT", tx.getBizType());
        assertEquals(0, new BigDecimal("500.00").compareTo(tx.getBeforeAmount()));
        assertEquals(0, new BigDecimal("800.00").compareTo(tx.getAfterAmount()));
    }

    @Test
    void expiredCardIsRejected() {
        MemberCard mc = activeTimesCard(10);
        mc.setExpireTime(LocalDateTime.now().minusDays(1));
        doReturn(mc).when(service).findById(mc.getId());

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.consumeTimes(100L, 1, "HS-1", "admin"));
        assertTrue(ex.getMessage().contains("已过期"));
    }

    @Test
    void refundedCardIsRejected() {
        MemberCard mc = activeTimesCard(10);
        mc.setStatus(MemberCardStatus.REFUNDED.getCode());
        doReturn(mc).when(service).findById(mc.getId());

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.consumeTimes(100L, 1, "HS-1", "admin"));
        assertTrue(ex.getMessage().contains("状态不可用"));
    }

    @Test
    void expireOverdueCardsReturnsAffectedRows() {
        when(memberCardMapper.expireOverdue()).thenReturn(3);

        assertEquals(3, service.expireOverdueCards());
        verify(memberCardMapper).expireOverdue();
    }

    @Test
    void expireOverdueCardsReturnsZeroWhenNothingToDo() {
        when(memberCardMapper.expireOverdue()).thenReturn(0);

        assertEquals(0, service.expireOverdueCards());
    }

    @Test
    void refundBalanceReturnsToTheCardThatWasCharged() {
        when(accTransactionMapper.findCardIdByBizNo("MO202612141200005678")).thenReturn(200L);
        // 真实库里消费流水是负数，测试照抄这个符号，别 mock 成正数把 bug 藏起来
        when(accTransactionMapper.sumByBizNo("MO202612141200005678", "CONSUME_BALANCE"))
                .thenReturn(new BigDecimal("-300.00"));
        when(accTransactionMapper.sumByBizNo("MO202612141200005678", "REFUND"))
                .thenReturn(BigDecimal.ZERO);
        // 扣完剩 200，退 100 之后是 300
        MemberCard after = activeStoredCard("300.00");
        doReturn(activeStoredCard("200.00")).doReturn(after).when(service).findById(200L);
        when(memberCardMapper.addBalance(eq(200L), any())).thenReturn(1);

        MemberCard mc = service.refundBalance("MO202612141200005678",
                new BigDecimal("100.00"), "admin", "订单退款");

        assertSame(after, mc);
        ArgumentCaptor<AccTransaction> captor = ArgumentCaptor.forClass(AccTransaction.class);
        verify(accTransactionMapper).insert(captor.capture());
        AccTransaction tx = captor.getValue();
        assertEquals("REFUND", tx.getBizType());
        assertEquals(0, new BigDecimal("100.00").compareTo(tx.getChangeAmount()));
        assertEquals(0, new BigDecimal("200.00").compareTo(tx.getBeforeAmount()));
        assertEquals(0, new BigDecimal("300.00").compareTo(tx.getAfterAmount()));
        assertEquals("MO202612141200005678", tx.getBizNo());
    }

    /** 已经退过的部分不能再退一遍，否则重复点退款就能白拿钱。 */
    @Test
    void refundBalanceCapsAtWhatWasActuallyConsumed() {
        when(accTransactionMapper.findCardIdByBizNo("MO-1")).thenReturn(200L);
        when(accTransactionMapper.sumByBizNo("MO-1", "CONSUME_BALANCE"))
                .thenReturn(new BigDecimal("-300.00"));
        when(accTransactionMapper.sumByBizNo("MO-1", "REFUND"))
                .thenReturn(new BigDecimal("250.00"));
        doReturn(activeStoredCard("100.00")).when(service).findById(200L);
        when(memberCardMapper.addBalance(eq(200L), any())).thenReturn(1);

        service.refundBalance("MO-1", new BigDecimal("200.00"), "admin", "退多了");

        // 只剩 50 可退，哪怕传 200 也只退 50
        verify(memberCardMapper).addBalance(200L, new BigDecimal("50.00"));
    }

    @Test
    void refundBalanceSkipsWhenNothingConsumed() {
        when(accTransactionMapper.findCardIdByBizNo("MO-2")).thenReturn(200L);
        when(accTransactionMapper.sumByBizNo("MO-2", "CONSUME_BALANCE")).thenReturn(BigDecimal.ZERO);
        when(accTransactionMapper.sumByBizNo("MO-2", "REFUND")).thenReturn(BigDecimal.ZERO);

        assertNull(service.refundBalance("MO-2", new BigDecimal("10.00"), "admin", null));
        verify(memberCardMapper, never()).addBalance(any(), any());
    }

    @Test
    void refundBalanceSkipsWhenOrderWasNotPaidByBalance() {
        when(accTransactionMapper.findCardIdByBizNo("MO-3")).thenReturn(null);

        assertNull(service.refundBalance("MO-3", new BigDecimal("10.00"), "admin", null));
        verify(memberCardMapper, never()).addBalance(any(), any());
    }

    @Test
    void refundByOrderVoidsCardsOpenedByThatOrder() {
        when(memberCardMapper.refundByOrder(500L)).thenReturn(2);

        assertEquals(2, service.refundByOrder(500L));
        verify(memberCardMapper).refundByOrder(500L);
    }
}
