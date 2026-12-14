package com.moxi.goods.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

/** 商品分类，商城页顶部的筛选条。 */
@Data
@TableName("goods_category")
public class GoodsCategory {
    private Long id;
    private Long storeId;
    private String name;
    private Long parentId;
    private Integer sortNo;
    private Integer status;
    private Integer deleted;
}
