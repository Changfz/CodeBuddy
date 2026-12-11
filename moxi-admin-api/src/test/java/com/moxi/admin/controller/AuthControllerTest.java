package com.moxi.admin.controller;

import com.moxi.admin.dto.LoginRequest;
import com.moxi.admin.security.JwtUtil;
import com.moxi.common.Result;
import com.moxi.system.entity.SysUser;
import com.moxi.system.service.SysUserService;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class AuthControllerTest {
    private final AuthenticationManager manager = mock(AuthenticationManager.class);
    private final JwtUtil jwtUtil = mock(JwtUtil.class);
    private final SysUserService userService = mock(SysUserService.class);
    private final AuthController controller = new AuthController(manager, jwtUtil, userService);

    private LoginRequest request(String username, String password) {
        LoginRequest r = new LoginRequest();
        r.setUsername(username);
        r.setPassword(password);
        return r;
    }

    @Test
    void loginReturnsFailureWhenAuthenticationFails() {
        when(manager.authenticate(any(UsernamePasswordAuthenticationToken.class)))
                .thenThrow(new BadCredentialsException("bad"));
        Result<?> result = controller.login(request("admin", "wrong"));
        assertEquals(401, result.getCode());
        verify(jwtUtil, never()).generate(any());
    }

    @Test
    void loginReturnsTokenAndRealName() {
        SysUser user = new SysUser();
        user.setId(2L);
        user.setUsername("therapist01");
        user.setRealName("李技师");
        user.setRoleCode("THERAPIST");
        user.setStatus(1);
        when(userService.findByUsername("therapist01")).thenReturn(user);
        when(jwtUtil.generate(user)).thenReturn("token-2");

        Result<Map<String, String>> result = controller.login(request("therapist01", "admin123"));

        assertEquals(0, result.getCode());
        assertEquals("token-2", result.getData().get("token"));
        // 页面右上角显示真名，别让人看到登录名
        assertEquals("李技师", result.getData().get("realName"));
        assertEquals("THERAPIST", result.getData().get("roleCode"));
    }

    @Test
    void loginFailsWhenAccountDisappearedBetweenAuthAndLoad() {
        // 认证通过但记录已删（并发删除）：不能签出没有身份的令牌
        when(userService.findByUsername("ghost")).thenReturn(null);
        Result<?> result = controller.login(request("ghost", "admin123"));
        assertEquals(401, result.getCode());
        verify(jwtUtil, never()).generate(any());
    }
}
