package com.moxi.app.client;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpEntity;
import org.springframework.web.client.RestTemplate;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class WeChatClientImplTest {

    private static final String TOKEN_OK = "{\"access_token\":\"TOKEN-A\",\"expires_in\":7200}";
    private static final String PHONE_OK =
            "{\"errcode\":0,\"errmsg\":\"ok\",\"phone_info\":{\"phoneNumber\":\"13900002222\"}}";

    @Test
    void mockModeReturnsConfiguredPhone() {
        RestTemplate rt = mock(RestTemplate.class);
        WeChatClientImpl client = new WeChatClientImpl("appid", "secret", "mock-openid", "13800000001", rt);
        assertEquals("13800000001", client.getPhoneNumber("any-code"));
        verifyNoInteractions(rt);
    }

    @Test
    void mockModeWithoutPhoneReturnsNull() {
        RestTemplate rt = mock(RestTemplate.class);
        WeChatClientImpl client = new WeChatClientImpl("appid", "secret", "mock-openid", "", rt);
        assertNull(client.getPhoneNumber("any-code"));
        verifyNoInteractions(rt);
    }

    @Test
    void getPhoneNumberExchangesCodeViaWeChat() {
        RestTemplate rt = mock(RestTemplate.class);
        when(rt.getForObject(contains("cgi-bin/token"), eq(String.class))).thenReturn(TOKEN_OK);
        when(rt.postForObject(anyString(), any(HttpEntity.class), eq(String.class))).thenReturn(PHONE_OK);
        WeChatClientImpl client = new WeChatClientImpl("appid", "secret", "", "", rt);

        assertEquals("13900002222", client.getPhoneNumber("code-1"));
        verify(rt).postForObject(contains("getuserphonenumber?access_token=TOKEN-A"),
                any(HttpEntity.class), eq(String.class));
    }

    @Test
    void accessTokenIsCachedAcrossCalls() {
        RestTemplate rt = mock(RestTemplate.class);
        when(rt.getForObject(contains("cgi-bin/token"), eq(String.class))).thenReturn(TOKEN_OK);
        when(rt.postForObject(anyString(), any(HttpEntity.class), eq(String.class))).thenReturn(PHONE_OK);
        WeChatClientImpl client = new WeChatClientImpl("appid", "secret", "", "", rt);

        client.getPhoneNumber("code-1");
        client.getPhoneNumber("code-2");

        verify(rt, times(1)).getForObject(contains("cgi-bin/token"), eq(String.class));
        verify(rt, times(2)).postForObject(anyString(), any(HttpEntity.class), eq(String.class));
    }

    @Test
    void returnsNullWhenWeChatRejectsCode() {
        RestTemplate rt = mock(RestTemplate.class);
        when(rt.getForObject(contains("cgi-bin/token"), eq(String.class))).thenReturn(TOKEN_OK);
        when(rt.postForObject(anyString(), any(HttpEntity.class), eq(String.class)))
                .thenReturn("{\"errcode\":40029,\"errmsg\":\"invalid code\"}");
        WeChatClientImpl client = new WeChatClientImpl("appid", "secret", "", "", rt);

        assertNull(client.getPhoneNumber("bad-code"));
    }

    @Test
    void returnsNullWhenTokenUnavailable() {
        RestTemplate rt = mock(RestTemplate.class);
        when(rt.getForObject(contains("cgi-bin/token"), eq(String.class)))
                .thenReturn("{\"errcode\":40013,\"errmsg\":\"invalid appid\"}");
        WeChatClientImpl client = new WeChatClientImpl("appid", "secret", "", "", rt);

        assertNull(client.getPhoneNumber("code-1"));
        verify(rt, never()).postForObject(anyString(), any(HttpEntity.class), eq(String.class));
    }

    @Test
    void returnsNullWhenPhoneMissing() {
        RestTemplate rt = mock(RestTemplate.class);
        when(rt.getForObject(contains("cgi-bin/token"), eq(String.class))).thenReturn(TOKEN_OK);
        when(rt.postForObject(anyString(), any(HttpEntity.class), eq(String.class)))
                .thenReturn("{\"errcode\":0,\"errmsg\":\"ok\",\"phone_info\":{}}");
        WeChatClientImpl client = new WeChatClientImpl("appid", "secret", "", "", rt);

        assertNull(client.getPhoneNumber("code-1"));
    }

    @Test
    void returnsNullWhenRestTemplateThrows() {
        RestTemplate rt = mock(RestTemplate.class);
        when(rt.getForObject(contains("cgi-bin/token"), eq(String.class)))
                .thenThrow(new RuntimeException("boom"));
        WeChatClientImpl client = new WeChatClientImpl("appid", "secret", "", "", rt);

        assertNull(client.getPhoneNumber("code-1"));
    }
}
