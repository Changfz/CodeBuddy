package com.moxi.message.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.moxi.common.BusinessException;
import com.moxi.common.ErrorCode;
import com.moxi.message.dto.NoticeRequest;
import com.moxi.message.dto.NoticeView;
import com.moxi.message.entity.Notice;
import com.moxi.message.mapper.NoticeMapper;
import com.moxi.message.mapper.NoticeQueryMapper;
import com.moxi.message.sender.ChannelUnreachableException;
import com.moxi.message.sender.NoticeSender;
import com.moxi.message.service.NoticeService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 消息服务：消息入队、到期推送（含多实例抢占与站内信兜底）及失败重排队。
 */
@Service
public class NoticeServiceImpl extends ServiceImpl<NoticeMapper, Notice> implements NoticeService {

    private static final Logger log = LoggerFactory.getLogger(NoticeServiceImpl.class);

    private final Map<String, NoticeSender> senders = new HashMap<>();
    private final NoticeQueryMapper noticeQueryMapper;

    public NoticeServiceImpl(List<NoticeSender> senderList, NoticeQueryMapper noticeQueryMapper) {
        this.noticeQueryMapper = noticeQueryMapper;
        for (NoticeSender sender : senderList) {
            senders.put(sender.channel(), sender);
        }
    }

    @Override
    public Notice createIfAbsent(NoticeRequest request) {
        if (request.getMemberId() == null) {
            throw new BusinessException(ErrorCode.PARAM_ERROR, "会员不能为空");
        }
        if (request.getNoticeType() == null || request.getTitle() == null) {
            throw new BusinessException(ErrorCode.PARAM_ERROR, "消息类型和标题不能为空");
        }
        Notice notice = new Notice();
        notice.setStoreId(request.getStoreId() == null ? 1L : request.getStoreId());
        notice.setMemberId(request.getMemberId());
        notice.setNoticeType(request.getNoticeType());
        notice.setTitle(request.getTitle());
        notice.setContent(request.getContent() == null ? "" : request.getContent());
        notice.setBizNo(request.getBizNo());
        notice.setChannel(request.getChannel() == null ? "INAPP" : request.getChannel());
        notice.setSendStatus(0);
        // 没给计划时间就是「现在发」。留空会让这条消息永远排不进投递队列
        notice.setPlanTime(request.getPlanTime() == null ? LocalDateTime.now() : request.getPlanTime());
        try {
            this.save(notice);
            log.info("消息入队 id={} type={} member={} channel={} bizNo={} planTime={}",
                    notice.getId(), notice.getNoticeType(), notice.getMemberId(),
                    notice.getChannel(), notice.getBizNo(), notice.getPlanTime());
            return notice;
        } catch (DuplicateKeyException e) {
            // 提醒类消息天然幂等：同一预约只提醒一次
            return null;
        }
    }

    @Override
    public List<Notice> listByMember(Long memberId, int limit) {
        int size = Math.min(Math.max(limit, 1), 100);
        return this.list(new LambdaQueryWrapper<Notice>()
                .eq(Notice::getMemberId, memberId)
                .in(Notice::getSendStatus, 1, 3)
                .orderByDesc(Notice::getId)
                .last("LIMIT " + size));
    }

    @Override
    public int countUnread(Long memberId) {
        return this.getBaseMapper().countUnread(memberId);
    }

    @Override
    public boolean markRead(Long id, Long memberId) {
        return this.getBaseMapper().markRead(id, memberId) > 0;
    }

