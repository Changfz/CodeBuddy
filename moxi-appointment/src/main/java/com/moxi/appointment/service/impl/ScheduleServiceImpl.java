package com.moxi.appointment.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.moxi.appointment.dto.BatchScheduleRequest;
import com.moxi.appointment.dto.ScheduleRequest;
import com.moxi.appointment.dto.SlotView;
import com.moxi.appointment.entity.Appointment;
import com.moxi.appointment.entity.Schedule;
import com.moxi.appointment.mapper.AppointmentMapper;
import com.moxi.appointment.mapper.ScheduleMapper;
import com.moxi.appointment.service.ScheduleService;
import com.moxi.common.BusinessException;
import com.moxi.common.ErrorCode;
import com.moxi.goods.entity.Project;
import com.moxi.goods.service.ProjectService;
import com.moxi.system.entity.SysUser;
import com.moxi.system.service.SysUserService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * 排班业务：维护技师班次，并把班次切成可预约时段。
 */
@Service
public class ScheduleServiceImpl extends ServiceImpl<ScheduleMapper, Schedule>
        implements ScheduleService {

    private static final Logger log = LoggerFactory.getLogger(ScheduleServiceImpl.class);
    /** 时段粒度：预约只能落在整刻钟上，便于前端画格子。 */
    private static final int SLOT_MINUTES = 15;
    /** 项目未指定时长时的兜底值。 */
    private static final int DEFAULT_DURATION = 60;

    private final AppointmentMapper appointmentMapper;
    private final ProjectService projectService;
    private final SysUserService sysUserService;

    public ScheduleServiceImpl(AppointmentMapper appointmentMapper,
                               ProjectService projectService,
                               SysUserService sysUserService) {
        this.appointmentMapper = appointmentMapper;
        this.projectService = projectService;
        this.sysUserService = sysUserService;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Schedule create(ScheduleRequest request) {
        Schedule schedule = build(request, -1L);
        this.save(schedule);
        log.info("排班创建成功 id={} therapist={} date={} {}~{}",
                schedule.getId(), schedule.getTherapistId(), schedule.getScheduleDate(),
                schedule.getStartTime(), schedule.getEndTime());
        return schedule;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public List<Schedule> createBatch(BatchScheduleRequest request) {
        if (request.getTherapistId() == null) {
            throw new BusinessException(ErrorCode.PARAM_ERROR, "请选择技师");
        }
        if (request.getStartDate() == null || request.getEndDate() == null) {
            throw new BusinessException(ErrorCode.PARAM_ERROR, "请选择排班日期区间");
        }
        if (request.getEndDate().isBefore(request.getStartDate())) {
            throw new BusinessException(ErrorCode.PARAM_ERROR, "结束日期不能早于开始日期");
        }
        // 一次最多排 62 天，防止误传区间写出几千行
        if (request.getStartDate().plusDays(61).isBefore(request.getEndDate())) {
            throw new BusinessException(ErrorCode.PARAM_ERROR, "单次批量排班不能超过 62 天");
        }

        List<Schedule> created = new ArrayList<>();
        for (LocalDate d = request.getStartDate();
             !d.isAfter(request.getEndDate()); d = d.plusDays(1)) {
            if (!matchesWeekday(d, request.getWeekdays())) {
                continue;
            }
            ScheduleRequest one = new ScheduleRequest();
            one.setStoreId(request.getStoreId());
            one.setTherapistId(request.getTherapistId());
            one.setTherapistName(request.getTherapistName());
            one.setScheduleDate(d);
            one.setStartTime(request.getStartTime());
            one.setEndTime(request.getEndTime());
            one.setRemark(request.getRemark());

            // 已存在任何重叠班次就跳过这一天，批量排班可重复执行。
            // 这里必须用重叠判断而不是同起始时间：某天已排 10:00-20:00，
            // 再按 11:00-19:00 批量排时同起始判断会放过去，
            // 随后 build() 的重叠校验抛异常，整批回滚——用户看到的是
            // 「该技师此时段已有班次」，前面几天明明能排。
            if (getBaseMapper().countOverlap(request.getTherapistId(), d,
                    request.getStartTime(), request.getEndTime(), -1L) > 0) {
                continue;
            }
            created.add(this.create(one));
        }
        if (!created.isEmpty()) {
            log.info("批量排班完成 therapist={} {}~{} 新增{}条",
                    request.getTherapistId(), request.getStartDate(), request.getEndDate(),
                    created.size());
        }
        return created;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Schedule update(Long id, ScheduleRequest request) {
        Schedule exists = this.getById(id);
        if (exists == null) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "排班不存在");
        }
        // 排除自身，否则改班次时总会和自己判定重叠
        Schedule schedule = build(request, id);
        schedule.setId(id);
        this.updateById(schedule);
        log.info("排班修改成功 id={} therapist={} date={} {}~{}",
                id, schedule.getTherapistId(), schedule.getScheduleDate(),
                schedule.getStartTime(), schedule.getEndTime());
        return schedule;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void delete(Long id) {
        Schedule schedule = this.getById(id);
        if (schedule == null) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "排班不存在");
        }
        // 班次上还有没完成的预约时不让删，否则那些预约会变成「休息日也有客人」
        int occupied = appointmentMapper.countConflict(schedule.getTherapistId(),
                schedule.getScheduleDate(), schedule.getStartTime(), schedule.getEndTime());
        if (occupied > 0) {
            log.warn("删除排班被拒：班次仍有未完成预约 scheduleId={} occupied={}",
                    id, occupied);
            throw new BusinessException(ErrorCode.PARAM_ERROR,
                    "该班次还有 " + occupied + " 个未完成预约，请先改约或取消");
        }
        this.removeById(id);
        log.info("排班删除成功 id={} therapist={} date={}",
                id, schedule.getTherapistId(), schedule.getScheduleDate());
    }

    @Override
    public List<Schedule> listByDate(Long storeId, LocalDate date) {
        return this.list(new LambdaQueryWrapper<Schedule>()
                .eq(Schedule::getStoreId, storeId == null ? 1L : storeId)
                .eq(Schedule::getScheduleDate, date)
                .orderByAsc(Schedule::getStartTime));
    }

    @Override
    public List<Schedule> listByTherapist(Long therapistId, LocalDate start, LocalDate end) {
        return this.list(new LambdaQueryWrapper<Schedule>()
                .eq(Schedule::getTherapistId, therapistId)
                .ge(start != null, Schedule::getScheduleDate, start)
                .le(end != null, Schedule::getScheduleDate, end)
                .orderByAsc(Schedule::getScheduleDate)
                .orderByAsc(Schedule::getStartTime));
    }

    @Override
    public List<SlotView> availableSlots(Long storeId, LocalDate date,
                                         Long therapistId, Long projectId) {
        if (date == null) {
            throw new BusinessException(ErrorCode.PARAM_ERROR, "请选择日期");
        }
        int duration = resolveDuration(projectId);

        List<Schedule> shifts;
        if (therapistId != null) {
            shifts = this.list(new LambdaQueryWrapper<Schedule>()
                    .eq(Schedule::getTherapistId, therapistId)
                    .eq(Schedule::getScheduleDate, date)
                    .orderByAsc(Schedule::getStartTime));
        } else {
            shifts = listByDate(storeId, date);
        }

        List<Appointment> booked = appointmentMapper.selectList(
                new LambdaQueryWrapper<Appointment>()
                        .eq(Appointment::getAppointDate, date)
                        .in(Appointment::getStatus, 0, 1, 2)
                        .eq(therapistId != null, Appointment::getTherapistId, therapistId));

        List<SlotView> slots = new ArrayList<>();
        for (Schedule shift : shifts) {
            slots.addAll(cutShift(shift, booked, duration));
        }
        slots.sort(Comparator.comparing(SlotView::getStartTime)
                .thenComparing(SlotView::getTherapistId));
        return slots;
    }

    /**
     * 把一个班次切成 15 分钟粒度的候选时段，逐格判断能否装下一个完整项目。
     * 跨班次边界的格子直接丢掉——技师下班了不该还能约。
     */
    private List<SlotView> cutShift(Schedule shift, List<Appointment> booked, int duration) {
        List<SlotView> result = new ArrayList<>();
        LocalTime cursor = shift.getStartTime();
        while (!cursor.plusMinutes(duration).isAfter(shift.getEndTime())) {
            LocalTime slotEnd = cursor.plusMinutes(duration);
            SlotView view = new SlotView();
            view.setTherapistId(shift.getTherapistId());
            view.setTherapistName(shift.getTherapistName());
            view.setStartTime(cursor);
            view.setEndTime(slotEnd);

            Appointment clash = findClash(booked, shift.getTherapistId(), cursor, slotEnd);
            view.setAvailable(clash == null);
            if (clash != null) {
                view.setReason("已被预约");
            }
            result.add(view);
            cursor = cursor.plusMinutes(SLOT_MINUTES);
        }
        return result;
    }

    private Appointment findClash(List<Appointment> booked, Long therapistId,
                                  LocalTime start, LocalTime end) {
        for (Appointment app : booked) {
            if (!therapistId.equals(app.getTherapistId())) {
                continue;
            }
            if (app.getStartTime().isBefore(end) && app.getEndTime().isAfter(start)) {
                return app;
            }
        }
        return null;
    }

    private int resolveDuration(Long projectId) {
        if (projectId == null) {
            return DEFAULT_DURATION;
        }
        Project project = projectService.findById(projectId);
        if (project == null) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "项目不存在，id=" + projectId);
        }
        return project.getDurationMin() == null || project.getDurationMin() <= 0
                ? DEFAULT_DURATION : project.getDurationMin();
    }

    private boolean matchesWeekday(LocalDate date, List<Integer> weekdays) {
        if (weekdays == null || weekdays.isEmpty()) {
            return true;
        }
        DayOfWeek dow = date.getDayOfWeek();
        // 用 1=周一 … 7=周日，和前端「周一到周日」的展示顺序一致
        return weekdays.contains(dow.getValue());
    }

    private Schedule build(ScheduleRequest request, Long excludeId) {
        if (request.getTherapistId() == null) {
            throw new BusinessException(ErrorCode.PARAM_ERROR, "请选择技师");
        }
        if (request.getScheduleDate() == null) {
            throw new BusinessException(ErrorCode.PARAM_ERROR, "请选择排班日期");
        }
        if (request.getStartTime() == null || request.getEndTime() == null) {
            throw new BusinessException(ErrorCode.PARAM_ERROR, "请选择班次起止时间");
        }
        if (!request.getEndTime().isAfter(request.getStartTime())) {
            throw new BusinessException(ErrorCode.PARAM_ERROR, "下班时间必须晚于上班时间");
        }

        SysUser therapist = sysUserService.findById(request.getTherapistId());
        if (therapist == null) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "技师不存在");
        }
        if (!"THERAPIST".equals(therapist.getRoleCode())) {
            log.warn("排班被拒：员工不是技师 therapist={} role={}",
                    therapist.getId(), therapist.getRoleCode());
            throw new BusinessException(ErrorCode.PARAM_ERROR, "该员工不是技师，不能排班");
        }

        // 重叠校验：排班冲突会让可预约时段出现重复格子
        if (getBaseMapper().countOverlap(request.getTherapistId(), request.getScheduleDate(),
                request.getStartTime(), request.getEndTime(), excludeId) > 0) {
            log.warn("排班被拒：时段重叠 therapist={} date={} {}~{}",
                    request.getTherapistId(), request.getScheduleDate(),
                    request.getStartTime(), request.getEndTime());
            throw new BusinessException(ErrorCode.PARAM_ERROR, "该技师此时段已有班次");
        }

        Schedule schedule = new Schedule();
        schedule.setStoreId(request.getStoreId() == null
                ? (therapist.getStoreId() == null ? 1L : therapist.getStoreId())
                : request.getStoreId());
        schedule.setTherapistId(therapist.getId());
        // 名字以 sys_user 为准，不接受前端传，避免排班表上出现错名字
        schedule.setTherapistName(therapist.getRealName());
        schedule.setScheduleDate(request.getScheduleDate());
        schedule.setStartTime(request.getStartTime());
        schedule.setEndTime(request.getEndTime());
        schedule.setRemark(request.getRemark());
        return schedule;
    }
}
