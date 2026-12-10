package com.moxi.admin.controller;

import com.moxi.admin.dto.ReasonRequest;
import com.moxi.appointment.dto.CheckoutRequest;
import com.moxi.appointment.entity.Checkout;
import com.moxi.appointment.service.CheckoutService;
import com.moxi.common.Result;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/** 到店核销。 */
@RestController
@RequestMapping("/admin/checkout")
public class CheckoutController {

    private final CheckoutService checkoutService;

    public CheckoutController(CheckoutService checkoutService) {
        this.checkoutService = checkoutService;
    }

    /** 核销：扣卡次数 + 扣耗材 + 关闭预约，同一事务内完成。 */
    @PostMapping
    public Result<Checkout> checkout(@RequestBody CheckoutRequest request,
                                     Authentication authentication) {
        if (request.getOperator() == null) {
            request.setOperator(authentication.getName());
        }
        return Result.ok(checkoutService.checkout(request));
    }

    @GetMapping("/{id}")
    public Result<Checkout> detail(@PathVariable Long id) {
        return Result.ok(checkoutService.findById(id));
    }

    @GetMapping("/members/{memberId}")
    public Result<List<Checkout>> byMember(@PathVariable Long memberId) {
        return Result.ok(checkoutService.listByMember(memberId));
    }

    /** 撤销核销（退回次数），需保留原单据审计。 */
    @PostMapping("/{id}/revoke")
    public Result<Checkout> revoke(@PathVariable Long id,
                                   @RequestBody ReasonRequest request,
                                   Authentication authentication) {
        return Result.ok(checkoutService.revoke(id, request.getReason(), authentication.getName()));
    }
}
