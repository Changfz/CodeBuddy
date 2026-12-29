package com.moxi.admin.dto;

import com.moxi.appointment.entity.Appointment;

import java.time.LocalDate;
import java.time.LocalTime;

/**
 * 预约看板一行：预约本体 + 会员手机号。
 *
 * <p>看板上只显示 memberId 的话，前台没法确认「这是谁」，而预约单里
 * 又只有 id；一次带出来比前端逐条再查省事，也避免 N+1 请求。
 */
public record AppointmentView(
        Long id,
        String appointNo,
        Long memberId,
        String memberPhone,
        Long projectId,
        String projectName,
        Long therapistId,
        String therapistName,
        LocalDate appointDate,
        LocalTime startTime,
        LocalTime endTime,
        Integer status,
        String source,
        String remark,
        String cancelReason) {

    public static AppointmentView of(Appointment a, String memberPhone) {
        return new AppointmentView(
                a.getId(),
                a.getAppointNo(),
                a.getMemberId(),
                memberPhone,
                a.getProjectId(),
                a.getProjectName(),
                a.getTherapistId(),
                a.getTherapistName(),
                a.getAppointDate(),
                a.getStartTime(),
                a.getEndTime(),
                a.getStatus(),
                a.getSource(),
                a.getRemark(),
                a.getCancelReason());
    }
}
