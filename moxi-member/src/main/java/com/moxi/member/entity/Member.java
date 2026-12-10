package com.moxi.member.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;

@Data
@TableName("mbr_member")
public class Member {
    private Long id;
    private Long storeId;
    private String openid;
    private String unionid;
    private String phone;
    private Long levelId;
    private Integer points;
    private BigDecimal balance;
    private Long inviteBy;
    private Integer version;
}
