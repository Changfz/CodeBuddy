package com.moxi.account.enums;

/** 会员卡状态。 */
public enum MemberCardStatus {
    /** 生效中。 */
    ACTIVE(1),
    /** 次数/余额已用完。 */
    USED_UP(2),
    /** 已过期。 */
    EXPIRED(3),
    /** 已退款。 */
    REFUNDED(4);

    private final int code;

    MemberCardStatus(int code) {
        this.code = code;
    }

    public int getCode() {
        return code;
    }
}
