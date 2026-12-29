package com.moxi.app.controller;

import com.moxi.appointment.dto.CreateAppointmentRequest;
import com.moxi.appointment.dto.SlotView;
import com.moxi.appointment.entity.Appointment;
import com.moxi.appointment.entity.Checkout;
import com.moxi.appointment.service.AppointmentService;
import com.moxi.appointment.service.CheckoutService;
import com.moxi.appointment.service.ScheduleService;
import com.moxi.common.BusinessException;
import com.moxi.common.ErrorCode;
import com.moxi.common.Result;
import com.moxi.goods.entity.Project;
import com.moxi.goods.service.ProjectService;
import com.moxi.system.entity.SysUser;
import com.moxi.system.service.SysUserService;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** 小程序预约与到店记录。 */
@RestController
@RequestMapping("/app")
public class AppBookingController {

    private final AppointmentService appointmentService;
    private final CheckoutService checkoutService;
    private final ProjectService projectService;
    private final ScheduleService scheduleService;
    private final SysUserService sysUserService;

    public AppBookingController(AppointmentService appointmentService,
                                CheckoutService checkoutService,
                                ProjectService projectService,
                                ScheduleService scheduleService,
                                SysUserService sysUserService) {
        this.appointmentService = appointmentService;
        this.checkoutService = checkoutService;
        this.projectService = projectService;
        this.scheduleService = scheduleService;
        this.sysUserService = sysUserService;
    }

    /** 可预约项目列表（公开，登录前后都能看）。 */
    @GetMapping("/catalog/projects")
    public Result<List<Project>> projects() {
        return Result.ok(projectService.listEnabled());
    }

    /**
     * 可预约时段（公开）：会员进选时间页时先拉这个，
     * 只返回能装下整个项目的开始时间。
     */
    @GetMapping("/catalog/slots")
    public Result<List<SlotView>> slots(
            @RequestParam(defaultValue = "1") Long storeId,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
            @RequestParam(required = false) Long therapistId,
            @RequestParam(required = false) Long projectId) {
        return Result.ok(scheduleService.availableSlots(storeId, date, therapistId, projectId));
    }

    /** 可预约的技师（公开）：只列在岗且当天有班的。 */
    @GetMapping("/catalog/therapists")
    public Result<List<Map<String, Object>>> therapists(
            @RequestParam(defaultValue = "1") Long storeId,
            @RequestParam(required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        List<SysUser> all = sysUserService.listTherapists(storeId);
        List<Map<String, Object>> data = new ArrayList<>();
        for (SysUser u : all) {
            // 传了日期就只留在该日有班的技师，免得会员点进一个全是灰格子的技师
            if (date != null && scheduleService.listByTherapist(u.getId(), date, date).isEmpty()) {
                continue;
            }
            data.add(Map.of("id", u.getId(), "name", u.getRealName()));
        }
        return Result.ok(data);
    }

    /** 我的预约，按时间倒序。 */
    @GetMapping("/appointments")
    public Result<List<Appointment>> appointments(@AuthenticationPrincipal Long memberId) {
        return Result.ok(appointmentService.listByMember(memberId));
    }

    /**
     * 发起预约：memberId 一律取 token 里的，不接受前端传，
     * 避免替别人预约或伪造身份。
     */
    @PostMapping("/appointments")
    public Result<Appointment> create(@AuthenticationPrincipal Long memberId,
                                      @RequestBody CreateAppointmentRequest request) {
        request.setMemberId(memberId);
        request.setSource("APP");
        if (request.getProjectId() == null) {
            throw new BusinessException(ErrorCode.PARAM_ERROR, "请选择项目");
        }
        if (request.getAppointDate() == null || request.getStartTime() == null) {
            throw new BusinessException(ErrorCode.PARAM_ERROR, "请选择预约时间");
        }
        if (request.getAppointDate().isBefore(LocalDate.now())) {
            throw new BusinessException(ErrorCode.PARAM_ERROR, "不能预约过去的日期");
        }
        return Result.ok(appointmentService.create(request));
    }

    /** 取消自己的预约。 */
    @PostMapping("/appointments/{id}/cancel")
    public Result<Appointment> cancel(@AuthenticationPrincipal Long memberId,
                                      @PathVariable Long id,
                                      @RequestBody(required = false) CancelRequest request) {
        Appointment appointment = appointmentService.findById(id);
        if (appointment == null || !memberId.equals(appointment.getMemberId())) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "预约不存在");
        }
        String reason = request == null || request.getReason() == null
                ? "会员自助取消" : request.getReason();
        return Result.ok(appointmentService.cancel(id, reason));
    }

    /** 我的到店消费记录（核销单）。 */
    @GetMapping("/checkouts")
    public Result<List<Checkout>> checkouts(@AuthenticationPrincipal Long memberId) {
        return Result.ok(checkoutService.listByMember(memberId));
    }

    @lombok.Data
    public static class CancelRequest {
        private String reason;
    }
}
