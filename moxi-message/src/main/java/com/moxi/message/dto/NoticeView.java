package com.moxi.message.dto;

import lombok.Data;

import java.time.LocalDateTime;
import java.util.List;

/** 消息列表与详情的展示结构：消息本体 + 会员手机号 + 概览。 */
@Data
public class NoticeView {

    private Long id;
    private Long memberId;
    /** 会员手机号，会员已删时为 null。 */
    private String memberPhone;
    /** APPOINT_REMIND / CARD_EXPIRE / CARD_EXHAUST */
    private String noticeType;
    private String title;
    private String content;
    private String bizNo;
    private String channel;
    /** 0 待发送 / 1 已发送 / 2 发送失败 / 3 已读 */
    private Integer sendStatus;
    private LocalDateTime planTime;
    private LocalDateTime sendTime;
    private String failReason;
    private LocalDateTime createTime;

    /** 列表接口的筛选条件。 */
    @Data
    public static class Query {
        private String noticeType;
        private String channel;
        /** 传 -1 表示「未发出」，即待发送与发送失败两种。 */
        private Integer sendStatus;
        /** 会员手机号，精确。 */
        private String phone;
        private Integer limit;
        /** 跳过多少条。不带这个，第 51 条之后在页面上永远翻不到。 */
        private Integer offset;
    }

    /** 概览：待发、已发、失败、今日新增。 */
    @Data
    public static class Stats {
        private int pending;
        private int sent;
        private int failed;
        private int todayCreated;
        /** 各类提醒的待发分布，键为 noticeType。 */
        private List<TypeCount> byType;
    }

    @Data
    public static class TypeCount {
        private String noticeType;
        private int count;
    }
}
