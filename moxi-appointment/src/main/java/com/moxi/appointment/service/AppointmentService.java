package com.moxi.appointment.service;

import com.moxi.appointment.dto.CreateAppointmentRequest;
import com.moxi.appointment.entity.Appointment;

import java.time.LocalDate;
import java.util.List;

/** 预约服务：创建、查询，以及确认/到店/取消/爽约的状态流转。 */
public interface AppointmentService {

    /**
     * 创建预约。会校验技师时间冲突，并按项目时长推算结束时间。
     */
    Appointment create(CreateAppointmentRequest request);

    /** 按 id 查预约，不存在返回 null。 */
    Appointment findById(Long id);

    /** 按日期查预约（店长排班视图）。 */
    List<Appointment> listByDate(Long storeId, LocalDate date);

    /** 会员的预约记录。 */
    List<Appointment> listByMember(Long memberId);

    /** 确认预约。 */
    Appointment confirm(Long id);

    /** 会员到店。 */
    Appointment arrive(Long id);

    /** 取消预约，需给出原因。 */
    Appointment cancel(Long id, String reason);

    /** 标记爽约。 */
    Appointment noShow(Long id);
}
