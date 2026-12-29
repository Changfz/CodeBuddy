package com.moxi.admin.controller;

import com.moxi.common.BusinessException;
import com.moxi.common.ErrorCode;
import com.moxi.common.Result;
import com.moxi.system.entity.SysUser;
import com.moxi.system.service.SysUserService;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.time.Duration;
import java.util.HashMap;
import java.util.Map;

/**
 * 当前登录人的个人资料与头像维护。
 */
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
            data.put("avatarVersion", user.getAvatarPath());
        }
        return Result.ok(data);
    }

    /**
     * 换自己的头像。
     *
     * <p>只认登录人，不接受前端传 userId：否则任何人改一下请求就能换掉别人的头像。
     */
    @PostMapping("/avatar")
    public Result<Map<String, String>> uploadAvatar(Authentication authentication,
                                                    @RequestParam("file") MultipartFile file) {
        SysUser user = requireSelf(authentication);
        SysUser saved = sysUserService.saveAvatar(user.getId(), file);
        Map<String, String> data = new HashMap<>();
        // 带上版本号，前端据此判断图片是否换过，避免一直显示旧图
        data.put("avatarVersion", saved.getAvatarPath());
        return Result.ok(data);
    }

    /**
     * 当前登录人的头像图片本身。
     *
     * <p>不做成静态资源直接暴露：头像挂在公开路径上，谁拿到链接都能按员工 id 猜。
     * 页面带 JWT 取，用 blob 显示。
     */
    @GetMapping("/avatar")
    public ResponseEntity<byte[]> avatar(Authentication authentication) {
        SysUser user = requireSelf(authentication);
        SysUserService.AvatarImage image = sysUserService.readAvatar(user.getId());
        if (image == null) {
            return ResponseEntity.notFound().build();
        }
        return ResponseEntity.ok()
                // 类型跟着实际文件走：允许传 JPG/WEBP，写死 PNG 会让浏览器解码失败
                .contentType(MediaType.parseMediaType(image.contentType()))
                // 头像换了路径会变（文件名带时间戳），缓存一分钟足够，不用 no-store
                .cacheControl(CacheControl.maxAge(Duration.ofMinutes(1)))
                .body(image.bytes());
    }

    private SysUser requireSelf(Authentication authentication) {
        SysUser user = sysUserService.findByUsername(authentication.getName());
        if (user == null) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "账号不存在");
        }
        return user;
    }
}
