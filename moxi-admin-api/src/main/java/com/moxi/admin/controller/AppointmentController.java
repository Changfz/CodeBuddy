package com.moxi.admin.controller;

import com.moxi.admin.dto.AppointmentView;
import com.moxi.admin.dto.ReasonRequest;
import com.moxi.appointment.dto.CreateAppointmentRequest;
import com.moxi.appointment.entity.Appointment;
import com.moxi.appointment.service.AppointmentService;
import com.moxi.common.Result;
import com.moxi.member.entity.Member;
import com.moxi.member.mapper.MemberMapper;
import jakarta.validation.Valid;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/** 门店端预约管理。 */
@RestController
@RequestMapping("/admin/appointments")
public class AppointmentController {

    private final AppointmentService appointmentService;
    private final MemberMapper memberMapper;

    public AppointmentController(AppointmentService appointmentService,
                                 MemberMapper memberMapper) {
        this.appointmentService = appointmentService;
        this.memberMapper = memberMapper;
    }

    /** 预约看板：按日期查当天所有预约，带上会员手机号便于前台认人。 */
    @GetMapping
    public Result<List<AppointmentView>> byDate(
            @RequestParam(defaultValue = "1") Long storeId,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        List<Appointment> list = appointmentService.listByDate(storeId, date);
        Map<Long, String> phones = phones(list);
        return Result.ok(list.stream()
                .map(a -> AppointmentView.of(a, phones.get(a.getMemberId())))
                .toList());
    }

    /**
     * 一次把当天涉及的会员手机号查出来。
     * 逐条查会变成 N+1，一天几十个预约就是几十次往返。
     */
    private Map<Long, String> phones(List<Appointment> list) {
        List<Long> ids = list.stream()
                .map(Appointment::getMemberId)
                .filter(java.util.Objects::nonNull)
                .distinct()
                .toList();
        if (ids.isEmpty()) {
            return Map.of();
        }
        return memberMapper.selectBatchIds(ids).stream()
                .collect(Collectors.toMap(Member::getId,
                        m -> m.getPhone() == null ? "" : m.getPhone(),
                        (a, b) -> a));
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
