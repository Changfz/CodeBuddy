package com.moxi.message.sender;

import com.moxi.message.entity.Notice;
import org.springframework.stereotype.Component;

/** 站内信：消息已落库，用户打开小程序即可看到，无需外部调用。 */
@Component
public class InAppSender implements NoticeSender {

    @Override
    public String channel() {
        return "INAPP";
    }

    @Override
    public void send(Notice notice) {
        // 落库即送达
    }
}
