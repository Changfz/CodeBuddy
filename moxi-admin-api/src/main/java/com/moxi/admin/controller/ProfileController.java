package com.moxi.admin.controller;

import com.moxi.common.Result;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.HashMap;
import java.util.Map;

@RestController
@RequestMapping("/admin/profile")
public class ProfileController {
    /** 受保护接口：验证 JWT 过滤器能把当前登录用户注入 SecurityContext。 */
    @GetMapping("/me")
    public Result<Map<String, String>> me(Authentication authentication) {
        Map<String, String> data = new HashMap<>();
        data.put("username", authentication.getName());
        return Result.ok(data);
    }
}
