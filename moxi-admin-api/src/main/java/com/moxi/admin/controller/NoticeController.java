package com.moxi.admin.controller;

import com.moxi.common.Result;
import com.moxi.message.dto.NoticeRequest;
import com.moxi.message.dto.NoticeView;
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

    /**
     * 消息列表：带会员手机号，可按类型、通道、状态、手机号筛。
     * sendStatus 传 -1 表示「未发出」，即待发送与发送失败两种一起看。
     */
    @GetMapping
    public Result<List<NoticeView>> list(
            @RequestParam(required = false) String noticeType,
            @RequestParam(required = false) String channel,
            @RequestParam(required = false) Integer sendStatus,
            @RequestParam(required = false) String phone,
            @RequestParam(defaultValue = "50") int limit,
            @RequestParam(defaultValue = "0") int offset) {
        NoticeView.Query q = new NoticeView.Query();
        q.setNoticeType(trimToNull(noticeType));
        q.setChannel(trimToNull(channel));
        q.setSendStatus(sendStatus);
        q.setPhone(trimToNull(phone));
        q.setLimit(limit);
        q.setOffset(offset);
        return Result.ok(noticeService.listViews(q));
    }

    /** 概览：待发、已发、失败、今日新增、待发按类型分布。 */
    @GetMapping("/stats")
    public Result<NoticeView.Stats> stats() {
        return Result.ok(noticeService.stats());
    }

    /** 把发送失败的消息重新排队，避免一条通道抖动就让消息永久卡在失败态。 */
    @PostMapping("/{id}/requeue")
    public Result<Map<String, Object>> requeue(@PathVariable Long id) {
        if (!noticeService.requeue(id)) {
            return Result.fail(400, "只有发送失败的消息可以重新排队");
        }
        return Result.ok(Map.of("requeued", 1));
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
        int exhausted = reminderGenerator.generateCardExhaustReminders();
        return Result.ok(Map.of(
                "appointmentRemind", appointments,
                "cardExpire", cards,
                "cardExhaust", exhausted));
    }

    /** 立即推送一批，便于联调时不用等定时任务。 */
    @PostMapping("/dispatch")
    public Result<Map<String, Integer>> dispatch(@RequestParam(defaultValue = "100") int batchSize) {
        return Result.ok(Map.of("sent", noticeService.dispatchDue(batchSize)));
    }

    /** 空白串按「没传」处理，避免把空字符串当筛选条件带进 SQL。 */
    private static String trimToNull(String s) {
        if (s == null) {
            return null;
        }
        String t = s.trim();
        return t.isEmpty() ? null : t;
    }
}
