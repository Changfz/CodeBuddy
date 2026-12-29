package com.moxi.app.controller;

import com.moxi.common.Result;
import com.moxi.message.entity.Notice;
import com.moxi.message.service.NoticeService;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/** 小程序消息中心。 */
@RestController
@RequestMapping("/app/notices")
public class AppNoticeController {

    private final NoticeService noticeService;

    public AppNoticeController(NoticeService noticeService) {
        this.noticeService = noticeService;
    }

    @GetMapping
    public Result<List<Notice>> list(@AuthenticationPrincipal Long memberId,
                                     @RequestParam(defaultValue = "30") int limit) {
        return Result.ok(noticeService.listByMember(memberId, limit));
    }

    /** 未读数，用于首页红点。 */
    @GetMapping("/unread-count")
    public Result<Map<String, Integer>> unread(@AuthenticationPrincipal Long memberId) {
        return Result.ok(Map.of("count", noticeService.countUnread(memberId)));
    }

    /** 标记已读，只能改自己的消息。 */
    @PostMapping("/{id}/read")
    public Result<Map<String, Boolean>> read(@AuthenticationPrincipal Long memberId,
                                             @PathVariable Long id) {
        return Result.ok(Map.of("updated", noticeService.markRead(id, memberId)));
    }
}
