package com.moxi.app.controller;

import com.moxi.common.BusinessException;
import com.moxi.common.ErrorCode;
import com.moxi.common.Result;
import com.moxi.member.entity.Member;
import com.moxi.member.service.MemberService;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.LinkedHashMap;
import java.util.Map;

/** 小程序会员资料。 */
@RestController
@RequestMapping("/app/member")
public class AppMemberController {

    private final MemberService memberService;

    public AppMemberController(MemberService memberService) {
        this.memberService = memberService;
    }

    /** 我的资料：只回必要字段，openid 属内部标识不外泄。 */
    @GetMapping("/me")
    public Result<Map<String, Object>> me(@AuthenticationPrincipal Long memberId) {
        Member member = memberService.findById(memberId);
        if (member == null) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "会员不存在");
        }
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("id", member.getId());
        data.put("phone", member.getPhone());
        data.put("points", member.getPoints());
        data.put("balance", member.getBalance());
        data.put("levelId", member.getLevelId());
        return Result.ok(data);
    }

    /** 绑定手机号（微信授权后回填）。 */
    @PostMapping("/me/phone")
    public Result<Map<String, Object>> bindPhone(@AuthenticationPrincipal Long memberId,
                                                 @RequestBody Map<String, String> body) {
        String phone = body.get("phone");
        if (phone == null || !phone.matches("1[3-9]\\d{9}")) {
            throw new BusinessException(ErrorCode.PARAM_ERROR, "手机号格式不正确");
        }
        MemberService.BindResult result = memberService.bindPhoneOrMerge(memberId, phone);
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("memberId", result.member().getId());
        // merged 为真：这个号原先被柜台建档占着，卡已经找回来了
        data.put("merged", result.merged());
        return Result.ok(data);
    }
}
