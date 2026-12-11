package com.moxi.admin.controller;

import com.moxi.common.Result;
import com.moxi.system.entity.SysUser;
import com.moxi.system.service.SysUserService;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.HashMap;
import java.util.Map;

@RestController
@RequestMapping("/admin/profile")
public class ProfileController {

    private final SysUserService sysUserService;

    public ProfileController(SysUserService sysUserService) {
        this.sysUserService = sysUserService;
    }

    /**
     * 当前登录人。
     *
     * <p>页面靠 roleCode 决定显示哪些菜单，所以这里必须回真实角色而不是令牌里的旧值：
     * 店长把某人从技师提成收银员后，那人刷新页面就该看到新菜单。
     */
    @GetMapping("/me")
    public Result<Map<String, String>> me(Authentication authentication) {
        Map<String, String> data = new HashMap<>();
        data.put("username", authentication.getName());
        SysUser user = sysUserService.findByUsername(authentication.getName());
        if (user != null) {
            data.put("realName", user.getRealName());
            data.put("roleCode", user.getRoleCode());
        }
        return Result.ok(data);
    }
}
