package com.moxi.account.enums;

/** 充值单状态。 */
public enum RechargeStatus {
    /** 已完成：金额已充进储值卡。 */
    DONE(1),
    /** 待确认：只登记，钱还没入账。 */
    PENDING(2),
    /** 已作废：不入账，或已回滚。 */
    VOID(3);

    private final int code;

    RechargeStatus(int code) {
        this.code = code;
    }

    public int getCode() {
        return code;
    }
}
