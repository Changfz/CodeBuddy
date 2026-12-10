package com.moxi.pay.config;

import jakarta.servlet.http.HttpServletRequest;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** 顾客手机要打开的地址：配了就用配的，没配才从请求推。 */
class CheckoutPropertiesTest {

    private final HttpServletRequest request = mock(HttpServletRequest.class);

    private CheckoutProperties props(String baseUrl) {
        CheckoutProperties p = new CheckoutProperties();
        p.setBaseUrl(baseUrl);
        when(request.getScheme()).thenReturn("http");
        when(request.getServerName()).thenReturn("127.0.0.1");
        when(request.getServerPort()).thenReturn(8081);
        return p;
    }

    /** 本地联调的核心诉求：二维码里不能是 localhost，手机扫了打不开。 */
    @Test
    void configuredBaseUrlWins() {
        assertEquals("http://10.83.64.20:8081", props("http://10.83.64.20:8081").resolveBaseUrl(request));
    }

    @Test
    void trailingSlashIsStripped() {
        assertEquals("http://10.83.64.20:8081", props("http://10.83.64.20:8081/").resolveBaseUrl(request));
    }

    @Test
    void surroundingSpacesAreIgnored() {
        assertEquals("http://10.83.64.20:8081", props("  http://10.83.64.20:8081  ").resolveBaseUrl(request));
    }

    @Test
    void blankFallsBackToRequestHost() {
        assertEquals("http://127.0.0.1:8081", props("   ").resolveBaseUrl(request));
    }

    @Test
    void nullFallsBackToRequestHost() {
        assertEquals("http://127.0.0.1:8081", props(null).resolveBaseUrl(request));
    }

    @Test
    void defaultPortIsOmitted() {
        CheckoutProperties p = props(null);
        when(request.getScheme()).thenReturn("https");
        when(request.getServerPort()).thenReturn(443);
        when(request.getServerName()).thenReturn("api.moxi.com");

        assertEquals("https://api.moxi.com", p.resolveBaseUrl(request));
    }
}
