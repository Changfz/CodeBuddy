package com.moxi.account.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;

/** 会员等级。 */
@Data
@TableName("mbr_level")
public class MemberLevel {
    private Long id;
    private Long storeId;
    private String name;
    private Integer levelNo;
    /** 累计消费门槛。 */
    private BigDecimal upgradeAmount;
    /** 折扣率，1.00 为不打折。 */
    private BigDecimal discountRate;
    /** 积分倍率。 */
    private BigDecimal pointsRate;
    private Integer status;
}
