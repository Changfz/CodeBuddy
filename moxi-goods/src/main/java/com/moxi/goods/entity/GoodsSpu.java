package com.moxi.goods.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

/**
 * 商品 SPU：一个商品名下的若干规格。
 *
 * <p>此前只有 {@link Sku}，商城页拿不到主图与副标题——同一个商品的不同规格
 * 在列表里会重复成多张卡。SPU 是列表的展示单位，SKU 是下单的单位。
 */
@Data
@TableName("goods_spu")
public class GoodsSpu {
    private Long id;
    private Long storeId;
    private Long categoryId;
    private String name;
    private String subtitle;
    /** 主图相对路径，空表示用首字占位。 */
    private String mainImage;
    private String detail;
    /** 1 上架 / 0 下架。 */
    private Integer status;
    private Integer sortNo;
    private Integer deleted;
}
