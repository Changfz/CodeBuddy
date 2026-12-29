package com.moxi.goods.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;

/** 商品 SKU（艾条、泡脚包等物料与周边）。 */
@Data
@TableName("goods_sku")
public class Sku {
    private Long id;
    private Long spuId;
    private String skuName;
    private String barcode;
    private String spec;
    private BigDecimal price;
    private BigDecimal costPrice;
    /** 库存预警值。 */
    private Integer warnStock;
    private Integer status;
    /** 1 已删除 / 0 正常。删掉的规格不能出现在选单和目录里。 */
    private Integer deleted;
}
