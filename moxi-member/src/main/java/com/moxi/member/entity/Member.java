package com.moxi.member.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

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
    /** 建档时间。只读展示用，插入时留空由库默认值补。 */
    private LocalDateTime createTime;
}
