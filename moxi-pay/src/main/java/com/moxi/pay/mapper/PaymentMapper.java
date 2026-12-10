package com.moxi.pay.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.moxi.pay.entity.Payment;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Update;

import java.time.LocalDateTime;

@Mapper
public interface PaymentMapper extends BaseMapper<Payment> {

    /**
     * 支付成功流转（幂等）：只有待支付的支付单能推进到成功。
     * 返回 0 表示已处理过，调用方应视为重复回调。
     */
    @Update("UPDATE pay_payment SET status = 1, transaction_id = #{transactionId}, "
            + "callback_time = #{callbackTime}, update_time = CURRENT_TIMESTAMP "
            + "WHERE id = #{id} AND status = 0")
    int markSuccess(@Param("id") Long id,
                    @Param("transactionId") String transactionId,
                    @Param("callbackTime") LocalDateTime callbackTime);

    @Update("UPDATE pay_payment SET status = 2, update_time = CURRENT_TIMESTAMP "
            + "WHERE id = #{id} AND status = 0")
    int markFailed(@Param("id") Long id);
}
