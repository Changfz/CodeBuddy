package com.moxi.message.dto;

import lombok.Data;

import java.time.LocalDateTime;

/** 创建消息请求。 */
@Data
public class NoticeRequest {
    private Long storeId;
    private Long memberId;
    private String noticeType;
    private String title;
    private String content;
    private String bizNo;
    private String channel;
    private LocalDateTime planTime;
}
