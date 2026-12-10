package com.moxi.goods.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;

/** 门店库存，version 乐观锁防并发超卖。 */
@Data
@TableName("inv_stock")
public class InvStock {
    private Long id;
    private Long storeId;
    private Long skuId;
    private BigDecimal quantity;
    private BigDecimal lockedQuantity;
    private Integer version;
}
