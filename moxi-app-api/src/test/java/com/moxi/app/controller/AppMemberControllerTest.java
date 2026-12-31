package com.moxi.app.controller;

import com.moxi.app.client.WeChatClient;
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
    private final WeChatClient weChatClient = mock(WeChatClient.class);
    private final AppMemberController controller = new AppMemberController(memberService, weChatClient);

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

    @Test
    void bindWeChatPhoneRejectsMissingCode() {
        BusinessException ex = assertThrows(BusinessException.class,
                () -> controller.bindWeChatPhone(1L, Map.of()));
        assertTrue(ex.getMessage().contains("授权码"));
        verify(weChatClient, never()).getPhoneNumber(anyString());
        verify(memberService, never()).bindPhoneOrMerge(anyLong(), anyString());
    }

    @Test
    void bindWeChatPhoneRejectsBlankCode() {
        assertThrows(BusinessException.class,
                () -> controller.bindWeChatPhone(1L, Map.of("code", "  ")));
        verify(weChatClient, never()).getPhoneNumber(anyString());
    }

    @Test
    void bindWeChatPhoneFailsWhenWeChatReturnsNothing() {
        when(weChatClient.getPhoneNumber("wx-phone-code")).thenReturn(null);

        BusinessException ex = assertThrows(BusinessException.class,
                () -> controller.bindWeChatPhone(1L, Map.of("code", "wx-phone-code")));
        assertTrue(ex.getMessage().contains("手机号"));
        verify(memberService, never()).bindPhoneOrMerge(anyLong(), anyString());
    }

    @Test
    void bindWeChatPhoneFailsWhenWeChatReturnsInvalidPhone() {
        when(weChatClient.getPhoneNumber("wx-phone-code")).thenReturn("12345");
        assertThrows(BusinessException.class,
                () -> controller.bindWeChatPhone(1L, Map.of("code", "wx-phone-code")));
        verify(memberService, never()).bindPhoneOrMerge(anyLong(), anyString());
    }

    @Test
    void bindWeChatPhoneResolvesPhoneAndBinds() {
        when(weChatClient.getPhoneNumber("wx-phone-code")).thenReturn("13900002222");
        Member m = new Member();
        m.setId(1L);
        when(memberService.bindPhoneOrMerge(1L, "13900002222"))
                .thenReturn(new MemberService.BindResult(m, false));

        Result<Map<String, Object>> result = controller.bindWeChatPhone(1L, Map.of("code", "wx-phone-code"));

        assertEquals(0, result.getCode());
        assertEquals(1L, result.getData().get("memberId"));
        assertEquals(false, result.getData().get("merged"));
        verify(weChatClient).getPhoneNumber("wx-phone-code");
        verify(memberService).bindPhoneOrMerge(1L, "13900002222");
    }

    @Test
    void bindWeChatPhoneReportsMerge() {
        when(weChatClient.getPhoneNumber("wx-phone-code")).thenReturn("13900002222");
        Member m = new Member();
        m.setId(1L);
        when(memberService.bindPhoneOrMerge(1L, "13900002222"))
                .thenReturn(new MemberService.BindResult(m, true));

        Result<Map<String, Object>> result = controller.bindWeChatPhone(1L, Map.of("code", "wx-phone-code"));

        assertEquals(true, result.getData().get("merged"));
    }
}
