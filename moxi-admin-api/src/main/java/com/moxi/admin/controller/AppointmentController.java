package com.moxi.admin.controller;

import com.moxi.admin.dto.ReasonRequest;
import com.moxi.appointment.dto.CreateAppointmentRequest;
import com.moxi.appointment.entity.Appointment;
import com.moxi.appointment.service.AppointmentService;
import com.moxi.common.Result;
import jakarta.validation.Valid;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.List;

/** 门店端预约管理。 */
@RestController
@RequestMapping("/admin/appointments")
public class AppointmentController {

    private final AppointmentService appointmentService;

    public AppointmentController(AppointmentService appointmentService) {
        this.appointmentService = appointmentService;
    }

    /** 排班视图：按日期查当天所有预约。 */
    @GetMapping
    public Result<List<Appointment>> byDate(
            @RequestParam(defaultValue = "1") Long storeId,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        return Result.ok(appointmentService.listByDate(storeId, date));
    }

    /** 电话/到店代客预约。 */
    @PostMapping
    public Result<Appointment> create(@Valid @RequestBody CreateAppointmentRequest request) {
        if (request.getSource() == null) {
            request.setSource("ADMIN");
        }
        return Result.ok(appointmentService.create(request));
    }

    @GetMapping("/{id}")
    public Result<Appointment> detail(@PathVariable Long id) {
        return Result.ok(appointmentService.findById(id));
    }

    @PostMapping("/{id}/confirm")
    public Result<Appointment> confirm(@PathVariable Long id) {
        return Result.ok(appointmentService.confirm(id));
    }

    @PostMapping("/{id}/arrive")
    public Result<Appointment> arrive(@PathVariable Long id) {
        return Result.ok(appointmentService.arrive(id));
    }

    @PostMapping("/{id}/cancel")
    public Result<Appointment> cancel(@PathVariable Long id,
                                      @RequestBody ReasonRequest request) {
        return Result.ok(appointmentService.cancel(id, request.getReason()));
    }

    @PostMapping("/{id}/no-show")
    public Result<Appointment> noShow(@PathVariable Long id) {
        return Result.ok(appointmentService.noShow(id));
    }
}
