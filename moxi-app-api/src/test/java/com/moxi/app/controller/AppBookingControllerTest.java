package com.moxi.app.controller;

import com.moxi.appointment.dto.CreateAppointmentRequest;
import com.moxi.appointment.entity.Appointment;
import com.moxi.appointment.service.AppointmentService;
import com.moxi.appointment.service.CheckoutService;
import com.moxi.appointment.service.ScheduleService;
import com.moxi.common.BusinessException;
import com.moxi.goods.service.ProjectService;
import com.moxi.system.service.SysUserService;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.time.LocalDate;
import java.time.LocalTime;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class AppBookingControllerTest {

    private final AppointmentService appointmentService = mock(AppointmentService.class);
    private final CheckoutService checkoutService = mock(CheckoutService.class);
    private final ProjectService projectService = mock(ProjectService.class);
    private final ScheduleService scheduleService = mock(ScheduleService.class);
    private final SysUserService sysUserService = mock(SysUserService.class);
    private final AppBookingController controller = new AppBookingController(
            appointmentService, checkoutService, projectService, scheduleService, sysUserService);

    private CreateAppointmentRequest validRequest() {
        CreateAppointmentRequest r = new CreateAppointmentRequest();
        r.setProjectId(1L);
        r.setAppointDate(LocalDate.now().plusDays(1));
        r.setStartTime(LocalTime.of(10, 0));
        return r;
    }

    @Test
    void createForcesTokenMemberAndAppSource() {
        CreateAppointmentRequest request = validRequest();
        // 前端伪造 memberId 和 source，必须被服务端覆盖
        request.setMemberId(999L);
        request.setSource("ADMIN");
        when(appointmentService.create(any())).thenReturn(new Appointment());

        controller.create(7L, request);

        ArgumentCaptor<CreateAppointmentRequest> captor =
                ArgumentCaptor.forClass(CreateAppointmentRequest.class);
        verify(appointmentService).create(captor.capture());
        assertEquals(7L, captor.getValue().getMemberId());
        assertEquals("APP", captor.getValue().getSource());
    }

    @Test
    void createRejectsPastDate() {
        CreateAppointmentRequest request = validRequest();
        request.setAppointDate(LocalDate.now().minusDays(1));

        BusinessException ex = assertThrows(BusinessException.class,
                () -> controller.create(7L, request));
        assertTrue(ex.getMessage().contains("过去"));
        verify(appointmentService, never()).create(any());
    }

    @Test
    void createRequiresProject() {
        CreateAppointmentRequest request = validRequest();
        request.setProjectId(null);

        BusinessException ex = assertThrows(BusinessException.class,
                () -> controller.create(7L, request));
        assertTrue(ex.getMessage().contains("项目"));
    }

    @Test
    void createRequiresTime() {
        CreateAppointmentRequest request = validRequest();
        request.setStartTime(null);

        assertThrows(BusinessException.class, () -> controller.create(7L, request));
    }

    @Test
    void cancelRejectsOtherMembersAppointment() {
        Appointment other = new Appointment();
        other.setId(3L);
        other.setMemberId(99L);
        when(appointmentService.findById(3L)).thenReturn(other);

        BusinessException ex = assertThrows(BusinessException.class,
                () -> controller.cancel(7L, 3L, null));
        assertTrue(ex.getMessage().contains("预约不存在"));
        verify(appointmentService, never()).cancel(anyLong(), anyString());
    }

    @Test
    void cancelUsesDefaultReasonWhenBodyMissing() {
        Appointment own = new Appointment();
        own.setId(3L);
        own.setMemberId(7L);
        when(appointmentService.findById(3L)).thenReturn(own);
        when(appointmentService.cancel(3L, "会员自助取消")).thenReturn(own);

        controller.cancel(7L, 3L, null);

        verify(appointmentService).cancel(3L, "会员自助取消");
    }

    @Test
    void cancelKeepsCallerReason() {
        Appointment own = new Appointment();
        own.setId(3L);
        own.setMemberId(7L);
        when(appointmentService.findById(3L)).thenReturn(own);
        AppBookingController.CancelRequest body = new AppBookingController.CancelRequest();
        body.setReason("临时有事");

        controller.cancel(7L, 3L, body);

        verify(appointmentService).cancel(3L, "临时有事");
    }
}
