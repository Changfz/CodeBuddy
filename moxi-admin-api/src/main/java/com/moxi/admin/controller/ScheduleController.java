package com.moxi.admin.controller;

import com.moxi.admin.dto.TherapistView;
import com.moxi.appointment.dto.BatchScheduleRequest;
import com.moxi.appointment.dto.ScheduleRequest;
import com.moxi.appointment.dto.SlotView;
import com.moxi.appointment.entity.Schedule;
import com.moxi.appointment.service.ScheduleService;
import com.moxi.common.Result;
import com.moxi.system.service.SysUserService;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

/** 门店端排班管理。 */
@RestController
@RequestMapping("/admin/schedules")
public class ScheduleController {

    private final ScheduleService scheduleService;
    private final SysUserService sysUserService;

    public ScheduleController(ScheduleService scheduleService, SysUserService sysUserService) {
        this.scheduleService = scheduleService;
        this.sysUserService = sysUserService;
    }

    /** 可排班的技师列表。只返回 id 与姓名，避免把 passwordHash 发给浏览器。 */
    @GetMapping("/therapists")
    public Result<List<TherapistView>> therapists(@RequestParam(defaultValue = "1") Long storeId) {
        return Result.ok(sysUserService.listTherapists(storeId).stream()
                .map(TherapistView::of)
                .toList());
    }

    /** 排班视图：某天的全部班次。 */
    @GetMapping
    public Result<List<Schedule>> byDate(
            @RequestParam(defaultValue = "1") Long storeId,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        return Result.ok(scheduleService.listByDate(storeId, date));
    }

    /** 某技师在区间的班次，用于周视图。 */
    @GetMapping("/therapists/{therapistId}")
    public Result<List<Schedule>> byTherapist(
            @PathVariable Long therapistId,
            @RequestParam(required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate start,
            @RequestParam(required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate end) {
        return Result.ok(scheduleService.listByTherapist(therapistId, start, end));
    }

    @PostMapping
    public Result<Schedule> create(@RequestBody ScheduleRequest request) {
        return Result.ok(scheduleService.create(request));
    }

    /** 按周批量排班，返回实际新增的班次。 */
    @PostMapping("/batch")
    public Result<Map<String, Object>> batch(@RequestBody BatchScheduleRequest request) {
        List<Schedule> created = scheduleService.createBatch(request);
        return Result.ok(Map.of("created", created.size(), "schedules", created));
    }

    @PutMapping("/{id}")
    public Result<Schedule> update(@PathVariable Long id,
                                   @RequestBody ScheduleRequest request) {
        return Result.ok(scheduleService.update(id, request));
    }

    @DeleteMapping("/{id}")
    public Result<Void> delete(@PathVariable Long id) {
        scheduleService.delete(id);
        return Result.ok(null);
    }

    /**
     * 可预约时段：给定日期与项目时长，返回每个技师可选的开始时间。
     * 后台代客预约和小程序选时间共用同一份逻辑。
     */
    @GetMapping("/slots")
    public Result<List<SlotView>> slots(
            @RequestParam(defaultValue = "1") Long storeId,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
            @RequestParam(required = false) Long therapistId,
            @RequestParam(required = false) Long projectId) {
        return Result.ok(scheduleService.availableSlots(storeId, date, therapistId, projectId));
    }
}
