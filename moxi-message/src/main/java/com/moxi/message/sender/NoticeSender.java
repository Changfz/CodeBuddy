package com.moxi.message.sender;

import com.moxi.message.entity.Notice;

/**
 * 消息发送通道。站内信落库即送达，微信/短信需要外部凭证，
 * 这里只留扩展点，接入时按 channel 注册实现即可。
 */
public interface NoticeSender {

    /** 该实现负责的通道，对应 Notice.channel。 */
    String channel();

    /** 发送失败抛异常，由调度器记录失败原因。 */
    void send(Notice notice);
}
