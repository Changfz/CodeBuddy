package com.moxi.order.enums;

/** 订单状态。 */
public enum OrderStatus {
    /** 待支付。 */
    UNPAID(0),
    /** 已支付。 */
    PAID(1),
    /** 部分退款。 */
    PARTIAL_REFUNDED(2),
    /** 已全额退款。 */
    REFUNDED(3),
    /** 已取消。 */
    CANCELLED(4);

    private final int code;

    OrderStatus(int code) {
        this.code = code;
    }

    public int getCode() {
        return code;
    }
}
