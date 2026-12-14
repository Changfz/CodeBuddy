package com.moxi.order.dto;

import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

/** 订单列表与详情的展示结构：订单本体 + 会员手机号 + 明细。 */
@Data
public class OrderView {

    private Long id;
    private String orderNo;
    private String orderType;
    private Integer status;
    private String payType;
    private String cashier;
    private String sellerName;
    private String remark;

    private BigDecimal totalAmount;
    private BigDecimal discountAmount;
    private BigDecimal payAmount;
    private BigDecimal paidAmount;
    private BigDecimal refundAmount;

    private Long memberId;
    /** 会员手机号，散客为 null。页面展示时统一脱敏，与会员页保持一致。 */
    private String memberPhone;

    private LocalDateTime payTime;
    private LocalDateTime createTime;

    /** 只有详情才带明细，列表为空数组。 */
    private List<Item> items;

    /** 概览用的合计，列表接口不填。 */
    private Summary summary;

    @Data
    public static class Item {
        private String itemType;
        private String itemName;
        private BigDecimal price;
        private Integer quantity;
        private BigDecimal amount;
    }

    @Data
    public static class Summary {
        private int todayCount;
        private BigDecimal todayPaid;
        /** 待支付笔数，全库口径，不按日期。 */
        private int unpaidCount;
    }

    /** 列表查询条件。 */
    @Data
    public static class Query {
        /** 订单号模糊。 */
        private String orderNo;
        /** 会员手机号，精确。 */
        private String phone;
        private Integer status;
        private String orderType;
        /** 含当天 00:00 起，由调用方把 yyyy-MM-dd 转成当天零点。 */
        private LocalDateTime from;
        /** 不含，调用方传「结束日期 + 1 天」的零点。 */
        private LocalDateTime to;
        private Integer limit;
        /** 跳过多少条。不带这个，第 51 单之后在页面上永远翻不到。 */
        private Integer offset;
    }
}
