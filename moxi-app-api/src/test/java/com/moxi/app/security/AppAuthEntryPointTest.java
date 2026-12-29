package com.moxi.app.security;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.authentication.InsufficientAuthenticationException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 未登录必须回 401 + JSON，否则小程序识别不出「该重新登录」。 */
class AppAuthEntryPointTest {

    @Test
    void unauthenticatedReturns401WithJsonBody() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest();
        MockHttpServletResponse response = new MockHttpServletResponse();

        new AppAuthEntryPoint().commence(request, response,
                new InsufficientAuthenticationException("未登录"));

        // 早先这里是 Spring Security 默认的 403 + 空 body，
        // 前端只认 401，结果会员登录过期后看到「请求失败」
        assertEquals(401, response.getStatus());
        assertTrue(response.getContentType().startsWith("application/json"));

        String body = response.getContentAsString();
        assertTrue(body.contains("\"code\":401"));
        assertTrue(body.contains("未登录或登录已过期"));
        assertTrue(body.contains("\"data\":null"));
    }
}
