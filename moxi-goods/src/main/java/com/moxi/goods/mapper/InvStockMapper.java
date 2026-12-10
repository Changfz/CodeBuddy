package com.moxi.goods.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.moxi.goods.entity.InvStock;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Update;

import java.math.BigDecimal;

@Mapper
public interface InvStockMapper extends BaseMapper<InvStock> {

    /**
     * 扣减库存（乐观锁 + 余量校验）。
     * 影响行数为 0 表示库存不足或并发冲突，调用方需按业务抛错。
     */
    @Update("UPDATE inv_stock SET quantity = quantity - #{qty}, version = version + 1, "
            + "update_time = CURRENT_TIMESTAMP "
            + "WHERE store_id = #{storeId} AND sku_id = #{skuId} "
            + "AND quantity >= #{qty} AND version = #{version}")
    int deduct(@Param("storeId") Long storeId,
               @Param("skuId") Long skuId,
               @Param("qty") BigDecimal qty,
               @Param("version") Integer version);

    /** 直接按余量扣减（不校验 version，供内部已持锁场景使用）。 */
    @Update("UPDATE inv_stock SET quantity = quantity - #{qty}, version = version + 1, "
            + "update_time = CURRENT_TIMESTAMP "
            + "WHERE store_id = #{storeId} AND sku_id = #{skuId} AND quantity >= #{qty}")
    int deductWithGuard(@Param("storeId") Long storeId,
                        @Param("skuId") Long skuId,
                        @Param("qty") BigDecimal qty);
}
