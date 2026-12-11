package com.moxi.admin.controller;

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
    private final MemberController controller = new MemberController(memberMapper);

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

        var rows = controller.list(null, 20).getData();

        assertEquals(1, rows.size());
        assertEquals("13800000001", rows.get(0).get("phone"));
        // 不把整个实体丢给前端，只挑 id/phone/levelId/points/balance/createTime 六个字段
        assertEquals(6, rows.get(0).size());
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
