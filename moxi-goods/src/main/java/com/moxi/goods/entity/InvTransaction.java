package com.moxi.goods.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/** 库存流水：每一次库存变动都要留痕，保证可追溯。 */
@Data
@TableName("inv_transaction")
public class InvTransaction {
    private Long id;
    private Long storeId;
    private Long skuId;
    /** PURCHASE_IN / SALE_OUT / SERVICE_CONSUME / STOCKTAKE / REFUND_IN */
    private String bizType;
    private BigDecimal changeQty;
    private BigDecimal beforeQty;
    private BigDecimal afterQty;
    private String bizNo;
    private String remark;
    private String operator;
    /** 由数据库 DEFAULT CURRENT_TIMESTAMP 填充，实体侧只读。 */
    private LocalDateTime createTime;
}
