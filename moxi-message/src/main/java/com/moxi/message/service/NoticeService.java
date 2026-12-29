package com.moxi.message.service;

import com.baomidou.mybatisplus.extension.service.IService;
import com.moxi.message.dto.NoticeRequest;
import com.moxi.message.dto.NoticeView;
import com.moxi.message.entity.Notice;

import java.util.List;

/** 消息服务：消息入队、我的消息查询与到期投递。 */
public interface NoticeService extends IService<Notice> {

    /** 写入一条待发消息；同类型同业务同会员重复写入会被唯一键拦下，返回 null。 */
    Notice createIfAbsent(NoticeRequest request);

    /** 我的消息列表，只含已发送和已读的，倒序。 */
    List<Notice> listByMember(Long memberId, int limit);

    int countUnread(Long memberId);

    boolean markRead(Long id, Long memberId);

    /** 处理到期的待发消息，返回成功条数。 */
    int dispatchDue(int batchSize);

    /** 管理端消息列表：带会员手机号，可按类型、通道、状态、手机号筛。 */
    List<NoticeView> listViews(NoticeView.Query query);

    /** 管理端概览：待发、已发、失败、今日新增、待发按类型分布。 */
    NoticeView.Stats stats();

    /**
     * 把发送失败的消息重新排回待发队列。
     *
     * @return true 表示这条消息确实处于失败态并被重置
     */
    boolean requeue(Long id);
}
