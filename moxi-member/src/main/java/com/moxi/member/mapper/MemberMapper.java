package com.moxi.member.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.moxi.member.entity.Member;
import com.moxi.member.dto.MemberPageRow;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

@Mapper
public interface MemberMapper extends BaseMapper<Member> {

    /**
     * 会员管理页分页列表：一次带出储值卡余额合计，支持关键字/等级筛选与排序。
     *
     * <p>余额排序必须按卡余额（子查询结果）排，不能按 mbr_member.balance——
     * 那个字段从来没被写过，永远排成一排 0。
     */
    @Select("<script>"
            + "SELECT m.id, m.phone, m.level_id, m.points, m.balance, m.create_time, "
            + "COALESCE((SELECT SUM(c.balance) FROM acc_member_card c "
            + "WHERE c.member_id = m.id AND c.card_type = 'STORED' AND c.status = 1), 0) AS card_balance "
            + "FROM mbr_member m "
            + "<where>"
            + "<if test=\"keyword != null and keyword != ''\">"
            + " AND (m.phone LIKE CONCAT('%', #{keyword}, '%')"
            + "<if test=\"asId != null\"> OR m.id = #{asId}</if>)"
            + "</if>"
            + "<if test=\"levelId != null\"> AND m.level_id = #{levelId}</if>"
            + "</where> "
            + "ORDER BY "
            + "<choose>"
            + "<when test=\"order == 'balance'\">card_balance DESC</when>"
            + "<when test=\"order == 'points'\">m.points DESC</when>"
            + "<otherwise>m.id DESC</otherwise>"
            + "</choose>, m.id DESC "
            + "LIMIT #{offset}, #{size}"
            + "</script>")
    List<MemberPageRow> selectPageRows(@Param("keyword") String keyword,
                                       @Param("asId") Long asId,
                                       @Param("levelId") Long levelId,
                                       @Param("order") String order,
                                       @Param("offset") int offset,
                                       @Param("size") int size);
}
