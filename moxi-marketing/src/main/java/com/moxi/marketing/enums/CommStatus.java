package com.moxi.marketing.enums;

/** 提成记录状态。 */
public enum CommStatus {
    UNSETTLED(0, "未结算"),
    SETTLED(1, "已结算"),
    VOIDED(2, "已作废");

    private final int code;
    private final String label;

    CommStatus(int code, String label) {
        this.code = code;
        this.label = label;
    }

    public int getCode() {
        return code;
    }

    public String getLabel() {
        return label;
    }
}
