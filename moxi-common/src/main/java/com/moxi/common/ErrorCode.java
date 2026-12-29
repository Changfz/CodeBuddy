package com.moxi.common;

/**
 * 错误码：401/403/400/404/500 沿用 HTTP 语义，1000 以上为业务错误。
 */
public enum ErrorCode {
    UNAUTHORIZED(401, "未登录或登录已过期"),
    FORBIDDEN(403, "无权限"),
    PARAM_ERROR(400, "参数错误"),
    NOT_FOUND(404, "资源不存在"),
    PHONE_EXISTS(1001, "手机号已绑定其他会员"),
    WECHAT_ERROR(1002, "微信登录失败"),
    INTERNAL(500, "系统错误");

    private final int code;
    private final String message;

    ErrorCode(int code, String message) {
        this.code = code;
        this.message = message;
    }

    public int getCode() {
        return code;
    }

    public String getMessage() {
        return message;
    }
}
