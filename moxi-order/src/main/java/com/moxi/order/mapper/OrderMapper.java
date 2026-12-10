package com.moxi.order.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.moxi.order.entity.Order;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Update;

import java.math.BigDecimal;

@Mapper
public interface OrderMapper extends BaseMapper<Order> {

    /**
     * 标记订单已支付（幂等：只有待支付的订单能流转到已支付）。
     * 影响行数为 0 说明订单已被处理过或状态不符。
     */
    @Update("UPDATE ord_order SET status = 1, paid_amount = #{paidAmount}, pay_type = #{payType}, "
            + "pay_time = CURRENT_TIMESTAMP, version = version + 1, update_time = CURRENT_TIMESTAMP "
            + "WHERE id = #{id} AND status = 0")
    int markPaid(@Param("id") Long id,
                 @Param("paidAmount") BigDecimal paidAmount,
                 @Param("payType") String payType);

    /** 累加退款金额并推进状态。 */
    @Update("UPDATE ord_order SET refund_amount = refund_amount + #{amount}, "
            + "status = CASE WHEN refund_amount + #{amount} >= paid_amount THEN 3 ELSE 2 END, "
            + "version = version + 1, update_time = CURRENT_TIMESTAMP "
            + "WHERE id = #{id} AND status IN (1, 2)")
    int addRefund(@Param("id") Long id, @Param("amount") BigDecimal amount);

    @Update("UPDATE ord_order SET status = 4, version = version + 1, update_time = CURRENT_TIMESTAMP "
            + "WHERE id = #{id} AND status = 0")
    int cancel(@Param("id") Long id);
}
