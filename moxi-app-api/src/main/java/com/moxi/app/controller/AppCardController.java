package com.moxi.app.controller;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.moxi.account.entity.AccTransaction;
import com.moxi.account.entity.MemberCard;
import com.moxi.account.mapper.AccTransactionMapper;
import com.moxi.account.service.MemberCardService;
import com.moxi.common.Result;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/** 小程序卡包与消费记录。 */
@RestController
@RequestMapping("/app")
public class AppCardController {

    private final MemberCardService memberCardService;
    private final AccTransactionMapper transactionMapper;

    public AppCardController(MemberCardService memberCardService,
                             AccTransactionMapper transactionMapper) {
        this.memberCardService = memberCardService;
        this.transactionMapper = transactionMapper;
    }

    /** 我的卡包。status 不传返回全部（含已用完/过期，便于前端灰显）。 */
    @GetMapping("/cards")
    public Result<List<MemberCard>> cards(@AuthenticationPrincipal Long memberId,
                                          @RequestParam(required = false) Integer status) {
        return Result.ok(memberCardService.listByMember(memberId, status));
    }

    /** 卡详情，校验归属防止越权查看他人卡。 */
    @GetMapping("/cards/{id}")
    public Result<MemberCard> cardDetail(@AuthenticationPrincipal Long memberId,
                                         @PathVariable Long id) {
        MemberCard card = memberCardService.findById(id);
        if (card == null || !memberId.equals(card.getMemberId())) {
            return Result.fail(404, "卡不存在");
        }
        return Result.ok(card);
    }

    /** 消费记录：卡内扣次、余额消费、充值、退款都在这里。 */
    @GetMapping("/transactions")
    public Result<List<AccTransaction>> transactions(@AuthenticationPrincipal Long memberId,
                                                     @RequestParam(required = false) Long memberCardId,
                                                     @RequestParam(defaultValue = "50") int limit) {
        int size = Math.min(Math.max(limit, 1), 200);
        LambdaQueryWrapper<AccTransaction> wrapper = new LambdaQueryWrapper<AccTransaction>()
                .eq(AccTransaction::getMemberId, memberId);
        if (memberCardId != null) {
            wrapper.eq(AccTransaction::getMemberCardId, memberCardId);
        }
        wrapper.orderByDesc(AccTransaction::getId).last("LIMIT " + size);
        return Result.ok(transactionMapper.selectList(wrapper));
    }
}
