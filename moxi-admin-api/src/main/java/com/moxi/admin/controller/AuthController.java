package com.moxi.admin.controller;

import com.moxi.admin.dto.LoginRequest;
import com.moxi.admin.security.JwtUtil;
import com.moxi.common.ErrorCode;
import com.moxi.common.Result;
import com.moxi.system.entity.SysUser;
import com.moxi.system.service.SysUserService;
import jakarta.validation.Valid;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.AuthenticationException;
import org.springframework.web.bind.annotation.*;

import java.util.HashMap;
import java.util.Map;

/**
 * 后台登录入口：校验账号密码并签发带角色与用户 id 的 JWT。
 */
@RestController
@RequestMapping("/admin/auth")
public class AuthController {
    private static final Logger log = LoggerFactory.getLogger(AuthController.class);

    private final AuthenticationManager authenticationManager;
    private final JwtUtil jwtUtil;
    private final SysUserService userService;

    public AuthController(AuthenticationManager authenticationManager,
                          JwtUtil jwtUtil,
                          SysUserService userService) {
        this.authenticationManager = authenticationManager;
        this.jwtUtil = jwtUtil;
        this.userService = userService;
    }

    @PostMapping("/login")
    public Result<Map<String, String>> login(@Valid @RequestBody LoginRequest request) {
        try {
            authenticationManager.authenticate(
                    new UsernamePasswordAuthenticationToken(request.getUsername(), request.getPassword()));
        } catch (AuthenticationException e) {
            // 账号或密码错误属预期失败，只记账号，不记密码
            log.warn("后台登录失败 username={}", request.getUsername());
            return Result.fail(ErrorCode.UNAUTHORIZED.getCode(), "用户名或密码错误");
        }
        // 认证只保证「账号密码对」，令牌里要带 id 与角色，所以再取一次完整记录
        SysUser user = userService.findByUsername(request.getUsername());
        if (user == null) {
            log.warn("后台登录失败：认证通过但用户记录不存在 username={}", request.getUsername());
            return Result.fail(ErrorCode.UNAUTHORIZED.getCode(), "用户名或密码错误");
        }
        Map<String, String> data = new HashMap<>();
        data.put("token", jwtUtil.generate(user));
        data.put("realName", user.getRealName() == null ? user.getUsername() : user.getRealName());
        data.put("roleCode", user.getRoleCode() == null ? "" : user.getRoleCode());
        log.info("后台登录成功 username={} roleCode={}", user.getUsername(), user.getRoleCode());
        return Result.ok(data);
    }
}
