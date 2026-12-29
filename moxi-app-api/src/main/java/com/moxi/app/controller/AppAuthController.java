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
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.HashMap;
import java.util.Map;

/**
 * 小程序登录与手机号绑定入口。
 */
@RestController
@RequestMapping("/app/auth")
public class AppAuthController {
    private static final Logger log = LoggerFactory.getLogger(AppAuthController.class);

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
            log.warn("小程序登录失败：微信 code 换取 openid 失败");
            throw new BusinessException(ErrorCode.WECHAT_ERROR);
        }
        Member member = memberService.findByOpenid(openid);
        if (member == null) {
            member = memberService.create(openid);
        }
        String token = jwtUtil.generate(member.getId());
        log.info("小程序登录成功 memberId={}", member.getId());
        Map<String, String> data = new HashMap<>();
        data.put("token", token);
        data.put("memberId", String.valueOf(member.getId()));
        return Result.ok(data);
    }

    /**
     * 绑定手机号（登录后调用）。
     *
     * <p>会员号只从登录态取，不从路径取——以前这里是
     * {@code POST /app/auth/{memberId}/bindPhone}，任何登录用户都能给别人的档案绑号。
     * 现在统一走 {@code /app/member/me/phone}，那边用 {@code @AuthenticationPrincipal}。
     */
    @PostMapping("/bindPhone")
    public Result<Map<String, Object>> bindPhone(@AuthenticationPrincipal Long memberId,
                                                 @Valid @RequestBody BindPhoneRequest request) {
        MemberService.BindResult result = memberService.bindPhoneOrMerge(memberId, request.getPhone());
        Map<String, Object> data = new HashMap<>();
        data.put("memberId", result.member().getId());
        data.put("merged", result.merged());
        return Result.ok(data);
    }
}
