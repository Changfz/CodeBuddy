package com.moxi.system.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

/**
 * 角色与权限码的对应关系。
 *
 * <p>表建了很久但一直是空的：权限原先硬编码在 SecurityConfig 里。现在有了维护页，
 * 这一张表就是权限的唯一来源，SecurityConfig 只负责把请求路径映射到权限码。
 */
@Data
@TableName("sys_role_permission")
public class SysRolePermission {
    private Long id;
    private Long roleId;
    /** 权限码，形如 {@code cashier.operate}，取值见 PermissionCatalog。 */
    private String permission;
}
