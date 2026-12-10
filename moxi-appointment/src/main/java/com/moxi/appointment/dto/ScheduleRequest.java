package com.moxi.appointment.dto;

import lombok.Data;

import java.time.LocalDate;
import java.time.LocalTime;

/** 排班录入请求：一行一个班次。 */
@Data
public class ScheduleRequest {
    private Long storeId;
    private Long therapistId;
    /** 为空则从 sys_user 回填，避免前端传错名字。 */
    private String therapistName;
    private LocalDate scheduleDate;
    private LocalTime startTime;
    private LocalTime endTime;
    private String remark;
}
