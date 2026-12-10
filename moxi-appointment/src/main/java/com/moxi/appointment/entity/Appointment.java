package com.moxi.appointment.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDate;
import java.time.LocalTime;

/** 预约单。 */
@Data
@TableName("app_appointment")
public class Appointment {
    private Long id;
    private String appointNo;
    private Long storeId;
    private Long memberId;
    private Long projectId;
    private String projectName;
    /** 技师 sys_user.id。 */
    private Long therapistId;
    private String therapistName;
    private LocalDate appointDate;
    private LocalTime startTime;
    private LocalTime endTime;
    /** 0 待确认 / 1 已确认 / 2 已到店 / 3 已完成 / 4 已取消 / 5 爽约 */
    private Integer status;
    /** APP / ADMIN / PHONE */
    private String source;
    private String remark;
    private String cancelReason;
    private Integer version;
}
