package com.moxi.admin.controller;

import com.moxi.account.entity.PointsLog;
import com.moxi.account.service.PointsService;
import com.moxi.common.BusinessException;
import com.moxi.common.ErrorCode;
import com.moxi.common.Result;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 会员积分：流水、人工调整、概览。
 *
 * <p>消费送分由订单支付时自动写，这里只负责查看与人工修正。
 */
@RestController
@RequestMapping("/admin")
public class PointsController {

    private final PointsService pointsService;

    public PointsController(PointsService pointsService) {
        this.pointsService = pointsService;
    }

    /** 概览：会员数 / 积分总量 / 本月发放。 */
    @GetMapping("/points/stats")
    public Result<Map<String, Object>> stats() {
        PointsService.PointsStats s = pointsService.stats(null);
        Map<String, Object> out = new HashMap<>();
        out.put("memberCount", s.getMemberCount());
        out.put("totalPoints", s.getTotalPoints());
        out.put("monthGain", s.getMonthGain());
        return Result.ok(out);
    }

    /** 某会员的积分流水，倒序。 */
    @GetMapping("/points/{memberId}/logs")
    public Result<List<PointsLog>> logs(@PathVariable Long memberId,
                                        @RequestParam(defaultValue = "50") int limit) {
        return Result.ok(pointsService.listByMember(memberId, limit));
    }

    /** 某会员当前积分。 */
    @GetMapping("/points/{memberId}")
    public Result<Map<String, Object>> points(@PathVariable Long memberId) {
        Map<String, Object> out = new HashMap<>();
        out.put("memberId", memberId);
        out.put("points", pointsService.pointsOf(memberId));
        return Result.ok(out);
    }

    /** 人工调整：正数加、负数减，扣成负数会被拒。 */
    @PostMapping("/points/{memberId}/adjust")
    public Result<PointsLog> adjust(@PathVariable Long memberId,
                                    @RequestBody AdjustRequest request,
                                    Authentication authentication) {
        if (request.getDelta() == null) {
            throw new BusinessException(ErrorCode.PARAM_ERROR, "请填写调整分数");
        }
        if (request.getRemark() == null || request.getRemark().isBlank()) {
            throw new BusinessException(ErrorCode.PARAM_ERROR, "人工调整积分必须写原因");
        }
        String operator = authentication == null ? "system" : authentication.getName();
        return Result.ok(pointsService.adjust(memberId, request.getDelta(),
                request.getRemark().trim(), operator));
    }

    /** 人工调整入参。 */
    @lombok.Data
    public static class AdjustRequest {
        private Integer delta;
        private String remark;
    }
}
