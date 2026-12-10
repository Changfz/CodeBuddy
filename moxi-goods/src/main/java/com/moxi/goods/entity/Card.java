package com.moxi.goods.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;

/**
 * 卡项：次卡 / 储值卡 / 套餐。
 * cardType 取值见 {@link com.moxi.goods.enums.CardType}。
 */
@Data
@TableName("prd_card")
public class Card {
    private Long id;
    private Long storeId;
    private String name;
    private String cardType;
    private BigDecimal price;
    /** 储值卡到账金额。 */
    private BigDecimal faceValue;
    /** 次卡总次数，0 表示不适用。 */
    private Integer times;
    /** 有效期天数，0 表示永久有效。 */
    private Integer validDays;
    private String rules;
    private Integer pointsEligible;
    private Integer commissionEligible;
    private Integer status;
    private Integer sortNo;
    private Integer deleted;
}
