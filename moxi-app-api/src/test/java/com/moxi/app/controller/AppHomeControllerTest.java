package com.moxi.app.controller;

import com.moxi.account.entity.MemberCard;
import com.moxi.account.entity.MemberLevel;
import com.moxi.account.service.MemberCardService;
import com.moxi.account.service.MemberLevelService;
import com.moxi.account.service.PointsService;
import com.moxi.appointment.entity.Appointment;
import com.moxi.appointment.service.AppointmentService;
import com.moxi.common.BusinessException;
import com.moxi.common.Result;
import com.moxi.member.entity.Member;
import com.moxi.member.service.MemberService;
import com.moxi.message.service.NoticeService;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class AppHomeControllerTest {

    private AppHomeController build(MemberService members, MemberLevelService levels,
                                    MemberCardService cards, PointsService points,
                                    NoticeService notices, AppointmentService appts) {
        return new AppHomeController(members, levels, cards, points, notices, appts);
    }

    private Member member(long id, String phone, int pts) {
        Member m = new Member();
        m.setId(id);
        m.setPhone(phone);
        m.setPoints(pts);
        return m;
    }

    private MemberCard card(String type, String balance, Integer times) {
        MemberCard c = new MemberCard();
        c.setCardType(type);
        c.setBalance(balance == null ? null : new BigDecimal(balance));
        c.setRemainingTimes(times);
        return c;
    }

    private Appointment appt(LocalDate date, int status) {
        Appointment a = new Appointment();
        a.setAppointDate(date);
        a.setStatus(status);
        return a;
    }

    @Test
    void homeAggregatesEverythingInOneCall() {
        MemberService members = mock(MemberService.class);
        MemberLevelService levels = mock(MemberLevelService.class);
        MemberCardService cards = mock(MemberCardService.class);
        PointsService points = mock(PointsService.class);
        NoticeService notices = mock(NoticeService.class);
        AppointmentService appts = mock(AppointmentService.class);

        when(members.findById(1L)).thenReturn(member(1L, "13500001111", 320));
        MemberLevel lv = new MemberLevel();
        lv.setId(2L);
        lv.setName("银卡");
        lv.setDiscountRate(new BigDecimal("0.9"));
        when(levels.levelOf(1L)).thenReturn(lv);
        when(cards.listByMember(1L, 1)).thenReturn(List.of(
                card("STORED", "150.00", null),
                card("TIMES", null, 6),
                card("TIMES", null, 4)));
        when(notices.countUnread(1L)).thenReturn(2);
        when(appts.listByMember(1L)).thenReturn(List.of());

        Map<String, Object> data = build(members, levels, cards, points, notices, appts)
                .home(1L).getData();

        assertEquals(320, data.get("points"));
        assertEquals("13500001111", data.get("phone"));
        assertEquals(2, data.get("unreadNotices"));

        @SuppressWarnings("unchecked")
        Map<String, Object> cardView = (Map<String, Object>) data.get("cards");
        assertEquals(3, cardView.get("activeCount"));
        assertEquals(1, cardView.get("storedCount"));
        assertEquals(2, cardView.get("timesCount"));
        assertEquals(0, new BigDecimal("150.00").compareTo((BigDecimal) cardView.get("balance")));
        assertEquals(10, cardView.get("remainingTimes"));

        @SuppressWarnings("unchecked")
        Map<String, Object> levelView = (Map<String, Object>) data.get("level");
        assertEquals("银卡", levelView.get("name"));
    }

    @Test
    void memberWithoutLevelShowsOrdinaryMember() {
        // 首页写「未评级」很奇怪，兜底成「普通会员」、不打折
        MemberService members = mock(MemberService.class);
        MemberLevelService levels = mock(MemberLevelService.class);
        MemberCardService cards = mock(MemberCardService.class);
        when(members.findById(1L)).thenReturn(member(1L, "135", 0));
        when(levels.levelOf(1L)).thenReturn(null);
        when(cards.listByMember(1L, 1)).thenReturn(List.of());
        when(mock(AppointmentService.class).listByMember(1L)).thenReturn(List.of());

        Map<String, Object> data = build(members, levels, cards, mock(PointsService.class),
                mock(NoticeService.class), mock(AppointmentService.class)).home(1L).getData();

        @SuppressWarnings("unchecked")
        Map<String, Object> levelView = (Map<String, Object>) data.get("level");
        assertEquals("普通会员", levelView.get("name"));
        assertEquals(BigDecimal.ONE, levelView.get("discountRate"));
        assertNull(levelView.get("id"));
    }

    @Test
    void nextAppointmentSkipsFinishedOnes() {
        // 状态码：0 待确认 / 1 已确认 / 2 已到店 / 3 已完成 / 4 已取消 / 5 爽约。
        // 已到店及之后的状态挂在首页上没有意义。
        MemberService members = mock(MemberService.class);
        MemberLevelService levels = mock(MemberLevelService.class);
        MemberCardService cards = mock(MemberCardService.class);
        AppointmentService appts = mock(AppointmentService.class);
        when(members.findById(1L)).thenReturn(member(1L, "135", 0));
        when(levels.levelOf(1L)).thenReturn(null);
        when(cards.listByMember(1L, 1)).thenReturn(List.of());
        when(appts.listByMember(1L)).thenReturn(List.of(
                appt(LocalDate.now().plusDays(1), 2),   // 已到店，跳过
                appt(LocalDate.now().plusDays(4), 0),   // 待确认，保留
                appt(LocalDate.now().plusDays(3), 1),   // 已确认，更近，应选中
                appt(LocalDate.now().plusDays(2), 4),   // 已取消，跳过
                appt(LocalDate.now().minusDays(2), 1))); // 过去的不算

        Map<String, Object> data = build(members, levels, cards, mock(PointsService.class),
                mock(NoticeService.class), appts).home(1L).getData();

        Appointment next = (Appointment) data.get("nextAppointment");
        assertNotNull(next);
        assertEquals(LocalDate.now().plusDays(3), next.getAppointDate());
    }

    @Test
    void arrivedAppointmentIsNotUpcoming() {
        // 已到店（2）比已确认（1）更近，但它已经不是「下次预约」了。
        // 早先这里把 2 当成「已确认」，首页会一直挂着已经做完的单。
        MemberService members = mock(MemberService.class);
        MemberLevelService levels = mock(MemberLevelService.class);
        MemberCardService cards = mock(MemberCardService.class);
        AppointmentService appts = mock(AppointmentService.class);
        when(members.findById(1L)).thenReturn(member(1L, "135", 0));
        when(levels.levelOf(1L)).thenReturn(null);
        when(cards.listByMember(1L, 1)).thenReturn(List.of());
        when(appts.listByMember(1L)).thenReturn(List.of(
                appt(LocalDate.now().plusDays(1), 2),   // 已到店，必须跳过
                appt(LocalDate.now().plusDays(6), 1))); // 已确认，才是下次预约

        Map<String, Object> data = build(members, levels, cards, mock(PointsService.class),
                mock(NoticeService.class), appts).home(1L).getData();

        Appointment next = (Appointment) data.get("nextAppointment");
        assertNotNull(next);
        assertEquals(LocalDate.now().plusDays(6), next.getAppointDate());
    }

    @Test
    void noUpcomingAppointmentIsNull() {
        MemberService members = mock(MemberService.class);
        MemberLevelService levels = mock(MemberLevelService.class);
        MemberCardService cards = mock(MemberCardService.class);
        AppointmentService appts = mock(AppointmentService.class);
        when(members.findById(1L)).thenReturn(member(1L, "135", 0));
        when(levels.levelOf(1L)).thenReturn(null);
        when(cards.listByMember(1L, 1)).thenReturn(List.of());
        when(appts.listByMember(1L)).thenReturn(List.of(appt(LocalDate.now(), 3)));

        Map<String, Object> data = build(members, levels, cards, mock(PointsService.class),
                mock(NoticeService.class), appts).home(1L).getData();

        assertNull(data.get("nextAppointment"));
    }

    @Test
    void missingMemberIsNotFound() {
        MemberService members = mock(MemberService.class);
        when(members.findById(1L)).thenReturn(null);

        assertThrows(BusinessException.class,
                () -> build(members, mock(MemberLevelService.class), mock(MemberCardService.class),
                        mock(PointsService.class), mock(NoticeService.class),
                        mock(AppointmentService.class)).home(1L));
    }

    @Test
    void nullPointsCountsAsZero() {
        MemberService members = mock(MemberService.class);
        MemberLevelService levels = mock(MemberLevelService.class);
        MemberCardService cards = mock(MemberCardService.class);
        Member m = member(1L, "135", 0);
        m.setPoints(null);
        when(members.findById(1L)).thenReturn(m);
        when(levels.levelOf(1L)).thenReturn(null);
        when(cards.listByMember(1L, 1)).thenReturn(List.of());

        Map<String, Object> data = build(members, levels, cards, mock(PointsService.class),
                mock(NoticeService.class), mock(AppointmentService.class)).home(1L).getData();

        assertEquals(0, data.get("points"));
    }
}
