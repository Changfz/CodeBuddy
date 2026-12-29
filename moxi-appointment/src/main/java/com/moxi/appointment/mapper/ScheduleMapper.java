package com.moxi.appointment.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.moxi.appointment.entity.Schedule;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.time.LocalDate;
import java.time.LocalTime;

@Mapper
public interface ScheduleMapper extends BaseMapper<Schedule> {

    /**
     * 同一技师同一天是否有重叠班次。排班冲突不报错的话，
     * 可预约时段会算出重复的格子，会员能约到两个技师身上。
     * excludeId 用于改班次时排除自身，新建时传 -1。
     */
    @Select("SELECT COUNT(1) FROM app_schedule "
            + "WHERE therapist_id = #{therapistId} AND schedule_date = #{scheduleDate} "
            + "AND start_time < #{endTime} AND end_time > #{startTime} "
            + "AND id <> #{excludeId}")
    int countOverlap(@Param("therapistId") Long therapistId,
                     @Param("scheduleDate") LocalDate scheduleDate,
                     @Param("startTime") LocalTime startTime,
                     @Param("endTime") LocalTime endTime,
                     @Param("excludeId") Long excludeId);

    /**
     * 同技师同日同开始时间的班次（排除自身），用于改班次时的重复校验。
     */
    @Select("SELECT COUNT(1) FROM app_schedule "
            + "WHERE therapist_id = #{therapistId} AND schedule_date = #{scheduleDate} "
            + "AND start_time = #{startTime} AND id <> #{excludeId}")
    int countSameStart(@Param("therapistId") Long therapistId,
                       @Param("scheduleDate") LocalDate scheduleDate,
                       @Param("startTime") LocalTime startTime,
                       @Param("excludeId") Long excludeId);
}
