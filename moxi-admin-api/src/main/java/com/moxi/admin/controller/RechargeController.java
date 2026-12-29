package com.moxi.admin.controller;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.moxi.account.entity.Recharge;
import com.moxi.account.entity.RechargeRule;
import com.moxi.account.enums.RechargeStatus;
import com.moxi.account.service.RechargeRuleService;
import com.moxi.account.service.RechargeService;
import com.moxi.common.BusinessException;
import com.moxi.common.ErrorCode;
import com.moxi.common.Result;
import com.moxi.member.entity.Member;
import com.moxi.member.mapper.MemberMapper;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 充值中心：规则维护 + 充值记录。
 *
 * <p>规则单独维护（改规则不动历史单），记录负责入账。
 * 充值单按手机号找人：收银员手里只有顾客手机号，没有会员 ID。
 */
@RestController
@RequestMapping("/admin")
public class RechargeController {

    private final RechargeService rechargeService;
    private final RechargeRuleService rechargeRuleService;
    private final MemberMapper memberMapper;

    public RechargeController(RechargeService rechargeService,
                              RechargeRuleService rechargeRuleService,
                              MemberMapper memberMapper) {
        this.rechargeService = rechargeService;
        this.rechargeRuleService = rechargeRuleService;
        this.memberMapper = memberMapper;
    }

    // ---------- 规则 ----------

    /** 规则列表，按充值门槛升序。status 传 1 只看启用中的。 */
    @GetMapping("/recharge-rules")
    public Result<List<RechargeRule>> rules(@RequestParam(required = false) Integer status) {
        return Result.ok(rechargeRuleService.list(status));
    }

    /** 规则概览：总数 / 启用数 / 最高赠送档。 */
    @GetMapping("/recharge-rules/stats")
    public Result<Map<String, Object>> ruleStats() {
        RechargeRuleService.RuleStats s = rechargeRuleService.stats(null);
        Map<String, Object> out = new HashMap<>();
        out.put("total", s.getTotal());
        out.put("active", s.getActive());
        out.put("topGift", s.getTopGift());
        out.put("topThreshold", s.getTopThreshold());
        return Result.ok(out);
    }

    /** 试算：给金额返回命中的赠送金额，供录入时实时提示。 */
    @GetMapping("/recharge-rules/match")
    public Result<Map<String, Object>> match(@RequestParam BigDecimal amount) {
        RechargeRule rule = rechargeRuleService.matchByAmount(null, amount);
        Map<String, Object> out = new HashMap<>();
        out.put("matched", rule != null);
        out.put("ruleId", rule == null ? null : rule.getId());
        out.put("giftAmount", rule == null ? BigDecimal.ZERO : rule.getGiftAmount());
        return Result.ok(out);
    }

    @PostMapping("/recharge-rules")
    public Result<RechargeRule> createRule(@RequestBody RechargeRule rule) {
        rule.setId(null);
        return Result.ok(rechargeRuleService.create(rule));
    }

    @PutMapping("/recharge-rules/{id}")
    public Result<RechargeRule> updateRule(@PathVariable Long id, @RequestBody RechargeRule rule) {
        return Result.ok(rechargeRuleService.update(id, rule));
    }

    @DeleteMapping("/recharge-rules/{id}")
    public Result<Void> deleteRule(@PathVariable Long id) {
        rechargeRuleService.delete(id);
        return Result.ok(null);
    }

    /** 启停。 */
    @PutMapping("/recharge-rules/{id}/status")
    public Result<RechargeRule> setRuleStatus(@PathVariable Long id,
                                              @RequestParam Integer status) {
        return Result.ok(rechargeRuleService.setStatus(id, status));
    }

    // ---------- 充值记录 ----------

