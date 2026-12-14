package com.moxi.admin.controller;

import com.moxi.account.entity.AccTransaction;
import com.moxi.account.entity.MemberCard;
import com.moxi.account.entity.MemberLevel;
import com.moxi.account.mapper.AccTransactionMapper;
import com.moxi.account.mapper.MemberLevelMapper;
import com.moxi.account.service.MemberCardService;
import com.moxi.common.BusinessException;
import com.moxi.common.ErrorCode;
import com.moxi.goods.entity.Card;
import com.moxi.goods.mapper.CardMapper;
import com.moxi.member.entity.Member;
import com.moxi.member.mapper.MemberMapper;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

/** 会员档案：一人一档的详情、持卡与流水。 */
class MemberArchiveControllerTest {

    /** 同 CatalogAdminControllerTest：纯单测要手工灌表信息缓存。 */
    @BeforeAll
    static void primeTableInfo() {
        var assistant = new org.apache.ibatis.builder.MapperBuilderAssistant(
                new com.baomidou.mybatisplus.core.MybatisConfiguration(), "");
        com.baomidou.mybatisplus.core.metadata.TableInfoHelper.initTableInfo(assistant, Card.class);
        com.baomidou.mybatisplus.core.metadata.TableInfoHelper.initTableInfo(assistant, AccTransaction.class);
    }

    private final MemberMapper memberMapper = mock(MemberMapper.class);
    private final MemberCardService memberCardService = mock(MemberCardService.class);
    private final AccTransactionMapper accTransactionMapper = mock(AccTransactionMapper.class);
    private final MemberLevelMapper levelMapper = mock(MemberLevelMapper.class);
    private final CardMapper cardMapper = mock(CardMapper.class);

    private final MemberArchiveController controller = new MemberArchiveController(
            memberMapper, memberCardService, accTransactionMapper, levelMapper, cardMapper);

    private Member member(Long id) {
        Member m = new Member();
        m.setId(id);
        m.setPhone("13800000001");
        m.setLevelId(2L);
        m.setPoints(100);
        m.setBalance(new BigDecimal("1472.00"));
        return m;
    }

    private MemberCard card(Long id, int status, int remainTimes, String balance) {
        MemberCard c = new MemberCard();
        c.setId(id);
        c.setCardName("艾灸 10 次卡");
        c.setStatus(status);
        c.setRemainingTimes(remainTimes);
        c.setBalance(balance == null ? null : new BigDecimal(balance));
        return c;
    }

    /* ---------- 详情 ---------- */

    @Test
    void detailAggregatesCards() {
        when(memberMapper.selectById(1L)).thenReturn(member(1L));
        when(levelMapper.selectList(any())).thenReturn(List.of());
        when(memberCardService.listByMember(1L, null)).thenReturn(List.of(
                card(10L, 1, 7, "0"),
                card(11L, 1, 3, "500.00"),
                card(12L, 2, 0, "0")));

        Map<String, Object> out = controller.detail(1L).getData();

        assertEquals(3, out.get("cardCount"));
        // 只有状态 1 算生效，已用完那张不算
        assertEquals(2, out.get("activeCards"));
        assertEquals(10, out.get("remainTimes"));
        assertEquals(0, new BigDecimal("500.00").compareTo((BigDecimal) out.get("cardBalance")));
    }

    @Test
    void detailWithoutCardsDoesNotDivideByNull() {
        when(memberMapper.selectById(1L)).thenReturn(member(1L));
        when(levelMapper.selectList(any())).thenReturn(List.of());
        when(memberCardService.listByMember(1L, null)).thenReturn(List.of());

        Map<String, Object> out = controller.detail(1L).getData();

        assertEquals(0, out.get("cardCount"));
        assertEquals(0, out.get("remainTimes"));
        assertEquals(0, BigDecimal.ZERO.compareTo((BigDecimal) out.get("cardBalance")));
    }

    @Test
    void detailIgnoresExpiredCardTimesButKeepsBalance() {
        when(memberMapper.selectById(1L)).thenReturn(member(1L));
        when(levelMapper.selectList(any())).thenReturn(List.of());
        when(memberCardService.listByMember(1L, null)).thenReturn(List.of(
                card(10L, 1, 4, "200.00"),
                // 已过期：还剩 7 次用不了，但卡里 300 元仍是顾客的钱，余额要算上
                card(11L, 3, 7, "300.00")));

        Map<String, Object> out = controller.detail(1L).getData();

        assertEquals(2, out.get("cardCount"));
        assertEquals(1, out.get("activeCards"));
        assertEquals(4, out.get("remainTimes"));
        assertEquals(0, new BigDecimal("500.00").compareTo((BigDecimal) out.get("cardBalance")));
    }

