package com.moxi.admin.controller;

import com.moxi.common.Result;
import com.moxi.marketing.dto.CommissionRuleRequest;
import com.moxi.marketing.dto.StaffPerformance;
import com.moxi.marketing.entity.CommissionRecord;
import com.moxi.marketing.entity.CommissionRule;
import com.moxi.marketing.entity.CommissionSettlement;
import com.moxi.marketing.service.CommissionService;
import jakarta.validation.Valid;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.List;

/** 提成规则、业绩统计与结算。 */
@RestController
@RequestMapping("/admin/commission")
public class CommissionController {

    private final CommissionService commissionService;

    public CommissionController(CommissionService commissionService) {
        this.commissionService = commissionService;
    }

    // ---------- 规则 ----------

    @GetMapping("/rules")
    public Result<List<CommissionRule>> rules() {
        return Result.ok(commissionService.listRules());
    }

    @PostMapping("/rules")
    public Result<CommissionRule> createRule(@Valid @RequestBody CommissionRuleRequest request) {
        return Result.ok(commissionService.createRule(request));
    }

    @PutMapping("/rules/{id}")
    public Result<CommissionRule> updateRule(@PathVariable Long id,
                                             @Valid @RequestBody CommissionRuleRequest request) {
        return Result.ok(commissionService.updateRule(id, request));
    }

    /** 停用而非删除：历史提成仍指向该规则，需可追溯。 */
    @DeleteMapping("/rules/{id}")
    public Result<Void> disableRule(@PathVariable Long id) {
        commissionService.disableRule(id);
        return Result.ok(null);
    }

    // ---------- 业绩 ----------

    /** 员工业绩汇总，默认查当月。 */
    @GetMapping("/performance")
    public Result<List<StaffPerformance>> performance(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate start,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate end,
            @RequestParam(required = false) Long storeId) {
        LocalDate from = start == null ? LocalDate.now().withDayOfMonth(1) : start;
        LocalDate to = end == null ? LocalDate.now() : end;
        return Result.ok(commissionService.summarize(from, to, storeId));
    }

    /** 提成明细，可按员工和状态过滤。 */
    @GetMapping("/records")
    public Result<List<CommissionRecord>> records(
            @RequestParam(required = false) Long staffId,
            @RequestParam(required = false) Integer status,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate start,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate end) {
        return Result.ok(commissionService.listRecords(staffId, status, start, end));
    }

    // ---------- 结算 ----------

    @GetMapping("/settlements")
    public Result<List<CommissionSettlement>> settlements(
            @RequestParam(required = false) Long staffId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate start,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate end) {
        return Result.ok(commissionService.listSettlements(staffId, start, end));
    }

    @PostMapping("/settlements")
    public Result<CommissionSettlement> settle(@Valid @RequestBody SettlementRequest request,
                                               Authentication authentication) {
        return Result.ok(commissionService.settle(request.getStaffId(),
                request.getStart(), request.getEnd(), authentication.getName(), request.getRemark()));
    }

    @PostMapping("/settlements/{id}/revoke")
    public Result<CommissionSettlement> unsettle(@PathVariable Long id,
                                                 @RequestBody(required = false) RevokeRequest request,
                                                 Authentication authentication) {
        String reason = request == null || request.getReason() == null ? "" : request.getReason();
        return Result.ok(commissionService.unsettle(id, authentication.getName(), reason));
    }

    @lombok.Data
    public static class SettlementRequest {
        @jakarta.validation.constraints.NotNull(message = "员工不能为空")
        private Long staffId;
        @jakarta.validation.constraints.NotNull(message = "开始日期不能为空")
        private LocalDate start;
        @jakarta.validation.constraints.NotNull(message = "结束日期不能为空")
        private LocalDate end;
        private String remark;
    }

    @lombok.Data
    public static class RevokeRequest {
        private String reason;
    }
}