    /** 概览：本月充值总额 / 笔数 / 赠送金额 / 未消耗余额。 */
    @GetMapping("/recharges/stats")
    public Result<Map<String, Object>> stats(
            @RequestParam(required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate month) {
        RechargeService.RechargeStats s = rechargeService.stats(month);
        Map<String, Object> out = new HashMap<>();
        out.put("monthAmount", s.getMonthAmount());
        out.put("monthCount", s.getMonthCount());
        out.put("scanCount", s.getScanCount());
        out.put("manualCount", s.getManualCount());
        out.put("monthGift", s.getMonthGift());
        out.put("unconsumed", s.getUnconsumed());
        return Result.ok(out);
    }

    /**
     * 充值记录列表。
     * status 传中文（已完成/待确认/已作废）或数字都认，前端筛选框给的是中文。
     */
    @GetMapping("/recharges")
    public Result<List<Recharge>> list(
            @RequestParam(required = false) String phone,
            @RequestParam(required = false) String payMethod,
            @RequestParam(required = false) String status,
            @RequestParam(required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return Result.ok(rechargeService.list(phone, payMethod, parseStatus(status), from, to));
    }

    @GetMapping("/recharges/{id}")
    public Result<Recharge> detail(@PathVariable Long id) {
        return Result.ok(rechargeService.findById(id));
    }

    /**
     * 手动添加充值。
     * 只给手机号：会员档案是充值的前提（余额要挂在会员的储值卡上）。
     */
    @PostMapping("/recharges")
    public Result<Recharge> create(@RequestBody CreateRechargeRequest request,
                                   Authentication authentication) {
        if (request.getPhone() == null || request.getPhone().isBlank()) {
            throw new BusinessException(ErrorCode.PARAM_ERROR, "客户手机号不能为空");
        }
        Member member = memberMapper.selectOne(new LambdaQueryWrapper<Member>()
                .eq(Member::getPhone, request.getPhone().trim())
                .last("limit 1"));
        if (member == null) {
            throw new BusinessException(ErrorCode.NOT_FOUND,
                    "手机号 " + request.getPhone().trim() + " 还没有会员档案，请先在会员页建档");
        }
        return Result.ok(rechargeService.create(member.getId(), member.getPhone(),
                request.getAmount(), request.getGiftAmount(), request.getPayMethod(),
                parseStatus(request.getStatus()), request.getRemark(),
                authentication.getName()));
    }

    /** 确认待确认的充值单。 */
    @PostMapping("/recharges/{id}/confirm")
    public Result<Recharge> confirm(@PathVariable Long id,
                                    @RequestParam(required = false) Long memberCardId,
                                    Authentication authentication) {
        return Result.ok(rechargeService.confirm(id, memberCardId, authentication.getName()));
    }

    /** 作废。已完成的需要冲回卡余额。 */
    @PostMapping("/recharges/{id}/void")
    public Result<Recharge> voidRecharge(@PathVariable Long id,
                                         @RequestBody(required = false) ReasonRequest request,
                                         Authentication authentication) {
        String reason = request == null ? null : request.getReason();
        return Result.ok(rechargeService.voidRecharge(id, authentication.getName(), reason));
    }

    /** 中文与数字都认；无法识别时返回 null（等于不筛）。 */
    private static Integer parseStatus(String status) {
        if (status == null || status.isBlank() || "all".equalsIgnoreCase(status.trim())) {
            return null;
        }
        String s = status.trim();
        switch (s) {
            case "已完成", "done":
                return RechargeStatus.DONE.getCode();
            case "待确认", "pending":
                return RechargeStatus.PENDING.getCode();
            case "已作废", "void":
                return RechargeStatus.VOID.getCode();
            default:
                break;
        }
        try {
            return Integer.parseInt(s);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /** 新建充值单入参。 */
    @lombok.Data
    public static class CreateRechargeRequest {
        private String phone;
        private BigDecimal amount;
        /** 为空时按启用规则自动算。 */
        private BigDecimal giftAmount;
        private String payMethod;
        /** 已完成 / 待确认，默认已完成。 */
        private String status;
        private String remark;
    }

    /** 需要说明理由的操作。 */
    @lombok.Data
    public static class ReasonRequest {
        private String reason;
    }
}
