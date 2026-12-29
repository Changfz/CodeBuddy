package com.moxi.common;

import lombok.Data;

import java.io.Serializable;

/**
 * 统一响应体：{@code code=0} 表示成功，非 0 为错误码（见 {@link ErrorCode}）。
 * 前端只看 code 判断成败，message 用于直接展示，data 为业务数据。
 */
@Data
public class Result<T> implements Serializable {
    private int code;
    private String message;
    private T data;

    /** 成功响应，data 可为 null。 */
    public static <T> Result<T> ok(T data) {
        Result<T> r = new Result<>();
        r.setCode(0);
        r.setMessage("success");
        r.setData(data);
        return r;
    }

    /** 失败响应：code 取 {@link ErrorCode} 或业务约定的错误码。 */
    public static <T> Result<T> fail(int code, String message) {
        Result<T> r = new Result<>();
        r.setCode(code);
        r.setMessage(message);
        return r;
    }
}
