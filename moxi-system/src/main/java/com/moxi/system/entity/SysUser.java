package com.moxi.system.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

@Data
@TableName("sys_user")
public class SysUser {
    private Long id;
    private Long storeId;
    private String username;
    private String passwordHash;
    private String realName;
    private String roleCode;
    private Integer status;
    private Integer deleted;
}
