package com.moxi.admin.controller;

import com.moxi.account.entity.MemberCard;
import com.moxi.account.service.MemberCardService;
import com.moxi.common.Result;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.util.List;

/** 会员卡管理：开卡、充值、查流水。 */
@RestController
@RequestMapping("/admin/member-cards")
public class MemberCardController {

    private final MemberCardService memberCardService;

    public MemberCardController(MemberCardService memberCardService) {
        this.memberCardService = memberCardService;
    }

    @GetMapping("/members/{memberId}")
    public Result<List<MemberCard>> byMember(@PathVariable Long memberId,
                                             @RequestParam(required = false) Integer status) {
        return Result.ok(memberCardService.listByMember(memberId, status));
    }

    @GetMapping("/{id}")
    public Result<MemberCard> detail(@PathVariable Long id) {
        return Result.ok(memberCardService.findById(id));
    }

    /** 开卡（通常与 CARD 类型订单一起完成）。 */
    @PostMapping("/members/{memberId}/open")
    public Result<MemberCard> open(@PathVariable Long memberId,
                                   @RequestParam Long cardId,
                                   @RequestParam(required = false) Long orderId,
                                   @RequestParam BigDecimal paidAmount) {
        return Result.ok(memberCardService.openCard(memberId, cardId, orderId, paidAmount));
    }

    /** 储值充值。 */
    @PostMapping("/{id}/deposit")
    public Result<MemberCard> deposit(@PathVariable Long id,
                                      @RequestParam BigDecimal amount,
                                      @RequestParam(required = false) String remark,
                                      Authentication authentication) {
        return Result.ok(memberCardService.deposit(id, amount, null,
                authentication.getName(), remark));
    }

    /** 余额消费。 */
    @PostMapping("/{id}/consume")
    public Result<MemberCard> consume(@PathVariable Long id,
                                      @RequestParam BigDecimal amount,
                                      @RequestParam(required = false) String bizNo,
                                      Authentication authentication) {
        return Result.ok(memberCardService.consumeBalance(id, amount, bizNo,
                authentication.getName()));
    }
}
