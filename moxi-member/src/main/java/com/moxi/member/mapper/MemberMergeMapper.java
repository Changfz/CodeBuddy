package com.moxi.member.mapper;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Update;

/**
 * 把一份会员档案上挂的业务数据整体迁到另一份档案上。
 *
 * <p>场景：柜台先用手机号建了档（openid 是 {@code staff:手机号} 占位值），
 * 顾客之后扫码登录时按 openid 查不到这份档案，于是新建了一份空的；
 * 等他绑手机号才发现「手机号已绑定其他会员」，卡在柜台档案里永远看不到。
 *
 * <p>修法是把柜台那份占位档案并进顾客扫码建的这份，而不是反过来——占位档案的
 * openid 是假的，留着它顾客下次扫码又会新建一份空档案，等于白并一次。保留真
 * openid 那份，下次登录才找得到人。
 *
 * <p>这里直接按 memberId 裸操作各业务表，理由同 {@code MemberPointsMapper}：
 * 那些表的实体在别的模块，会员模块不能反向依赖它们。
 */
@Mapper
public interface MemberMergeMapper {

    @Update("UPDATE acc_member_card SET member_id = #{to} WHERE member_id = #{from}")
    int moveMemberCards(@Param("from") Long from, @Param("to") Long to);

    @Update("UPDATE acc_recharge SET member_id = #{to} WHERE member_id = #{from}")
    int moveRecharges(@Param("from") Long from, @Param("to") Long to);

    @Update("UPDATE acc_transaction SET member_id = #{to} WHERE member_id = #{from}")
    int moveTransactions(@Param("from") Long from, @Param("to") Long to);

    @Update("UPDATE app_appointment SET member_id = #{to} WHERE member_id = #{from}")
    int moveAppointments(@Param("from") Long from, @Param("to") Long to);

    @Update("UPDATE app_checkout SET member_id = #{to} WHERE member_id = #{from}")
    int moveCheckouts(@Param("from") Long from, @Param("to") Long to);

    @Update("UPDATE comm_record SET member_id = #{to} WHERE member_id = #{from}")
    int moveCommissions(@Param("from") Long from, @Param("to") Long to);

    @Update("UPDATE mbr_points_log SET member_id = #{to} WHERE member_id = #{from}")
    int movePointsLogs(@Param("from") Long from, @Param("to") Long to);

    @Update("UPDATE ord_order SET member_id = #{to} WHERE member_id = #{from}")
    int moveOrders(@Param("from") Long from, @Param("to") Long to);

    /**
     * 站内信有 (notice_type, biz_no, member_id) 唯一键，两份档案上恰好有同一条消息时会撞。
     * 先删掉临时档案上那些重复的，剩下的再迁——丢一条重复提醒，好过整笔合并失败、
     * 顾客一直看不到自己的卡。
     */
    @Update("DELETE n FROM msg_notice n JOIN msg_notice m "
            + "ON m.notice_type = n.notice_type AND m.biz_no = n.biz_no AND m.member_id = #{to} "
            + "WHERE n.member_id = #{from}")
    int dropDuplicateNotices(@Param("from") Long from, @Param("to") Long to);

    @Update("UPDATE msg_notice SET member_id = #{to} WHERE member_id = #{from}")
    int moveNotices(@Param("from") Long from, @Param("to") Long to);
}
