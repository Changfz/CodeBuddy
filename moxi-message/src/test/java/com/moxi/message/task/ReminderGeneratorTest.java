package com.moxi.message.task;

import com.moxi.account.entity.MemberCard;
import com.moxi.account.mapper.MemberCardMapper;
import com.moxi.appointment.mapper.AppointmentMapper;
import com.moxi.message.dto.NoticeRequest;
import com.moxi.message.entity.Notice;
import com.moxi.message.service.NoticeService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class ReminderGeneratorTest {

    private MemberCardMapper memberCardMapper;
    private NoticeService noticeService;
    private ReminderGenerator generator;

    @BeforeEach
    void setUp() {
        memberCardMapper = mock(MemberCardMapper.class);
        noticeService = mock(NoticeService.class);
        generator = new ReminderGenerator(mock(AppointmentMapper.class), memberCardMapper, noticeService);
    }

    private MemberCard card(String type, String name) {
        MemberCard c = new MemberCard();
        c.setId(7L);
        c.setStoreId(1L);
        c.setMemberId(2L);
        c.setCardType(type);
        c.setCardName(name);
        c.setStatus(2);
        return c;
    }

    @Test
    void exhaustReminderWordingForTimesCard() {
        when(memberCardMapper.selectList(any())).thenReturn(List.of(card("TIMES", "十次卡")));
        when(noticeService.createIfAbsent(any(NoticeRequest.class))).thenReturn(new Notice());

        assertEquals(1, generator.generateCardExhaustReminders());

        ArgumentCaptor<NoticeRequest> captor = ArgumentCaptor.forClass(NoticeRequest.class);
        verify(noticeService).createIfAbsent(captor.capture());
        NoticeRequest request = captor.getValue();
        assertEquals("CARD_EXHAUST", request.getNoticeType());
        assertEquals("次卡次数已用完", request.getTitle());
        assertTrue(request.getContent().contains("次数已用完"));
        assertEquals("7", request.getBizNo());
    }

    @Test
    void exhaustReminderWordingForStoredCard() {
        when(memberCardMapper.selectList(any())).thenReturn(List.of(card("STORED", "五百储值卡")));
        when(noticeService.createIfAbsent(any(NoticeRequest.class))).thenReturn(new Notice());

        assertEquals(1, generator.generateCardExhaustReminders());

        ArgumentCaptor<NoticeRequest> captor = ArgumentCaptor.forClass(NoticeRequest.class);
        verify(noticeService).createIfAbsent(captor.capture());
        // 储值卡余额扣到 0 也是 status=2，不能说成「次数已用完」
        assertEquals("储值卡余额已用完", captor.getValue().getTitle());
        assertTrue(captor.getValue().getContent().contains("余额已用完"));
    }

    @Test
    void exhaustReminderCountsOnlyNewlyCreated() {
        when(memberCardMapper.selectList(any())).thenReturn(List.of(card("TIMES", "十次卡")));
        // 唯一键拦下重复：createIfAbsent 返回 null 表示这条早就提醒过
        when(noticeService.createIfAbsent(any(NoticeRequest.class))).thenReturn(null);

        assertEquals(0, generator.generateCardExhaustReminders());
    }
}
