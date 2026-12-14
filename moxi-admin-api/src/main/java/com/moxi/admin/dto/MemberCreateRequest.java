package com.moxi.admin.dto;

import lombok.Data;

/**
 * 前台替顾客建档时提交的内容。
 *
 * <p>只有手机号是必填的——顾客站在柜台前，店员能拿到的就是手机号。
 * 等级不传就先按「普通会员」建，之后按消费自动升。
 */
@Data
public class MemberCreateRequest {
    private String phone;
    private Long levelId;
}
