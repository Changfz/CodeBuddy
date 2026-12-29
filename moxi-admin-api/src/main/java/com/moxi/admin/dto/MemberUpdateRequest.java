package com.moxi.admin.dto;

import lombok.Data;

/**
 * 修改会员档案。
 *
 * <p>两个字段都可空：只传一个就只改一个。手机号能改是因为顾客换号很常见
 * （原来那个号注销了），不能改的话这份档案就永远挂着一个打不通的号。
 */
@Data
public class MemberUpdateRequest {
    private String phone;
    private Long levelId;
}
