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
    /** 头像图片相对路径（相对 moxi.upload.dir），空表示用姓名首字。 */
    private String avatarPath;
    private Integer deleted;
}
