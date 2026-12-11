package com.moxi.admin.controller;

import com.moxi.account.entity.MemberCard;
import com.moxi.account.mapper.MemberCardMapper;
import com.moxi.member.entity.Member;
import com.moxi.member.mapper.MemberMapper;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class MemberControllerTest {

    private final MemberMapper memberMapper = mock(MemberMapper.class);
    private final MemberCardMapper memberCardMapper = mock(MemberCardMapper.class);
    private final MemberController controller = new MemberController(memberMapper, memberCardMapper);

    @Test
    void longDigitKeywordDoesNotThrow() {
        // 19 个 9 超出 Long.MAX_VALUE，旧实现直接 parseLong 会抛
        // NumberFormatException，收银员敲错一位就变成 500
        when(memberMapper.selectList(any())).thenReturn(List.of());

        assertDoesNotThrow(() -> controller.list("9999999999999999999", 20));
        verify(memberMapper).selectList(any());
    }

    @Test
    void absurdlyLongDigitsDoNotThrow() {
        when(memberMapper.selectList(any())).thenReturn(List.of());

        assertDoesNotThrow(() -> controller.list("12345678901234567890", 20));
    }

    @Test
    void limitIsCappedAndDefaults() {
        when(memberMapper.selectList(any())).thenReturn(List.of());

        controller.list(null, 500);
        verify(memberMapper).selectList(argThat(q -> lastSql(q).contains("limit 50")));

        controller.list(null, 0);
        verify(memberMapper).selectList(argThat(q -> lastSql(q).contains("limit 20")));
    }

    @Test
    void mapsOnlySafeFields() {
        Member m = new Member();
        m.setId(1L);
        m.setPhone("13800000001");
        m.setLevelId(2L);
        m.setPoints(100);
        m.setBalance(new BigDecimal("50.00"));
        when(memberMapper.selectList(any())).thenReturn(List.of(m));
        when(memberCardMapper.selectList(any())).thenReturn(List.of());

        var rows = controller.list(null, 20).getData();

        assertEquals(1, rows.size());
        assertEquals("13800000001", rows.get(0).get("phone"));
        // 不把整个实体丢给前端，只挑 id/phone/levelId/points/balance/cardBalance/createTime 七个字段
        assertEquals(7, rows.get(0).size());
    }

    /**
     * 会员页的「账户余额合计」读的是储值卡余额，不是 mbr_member.balance
     * （那个字段从来没被写过，直接累加永远是 0）。
     */
    @Test
    void cardBalanceSumsStoredCards() {
        Member m = new Member();
        m.setId(1L);
        m.setPhone("13800000001");
        m.setBalance(BigDecimal.ZERO);
        when(memberMapper.selectList(any())).thenReturn(List.of(m));

        MemberCard a = storedCard(1L, "1000.00");
        MemberCard b = storedCard(1L, "22.50");
        when(memberCardMapper.selectList(any())).thenReturn(List.of(a, b));

        var row = controller.list(null, 20).getData().get(0);

        assertEquals(new BigDecimal("1022.50"), row.get("cardBalance"));
        // 原始字段保持不动，避免影响别处对 balance 的既有理解
        assertEquals(BigDecimal.ZERO, row.get("balance"));
    }

    @Test
    void cardBalanceIsZeroWhenNoCards() {
        Member m = new Member();
        m.setId(1L);
        when(memberMapper.selectList(any())).thenReturn(List.of(m));
        when(memberCardMapper.selectList(any())).thenReturn(List.of());

        var row = controller.list(null, 20).getData().get(0);

        assertEquals(BigDecimal.ZERO, row.get("cardBalance"));
    }

    /** 没有会员时不该去查卡表。 */
    @Test
    void skipsCardQueryWhenNoMembers() {
        when(memberMapper.selectList(any())).thenReturn(List.of());

        assertTrue(controller.list(null, 20).getData().isEmpty());
        verify(memberCardMapper, never()).selectList(any());
    }

    private static MemberCard storedCard(Long memberId, String balance) {
        MemberCard c = new MemberCard();
        c.setMemberId(memberId);
        c.setCardType("STORED");
        c.setStatus(1);
        c.setBalance(new BigDecimal(balance));
        return c;
    }

    /** lastSql 没有公开 getter，只能读字段。 */
    private static String lastSql(com.baomidou.mybatisplus.core.conditions.Wrapper<Member> q) {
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
