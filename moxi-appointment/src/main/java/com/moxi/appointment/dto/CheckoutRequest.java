package com.moxi.appointment.dto;

import lombok.Data;

import java.util.List;

/** 核销请求：一次到店可能同时扣卡次数、扣商品库存。 */
@Data
public class CheckoutRequest {
    private Long storeId;
    private Long memberId;
    private Long appointmentId;
    private Long projectId;
    /** 扣次的会员卡，为空表示现金/次结。 */
    private Long memberCardId;
    private Integer deductTimes;
    private Long therapistId;
    private String therapistName;
    private String operator;
    private String remark;
    /** 消耗的商品（耗材）：skuId + 数量。 */
    private List<Material> materials;

    @Data
    public static class Material {
        private Long skuId;
        private Integer quantity;
    }
}
