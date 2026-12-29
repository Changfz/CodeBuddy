package com.moxi.order.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;

/** 订单明细。 */
@Data
@TableName("ord_order_item")
public class OrderItem {
    private Long id;
    private Long orderId;
    /** PROJECT / CARD / GOODS */
    private String itemType;
    private Long itemId;
    private String itemName;
    private BigDecimal price;
    private Integer quantity;
    private BigDecimal amount;
}
