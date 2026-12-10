package com.moxi.app.controller;

import com.moxi.app.client.WeChatClient;
import com.moxi.app.dto.BindPhoneRequest;
import com.moxi.app.dto.WxLoginRequest;
import com.moxi.app.security.AppJwtUtil;
import com.moxi.common.BusinessException;
import com.moxi.common.ErrorCode;
import com.moxi.common.Result;
import com.moxi.member.entity.Member;
import com.moxi.member.service.MemberService;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.*;

import java.util.HashMap;
import java.util.Map;

@RestController
@RequestMapping("/app/auth")
public class AppAuthController {
    private final WeChatClient weChatClient;
    private final MemberService memberService;
    private final AppJwtUtil jwtUtil;

    public AppAuthController(WeChatClient weChatClient, MemberService memberService, AppJwtUtil jwtUtil) {
        this.weChatClient = weChatClient;
        this.memberService = memberService;
        this.jwtUtil = jwtUtil;
    }

    @PostMapping("/login")
    public Result<Map<String, String>> login(@Valid @RequestBody WxLoginRequest request) {
        String openid = weChatClient.getOpenid(request.getCode());
        if (openid == null) {
            throw new BusinessException(ErrorCode.WECHAT_ERROR);
        }
        Member member = memberService.findByOpenid(openid);
        if (member == null) {
            member = memberService.create(openid);
        }
        String token = jwtUtil.generate(member.getId());
        Map<String, String> data = new HashMap<>();
        data.put("token", token);
        data.put("memberId", String.valueOf(member.getId()));
        return Result.ok(data);
    }

    @PostMapping("/{memberId}/bindPhone")
    public Result<Void> bindPhone(@PathVariable Long memberId,
                                  @Valid @RequestBody BindPhoneRequest request) {
        memberService.bindPhone(memberId, request.getPhone());
        return Result.ok(null);
    }
}
