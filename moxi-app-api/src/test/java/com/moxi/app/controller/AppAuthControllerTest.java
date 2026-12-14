package com.moxi.app.controller;

import com.moxi.app.client.WeChatClient;
import com.moxi.app.dto.BindPhoneRequest;
import com.moxi.app.dto.WxLoginRequest;
import com.moxi.app.security.AppJwtUtil;
import com.moxi.common.BusinessException;
import com.moxi.common.Result;
import com.moxi.member.entity.Member;
import com.moxi.member.service.MemberService;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

class AppAuthControllerTest {
    @Test
    void loginRejectsInvalidWeChatCode() {
        WeChatClient client = mock(WeChatClient.class);
        MemberService memberService = mock(MemberService.class);
        AppJwtUtil jwtUtil = mock(AppJwtUtil.class);
        AppAuthController controller = new AppAuthController(client, memberService, jwtUtil);
        WxLoginRequest request = new WxLoginRequest();
        request.setCode("invalid");
        assertThrows(BusinessException.class, () -> controller.login(request));
        verify(memberService, never()).create(anyString());
    }

    @Test
    void loginCreatesMemberForNewOpenid() {
        WeChatClient client = mock(WeChatClient.class);
        when(client.getOpenid("code-1")).thenReturn("openid-1");
        MemberService memberService = mock(MemberService.class);
        when(memberService.findByOpenid("openid-1")).thenReturn(null);
        Member member = new Member();
        member.setId(9L);
        when(memberService.create("openid-1")).thenReturn(member);
        AppJwtUtil jwtUtil = mock(AppJwtUtil.class);
        when(jwtUtil.generate(9L)).thenReturn("token-9");
        AppAuthController controller = new AppAuthController(client, memberService, jwtUtil);
        WxLoginRequest request = new WxLoginRequest();
        request.setCode("code-1");
        Result<?> result = controller.login(request);
        assertEquals(0, result.getCode());
        assertEquals("9", ((java.util.Map<?, ?>) result.getData()).get("memberId"));
    }

    @Test
    void bindPhonePropagatesBusinessError() {
        WeChatClient client = mock(WeChatClient.class);
        MemberService memberService = mock(MemberService.class);
        doThrow(new BusinessException(com.moxi.common.ErrorCode.PHONE_EXISTS))
                .when(memberService).bindPhoneOrMerge(anyLong(), anyString());
        AppJwtUtil jwtUtil = mock(AppJwtUtil.class);
        AppAuthController controller = new AppAuthController(client, memberService, jwtUtil);
        BindPhoneRequest request = new BindPhoneRequest();
        request.setPhone("13800000000");
        assertThrows(BusinessException.class, () -> controller.bindPhone(1L, request));
    }

    @Test
    void bindPhoneBindsToLoggedInMember() {
        WeChatClient client = mock(WeChatClient.class);
        MemberService memberService = mock(MemberService.class);
        Member m = new Member();
        m.setId(7L);
        when(memberService.bindPhoneOrMerge(7L, "13800000000"))
                .thenReturn(new MemberService.BindResult(m, false));
        AppJwtUtil jwtUtil = mock(AppJwtUtil.class);
        AppAuthController controller = new AppAuthController(client, memberService, jwtUtil);
        BindPhoneRequest request = new BindPhoneRequest();
        request.setPhone("13800000000");

        Result<java.util.Map<String, Object>> result = controller.bindPhone(7L, request);

        assertEquals(7L, result.getData().get("memberId"));
        // 会员号只认登录态，路径里已经没有 memberId 可传了
        verify(memberService).bindPhoneOrMerge(7L, "13800000000");
    }
}
