package com.moxi.appointment.dto;

import lombok.Data;

import java.time.LocalTime;

/** 可预约时段：一个可以下单的开始时间。 */
@Data
public class SlotView {
    private Long therapistId;
    private String therapistName;
    private LocalTime startTime;
    private LocalTime endTime;
    /** 该时段是否已被占（前端置灰用，仍返回便于展示完整时间轴）。 */
    private Boolean available;
    /** 不可约原因：休息 / 已约满 / 不在班次内 / 项目时长超出班次。 */
    private String reason;
}
