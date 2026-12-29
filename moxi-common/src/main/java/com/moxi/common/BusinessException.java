package com.moxi.common;

/**
 * 业务异常：可预期的业务拒绝（余额不足、状态不对等）。
 * 由 GlobalExceptionHandler 转成 {@code Result.fail(code, message)}，不打印堆栈。
 */
public class BusinessException extends RuntimeException {
    private final int code;

    public BusinessException(ErrorCode errorCode) {
        super(errorCode.getMessage());
        this.code = errorCode.getCode();
    }

    public BusinessException(ErrorCode errorCode, String message) {
        super(message);
        this.code = errorCode.getCode();
    }

    public int getCode() {
        return code;
    }
}