    @Test
    void missingMemberIsNotFound() {
        when(memberMapper.selectById(9L)).thenReturn(null);

        BusinessException ex = assertThrows(BusinessException.class, () -> controller.detail(9L));
        assertEquals(ErrorCode.NOT_FOUND.getCode(), ex.getCode());
        verify(memberCardService, never()).listByMember(any(), any());
    }

    @Test
    void unknownLevelFallsBackToPlainMember() {
        Member m = member(1L);
        m.setLevelId(77L);
        when(memberMapper.selectById(1L)).thenReturn(m);
        // 等级表里没有这个 id（会员等级表可能是空的）
        when(levelMapper.selectList(any())).thenReturn(List.of());
        when(memberCardService.listByMember(1L, null)).thenReturn(List.of());

        assertEquals("普通会员", controller.detail(1L).getData().get("levelName"));
    }

    @Test
    void knownLevelNameIsUsed() {
        when(memberMapper.selectById(1L)).thenReturn(member(1L));
        MemberLevel lv = new MemberLevel();
        lv.setId(2L);
        lv.setName("金卡会员");
        when(levelMapper.selectList(any())).thenReturn(List.of(lv));
        when(memberCardService.listByMember(1L, null)).thenReturn(List.of());

        assertEquals("金卡会员", controller.detail(1L).getData().get("levelName"));
    }

    /* ---------- 流水 ---------- */

    @Test
    void transactionsCarryCardNames() {
        AccTransaction t = new AccTransaction();
        t.setId(1L);
        t.setMemberCardId(10L);
        t.setBizType("CARD_CONSUME");
        t.setChangeTimes(-1);
        t.setBeforeTimes(8);
        t.setAfterTimes(7);
        when(accTransactionMapper.selectList(any())).thenReturn(List.of(t));
        when(memberCardService.listByMember(1L, null)).thenReturn(List.of(card(10L, 1, 7, "0")));

        var rows = controller.transactions(1L, 50).getData();

        assertEquals("艾灸 10 次卡", rows.get(0).get("cardName"));
        assertEquals(-1, rows.get(0).get("changeTimes"));
    }

    @Test
    void transactionWithoutCardIsAllowed() {
        // 直接充值到账户余额的流水没有 memberCardId
        AccTransaction t = new AccTransaction();
        t.setId(1L);
        t.setBizType("DEPOSIT");
        t.setChangeAmount(new BigDecimal("1000.00"));
        when(accTransactionMapper.selectList(any())).thenReturn(List.of(t));

        var rows = controller.transactions(1L, 50).getData();

        assertNull(rows.get(0).get("cardName"));
        assertEquals(new BigDecimal("1000.00"), rows.get(0).get("changeAmount"));
    }

    @Test
    void limitIsCappedAt200() {
        when(accTransactionMapper.selectList(any())).thenReturn(List.of());

        controller.transactions(1L, 9999);

        verify(accTransactionMapper).selectList(argThat(q -> lastSql(q).contains("limit 200")));
    }

    @Test
    void nonPositiveLimitFallsBackTo50() {
        when(accTransactionMapper.selectList(any())).thenReturn(List.of());

        controller.transactions(1L, 0);
        verify(accTransactionMapper).selectList(argThat(q -> lastSql(q).contains("limit 50")));
    }

    @Test
    void emptyTransactionsSkipCardQuery() {
        when(accTransactionMapper.selectList(any())).thenReturn(List.of());

        assertTrue(controller.transactions(1L, 50).getData().isEmpty());
        verifyNoInteractions(memberCardService);
    }

    /* ---------- 下拉数据 ---------- */

    @Test
    void cardsPassStatusThrough() {
        when(memberCardService.listByMember(1L, 1)).thenReturn(List.of(card(10L, 1, 7, "0")));

        var rows = controller.cards(1L, 1).getData();

        assertEquals(1, rows.size());
        verify(memberCardService).listByMember(1L, 1);
    }

    @Test
    void cardsWithoutStatusReturnsAll() {
        when(memberCardService.listByMember(1L, null)).thenReturn(List.of());

        controller.cards(1L, null);

        verify(memberCardService).listByMember(1L, null);
    }

    @Test
    void openableCardsOnlyInSale() {
        when(cardMapper.selectList(any())).thenReturn(List.of());

        controller.openableCards();

        var captor = org.mockito.ArgumentCaptor
                .forClass(com.baomidou.mybatisplus.core.conditions.Wrapper.class);
        verify(cardMapper).selectList(captor.capture());
        String sql = captor.getValue().getSqlSegment();
        // 下架的卡不该出现在「可开卡项」里
        assertTrue(sql.contains("status"), "应在 SQL 里按 status 过滤: " + sql);
        assertTrue(sql.contains("deleted"), "应排除已删除卡项: " + sql);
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
