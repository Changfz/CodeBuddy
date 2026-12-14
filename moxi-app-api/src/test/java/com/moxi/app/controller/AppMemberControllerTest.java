package com.moxi.app.controller;

import com.moxi.common.BusinessException;
import com.moxi.common.Result;
import com.moxi.member.entity.Member;
import com.moxi.member.service.MemberService;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

class AppMemberControllerTest {

    private final MemberService memberService = mock(MemberService.class);
    private final AppMemberController controller = new AppMemberController(memberService);

    @Test
    void meHidesOpenid() {
        Member member = new Member();
        member.setId(1L);
        member.setOpenid("wx-secret-openid");
        member.setPhone("13800000001");
        member.setPoints(10);
        member.setBalance(new BigDecimal("88.00"));
        member.setLevelId(2L);
        when(memberService.findById(1L)).thenReturn(member);

        Result<Map<String, Object>> result = controller.me(1L);

        assertEquals(0, result.getCode());
        assertFalse(result.getData().containsKey("openid"));
        assertEquals("13800000001", result.getData().get("phone"));
        assertEquals(10, result.getData().get("points"));
    }

    @Test
    void meFailsWhenMemberMissing() {
        when(memberService.findById(anyLong())).thenReturn(null);
        assertThrows(BusinessException.class, () -> controller.me(5L));
    }

    @Test
    void bindPhoneRejectsBadFormat() {
        BusinessException ex = assertThrows(BusinessException.class,
                () -> controller.bindPhone(1L, Map.of("phone", "12345")));
        assertTrue(ex.getMessage().contains("手机号"));
        verify(memberService, never()).bindPhoneOrMerge(anyLong(), anyString());
    }

    @Test
    void bindPhoneRejectsMissingPhone() {
        assertThrows(BusinessException.class, () -> controller.bindPhone(1L, Map.of()));
    }

    @Test
    void bindPhoneReturnsMemberAndMergedFlag() {
        Member m = new Member();
        m.setId(1L);
        when(memberService.bindPhoneOrMerge(1L, "13900001111"))
                .thenReturn(new MemberService.BindResult(m, false));

        Result<Map<String, Object>> result = controller.bindPhone(1L, Map.of("phone", "13900001111"));

        assertEquals(0, result.getCode());
        assertEquals(1L, result.getData().get("memberId"));
        assertEquals(false, result.getData().get("merged"));
        verify(memberService).bindPhoneOrMerge(1L, "13900001111");
    }

    @Test
    void bindPhoneReportsMergeWhenCounterArchiveFound() {
        Member m = new Member();
        m.setId(1L);
        when(memberService.bindPhoneOrMerge(1L, "13900001111"))
                .thenReturn(new MemberService.BindResult(m, true));

        Result<Map<String, Object>> result = controller.bindPhone(1L, Map.of("phone", "13900001111"));

        // 并过档要让前端知道：顾客得被告知柜台建的卡已经找回来了
        assertEquals(true, result.getData().get("merged"));
    }
}
