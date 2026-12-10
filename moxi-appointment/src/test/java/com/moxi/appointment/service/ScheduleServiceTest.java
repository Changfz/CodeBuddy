package com.moxi.appointment.service;

import com.moxi.appointment.dto.BatchScheduleRequest;
import com.moxi.appointment.dto.ScheduleRequest;
import com.moxi.appointment.dto.SlotView;
import com.moxi.appointment.entity.Appointment;
import com.moxi.appointment.entity.Schedule;
import com.moxi.appointment.mapper.AppointmentMapper;
import com.moxi.appointment.mapper.ScheduleMapper;
import com.moxi.appointment.service.impl.ScheduleServiceImpl;
import com.moxi.common.BusinessException;
import com.moxi.goods.entity.Project;
import com.moxi.goods.service.ProjectService;
import com.moxi.system.entity.SysUser;
import com.moxi.system.service.SysUserService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class ScheduleServiceTest {

    private static final LocalDate DAY = LocalDate.of(2026, 12, 11);

    @Mock
    private AppointmentMapper appointmentMapper;
    @Mock
    private ProjectService projectService;
    @Mock
    private SysUserService sysUserService;
    @Mock
    private ScheduleMapper scheduleMapper;

    private ScheduleServiceImpl service;

    @BeforeEach
    void setUp() {
        service = spy(new ScheduleServiceImpl(appointmentMapper, projectService, sysUserService));
        lenient().doReturn(scheduleMapper).when(service).getBaseMapper();
        lenient().doReturn(true).when(service).save(any(Schedule.class));
    }

    private SysUser therapist(String role) {
        SysUser u = new SysUser();
        u.setId(3L);
        u.setStoreId(1L);
        u.setRealName("王技师");
        u.setRoleCode(role);
        u.setStatus(1);
        return u;
    }

    private ScheduleRequest request(LocalTime start, LocalTime end) {
        ScheduleRequest r = new ScheduleRequest();
        r.setTherapistId(3L);
        r.setScheduleDate(DAY);
        r.setStartTime(start);
        r.setEndTime(end);
        return r;
    }

    private Schedule shift(LocalTime start, LocalTime end) {
        Schedule s = new Schedule();
        s.setId(7L);
        s.setStoreId(1L);
        s.setTherapistId(3L);
        s.setTherapistName("王技师");
        s.setScheduleDate(DAY);
        s.setStartTime(start);
        s.setEndTime(end);
        return s;
    }

    private Appointment booked(LocalTime start, LocalTime end) {
        Appointment a = new Appointment();
        a.setTherapistId(3L);
        a.setAppointDate(DAY);
        a.setStartTime(start);
        a.setEndTime(end);
        a.setStatus(1);
        return a;
    }

    // ---------- 建班次 ----------

    @Test
    void createTakesNameFromSysUser() {
        when(sysUserService.findById(3L)).thenReturn(therapist("THERAPIST"));
        when(scheduleMapper.countOverlap(any(), any(), any(), any(), any())).thenReturn(0);
        ScheduleRequest r = request(LocalTime.of(9, 0), LocalTime.of(18, 0));
        // 前端传错名字也不能落库
        r.setTherapistName("张三");

        Schedule s = service.create(r);

        assertEquals("王技师", s.getTherapistName());
        assertEquals(1L, s.getStoreId());
    }

    @Test
    void createRejectsNonTherapist() {
        when(sysUserService.findById(3L)).thenReturn(therapist("MANAGER"));

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.create(request(LocalTime.of(9, 0), LocalTime.of(18, 0))));
        assertTrue(ex.getMessage().contains("不是技师"));
        verify(service, never()).save(any(Schedule.class));
    }

    @Test
    void createRejectsEndBeforeStart() {
        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.create(request(LocalTime.of(18, 0), LocalTime.of(9, 0))));
        assertTrue(ex.getMessage().contains("下班时间必须晚于上班时间"));
    }

    @Test
    void updateExcludesItselfFromOverlapCheck() {
        doReturn(shift(LocalTime.of(9, 0), LocalTime.of(18, 0))).when(service).getById(7L);
        when(sysUserService.findById(3L)).thenReturn(therapist("THERAPIST"));
        // 只允许查到自己那条不算冲突
        when(scheduleMapper.countOverlap(any(), any(), any(), any(), any())).thenReturn(0);
        lenient().doReturn(true).when(service).updateById(any(Schedule.class));

        ScheduleRequest r = request(LocalTime.of(10, 0), LocalTime.of(20, 0));
        service.update(7L, r);

        // 关键：excludeId 必须是被改的这条记录 id，否则改班次永远报重叠
        verify(scheduleMapper).countOverlap(eq(3L), eq(DAY),
                eq(LocalTime.of(10, 0)), eq(LocalTime.of(20, 0)), eq(7L));
    }

    @Test
    void createRejectsOverlap() {
        when(sysUserService.findById(3L)).thenReturn(therapist("THERAPIST"));
        when(scheduleMapper.countOverlap(any(), any(), any(), any(), any())).thenReturn(1);

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.create(request(LocalTime.of(9, 0), LocalTime.of(18, 0))));
        assertTrue(ex.getMessage().contains("已有班次"));
        verify(service, never()).save(any(Schedule.class));
    }

    // ---------- 批量排班 ----------

    @Test
    void createBatchSkipsExistingStartTime() {
        when(sysUserService.findById(3L)).thenReturn(therapist("THERAPIST"));
        // 12-11 已有 09:00 的班次，其余日期没有
        when(scheduleMapper.countSameStart(any(), any(), any(), anyLong())).thenReturn(0);
        when(scheduleMapper.countSameStart(eq(3L), eq(DAY), any(), anyLong())).thenReturn(1);
        when(scheduleMapper.countOverlap(any(), any(), any(), any(), any())).thenReturn(0);

        BatchScheduleRequest req = new BatchScheduleRequest();
        req.setTherapistId(3L);
        req.setStartDate(LocalDate.of(2026, 12, 11));
        req.setEndDate(LocalDate.of(2026, 12, 13));
        req.setStartTime(LocalTime.of(9, 0));
        req.setEndTime(LocalTime.of(18, 0));

        List<Schedule> created = service.createBatch(req);

        assertEquals(2, created.size(), "重复的那天应跳过，只写 2 天");
        assertTrue(created.stream().noneMatch(s -> s.getScheduleDate().equals(DAY)));
    }

    @Test
    void createBatchFiltersByWeekday() {
        when(sysUserService.findById(3L)).thenReturn(therapist("THERAPIST"));
        when(scheduleMapper.countSameStart(any(), any(), any(), anyLong())).thenReturn(0);
        when(scheduleMapper.countOverlap(any(), any(), any(), any(), any())).thenReturn(0);

        BatchScheduleRequest req = new BatchScheduleRequest();
        req.setTherapistId(3L);
        // 2026-12-11 是周五，只排周一和周五
        req.setStartDate(LocalDate.of(2026, 12, 11));
        req.setEndDate(LocalDate.of(2026, 12, 20));
        req.setWeekdays(List.of(1, 5));
        req.setStartTime(LocalTime.of(9, 0));
        req.setEndTime(LocalTime.of(18, 0));

        List<Schedule> created = service.createBatch(req);

        // 12-11 周五、12-14 周一、12-18 周五
        assertEquals(3, created.size());
        assertTrue(created.stream().allMatch(s -> {
            int dow = s.getScheduleDate().getDayOfWeek().getValue();
            return dow == 1 || dow == 5;
        }));
    }

    @Test
    void createBatchRejectsRangeOver62Days() {
        BatchScheduleRequest req = new BatchScheduleRequest();
        req.setTherapistId(3L);
        req.setStartDate(LocalDate.of(2026, 12, 1));
        req.setEndDate(LocalDate.of(2027, 3, 1));
        req.setStartTime(LocalTime.of(9, 0));
        req.setEndTime(LocalTime.of(18, 0));

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.createBatch(req));
        assertTrue(ex.getMessage().contains("62 天"));
    }

    // ---------- 删除保护 ----------

    @Test
    void deleteRejectsShiftWithPendingAppointment() {
        doReturn(shift(LocalTime.of(9, 0), LocalTime.of(18, 0))).when(service).getById(7L);
        when(appointmentMapper.countConflict(any(), any(), any(), any())).thenReturn(2);

        BusinessException ex = assertThrows(BusinessException.class, () -> service.delete(7L));
        assertTrue(ex.getMessage().contains("2 个未完成预约"));
        verify(service, never()).removeById(anyLong());
    }

    @Test
    void deleteAllowsEmptyShift() {
        doReturn(shift(LocalTime.of(9, 0), LocalTime.of(18, 0))).when(service).getById(7L);
        when(appointmentMapper.countConflict(any(), any(), any(), any())).thenReturn(0);

        service.delete(7L);

        verify(service).removeById(7L);
    }

    // ---------- 可预约时段 ----------

    @Test
    void availableSlotsCutsShiftByDuration() {
        when(projectService.findById(1L)).thenReturn(project(60));
        when(scheduleMapper.selectList(any())).thenReturn(List.of(
                shift(LocalTime.of(9, 0), LocalTime.of(11, 0))));
        when(appointmentMapper.selectList(any())).thenReturn(List.of());

        List<SlotView> slots = service.availableSlots(1L, DAY, 3L, 1L);

        // 09:00-11:00 装 60 分钟项目：09:00、09:15、09:30、09:45、10:00 共 5 格
        assertEquals(5, slots.size());
        assertEquals(LocalTime.of(9, 0), slots.get(0).getStartTime());
        assertEquals(LocalTime.of(10, 0), slots.get(4).getStartTime());
        assertEquals(LocalTime.of(11, 0), slots.get(4).getEndTime());
        assertTrue(slots.stream().allMatch(SlotView::getAvailable));
    }

    @Test
    void availableSlotsDropsSlotThatOverrunsShift() {
        when(projectService.findById(1L)).thenReturn(project(60));
        when(scheduleMapper.selectList(any())).thenReturn(List.of(
                shift(LocalTime.of(9, 0), LocalTime.of(10, 30))));
        when(appointmentMapper.selectList(any())).thenReturn(List.of());

        List<SlotView> slots = service.availableSlots(1L, DAY, 3L, 1L);

        // 班次 09:00-10:30 装 60 分钟项目：09:00 / 09:15 / 09:30 三格正好排满，
        // 09:45 起会到 10:45 超出下班时间，直接丢掉
        assertEquals(3, slots.size());
        assertEquals(LocalTime.of(9, 30), slots.get(2).getStartTime());
        assertEquals(LocalTime.of(10, 30), slots.get(2).getEndTime());
    }

    @Test
    void availableSlotsMarksBookedAsUnavailable() {
        when(projectService.findById(1L)).thenReturn(project(60));
        when(scheduleMapper.selectList(any())).thenReturn(List.of(
                shift(LocalTime.of(9, 0), LocalTime.of(12, 0))));
        when(appointmentMapper.selectList(any())).thenReturn(List.of(
                booked(LocalTime.of(10, 0), LocalTime.of(11, 0))));

        List<SlotView> slots = service.availableSlots(1L, DAY, 3L, 1L);

        // 10:00 那格被占；09:45 起会跨进 10:00，也算冲突
        SlotView at10 = slots.stream()
                .filter(s -> s.getStartTime().equals(LocalTime.of(10, 0)))
                .findFirst().orElseThrow();
        assertFalse(at10.getAvailable());
        assertEquals("已被预约", at10.getReason());

        SlotView at9 = slots.stream()
                .filter(s -> s.getStartTime().equals(LocalTime.of(9, 0)))
                .findFirst().orElseThrow();
        assertTrue(at9.getAvailable());
    }

    @Test
    void availableSlotsEmptyWhenNoShift() {
        when(projectService.findById(1L)).thenReturn(project(60));
        when(scheduleMapper.selectList(any())).thenReturn(List.of());

        assertTrue(service.availableSlots(1L, DAY, 3L, 1L).isEmpty());
    }

    @Test
    void availableSlotsRejectsMissingProject() {
        when(projectService.findById(99L)).thenReturn(null);

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.availableSlots(1L, DAY, 3L, 99L));
        assertTrue(ex.getMessage().contains("项目不存在"));
    }

    @Test
    void availableSlotsRejectsMissingDate() {
        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.availableSlots(1L, null, 3L, 1L));
        assertTrue(ex.getMessage().contains("请选择日期"));
    }

    private Project project(int duration) {
        Project p = new Project();
        p.setId(1L);
        p.setName("艾灸调理");
        p.setDurationMin(duration);
        return p;
    }
}
