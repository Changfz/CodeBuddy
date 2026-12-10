package com.moxi.admin.controller;

import com.moxi.admin.dto.LoginRequest;
import com.moxi.admin.security.JwtUtil;
import com.moxi.common.Result;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class AuthControllerTest {
    @Test
    void loginReturnsFailureWhenAuthenticationFails() {
        AuthenticationManager manager = mock(AuthenticationManager.class);
        when(manager.authenticate(any(UsernamePasswordAuthenticationToken.class)))
                .thenThrow(new BadCredentialsException("bad"));
        JwtUtil jwtUtil = mock(JwtUtil.class);
        AuthController controller = new AuthController(manager, jwtUtil);
        LoginRequest request = new LoginRequest();
        request.setUsername("admin");
        request.setPassword("wrong");
        Result<?> result = controller.login(request);
        assertEquals(401, result.getCode());
        verify(jwtUtil, never()).generate(any());
    }
}
