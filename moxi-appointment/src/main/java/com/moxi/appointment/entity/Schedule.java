package com.moxi.appointment.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDate;
import java.time.LocalTime;

/** 技师排班：一行一个班次，某天没有记录即视为休息。 */
@Data
@TableName("app_schedule")
public class Schedule {
    private Long id;
    private Long storeId;
    /** 技师 sys_user.id。 */
    private Long therapistId;
    private String therapistName;
    private LocalDate scheduleDate;
    private LocalTime startTime;
    private LocalTime endTime;
    private String remark;
}
