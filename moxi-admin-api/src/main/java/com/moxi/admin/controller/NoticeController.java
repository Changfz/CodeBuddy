package com.moxi.admin.controller;

import com.moxi.common.Result;
import com.moxi.message.dto.NoticeRequest;
import com.moxi.message.entity.Notice;
import com.moxi.message.service.NoticeService;
import com.moxi.message.task.ReminderGenerator;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/** 消息管理：手动发消息、查看待发队列、手动触发提醒生成。 */
@RestController
@RequestMapping("/admin/notices")
public class NoticeController {

    private final NoticeService noticeService;
    private final ReminderGenerator reminderGenerator;

    public NoticeController(NoticeService noticeService, ReminderGenerator reminderGenerator) {
        this.noticeService = noticeService;
        this.reminderGenerator = reminderGenerator;
    }

    @PostMapping
    public Result<Notice> send(@RequestBody NoticeRequest request) {
        Notice notice = noticeService.createIfAbsent(request);
        if (notice == null) {
            return Result.fail(400, "同一会员已有同类未发消息");
        }
        return Result.ok(notice);
    }

    /** 待发队列，便于排查「为什么没收到」。 */
    @GetMapping("/pending")
    public Result<List<Notice>> pending(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME)
            java.time.LocalDateTime before,
            @RequestParam(defaultValue = "50") int limit) {
        int size = Math.min(Math.max(limit, 1), 200);
        return Result.ok(noticeService.lambdaQuery()
                .eq(Notice::getSendStatus, 0)
                .le(before != null, Notice::getPlanTime, before)
                .orderByAsc(Notice::getPlanTime)
                .last("LIMIT " + size)
                .list());
    }

    /** 手动触发提醒生成，返回各类新增条数。 */
    @PostMapping("/generate")
    public Result<Map<String, Integer>> generate() {
        int appointments = reminderGenerator.generateAppointmentReminders();
        int cards = reminderGenerator.generateCardExpireReminders();
        return Result.ok(Map.of("appointmentRemind", appointments, "cardExpire", cards));
    }

    /** 立即推送一批，便于联调时不用等定时任务。 */
    @PostMapping("/dispatch")
    public Result<Map<String, Integer>> dispatch(@RequestParam(defaultValue = "100") int batchSize) {
        return Result.ok(Map.of("sent", noticeService.dispatchDue(batchSize)));
    }
}
