package com.moxi.system.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

/**
 * 角色字典。目前只做「有哪些角色可选」的展示，权限控制仍走 sys_user.role_code。
 */
@Data
@TableName("sys_role")
public class SysRole {
    private Long id;
    private String roleCode;
    private String roleName;
    private Integer deleted;
}