    /**
     * 到期消息逐条推送。每条先抢占状态再发，抢不到说明别的实例已在处理，
     * 直接跳过，保证多实例下不重复推送。
     */
    @Override
    public int dispatchDue(int batchSize) {
        int size = Math.min(Math.max(batchSize, 1), 200);
        List<Notice> due = this.getBaseMapper().selectDue(LocalDateTime.now(), size);
        int sent = 0;
        int unconfigured = 0;
        Set<String> unconfiguredChannels = new LinkedHashSet<>();
        for (Notice notice : due) {
            NoticeSender sender = senders.get(notice.getChannel());
            if (sender == null) {
                // 通道还没接入（微信/短信），保持待发送，等实现上线后自动补发
                unconfigured++;
                unconfiguredChannels.add(notice.getChannel());
                continue;
            }
            try {
                sender.send(notice);
            } catch (ChannelUnreachableException e) {
                // 这个通道联系不上人（比如没绑微信），但站内信照样能看到。
                // 改走站内信而不是打成失败：消息本身没毛病，不该等人来点「重新排队」。
                log.warn("消息通道不可达，改发站内信 id={} channel={} reason={}",
                        notice.getId(), notice.getChannel(), e.getMessage());
                if (fallbackToInApp(notice, e.getMessage())) {
                    sent++;
                }
                continue;
            } catch (RuntimeException e) {
                log.error("消息发送失败 id={} channel={} type={}",
                        notice.getId(), notice.getChannel(), notice.getNoticeType(), e);
                this.getBaseMapper().markFailed(notice.getId(), truncate(e.getMessage()));
                continue;
            }
            if (this.getBaseMapper().markSent(notice.getId(), LocalDateTime.now()) > 0) {
                sent++;
            }
        }
        if (unconfigured > 0) {
            log.warn("部分消息通道未配置，保持待发 条数={} channels={}",
                    unconfigured, unconfiguredChannels);
        }
        if (sent > 0) {
            log.info("消息调度完成 本轮待发={} 成功={}", due.size(), sent);
        }
        return sent;
    }

    /**
     * 通道送不到时改发站内信：把通道改回 INAPP，再用站内信发一次。
     *
     * <p>站内信是「落库即送达」，顾客下次打开小程序就能看到，所以这条消息算送到了。
     * 站内信通道自己都不在（正常不会发生）就退回记失败，至少留个痕迹。
     */
    private boolean fallbackToInApp(Notice notice, String reason) {
        NoticeSender inapp = senders.get("INAPP");
        if (inapp == null) {
            log.warn("站内信通道未注册，消息标记失败 id={}", notice.getId());
            this.getBaseMapper().markFailed(notice.getId(), truncate(reason));
            return false;
        }
        if (this.getBaseMapper().switchChannel(notice.getId(), "INAPP") <= 0) {
            // 别的实例已经处理过这条
            return false;
        }
        notice.setChannel("INAPP");
        try {
            inapp.send(notice);
        } catch (RuntimeException e) {
            log.error("站内信发送失败 id={}", notice.getId(), e);
            this.getBaseMapper().markFailed(notice.getId(), truncate(e.getMessage()));
            return false;
        }
        return this.getBaseMapper().markSent(notice.getId(), LocalDateTime.now()) > 0;
    }

    @Override
    public List<NoticeView> listViews(NoticeView.Query query) {
        NoticeView.Query q = query == null ? new NoticeView.Query() : query;
        int limit = q.getLimit() == null ? 50 : Math.min(Math.max(q.getLimit(), 1), 200);
        // 负数 offset 会让 MySQL 直接报语法错，这里先夹住
        int offset = q.getOffset() == null || q.getOffset() < 0 ? 0 : q.getOffset();
        return noticeQueryMapper.selectViews(q, limit, offset);
    }

    @Override
    public NoticeView.Stats stats() {
        LocalDateTime todayStart = java.time.LocalDate.now().atStartOfDay();
        NoticeView.Stats s = new NoticeView.Stats();
        s.setPending(noticeQueryMapper.countPending());
        s.setSent(noticeQueryMapper.countSent());
        s.setFailed(noticeQueryMapper.countFailed());
        s.setTodayCreated(noticeQueryMapper.countCreatedBetween(todayStart, todayStart.plusDays(1)));
        s.setByType(noticeQueryMapper.countPendingByType());
        return s;
    }

    @Override
    public boolean requeue(Long id) {
        boolean ok = noticeQueryMapper.requeue(id) > 0;
        if (ok) {
            log.info("消息已重新排队 id={}", id);
        } else {
            log.warn("消息重新排队未生效，可能不处于失败态 id={}", id);
        }
        return ok;
    }

    private String truncate(String message) {
        if (message == null) {
            return "发送失败";
        }
        return message.length() > 255 ? message.substring(0, 255) : message;
    }
}
