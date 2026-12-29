package com.moxi.account.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.moxi.account.entity.AccTransaction;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.math.BigDecimal;

@Mapper
public interface AccTransactionMapper extends BaseMapper<AccTransaction> {

    /**
     * 某笔业务某类流水的金额合计。
     *
     * <p>退款要知道「这一单到底从卡里扣过多少、已经退回过多少」，
     * 只能按单号汇总，不能拿订单实付金额顶——两者在余额支付里碰巧相等，
     * 一旦将来支持组合支付就对不上了。
     */
    @Select("SELECT COALESCE(SUM(change_amount), 0) FROM acc_transaction "
            + "WHERE biz_no = #{bizNo} AND biz_type = #{bizType}")
    BigDecimal sumByBizNo(@Param("bizNo") String bizNo, @Param("bizType") String bizType);

    /**
     * 某笔业务最后一次扣余额用的卡。
     *
     * <p>退款要退回原卡，不能退回会员名下的任意一张——
     * 一个会员可能有好几张储值卡。
     */
    @Select("SELECT member_card_id FROM acc_transaction "
            + "WHERE biz_no = #{bizNo} AND biz_type = 'CONSUME_BALANCE' "
            + "ORDER BY id DESC LIMIT 1")
    Long findCardIdByBizNo(@Param("bizNo") String bizNo);
}
