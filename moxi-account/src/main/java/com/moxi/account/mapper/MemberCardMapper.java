package com.moxi.account.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.moxi.account.entity.MemberCard;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.math.BigDecimal;

@Mapper
public interface MemberCardMapper extends BaseMapper<MemberCard> {

    /**
     * 扣次：带余次校验的条件更新，影响行数为 0 表示次数不足或并发冲突。
     */
    @Update("UPDATE acc_member_card SET remaining_times = remaining_times - #{times}, "
            + "version = version + 1, "
            + "status = CASE WHEN remaining_times - #{times} <= 0 THEN 2 ELSE status END, "
            + "update_time = CURRENT_TIMESTAMP "
            + "WHERE id = #{id} AND status = 1 AND remaining_times >= #{times}")
    int deductTimes(@Param("id") Long id, @Param("times") int times);

    /**
     * 扣储值余额：带余额校验的条件更新，影响行数为 0 表示余额不足或并发冲突。
     */
    @Update("UPDATE acc_member_card SET balance = balance - #{amount}, version = version + 1, "
            + "status = CASE WHEN balance - #{amount} <= 0 THEN 2 ELSE status END, "
            + "update_time = CURRENT_TIMESTAMP "
            + "WHERE id = #{id} AND status = 1 AND balance >= #{amount}")
    int deductBalance(@Param("id") Long id, @Param("amount") BigDecimal amount);

    /** 充值/退款：直接增减余额。 */
    @Update("UPDATE acc_member_card SET balance = balance + #{amount}, version = version + 1, "
            + "status = CASE WHEN status = 2 THEN 1 ELSE status END, "
            + "update_time = CURRENT_TIMESTAMP WHERE id = #{id}")
    int addBalance(@Param("id") Long id, @Param("amount") BigDecimal amount);

    /**
     * 退回次数（撤销核销）。若卡已因用完置为 2，需一并恢复为生效状态。
     */
    @Update("UPDATE acc_member_card SET remaining_times = remaining_times + #{times}, "
            + "status = CASE WHEN status = 2 THEN 1 ELSE status END, "
            + "version = version + 1, update_time = CURRENT_TIMESTAMP WHERE id = #{id}")
    int addTimes(@Param("id") Long id, @Param("times") int times);

    /**
     * 全店储值卡余额合计。
     *
     * <p>会员页顶部的「卡内余额合计」原先是在列表那 20 条上累加的，
     * 会员一超过一页就少算。这种数只能由数据库汇总。
     */
    @Select("SELECT COALESCE(SUM(balance), 0) FROM acc_member_card "
            + "WHERE card_type = 'STORED' AND status = 1")
    BigDecimal sumStoredBalance();

    /** 储值卡里还有钱（>0）的会员人数，会员页「持有余额人数」用。 */
    @Select("SELECT COUNT(DISTINCT member_id) FROM acc_member_card "
            + "WHERE card_type = 'STORED' AND status = 1 AND balance > 0")
    long countStoredHolders();

    /**
     * 把已过期但仍标生效的卡置为过期。
     *
     * <p>到期这件事没有事件可挂，只能靠扫表。放在 SQL 里一次改完，
     * 不逐张查出来再回写。
     */
    @Update("UPDATE acc_member_card SET status = 3, version = version + 1, "
            + "update_time = CURRENT_TIMESTAMP "
            + "WHERE status = 1 AND expire_time IS NOT NULL AND expire_time < NOW()")
    int expireOverdue();

    /**
     * 订单退款后作废该单开出的卡。
     *
     * <p>钱退给顾客了，卡还留着能核销就是白送。状态 4「已退款」早就定义好了，
     * 但一直没有地方写——退款只动了订单表和提成，卡包里的卡照旧生效。
     */
    @Update("UPDATE acc_member_card SET status = 4, version = version + 1, "
            + "update_time = CURRENT_TIMESTAMP "
            + "WHERE order_id = #{orderId} AND status <> 4")
    int refundByOrder(@Param("orderId") Long orderId);
}
