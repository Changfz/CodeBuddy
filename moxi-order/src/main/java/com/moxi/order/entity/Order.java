package com.moxi.order.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/** 订单主表。 */
@Data
@TableName("ord_order")
public class Order {
    private Long id;
    private String orderNo;
    private Long storeId;
    /** 散客为 null。 */
    private Long memberId;
    /** PROJECT / CARD / GOODS / RECHARGE */
    private String orderType;
    private BigDecimal totalAmount;
    private BigDecimal discountAmount;
    private BigDecimal payAmount;
    private BigDecimal paidAmount;
    private BigDecimal refundAmount;
    /** 0 待支付 / 1 已支付 / 2 部分退款 / 3 已退款 / 4 已取消 */
    private Integer status;
    /** WECHAT / ALIPAY / CASH / BALANCE / CARD */
    private String payType;
    private String cashier;
    /** 销售员 sys_user.id，用于计提提成。 */
    private Long sellerId;
    private String sellerName;
    private String remark;
    private LocalDateTime payTime;
    /** 建单时间，由数据库默认值填充，Java 侧不设值。 */
    private LocalDateTime createTime;
    private Integer version;
    private Integer deleted;
}
