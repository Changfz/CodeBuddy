package com.moxi.goods.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;

/** 项目物料消耗清单：每核销一次服务消耗多少库存。 */
@Data
@TableName("prd_project_material")
public class ProjectMaterial {
    private Long id;
    private Long projectId;
    private Long skuId;
    /** 每次服务消耗数量。 */
    private BigDecimal quantity;
}
