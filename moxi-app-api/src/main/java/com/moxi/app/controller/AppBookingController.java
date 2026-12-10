package com.moxi.app.controller;

import com.moxi.appointment.dto.CreateAppointmentRequest;
import com.moxi.appointment.entity.Appointment;
import com.moxi.appointment.entity.Checkout;
import com.moxi.appointment.service.AppointmentService;
import com.moxi.appointment.service.CheckoutService;
import com.moxi.common.BusinessException;
import com.moxi.common.ErrorCode;
import com.moxi.common.Result;
import com.moxi.goods.entity.Project;
import com.moxi.goods.service.ProjectService;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.List;

/** 小程序预约与到店记录。 */
@RestController
@RequestMapping("/app")
public class AppBookingController {

    private final AppointmentService appointmentService;
    private final CheckoutService checkoutService;
    private final ProjectService projectService;

    public AppBookingController(AppointmentService appointmentService,
                                CheckoutService checkoutService,
                                ProjectService projectService) {
        this.appointmentService = appointmentService;
        this.checkoutService = checkoutService;
        this.projectService = projectService;
    }

    /** 可预约项目列表（公开，登录前后都能看）。 */
    @GetMapping("/catalog/projects")
    public Result<List<Project>> projects() {
        return Result.ok(projectService.listEnabled());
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
