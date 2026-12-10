package com.moxi.admin.controller;

import com.moxi.admin.dto.AppointmentView;
import com.moxi.appointment.entity.Appointment;
import com.moxi.appointment.service.AppointmentService;
import com.moxi.common.Result;
import com.moxi.member.entity.Member;
import com.moxi.member.mapper.MemberMapper;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class AppointmentControllerTest {

    private final AppointmentService appointmentService = mock(AppointmentService.class);
    private final MemberMapper memberMapper = mock(MemberMapper.class);
    private final AppointmentController controller =
            new AppointmentController(appointmentService, memberMapper);

    private Appointment app(long id, long memberId) {
        Appointment a = new Appointment();
        a.setId(id);
        a.setAppointNo("AP" + id);
        a.setMemberId(memberId);
        a.setProjectId(1L);
        a.setProjectName("艾灸调理");
        a.setTherapistId(2L);
        a.setTherapistName("李技师");
        a.setAppointDate(LocalDate.of(2026, 12, 14));
        a.setStartTime(LocalTime.of(10, 0));
        a.setEndTime(LocalTime.of(11, 0));
        a.setStatus(0);
        a.setSource("APP");
        return a;
    }

    private Member member(long id, String phone) {
        Member m = new Member();
        m.setId(id);
        m.setPhone(phone);
        return m;
    }

    @Test
    void byDateAttachesMemberPhone() {
        // 看板只显示 memberId 的话前台认不出是谁，手机号必须一起带出来
        when(appointmentService.listByDate(1L, LocalDate.of(2026, 12, 14)))
                .thenReturn(List.of(app(10L, 1L), app(11L, 2L)));
        when(memberMapper.selectBatchIds(any())).thenReturn(List.of(
                member(1L, "13800000001"), member(2L, "13900002222")));

        Result<List<AppointmentView>> result =
                controller.byDate(1L, LocalDate.of(2026, 12, 14));

        assertEquals(0, result.getCode());
        List<AppointmentView> rows = result.getData();
        assertEquals(2, rows.size());
        assertEquals("13800000001", rows.get(0).memberPhone());
        assertEquals("13900002222", rows.get(1).memberPhone());
        assertEquals("艾灸调理", rows.get(0).projectName());
    }

    @Test
    void byDateQueriesMembersOnceNotPerRow() {
        // 逐条查手机号会变成 N+1，一天几十单就是几十次往返
        when(appointmentService.listByDate(1L, LocalDate.of(2026, 12, 14)))
                .thenReturn(List.of(app(10L, 1L), app(11L, 1L), app(12L, 2L)));
        when(memberMapper.selectBatchIds(any())).thenReturn(List.of(
                member(1L, "13800000001"), member(2L, "13900002222")));

        controller.byDate(1L, LocalDate.of(2026, 12, 14));

        verify(memberMapper, times(1)).selectBatchIds(any());
    }

    @Test
    void byDateHandlesEmptyDayWithoutQueryingMembers() {
        when(appointmentService.listByDate(1L, LocalDate.of(2026, 12, 14)))
                .thenReturn(List.of());

        Result<List<AppointmentView>> result =
                controller.byDate(1L, LocalDate.of(2026, 12, 14));

        assertTrue(result.getData().isEmpty());
        verify(memberMapper, never()).selectBatchIds(any());
    }

    @Test
    void byDateToleratesMemberMissingPhone() {
        // 小程序注册的会员常常没有手机号，不能因此让整页 500
        when(appointmentService.listByDate(1L, LocalDate.of(2026, 12, 14)))
                .thenReturn(List.of(app(10L, 1L)));
        when(memberMapper.selectBatchIds(any())).thenReturn(List.of(member(1L, null)));

        Result<List<AppointmentView>> result =
                controller.byDate(1L, LocalDate.of(2026, 12, 14));

        assertEquals("", result.getData().get(0).memberPhone());
    }

    @Test
    void byDateToleratesDeletedMember() {
        // 会员被删了，预约还得能看，手机号留空即可
        when(appointmentService.listByDate(1L, LocalDate.of(2026, 12, 14)))
                .thenReturn(List.of(app(10L, 99L)));
        when(memberMapper.selectBatchIds(any())).thenReturn(List.of());

        Result<List<AppointmentView>> result =
                controller.byDate(1L, LocalDate.of(2026, 12, 14));

        assertNull(result.getData().get(0).memberPhone());
    }

    @Test
    void createDefaultsSourceToAdmin() {
        // 门店代客下单要能和顾客自助预约区分开，否则统计口径会混
        var req = new com.moxi.appointment.dto.CreateAppointmentRequest();
        req.setMemberId(1L);
        req.setProjectId(1L);
        req.setAppointDate(LocalDate.of(2026, 12, 14));
        req.setStartTime(LocalTime.of(10, 0));
        when(appointmentService.create(any())).thenReturn(app(10L, 1L));

        controller.create(req);

        assertEquals("ADMIN", req.getSource());
    }

    @Test
    void createKeepsExplicitSource() {
        var req = new com.moxi.appointment.dto.CreateAppointmentRequest();
        req.setMemberId(1L);
        req.setProjectId(1L);
        req.setAppointDate(LocalDate.of(2026, 12, 14));
        req.setStartTime(LocalTime.of(10, 0));
        req.setSource("PHONE");
        when(appointmentService.create(any())).thenReturn(app(10L, 1L));

        controller.create(req);

        assertEquals("PHONE", req.getSource());
    }
}
