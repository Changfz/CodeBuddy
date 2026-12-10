package com.moxi.appointment.enums;

/** 预约状态。 */
public enum AppointmentStatus {
    /** 待确认。 */
    PENDING(0),
    /** 已确认。 */
    CONFIRMED(1),
    /** 已到店。 */
    ARRIVED(2),
    /** 已完成。 */
    COMPLETED(3),
    /** 已取消。 */
    CANCELLED(4),
    /** 爽约。 */
    NO_SHOW(5);

    private final int code;

    AppointmentStatus(int code) {
        this.code = code;
    }

    public int getCode() {
        return code;
    }
}
