package com.moxi.appointment.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/** 核销单：一次到店消费，可同时扣卡次数与商品库存。 */
@Data
@TableName("app_checkout")
public class Checkout {
    private Long id;
    private String checkoutNo;
    private Long storeId;
    private Long memberId;
    private Long appointmentId;
    private Long orderId;
    private Long projectId;
    private String projectName;
    /** 扣次的会员卡。 */
    private Long memberCardId;
    private Integer deductTimes;
    private Long therapistId;
    private String therapistName;
    /** 0 待核销 / 1 已核销 / 2 已撤销 */
    private Integer status;
    private String remark;
    private String operator;
    private LocalDateTime checkoutTime;
}
