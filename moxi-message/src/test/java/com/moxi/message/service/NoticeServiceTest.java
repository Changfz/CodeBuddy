package com.moxi.message.service;

import com.moxi.common.BusinessException;
import com.moxi.message.dto.NoticeRequest;
import com.moxi.message.dto.NoticeView;
import com.moxi.message.entity.Notice;
import com.moxi.message.mapper.NoticeMapper;
import com.moxi.message.mapper.NoticeQueryMapper;
import com.moxi.message.sender.ChannelUnreachableException;
import com.moxi.message.sender.NoticeSender;
import com.moxi.message.service.impl.NoticeServiceImpl;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DuplicateKeyException;

import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class NoticeServiceTest {

    private NoticeMapper mapper;
    private NoticeQueryMapper queryMapper;
    private NoticeSender inapp;
    private NoticeServiceImpl service;

    @BeforeEach
    void setUp() {
        mapper = mock(NoticeMapper.class);
        queryMapper = mock(NoticeQueryMapper.class);
        inapp = mock(NoticeSender.class);
        when(inapp.channel()).thenReturn("INAPP");
        service = spy(new NoticeServiceImpl(List.of(inapp), queryMapper));
        lenient().doReturn(mapper).when(service).getBaseMapper();
        lenient().doReturn(true).when(service).save(any(Notice.class));
    }

    private NoticeRequest request(String type) {
        NoticeRequest r = new NoticeRequest();
        r.setMemberId(1L);
        r.setNoticeType(type);
        r.setTitle("标题");
        r.setContent("内容");
        r.setBizNo("B001");
        return r;
    }

    @Test
    void createDefaultsChannelAndStatus() {
        Notice notice = service.createIfAbsent(request("APPOINT_REMIND"));

        assertNotNull(notice);
        assertEquals("INAPP", notice.getChannel());
        assertEquals(0, notice.getSendStatus());
        assertEquals(1L, notice.getStoreId());
    }

    @Test
    void createDefaultsPlanTimeToNow() {
        // 不给计划时间就当场发。留空的话 selectDue 的 plan_time IS NOT NULL 永远筛不到它
        LocalDateTime before = LocalDateTime.now().minusSeconds(1);
        Notice notice = service.createIfAbsent(request("CARD_EXPIRE"));

        assertNotNull(notice.getPlanTime());
        assertTrue(notice.getPlanTime().isAfter(before));
    }

    @Test
    void createKeepsGivenPlanTime() {
        LocalDateTime plan = LocalDateTime.now().plusDays(3).withNano(0);
        NoticeRequest r = request("APPOINT_REMIND");
        r.setPlanTime(plan);

        assertEquals(plan, service.createIfAbsent(r).getPlanTime());
    }

    @Test
    void duplicateIsSwallowed() {
        doThrow(new DuplicateKeyException("dup")).when(service).save(any(Notice.class));

        // 同一预约重复扫描不该报错，只是不新增
        assertNull(service.createIfAbsent(request("APPOINT_REMIND")));
    }

    @Test
    void missingMemberIsRejected() {
        NoticeRequest r = request("APPOINT_REMIND");
        r.setMemberId(null);
        assertThrows(BusinessException.class, () -> service.createIfAbsent(r));
    }

    @Test
    void missingTypeOrTitleIsRejected() {
        NoticeRequest noType = request(null);
        assertThrows(BusinessException.class, () -> service.createIfAbsent(noType));

        NoticeRequest noTitle = request("CARD_EXPIRE");
        noTitle.setTitle(null);
        assertThrows(BusinessException.class, () -> service.createIfAbsent(noTitle));
    }

    @Test
    void dispatchSendsAndMarksSent() {
        Notice notice = new Notice();
        notice.setId(5L);
        notice.setChannel("INAPP");
        when(mapper.selectDue(any(), eq(10))).thenReturn(List.of(notice));
        when(mapper.markSent(eq(5L), any())).thenReturn(1);

        int sent = service.dispatchDue(10);

        assertEquals(1, sent);
        verify(inapp).send(notice);
    }

    @Test
    void dispatchSkipsWhenAnotherInstanceClaimed() {
        Notice notice = new Notice();
        notice.setId(5L);
        notice.setChannel("INAPP");
        when(mapper.selectDue(any(), eq(10))).thenReturn(List.of(notice));
        // 抢占失败：别的实例已经在发
        when(mapper.markSent(eq(5L), any())).thenReturn(0);

        assertEquals(0, service.dispatchDue(10));
    }

    @Test
    void dispatchRecordsFailureReason() {
        Notice notice = new Notice();
        notice.setId(6L);
        notice.setChannel("INAPP");
        when(mapper.selectDue(any(), eq(10))).thenReturn(List.of(notice));
        doThrow(new IllegalStateException("通道异常")).when(inapp).send(notice);

        assertEquals(0, service.dispatchDue(10));
        verify(mapper).markFailed(eq(6L), contains("通道异常"));
        verify(mapper, never()).markSent(eq(6L), any());
    }

    @Test
    void dispatchSkipsChannelWithoutSender() {
        Notice notice = new Notice();
        notice.setId(7L);
        notice.setChannel("WECHAT");
        when(mapper.selectDue(any(), eq(10))).thenReturn(List.of(notice));

        // 微信通道默认关着（moxi.message.wechat.enabled=false 时不注册 Bean），
        // 消息保持待发，等开关打开后自动补发
        assertEquals(0, service.dispatchDue(10));
        verify(mapper, never()).markSent(any(), any());
        verify(mapper, never()).markFailed(any(), any());
    }

    @Test
    void dispatchRecordsWechatFailureReason() {
        NoticeSender wechat = mock(NoticeSender.class);
        when(wechat.channel()).thenReturn("WECHAT");
        NoticeServiceImpl withWechat = spy(new NoticeServiceImpl(List.of(inapp, wechat), queryMapper));
        lenient().doReturn(mapper).when(withWechat).getBaseMapper();

        Notice notice = new Notice();
        notice.setId(9L);
        notice.setChannel("WECHAT");
        when(mapper.selectDue(any(), eq(10))).thenReturn(List.of(notice));
        doThrow(new BusinessException(com.moxi.common.ErrorCode.WECHAT_ERROR, "会员没有订阅这条消息"))
                .when(wechat).send(notice);

        // 通道接上之后，发不出去要写清原因，管理员才能在消息中心看到「为什么没发」
        assertEquals(0, withWechat.dispatchDue(10));
        verify(mapper).markFailed(eq(9L), contains("会员没有订阅这条消息"));
    }

    @Test
    void dispatchClampsBatchSize() {
        when(mapper.selectDue(any(), eq(200))).thenReturn(List.of());
        service.dispatchDue(99999);
        verify(mapper).selectDue(any(), eq(200));
    }

    @Test
    void dispatchFallsBackToInAppWhenChannelCannotReachMember() {
        NoticeSender wechat = mock(NoticeSender.class);
        when(wechat.channel()).thenReturn("WECHAT");
        NoticeServiceImpl withWechat = spy(new NoticeServiceImpl(List.of(inapp, wechat), queryMapper));
        lenient().doReturn(mapper).when(withWechat).getBaseMapper();

        Notice notice = new Notice();
        notice.setId(11L);
        notice.setChannel("WECHAT");
        when(mapper.selectDue(any(), eq(10))).thenReturn(List.of(notice));
        doThrow(new ChannelUnreachableException("该会员还没在小程序登录过"))
                .when(wechat).send(notice);
        when(mapper.switchChannel(11L, "INAPP")).thenReturn(1);
        when(mapper.markSent(eq(11L), any())).thenReturn(1);

        // 微信联系不上人，但站内信照样能看到，所以算送达，不该让人去点「重新排队」
        assertEquals(1, withWechat.dispatchDue(10));
        verify(mapper).switchChannel(11L, "INAPP");
        verify(inapp).send(notice);
        verify(mapper, never()).markFailed(eq(11L), any());
    }

    @Test
    void dispatchLeavesNoticeAloneWhenFallbackClaimedElsewhere() {
        NoticeSender wechat = mock(NoticeSender.class);
        when(wechat.channel()).thenReturn("WECHAT");
        NoticeServiceImpl withWechat = spy(new NoticeServiceImpl(List.of(inapp, wechat), queryMapper));
        lenient().doReturn(mapper).when(withWechat).getBaseMapper();

        Notice notice = new Notice();
        notice.setId(12L);
        notice.setChannel("WECHAT");
        when(mapper.selectDue(any(), eq(10))).thenReturn(List.of(notice));
        doThrow(new ChannelUnreachableException("该会员还没在小程序登录过"))
                .when(wechat).send(notice);
        // 别的实例已经把这条改成站内信了
        when(mapper.switchChannel(12L, "INAPP")).thenReturn(0);

        assertEquals(0, withWechat.dispatchDue(10));
        verify(inapp, never()).send(any());
    }

    @Test
    void markReadDelegatesToScopedUpdate() {
        when(mapper.markRead(3L, 1L)).thenReturn(1);
        assertTrue(service.markRead(3L, 1L));

        when(mapper.markRead(3L, 2L)).thenReturn(0);
        assertFalse(service.markRead(3L, 2L));
    }

    @Test
    void failureReasonIsTruncatedToColumnWidth() {
        Notice notice = new Notice();
        notice.setId(8L);
        notice.setChannel("INAPP");
        when(mapper.selectDue(any(), eq(10))).thenReturn(List.of(notice));
        doThrow(new IllegalStateException("x".repeat(400))).when(inapp).send(notice);

        service.dispatchDue(10);

        verify(mapper).markFailed(eq(8L), argThat(reason -> reason.length() == 255));
    }

    @Test
    void listAndUnreadAreMemberScoped() {
        when(mapper.countUnread(1L)).thenReturn(3);
        assertEquals(3, service.countUnread(1L));
        verify(mapper).countUnread(1L);
    }

    @Test
    void listViewsClampsLimit() {
        when(queryMapper.selectViews(any(NoticeView.Query.class), anyInt(), anyInt())).thenReturn(List.of());
        NoticeView.Query q = new NoticeView.Query();
        q.setLimit(9999);
        service.listViews(q);
        verify(queryMapper).selectViews(any(NoticeView.Query.class), eq(200), eq(0));
    }

    @Test
    void listViewsDefaultsToFifty() {
        when(queryMapper.selectViews(any(NoticeView.Query.class), anyInt(), anyInt())).thenReturn(List.of());
        service.listViews(null);
        verify(queryMapper).selectViews(any(NoticeView.Query.class), eq(50), eq(0));
    }

    /** 没有 offset 的话第 51 条之后在页面上永远翻不到。 */
    @Test
    void listViewsPassesOffset() {
        when(queryMapper.selectViews(any(NoticeView.Query.class), anyInt(), anyInt())).thenReturn(List.of());
        NoticeView.Query q = new NoticeView.Query();
        q.setOffset(50);
        service.listViews(q);
        verify(queryMapper).selectViews(any(NoticeView.Query.class), eq(50), eq(50));
    }

    /** 负数 offset 会让 MySQL 直接语法报错，必须先夹到 0。 */
    @Test
    void listViewsClampsNegativeOffset() {
        when(queryMapper.selectViews(any(NoticeView.Query.class), anyInt(), anyInt())).thenReturn(List.of());
        NoticeView.Query q = new NoticeView.Query();
        q.setOffset(-1);
        service.listViews(q);
        verify(queryMapper).selectViews(any(NoticeView.Query.class), eq(50), eq(0));
    }

    @Test
    void statsAggregatesFourCountersAndTypeBreakdown() {
        when(queryMapper.countPending()).thenReturn(5);
        when(queryMapper.countSent()).thenReturn(12);
        when(queryMapper.countFailed()).thenReturn(2);
        when(queryMapper.countCreatedBetween(any(), any())).thenReturn(4);
        NoticeView.TypeCount tc = new NoticeView.TypeCount();
        tc.setNoticeType("APPOINT_REMIND");
        tc.setCount(5);
        when(queryMapper.countPendingByType()).thenReturn(List.of(tc));

        NoticeView.Stats s = service.stats();
        assertEquals(5, s.getPending());
        assertEquals(12, s.getSent());
        assertEquals(2, s.getFailed());
        assertEquals(4, s.getTodayCreated());
        assertEquals(1, s.getByType().size());
        assertEquals("APPOINT_REMIND", s.getByType().get(0).getNoticeType());
    }

    @Test
    void requeueOnlyTouchesFailedRows() {
        when(queryMapper.requeue(9L)).thenReturn(1);
        assertTrue(service.requeue(9L));

        // 已发送的消息不能被重置回待发，否则会重复推送
        when(queryMapper.requeue(10L)).thenReturn(0);
        assertFalse(service.requeue(10L));
    }
}
