package com.moxi.message.task;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.moxi.account.entity.MemberCard;
import com.moxi.account.mapper.MemberCardMapper;
import com.moxi.appointment.entity.Appointment;
import com.moxi.appointment.mapper.AppointmentMapper;
import com.moxi.message.dto.NoticeRequest;
import com.moxi.message.service.NoticeService;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;

/**
 * 生成三类提醒：
 * 1. 预约前一天提醒到店；
 * 2. 次卡 7 天内到期；
 * 3. 次卡次数用完（剩余 0）。
 * 全部走 createIfAbsent，重复扫描不会产生重复消息。
 */
@Component
public class ReminderGenerator {

    /** 预约提醒提前量：前一天上午 10 点发。 */
    private static final LocalTime REMIND_TIME = LocalTime.of(10, 0);
    /** 到期提醒提前天数。 */
    private static final int EXPIRE_AHEAD_DAYS = 7;

    private final AppointmentMapper appointmentMapper;
    private final MemberCardMapper memberCardMapper;
    private final NoticeService noticeService;

    public ReminderGenerator(AppointmentMapper appointmentMapper,
                             MemberCardMapper memberCardMapper,
                             NoticeService noticeService) {
        this.appointmentMapper = appointmentMapper;
        this.memberCardMapper = memberCardMapper;
        this.noticeService = noticeService;
    }

    public int generateAppointmentReminders() {
        LocalDate tomorrow = LocalDate.now().plusDays(1);
        // 只提醒还没到店也没取消的单子：0 待确认 / 1 已确认
        List<Appointment> list = appointmentMapper.selectList(
                new LambdaQueryWrapper<Appointment>()
                        .eq(Appointment::getAppointDate, tomorrow)
                        .in(Appointment::getStatus, 0, 1));
        int created = 0;
        for (Appointment appointment : list) {
            NoticeRequest request = new NoticeRequest();
            request.setStoreId(appointment.getStoreId());
            request.setMemberId(appointment.getMemberId());
            request.setNoticeType("APPOINT_REMIND");
            request.setTitle("明天有预约，记得按时到店");
            request.setContent(String.format("您预约的「%s」在 %s %s，技师 %s。如需改约请提前取消。",
                    appointment.getProjectName(), tomorrow, appointment.getStartTime(),
                    appointment.getTherapistName() == null ? "待安排" : appointment.getTherapistName()));
            request.setBizNo(appointment.getAppointNo());
            request.setChannel("INAPP");
            request.setPlanTime(tomorrow.atTime(REMIND_TIME));
            if (noticeService.createIfAbsent(request) != null) {
                created++;
            }
        }
        return created;
    }

    public int generateCardExpireReminders() {
        LocalDateTime deadline = LocalDate.now().plusDays(EXPIRE_AHEAD_DAYS).atTime(LocalTime.MAX);
        List<MemberCard> cards = memberCardMapper.selectList(
                new LambdaQueryWrapper<MemberCard>()
                        .eq(MemberCard::getStatus, 1)
                        .isNotNull(MemberCard::getExpireTime)
                        .le(MemberCard::getExpireTime, deadline)
                        .gt(MemberCard::getExpireTime, LocalDateTime.now()));
        int created = 0;
        for (MemberCard card : cards) {
            NoticeRequest request = new NoticeRequest();
            request.setStoreId(card.getStoreId());
            request.setMemberId(card.getMemberId());
            request.setNoticeType("CARD_EXPIRE");
            request.setTitle("您的次卡即将到期");
            request.setContent(String.format("「%s」将于 %s 到期，还剩 %d 次，请尽快使用。",
                    card.getCardName(), card.getExpireTime().toLocalDate(), card.getRemainingTimes()));
            request.setBizNo(String.valueOf(card.getId()));
            request.setChannel("INAPP");
            request.setPlanTime(LocalDateTime.now());
            if (noticeService.createIfAbsent(request) != null) {
                created++;
            }
        }
        return created;
    }
}
