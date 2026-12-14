package com.moxi.order.mapper;

import com.moxi.order.dto.OrderView;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

/**
 * 订单列表查询。
 *
 * <p>手机号挂在 {@code mbr_member} 上，而订单模块不依赖会员模块，
 * 所以这里用 join 直接取手机号，与 {@code MemberPointsMapper} 裸操作表同一思路。
 * 列表页要显示「谁买的」，只给 memberId 收银员认不出来。
 */
@Mapper
public interface OrderQueryMapper {

    @Select("<script>"
            + "SELECT o.id, o.order_no AS orderNo, o.order_type AS orderType, o.status, "
            + "o.pay_type AS payType, o.cashier, o.seller_name AS sellerName, o.remark, "
            + "o.total_amount AS totalAmount, o.discount_amount AS discountAmount, "
            + "o.pay_amount AS payAmount, o.paid_amount AS paidAmount, "
            + "o.refund_amount AS refundAmount, o.member_id AS memberId, "
            + "m.phone AS memberPhone, o.pay_time AS payTime, o.create_time AS createTime "
            + "FROM ord_order o LEFT JOIN mbr_member m ON m.id = o.member_id AND m.deleted = 0 "
            + "WHERE o.deleted = 0 "
            + "<if test='q.orderNo != null and q.orderNo != \"\"'>"
            + "  AND o.order_no LIKE CONCAT('%', #{q.orderNo}, '%') "
            + "</if>"
            + "<if test='q.phone != null and q.phone != \"\"'>"
            + "  AND m.phone = #{q.phone} "
            + "</if>"
            + "<if test='q.status != null'> AND o.status = #{q.status} </if>"
            + "<if test='q.orderType != null and q.orderType != \"\"'>"
            + "  AND o.order_type = #{q.orderType} "
            + "</if>"
            + "<if test='q.from != null'> AND o.create_time &gt;= #{q.from} </if>"
            + "<if test='q.to != null'> AND o.create_time &lt; #{q.to} </if>"
            + "ORDER BY o.id DESC LIMIT #{limit} OFFSET #{offset}"
            + "</script>")
    List<OrderView> selectViews(@Param("q") OrderView.Query query,
                                @Param("limit") int limit,
                                @Param("offset") int offset);

    /** 单个会员的手机号，详情页显示「谁买的」。散客或会员已删返回 null。 */
    @Select("SELECT phone FROM mbr_member WHERE id = #{memberId} AND deleted = 0")
    String selectMemberPhone(@Param("memberId") Long memberId);

    /** 某一天的成交笔数与实收合计，用于列表页顶部概览。 */
    @Select("SELECT COUNT(*) FROM ord_order WHERE deleted = 0 AND status IN (1,2,3) "
            + "AND create_time >= #{start} AND create_time < #{end}")
    int countPaidBetween(@Param("start") LocalDateTime start, @Param("end") LocalDateTime end);

    @Select("SELECT COALESCE(SUM(paid_amount), 0) FROM ord_order WHERE deleted = 0 "
            + "AND status IN (1,2,3) AND create_time >= #{start} AND create_time < #{end}")
    BigDecimal sumPaidBetween(@Param("start") LocalDateTime start, @Param("end") LocalDateTime end);

    @Select("SELECT COUNT(*) FROM ord_order WHERE deleted = 0 AND status = 0")
    int countUnpaid();
}
