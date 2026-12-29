package com.moxi.message.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.moxi.message.entity.Notice;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.time.LocalDateTime;
import java.util.List;

@Mapper
public interface NoticeMapper extends BaseMapper<Notice> {

    /** 到期待发消息，供定时任务批量取。 */
    @Select("SELECT * FROM msg_notice "
            + "WHERE send_status = 0 AND plan_time IS NOT NULL AND plan_time <= #{now} "
            + "ORDER BY plan_time LIMIT #{limit}")
    List<Notice> selectDue(@Param("now") LocalDateTime now, @Param("limit") int limit);

    /**
     * 抢占式标记为已发送：只有仍处于待发送状态才更新成功，
     * 多实例部署时避免同一条消息被重复推送。
     */
    @Update("UPDATE msg_notice SET send_status = 1, send_time = #{now}, fail_reason = NULL "
            + "WHERE id = #{id} AND send_status = 0")
    int markSent(@Param("id") Long id, @Param("now") LocalDateTime now);

    @Update("UPDATE msg_notice SET send_status = 2, fail_reason = #{reason} "
            + "WHERE id = #{id} AND send_status = 0")
    int markFailed(@Param("id") Long id, @Param("reason") String reason);

    /**
     * 换通道重发：通道送不到人时改走站内信，仍保持待发送状态。
     *
     * <p>同样带 {@code send_status = 0} 条件，多实例下只有一方能改成功。
     */
    @Update("UPDATE msg_notice SET channel = #{channel}, fail_reason = NULL "
            + "WHERE id = #{id} AND send_status = 0")
    int switchChannel(@Param("id") Long id, @Param("channel") String channel);

    /** 标记已读，只能读自己的消息。 */
    @Update("UPDATE msg_notice SET send_status = 3 "
            + "WHERE id = #{id} AND member_id = #{memberId} AND send_status IN (1, 2)")
    int markRead(@Param("id") Long id, @Param("memberId") Long memberId);

    @Select("SELECT COUNT(1) FROM msg_notice WHERE member_id = #{memberId} AND send_status = 1")
    int countUnread(@Param("memberId") Long memberId);
}
