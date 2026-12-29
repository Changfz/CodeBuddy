package com.moxi.message.task;

import com.moxi.message.service.NoticeService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 消息调度：先生成到期的提醒，再把待发消息推送出去。
 * 生成与推送分开，某一类提醒算错也不会挡住其他消息发送。
 */
@Component
public class NoticeScheduler {

    private static final Logger log = LoggerFactory.getLogger(NoticeScheduler.class);

    private final NoticeService noticeService;
    private final ReminderGenerator reminderGenerator;

    public NoticeScheduler(NoticeService noticeService, ReminderGenerator reminderGenerator) {
        this.noticeService = noticeService;
        this.reminderGenerator = reminderGenerator;
    }

    /** 每分钟扫描一次待发消息。 */
    @Scheduled(fixedDelay = 60_000L, initialDelay = 30_000L)
    public void dispatch() {
        int sent = noticeService.dispatchDue(100);
        if (sent > 0) {
            log.info("本轮消息调度发送 {} 条", sent);
        }
    }

    /** 每小时生成一次提醒，避免重复计算。 */
    @Scheduled(fixedDelay = 3_600_000L, initialDelay = 60_000L)
    public void generate() {
        int appointment = reminderGenerator.generateAppointmentReminders();
        int cardExpire = reminderGenerator.generateCardExpireReminders();
        int cardExhaust = reminderGenerator.generateCardExhaustReminders();
        int total = appointment + cardExpire + cardExhaust;
        if (total > 0) {
            log.info("提醒生成完成 预约={} 卡到期={} 卡用完={} 合计={}",
                    appointment, cardExpire, cardExhaust, total);
        }
    }
}
