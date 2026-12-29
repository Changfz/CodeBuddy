package com.moxi.appointment.service;

import com.moxi.appointment.dto.BatchScheduleRequest;
import com.moxi.appointment.dto.ScheduleRequest;
import com.moxi.appointment.dto.SlotView;
import com.moxi.appointment.entity.Schedule;

import java.time.LocalDate;
import java.util.List;

/** 排班服务：班次维护与可预约时段查询。 */
public interface ScheduleService {

    /** 录一个班次，校验技师存在与时间不重叠。 */
    Schedule create(ScheduleRequest request);

    /** 按周批量排班，返回实际写入的班次（已存在的跳过）。 */
    List<Schedule> createBatch(BatchScheduleRequest request);

    /** 修改班次，校验技师存在与时间不重叠（排除自身）。 */
    Schedule update(Long id, ScheduleRequest request);

    /** 删除班次；班次上还有未完成预约时拒绝。 */
    void delete(Long id);

    /** 某天某门店的所有班次。 */
    List<Schedule> listByDate(Long storeId, LocalDate date);

    /** 某技师在日期区间的班次。 */
    List<Schedule> listByTherapist(Long therapistId, LocalDate start, LocalDate end);

    /**
     * 可预约时段：按班次切分时间轴，扣掉已有预约占用的部分。
     * projectId 为空时按 60 分钟估算。
     */
    List<SlotView> availableSlots(Long storeId, LocalDate date, Long therapistId, Long projectId);
}
