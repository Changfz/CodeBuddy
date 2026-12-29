package com.moxi.appointment.dto;

import lombok.Data;

import java.time.LocalDate;
import java.util.List;

/** 批量排班：按周给某个技师排同一时间段，省得一天天点。 */
@Data
public class BatchScheduleRequest {
    private Long storeId;
    private Long therapistId;
    private String therapistName;
    /** 起始日期（含）。 */
    private LocalDate startDate;
    /** 结束日期（含）。 */
    private LocalDate endDate;
    /** 只在这些星期几排班：1=周一 … 7=周日；为空表示每天都排。 */
    private List<Integer> weekdays;
    private java.time.LocalTime startTime;
    private java.time.LocalTime endTime;
    private String remark;
}
