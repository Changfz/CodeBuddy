package com.moxi.account.task;

import com.moxi.account.service.MemberCardService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 会员卡到期处理。
 *
 * <p>到期没有事件可挂：时间到了就是到了，没人来触发。所以只能定时扫表，
 * 把已过期仍标「生效」的卡置为「已过期」。
 *
 * <p>不扫的话，卡在列表上一直显示生效，扣次时才被
 * {@code requireActiveCard} 拦下报「会员卡已过期」，两处对不上。
 */
@Component
public class CardExpireScheduler {

    private static final Logger log = LoggerFactory.getLogger(CardExpireScheduler.class);

    private final MemberCardService memberCardService;

    public CardExpireScheduler(MemberCardService memberCardService) {
        this.memberCardService = memberCardService;
    }

    /** 每小时扫一次。到期判断精确到分钟，一小时内的延迟对业务没有影响。 */
    @Scheduled(fixedDelay = 3_600_000L, initialDelay = 120_000L)
    public void expireCards() {
        try {
            int count = memberCardService.expireOverdueCards();
            if (count > 0) {
                log.info("会员卡到期处理：{} 张卡置为已过期", count);
            }
        } catch (RuntimeException e) {
            // 定时任务里抛出去只会进日志，这里显式记一笔，方便排查
            log.error("会员卡到期处理失败：{}", e.getMessage(), e);
        }
    }
}
