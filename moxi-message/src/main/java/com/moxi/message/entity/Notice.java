package com.moxi.message.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/** 站内消息 / 推送通知。 */
@Data
@TableName("msg_notice")
public class Notice {
    private Long id;
    private Long storeId;
    private Long memberId;
    /** APPOINT_REMIND / CARD_EXPIRE / CARD_EXHAUST */
    private String noticeType;
    private String title;
    private String content;
    /** 关联预约号或会员卡 id。 */
    private String bizNo;
    /** INAPP / WECHAT / SMS */
    private String channel;
    /** 0 待发送 / 1 已发送 / 2 发送失败 / 3 已读 */
    private Integer sendStatus;
    private LocalDateTime planTime;
    private LocalDateTime sendTime;
    private String failReason;
    /** 入队时间，由数据库默认值填充。 */
    private LocalDateTime createTime;
}
