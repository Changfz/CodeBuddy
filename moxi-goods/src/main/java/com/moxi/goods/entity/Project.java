package com.moxi.goods.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;

/** 服务项目（单次项目）。 */
@Data
@TableName("prd_project")
public class Project {
    private Long id;
    private Long storeId;
    private String name;
    private String category;
    private BigDecimal price;
    private Integer durationMin;
    private Integer pointsEligible;
    private Integer commissionEligible;
    private Integer status;
    private String remark;
    private Integer deleted;
}
