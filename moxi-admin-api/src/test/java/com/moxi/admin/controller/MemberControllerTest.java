package com.moxi.admin.controller;

import com.moxi.admin.dto.MemberCreateRequest;
import com.moxi.admin.dto.MemberUpdateRequest;
import com.moxi.account.entity.MemberCard;
import com.moxi.account.mapper.MemberCardMapper;
import com.moxi.account.service.PointsService;
import com.moxi.member.entity.Member;
import com.moxi.member.mapper.MemberMapper;
import com.moxi.member.service.MemberService;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class MemberControllerTest {

    private final MemberMapper memberMapper = mock(MemberMapper.class);
    private final MemberCardMapper memberCardMapper = mock(MemberCardMapper.class);
    private final MemberService memberService = mock(MemberService.class);
    private final PointsService pointsService = mock(PointsService.class);
    private final MemberController controller =
            new MemberController(memberMapper, memberCardMapper, memberService, pointsService);

    @Test
    void longDigitKeywordDoesNotThrow() {
        // 19 个 9 超出 Long.MAX_VALUE，旧实现直接 parseLong 会抛
        // NumberFormatException，收银员敲错一位就变成 500
        when(memberMapper.selectList(any())).thenReturn(List.of());

        assertDoesNotThrow(() -> controller.list("9999999999999999999", 20, 0));
        verify(memberMapper).selectList(any());
    }

    @Test
    void absurdlyLongDigitsDoNotThrow() {
        when(memberMapper.selectList(any())).thenReturn(List.of());

        assertDoesNotThrow(() -> controller.list("12345678901234567890", 20, 0));
    }

    @Test
    void limitIsCappedAndDefaults() {
        when(memberMapper.selectList(any())).thenReturn(List.of());

        controller.list(null, 500, 0);
        verify(memberMapper).selectList(argThat(q -> lastSql(q).contains("limit 0, 50")));

        controller.list(null, 0, 0);
        verify(memberMapper).selectList(argThat(q -> lastSql(q).contains("limit 0, 20")));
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

        var rows = controller.list(null, 20, 0).getData();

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

        var row = controller.list(null, 20, 0).getData().get(0);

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

        var row = controller.list(null, 20, 0).getData().get(0);

        assertEquals(BigDecimal.ZERO, row.get("cardBalance"));
    }

    /** 没有会员时不该去查卡表。 */
    @Test
    void skipsCardQueryWhenNoMembers() {
        when(memberMapper.selectList(any())).thenReturn(List.of());

        assertTrue(controller.list(null, 20, 0).getData().isEmpty());
        verify(memberCardMapper, never()).selectList(any());
    }

    /**
     * 一页 20 条但会员不止 20 个：不带 offset 的话第 21 个人永远翻不到。
     */
    @Test
    void offsetPagesThroughMembers() {
        when(memberMapper.selectList(any())).thenReturn(List.of());

        controller.list(null, 20, 40);

        verify(memberMapper).selectList(argThat(q -> lastSql(q).contains("limit 40, 20")));
    }

    @Test
    void negativeOffsetFallsBackToZero() {
        when(memberMapper.selectList(any())).thenReturn(List.of());

        controller.list(null, 20, -5);

        verify(memberMapper).selectList(argThat(q -> lastSql(q).contains("limit 0, 20")));
    }

    /**
     * 顶部「会员总数 / 积分合计 / 卡内余额合计」取数据库汇总。
     * 以前是页面拿当前这页的 20 条去加，会员一超过一页三个数就全错。
     */
    @Test
    void statsComeFromAggregates() {
        when(pointsService.stats(null))
                .thenReturn(new PointsService.PointsStats(37, 1200L, 300));
        when(memberCardMapper.sumStoredBalance()).thenReturn(new BigDecimal("8888.50"));

        var out = controller.stats().getData();

        assertEquals(37, out.get("memberCount"));
        assertEquals(1200L, out.get("totalPoints"));
        assertEquals(new BigDecimal("8888.50"), out.get("totalBalance"));
    }

    @Test
    void statsTolerateEmptyCardTable() {
        when(pointsService.stats(null))
                .thenReturn(new PointsService.PointsStats(0, 0L, 0));
        when(memberCardMapper.sumStoredBalance()).thenReturn(null);

        var out = controller.stats().getData();

        assertEquals(BigDecimal.ZERO, out.get("totalBalance"));
    }

    /** 建档只回三个字段，不把整个实体丢给前端。 */
    @Test
    void createReturnsOnlySafeFields() {
        Member created = new Member();
        created.setId(9L);
        created.setPhone("13800000009");
        created.setLevelId(2L);
        created.setOpenid("staff:13800000009");
        when(memberService.createByStaff("13800000009", 2L)).thenReturn(created);

        MemberCreateRequest body = new MemberCreateRequest();
        body.setPhone("13800000009");
        body.setLevelId(2L);

        var row = controller.create(body).getData();

        assertEquals(9L, row.get("id"));
        assertEquals("13800000009", row.get("phone"));
        assertEquals(2L, row.get("levelId"));
        // 占位 openid 属于内部实现，不能露给页面
        assertEquals(3, row.size());
        assertFalse(row.containsKey("openid"));
    }

    /* ---------- 改档案 ---------- */

    @Test
    void updateChangesPhone() {
        Member updated = new Member();
        updated.setId(9L);
        updated.setPhone("13900000009");
        updated.setLevelId(2L);
        when(memberService.updateProfile(9L, "13900000009", null)).thenReturn(updated);

        MemberUpdateRequest body = new MemberUpdateRequest();
        body.setPhone("13900000009");

        var row = controller.update(9L, body).getData();

        assertEquals("13900000009", row.get("phone"));
        assertEquals(9L, row.get("id"));
    }

    @Test
    void updateChangesLevelOnly() {
        Member updated = new Member();
        updated.setId(9L);
        updated.setPhone("13800000009");
        updated.setLevelId(3L);
        when(memberService.updateProfile(9L, null, 3L)).thenReturn(updated);

        MemberUpdateRequest body = new MemberUpdateRequest();
        body.setLevelId(3L);

        var row = controller.update(9L, body).getData();

        assertEquals(3L, row.get("levelId"));
        // 没传手机号就不该动它
        verify(memberService).updateProfile(9L, null, 3L);
    }

    /** 手机号重复时业务层抛的异常要原样冒到全局处理器，不能被控制器吞成 500。 */
    @Test
    void createPropagatesBusinessException() {
        when(memberService.createByStaff(any(), any()))
                .thenThrow(new com.moxi.common.BusinessException(
                        com.moxi.common.ErrorCode.PHONE_EXISTS, "该手机号已建档"));

        MemberCreateRequest body = new MemberCreateRequest();
        body.setPhone("13800000001");

        assertThrows(com.moxi.common.BusinessException.class, () -> controller.create(body));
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
