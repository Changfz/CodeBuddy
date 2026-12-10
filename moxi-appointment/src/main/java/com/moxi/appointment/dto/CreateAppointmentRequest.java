package com.moxi.appointment.dto;

import lombok.Data;

import java.time.LocalDate;
import java.time.LocalTime;

/** 创建预约请求。 */
@Data
public class CreateAppointmentRequest {
    private Long storeId;
    private Long memberId;
    private Long projectId;
    private Long therapistId;
    private String therapistName;
    private LocalDate appointDate;
    private LocalTime startTime;
    /** 为空则按项目时长自动推算。 */
    private LocalTime endTime;
    private String source;
    private String remark;
}
