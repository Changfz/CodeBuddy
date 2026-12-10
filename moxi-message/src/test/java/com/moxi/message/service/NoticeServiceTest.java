package com.moxi.message.service;

import com.moxi.common.BusinessException;
import com.moxi.message.dto.NoticeRequest;
import com.moxi.message.entity.Notice;
import com.moxi.message.mapper.NoticeMapper;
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
    private NoticeSender inapp;
    private NoticeServiceImpl service;

    @BeforeEach
    void setUp() {
        mapper = mock(NoticeMapper.class);
        inapp = mock(NoticeSender.class);
        when(inapp.channel()).thenReturn("INAPP");
        service = spy(new NoticeServiceImpl(List.of(inapp)));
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

        // 微信通道还没接入，保持待发，等实现上线自动补发
        assertEquals(0, service.dispatchDue(10));
        verify(mapper, never()).markSent(any(), any());
        verify(mapper, never()).markFailed(any(), any());
    }

    @Test
    void dispatchClampsBatchSize() {
        when(mapper.selectDue(any(), eq(200))).thenReturn(List.of());
        service.dispatchDue(99999);
        verify(mapper).selectDue(any(), eq(200));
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
}
