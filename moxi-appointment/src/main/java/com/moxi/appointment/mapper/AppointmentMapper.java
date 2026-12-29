package com.moxi.appointment.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.moxi.appointment.entity.Appointment;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

@Mapper
public interface AppointmentMapper extends BaseMapper<Appointment> {

    /**
     * 技师同一时间段是否已有占用（排除已取消/爽约）。
     * 用于下单前冲突校验。
     */
    @Select("SELECT COUNT(1) FROM app_appointment "
            + "WHERE therapist_id = #{therapistId} AND appoint_date = #{appointDate} "
            + "AND status IN (0, 1, 2) "
            + "AND start_time < #{endTime} AND end_time > #{startTime}")
    int countConflict(@Param("therapistId") Long therapistId,
                      @Param("appointDate") java.time.LocalDate appointDate,
                      @Param("startTime") java.time.LocalTime startTime,
                      @Param("endTime") java.time.LocalTime endTime);

    /** 条件状态流转，影响行数为 0 表示状态已变更（并发或重复操作）。 */
    @Update("UPDATE app_appointment SET status = #{toStatus}, version = version + 1, "
            + "update_time = CURRENT_TIMESTAMP "
            + "WHERE id = #{id} AND status = #{fromStatus}")
    int transit(@Param("id") Long id,
                @Param("fromStatus") int fromStatus,
                @Param("toStatus") int toStatus);
}
