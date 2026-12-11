package com.moxi.admin.dto;

import com.moxi.system.entity.SysRole;
import com.moxi.system.entity.SysUser;

/**
 * 员工账号的对外视图：把 passwordHash 挡在服务端。
 *
 * <p>直接返回 SysUser 会把哈希一起吐给浏览器，这里只留页面要用的字段。
 */
public record StaffView(Long id,
                        String username,
                        String realName,
                        String roleCode,
                        String roleName,
                        Integer status,
                        boolean builtin) {

    public static StaffView of(SysUser user, String roleName) {
        return new StaffView(user.getId(),
                user.getUsername(),
                user.getRealName(),
                user.getRoleCode(),
                roleName,
                user.getStatus(),
                "admin".equals(user.getUsername()));
    }

    public static String roleNameOf(SysRole role) {
        return role == null ? null : role.getRoleName();
    }
}
