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

    /**
     * 会员累计消费：已支付订单的实付减掉已退，用于会员升档。
     * 待支付(0)与已取消(4)不算，全额退完的(3)自然归零。
     */
    @org.apache.ibatis.annotations.Select(
            "SELECT COALESCE(SUM(paid_amount - refund_amount), 0) FROM ord_order "
                    + "WHERE member_id = #{memberId} AND deleted = 0 AND status IN (1, 2, 3)")
    BigDecimal sumPaidByMember(@Param("memberId") Long memberId);
}
