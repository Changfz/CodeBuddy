package com.moxi.goods.enums;

/** 库存变动类型。 */
public enum InvBizType {
    /** 采购入库。 */
    PURCHASE_IN,
    /** 销售出库。 */
    SALE_OUT,
    /** 服务核销消耗。 */
    SERVICE_CONSUME,
    /** 盘点调整。 */
    STOCKTAKE,
    /** 退货入库。 */
    REFUND_IN
}
