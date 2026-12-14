package com.moxi.message.mapper;

import com.moxi.message.dto.NoticeView;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 消息列表查询。
 *
 * <p>手机号挂在 {@code mbr_member} 上，消息模块不依赖会员模块，
 * 所以这里 join 取手机号，与订单列表 {@code OrderQueryMapper} 同一套做法。
 */
@Mapper
public interface NoticeQueryMapper {

    @Select("<script>"
            + "SELECT n.id, n.member_id AS memberId, m.phone AS memberPhone, "
            + "n.notice_type AS noticeType, n.title, n.content, n.biz_no AS bizNo, "
            + "n.channel, n.send_status AS sendStatus, n.plan_time AS planTime, "
            + "n.send_time AS sendTime, n.fail_reason AS failReason, n.create_time AS createTime "
            + "FROM msg_notice n LEFT JOIN mbr_member m ON m.id = n.member_id AND m.deleted = 0 "
            + "WHERE 1 = 1 "
            + "<if test='q.phone != null and q.phone != \"\"'> AND m.phone = #{q.phone} </if>"
            + "<if test='q.noticeType != null and q.noticeType != \"\"'>"
            + "  AND n.notice_type = #{q.noticeType} "
            + "</if>"
            + "<if test='q.channel != null and q.channel != \"\"'> AND n.channel = #{q.channel} </if>"
            + "<if test='q.sendStatus != null and q.sendStatus == -1'>"
            + "  AND n.send_status IN (0, 2) "
            + "</if>"
            + "<if test='q.sendStatus != null and q.sendStatus != -1'>"
            + "  AND n.send_status = #{q.sendStatus} "
            + "</if>"
            + "ORDER BY n.id DESC LIMIT #{limit} OFFSET #{offset}"
            + "</script>")
    List<NoticeView> selectViews(@Param("q") NoticeView.Query query,
                                 @Param("limit") int limit,
                                 @Param("offset") int offset);

    @Select("SELECT COUNT(*) FROM msg_notice WHERE send_status = 0")
    int countPending();

    @Select("SELECT COUNT(*) FROM msg_notice WHERE send_status IN (1, 3)")
    int countSent();

    @Select("SELECT COUNT(*) FROM msg_notice WHERE send_status = 2")
    int countFailed();

    @Select("SELECT COUNT(*) FROM msg_notice WHERE create_time >= #{start} AND create_time < #{end}")
    int countCreatedBetween(@Param("start") LocalDateTime start, @Param("end") LocalDateTime end);

    /** 待发消息按类型分布，用于概览上的「哪类提醒堆着没发」。 */
    @Select("SELECT notice_type AS noticeType, COUNT(*) AS count FROM msg_notice "
            + "WHERE send_status = 0 GROUP BY notice_type ORDER BY COUNT(*) DESC")
    List<NoticeView.TypeCount> countPendingByType();

    /**
     * 取会员的微信 openid，发订阅消息要用。
     *
     * <p>消息模块不依赖会员模块，所以直接查表；会员已删或没绑微信时返回 null，
     * 由发送器报成「该会员还没有微信 openid」，管理员在消息中心能看到原因。
     */
    @Select("SELECT openid FROM mbr_member WHERE id = #{memberId} AND deleted = 0")
    String selectOpenid(@Param("memberId") Long memberId);

    /** 失败的消息可以重新排队，把状态推回待发送并清掉失败原因。 */
    @org.apache.ibatis.annotations.Update(
            "UPDATE msg_notice SET send_status = 0, fail_reason = NULL "
                    + "WHERE id = #{id} AND send_status = 2")
    int requeue(@Param("id") Long id);
}
