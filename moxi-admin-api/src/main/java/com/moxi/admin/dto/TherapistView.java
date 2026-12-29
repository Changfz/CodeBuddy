package com.moxi.admin.dto;

import com.moxi.system.entity.SysUser;

/**
 * 排班页用的技师选项：只暴露 id 与姓名。
 * 直接返回 SysUser 会把 passwordHash 一起吐给浏览器，必须收窄。
 */
public record TherapistView(Long id, String name) {

    public static TherapistView of(SysUser user) {
        return new TherapistView(user.getId(), user.getRealName());
    }
}
