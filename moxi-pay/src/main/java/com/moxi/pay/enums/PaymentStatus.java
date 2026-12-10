package com.moxi.pay.enums;

/** 支付单状态。 */
public enum PaymentStatus {
    /** 待支付。 */
    PENDING(0),
    /** 支付成功。 */
    SUCCESS(1),
    /** 支付失败。 */
    FAILED(2),
    /** 已退款。 */
    REFUNDED(3);

    private final int code;

    PaymentStatus(int code) {
        this.code = code;
    }

    public int getCode() {
        return code;
    }
}
