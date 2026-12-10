package com.moxi.appointment.service;

import com.moxi.appointment.dto.CreateAppointmentRequest;
import com.moxi.appointment.entity.Appointment;
import com.moxi.appointment.entity.Schedule;
import com.moxi.appointment.enums.AppointmentStatus;
import com.moxi.appointment.mapper.AppointmentMapper;
import com.moxi.appointment.mapper.ScheduleMapper;
import com.moxi.appointment.service.impl.AppointmentServiceImpl;
import com.moxi.common.BusinessException;
import com.moxi.goods.entity.Project;
import com.moxi.goods.service.ProjectService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDate;
import java.time.LocalTime;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class AppointmentServiceTest {

    @Mock
    private ProjectService projectService;
    @Mock
    private AppointmentMapper appointmentMapper;
    @Mock
    private ScheduleMapper scheduleMapper;

    private AppointmentServiceImpl service;

    @BeforeEach
    void setUp() {
        service = spy(new AppointmentServiceImpl(projectService, scheduleMapper));
        lenient().doReturn(appointmentMapper).when(service).getBaseMapper();
        // 技师当天在班：inShift 走 selectCount
        lenient().doReturn(1L).when(scheduleMapper).selectCount(any());
        lenient().doReturn(true).when(service).save(any(Appointment.class));
    }

    private Project project(int duration) {
        Project p = new Project();
        p.setId(1L);
        p.setName("艾灸调理");
        p.setDurationMin(duration);
        return p;
    }

    /** 默认技师当天 09:00-18:00 在班，覆盖测试里的 10:00 预约。 */
    private Schedule shift() {
        Schedule s = new Schedule();
        s.setTherapistId(3L);
        s.setScheduleDate(LocalDate.of(2026, 12, 11));
        s.setStartTime(LocalTime.of(9, 0));
        s.setEndTime(LocalTime.of(18, 0));
        return s;
    }

    private CreateAppointmentRequest request() {
        CreateAppointmentRequest req = new CreateAppointmentRequest();
        req.setMemberId(9L);
        req.setProjectId(1L);
        req.setTherapistId(3L);
        req.setAppointDate(LocalDate.of(2026, 12, 11));
        req.setStartTime(LocalTime.of(10, 0));
        return req;
    }

    @Test
    void createDerivesEndTimeFromProjectDuration() {
        when(projectService.findById(1L)).thenReturn(project(60));
        when(appointmentMapper.countConflict(any(), any(), any(), any())).thenReturn(0);

        Appointment app = service.create(request());

        assertEquals(LocalTime.of(11, 0), app.getEndTime());
        assertEquals("艾灸调理", app.getProjectName());
        assertEquals(AppointmentStatus.PENDING.getCode(), app.getStatus());
        assertTrue(app.getAppointNo().startsWith("AP"));
    }

    @Test
    void createRejectsTherapistConflict() {
        when(projectService.findById(1L)).thenReturn(project(60));
        when(appointmentMapper.countConflict(any(), any(), any(), any())).thenReturn(1);

        BusinessException ex = assertThrows(BusinessException.class, () -> service.create(request()));
        assertTrue(ex.getMessage().contains("该技师此时段已有预约"));
        verify(service, never()).save(any(Appointment.class));
    }

    @Test
    void createRejectsMissingProject() {
        when(projectService.findById(1L)).thenReturn(null);
        BusinessException ex = assertThrows(BusinessException.class, () -> service.create(request()));
        assertTrue(ex.getMessage().contains("项目不存在"));
    }

    @Test
    void createRejectsEndBeforeStart() {
        when(projectService.findById(1L)).thenReturn(project(60));
        CreateAppointmentRequest req = request();
        req.setEndTime(LocalTime.of(9, 0));

        BusinessException ex = assertThrows(BusinessException.class, () -> service.create(req));
        assertTrue(ex.getMessage().contains("结束时间必须晚于开始时间"));
    }

    @Test
    void createRejectsMissingMember() {
        CreateAppointmentRequest req = request();
        req.setMemberId(null);
        BusinessException ex = assertThrows(BusinessException.class, () -> service.create(req));
        assertTrue(ex.getMessage().contains("会员不能为空"));
    }

    @Test
    void confirmTransitsFromPending() {
        Appointment app = new Appointment();
        app.setId(50L);
        app.setStatus(AppointmentStatus.PENDING.getCode());
        doReturn(app).when(service).findById(50L);
        when(appointmentMapper.transit(50L, AppointmentStatus.PENDING.getCode(),
                AppointmentStatus.CONFIRMED.getCode())).thenReturn(1);

        Appointment result = service.confirm(50L);

        assertNotNull(result);
        verify(appointmentMapper).transit(50L, AppointmentStatus.PENDING.getCode(),
                AppointmentStatus.CONFIRMED.getCode());
    }

    @Test
    void confirmRejectsWhenStateAlreadyChanged() {
        Appointment app = new Appointment();
        app.setId(50L);
        app.setStatus(AppointmentStatus.COMPLETED.getCode());
        doReturn(app).when(service).findById(50L);
        when(appointmentMapper.transit(50L, AppointmentStatus.PENDING.getCode(),
                AppointmentStatus.CONFIRMED.getCode())).thenReturn(0);

        BusinessException ex = assertThrows(BusinessException.class, () -> service.confirm(50L));
        assertTrue(ex.getMessage().contains("状态已变更"));
    }

    @Test
    void cancelRejectsCompletedAppointment() {
        Appointment app = new Appointment();
        app.setId(50L);
        app.setStatus(AppointmentStatus.COMPLETED.getCode());
        doReturn(app).when(service).findById(50L);

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.cancel(50L, "客户临时有事"));
        assertTrue(ex.getMessage().contains("已完成的预约不能取消"));
    }

    @Test
    void cancelWritesReason() {
        Appointment app = new Appointment();
        app.setId(50L);
        app.setStatus(AppointmentStatus.CONFIRMED.getCode());
        doReturn(app, app).when(service).findById(50L);

        service.cancel(50L, "客户临时有事");

        verify(service).updateById(argThat((Appointment a) ->
                a.getStatus() == AppointmentStatus.CANCELLED.getCode()
                        && "客户临时有事".equals(a.getCancelReason())));
    }
}
