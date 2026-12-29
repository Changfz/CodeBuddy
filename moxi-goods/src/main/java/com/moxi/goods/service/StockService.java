package com.moxi.goods.service;

import java.math.BigDecimal;

/** 库存服务：按门店 + SKU 维护可用库存并记录每次变动的流水。 */
public interface StockService {

    /** 查询某门店某 SKU 的可用库存数量，无记录返回 0。 */
    BigDecimal availableQuantity(Long storeId, Long skuId);

    /**
     * 扣减库存并写库存流水。
     * 库存不足时抛 BusinessException，整个事务回滚。
     *
     * @param bizType 变动类型，见 {@link com.moxi.goods.enums.InvBizType}
     * @param bizNo   关联业务单号（订单号 / 核销单号）
     */
    void deduct(Long storeId, Long skuId, BigDecimal quantity,
                String bizType, String bizNo, String operator, String remark);

    /**
     * 增加库存并写流水（采购入库、退货入库）。
     */
    void increase(Long storeId, Long skuId, BigDecimal quantity,
                  String bizType, String bizNo, String operator, String remark);
}
