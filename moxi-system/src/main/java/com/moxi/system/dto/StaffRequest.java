package com.moxi.system.dto;

import lombok.Data;

/**
 * 员工账号的新增/修改请求。
 *
 * <p>不直接用 {@code SysUser} 收参数：那样前端得传 passwordHash，
 * 等于把「密码怎么存」这件事漏给浏览器。这里只收明文密码，
 * 由服务端加密后落到 password_hash。
 */
@Data
public class StaffRequest {
    private Long storeId;
    private String username;
    private String realName;
    private String roleCode;
    /** 明文密码；修改时留空表示不改密码。 */
    private String password;
    private Integer status;
}
