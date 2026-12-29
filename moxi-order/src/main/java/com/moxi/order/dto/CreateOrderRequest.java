package com.moxi.order.dto;

import lombok.Data;

import java.math.BigDecimal;
import java.util.List;

/** 收银下单请求。 */
@Data
public class CreateOrderRequest {
    private Long storeId;
    /** 散客可空。 */
    private Long memberId;
    /** PROJECT / CARD / GOODS / RECHARGE */
    private String orderType;
    private String payType;
    private String cashier;
    /** 销售员，用于计提提成。 */
    private Long sellerId;
    private String sellerName;
    private String remark;
    private BigDecimal discountAmount;
    private List<Item> items;

    @Data
    public static class Item {
        /** PROJECT / CARD / GOODS */
        private String itemType;
        private Long itemId;
        private Integer quantity;
        /** 收银员可改价，为空则取商品原价。 */
        private BigDecimal price;
    }
}
