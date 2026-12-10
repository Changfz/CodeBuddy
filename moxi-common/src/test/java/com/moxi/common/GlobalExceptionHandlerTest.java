package com.moxi.common;

import org.junit.jupiter.api.Test;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.servlet.NoHandlerFoundException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

import static org.junit.jupiter.api.Assertions.*;

class GlobalExceptionHandlerTest {

    private final GlobalExceptionHandler handler = new GlobalExceptionHandler();

    @Test
    void missingStaticResourceIsNotFoundNotServerError() {
        // 实测 GET /admin/schedule/therapists（少个 s）原本回 {"code":500,"message":"系统错误"}，
        // 排查时看不出是地址打错
        var e = new NoResourceFoundException(
                org.springframework.http.HttpMethod.GET, "admin/schedule/therapists");
        Result<Void> r = handler.handleNotFound(e);

        assertEquals(ErrorCode.NOT_FOUND.getCode(), r.getCode());
        assertEquals("资源不存在", r.getMessage());
    }

    @Test
    void noHandlerFoundIsNotFound() {
        var e = new NoHandlerFoundException("GET", "/nope", null);
        Result<Void> r = handler.handleNotFound(e);

        assertEquals(ErrorCode.NOT_FOUND.getCode(), r.getCode());
    }

    @Test
    void wrongMethodReportsWhichMethod() {
        var e = new HttpRequestMethodNotSupportedException("PUT");
        Result<Void> r = handler.handleMethodNotSupported(e);

        assertEquals(ErrorCode.PARAM_ERROR.getCode(), r.getCode());
        assertTrue(r.getMessage().contains("PUT"));
    }

    @Test
    void businessExceptionKeepsItsOwnCode() {
        Result<Void> r = handler.handleBusiness(
                new BusinessException(ErrorCode.PARAM_ERROR, "会员卡不存在"));

        assertEquals(ErrorCode.PARAM_ERROR.getCode(), r.getCode());
        assertEquals("会员卡不存在", r.getMessage());
    }
}
