package com.moxi.message.service;

import com.baomidou.mybatisplus.extension.service.IService;
import com.moxi.message.dto.NoticeRequest;
import com.moxi.message.entity.Notice;

import java.util.List;

public interface NoticeService extends IService<Notice> {

    /** 写入一条待发消息；同类型同业务同会员重复写入会被唯一键拦下，返回 null。 */
    Notice createIfAbsent(NoticeRequest request);

    /** 我的消息列表，只含已发送和已读的，倒序。 */
    List<Notice> listByMember(Long memberId, int limit);

    int countUnread(Long memberId);

    boolean markRead(Long id, Long memberId);

    /** 处理到期的待发消息，返回成功条数。 */
    int dispatchDue(int batchSize);
}
