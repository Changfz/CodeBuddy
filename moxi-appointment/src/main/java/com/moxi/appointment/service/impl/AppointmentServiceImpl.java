package com.moxi.appointment.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.moxi.appointment.dto.CreateAppointmentRequest;
import com.moxi.appointment.entity.Appointment;
import com.moxi.appointment.entity.Schedule;
import com.moxi.appointment.enums.AppointmentStatus;
import com.moxi.appointment.mapper.AppointmentMapper;
import com.moxi.appointment.mapper.ScheduleMapper;
import com.moxi.appointment.service.AppointmentService;
import com.moxi.common.BusinessException;
import com.moxi.common.ErrorCode;
import com.moxi.goods.entity.Project;
import com.moxi.goods.service.ProjectService;
import com.moxi.system.entity.SysUser;
import com.moxi.system.service.SysUserService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

/**
 * 预约业务：创建时校验技师班次与时段占用，后续按状态机流转。
 */
@Service
public class AppointmentServiceImpl extends ServiceImpl<AppointmentMapper, Appointment>
        implements AppointmentService {

    private static final Logger log = LoggerFactory.getLogger(AppointmentServiceImpl.class);
    private static final DateTimeFormatter NO_FMT = DateTimeFormatter.ofPattern("yyyyMMddHHmmss");

    private final ProjectService projectService;
    private final ScheduleMapper scheduleMapper;
    private final SysUserService sysUserService;

    public AppointmentServiceImpl(ProjectService projectService, ScheduleMapper scheduleMapper,
                                  SysUserService sysUserService) {
        this.projectService = projectService;
        this.scheduleMapper = scheduleMapper;
        this.sysUserService = sysUserService;
    }

    @Override
    public Appointment create(CreateAppointmentRequest request) {
        if (request.getMemberId() == null) {
            throw new BusinessException(ErrorCode.PARAM_ERROR, "会员不能为空");
        }
        if (request.getAppointDate() == null || request.getStartTime() == null) {
            throw new BusinessException(ErrorCode.PARAM_ERROR, "预约日期与开始时间不能为空");
        }

        Project project = projectService.findById(request.getProjectId());
        if (project == null) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "项目不存在，id=" + request.getProjectId());
        }

        // 结束时间未给则按项目时长推算，避免前端算错
        LocalTime end = request.getEndTime();
        if (end == null) {
            int duration = project.getDurationMin() == null ? 60 : project.getDurationMin();
            end = request.getStartTime().plusMinutes(duration);
        }
        if (!end.isAfter(request.getStartTime())) {
            throw new BusinessException(ErrorCode.PARAM_ERROR, "结束时间必须晚于开始时间");
        }

        if (request.getTherapistId() != null) {
            // 先看有没有班：技师那天休息或不在班，就不该接单，
            // 否则排班表上会出现「休息日还有客人」
            if (!inShift(request.getTherapistId(), request.getAppointDate(),
                    request.getStartTime(), end)) {
                log.warn("创建预约被拒：技师不在班 therapist={} date={} {}~{}",
                        request.getTherapistId(), request.getAppointDate(),
                        request.getStartTime(), end);
                throw new BusinessException(ErrorCode.PARAM_ERROR, "该技师此时段不在班");
            }
            // 再看班次内是否已被占：同一时段只能接一单
            if (getBaseMapper().countConflict(request.getTherapistId(),
                    request.getAppointDate(), request.getStartTime(), end) > 0) {
                log.warn("创建预约被拒：技师时段已有预约 therapist={} date={} {}~{}",
                        request.getTherapistId(), request.getAppointDate(),
                        request.getStartTime(), end);
                throw new BusinessException(ErrorCode.PARAM_ERROR, "该技师此时段已有预约");
            }
        }

        Appointment app = new Appointment();
        app.setAppointNo(generateNo());
        app.setStoreId(request.getStoreId() == null ? 1L : request.getStoreId());
        app.setMemberId(request.getMemberId());
        app.setProjectId(project.getId());
        app.setProjectName(project.getName());
        app.setTherapistId(request.getTherapistId());
        app.setTherapistName(resolveTherapistName(
                request.getTherapistId(), request.getTherapistName()));
        app.setAppointDate(request.getAppointDate());
        app.setStartTime(request.getStartTime());
        app.setEndTime(end);
        app.setStatus(AppointmentStatus.PENDING.getCode());
        app.setSource(request.getSource() == null ? "APP" : request.getSource());
        app.setRemark(request.getRemark());
        app.setVersion(0);
        this.save(app);
        log.info("预约创建成功 id={} no={} member={} therapist={} date={} {}~{}",
                app.getId(), app.getAppointNo(), app.getMemberId(), app.getTherapistId(),
                app.getAppointDate(), app.getStartTime(), app.getEndTime());
        return app;
    }

    @Override
    public Appointment findById(Long id) {
        return this.getOne(new LambdaQueryWrapper<Appointment>().eq(Appointment::getId, id));
    }

    @Override
    public List<Appointment> listByDate(Long storeId, LocalDate date) {
        return this.list(new LambdaQueryWrapper<Appointment>()
                .eq(Appointment::getStoreId, storeId == null ? 1L : storeId)
                .eq(Appointment::getAppointDate, date)
                .orderByAsc(Appointment::getStartTime));
    }

    @Override
    public List<Appointment> listByMember(Long memberId) {
        return this.list(new LambdaQueryWrapper<Appointment>()
                .eq(Appointment::getMemberId, memberId)
                .orderByDesc(Appointment::getAppointDate)
                .orderByDesc(Appointment::getStartTime));
    }

    @Override
    public Appointment confirm(Long id) {
        // 待确认 -> 已确认
        return transit(id, AppointmentStatus.PENDING, AppointmentStatus.CONFIRMED);
    }

    @Override
    public Appointment arrive(Long id) {
        // 已确认 -> 已到店，只有到店后才能核销
        return transit(id, AppointmentStatus.CONFIRMED, AppointmentStatus.ARRIVED);
    }

    @Override
    public Appointment cancel(Long id, String reason) {
        Appointment app = findById(id);
        if (app == null) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "预约不存在");
        }
        // 已完成（含已核销）的预约不能再取消，避免推翻已成单的业绩
        if (app.getStatus() != null && app.getStatus() >= AppointmentStatus.COMPLETED.getCode()) {
            log.warn("取消预约被拒：状态不允许 id={} status={}", id, app.getStatus());
            throw new BusinessException(ErrorCode.PARAM_ERROR, "已完成的预约不能取消");
        }
        Appointment update = new Appointment();
        update.setId(id);
        update.setStatus(AppointmentStatus.CANCELLED.getCode());
        update.setCancelReason(reason);
        this.updateById(update);
        log.info("预约取消成功 id={} no={} member={} reason={}",
                id, app.getAppointNo(), app.getMemberId(), reason);
        return findById(id);
    }

    @Override
    public Appointment noShow(Long id) {
        // 已确认 -> 爽约
        return transit(id, AppointmentStatus.CONFIRMED, AppointmentStatus.NO_SHOW);
    }

    private Appointment transit(Long id, AppointmentStatus from, AppointmentStatus to) {
        Appointment app = findById(id);
        if (app == null) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "预约不存在，id=" + id);
        }
        // 条件更新：只有当前状态正好是 from 才会改成功，
        // 返回 0 说明已被其他请求改过状态，不能盲目覆盖
        if (getBaseMapper().transit(id, from.getCode(), to.getCode()) == 0) {
            log.warn("预约状态流转被拒 id={} from={} to={} current={}",
                    id, from.getCode(), to.getCode(), app.getStatus());
            throw new BusinessException(ErrorCode.PARAM_ERROR,
                    "预约状态已变更，当前状态 " + app.getStatus());
        }
        log.info("预约状态流转成功 id={} from={} to={}", id, from, to);
        return findById(id);
    }

    /**
     * 技师名以 id 为准补全。
     *
     * <p>名字原来完全靠调用方传，小程序和部分管理端不传就会留下
     * therapist_id=2 而 therapist_name=NULL 的单子，看板只能显示「未指派」，
     * 与实际指派状态自相矛盾。调用方给了名字就尊重它（可能是手填的临时称呼），
     * 没给则从 sys_user 补 realName。
     */
    private String resolveTherapistName(Long therapistId, String given) {
        if (given != null && !given.isBlank()) {
            return given;
        }
        if (therapistId == null) {
            return null;
        }
        SysUser user = sysUserService.findById(therapistId);
        return user == null ? null : user.getRealName();
    }

    /** 请求时段是否完整落在某个班次内。没排班即视为休息。 */
    private boolean inShift(Long therapistId, LocalDate date, LocalTime start, LocalTime end) {
        return scheduleMapper.selectCount(new LambdaQueryWrapper<Schedule>()
                .eq(Schedule::getTherapistId, therapistId)
                .eq(Schedule::getScheduleDate, date)
                .le(Schedule::getStartTime, start)
                .ge(Schedule::getEndTime, end)) > 0;
    }

    private String generateNo() {
        return "AP" + LocalDateTime.now().format(NO_FMT)
                + String.format("%04d", ThreadLocalRandom.current().nextInt(10000));
    }
}
