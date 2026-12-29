package com.moxi.message.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

import java.util.HashMap;
import java.util.Map;

/**
 * 微信小程序订阅消息配置。
 *
 * <p>全部从环境变量注入，appSecret 不落代码库。未配置时 {@link #usable()} 为 false，
 * 调度器会跳过微信通道并让消息保持「待发送」——等配好之后自动补发，
 * 而不是把消息打成失败态。这一点与支付宝那边「未配置就报未配置」不同：
 * 消息是异步补发的，晚一点发出去比发失败更符合业务预期。
 *
 * <p>模板 id 要在小程序后台「订阅消息」里先选好模板，再按消息类型逐个填进来。
 * 同一家门店可能只订阅了预约提醒，所以这里用 map 而不是单个 template-id。
 */
@Data
@Component
@ConfigurationProperties(prefix = "moxi.message.wechat")
public class WeChatSubscribeProperties {

    private boolean enabled = false;
    private String appId;
    private String secret;

    /** 点开消息跳到的小程序页面，留空则由微信打开首页。 */
    private String page = "pages/index/index";
    /** 正式版 formal / 体验版 trial / 开发版 developer。 */
    private String miniprogramState = "formal";

    /**
     * 模板字段名 → 我们填的内容。不同模板的字段名不一样（thing1 / thing2 / time3 …），
     * 留空的字段不会出现在请求里，避免模板少字段时报 47003。
     */
    private String titleKey = "thing1";
    private String contentKey = "thing2";
    private String timeKey = "time3";

    /** 消息类型（APPOINT_REMIND 等）→ 订阅消息模板 id。 */
    private Map<String, String> templateIds = new HashMap<>();

    /** appId 与 secret 齐了才认为通道可用；模板缺失在发送时按条报错，不挡住整条通道。 */
    public boolean usable() {
        return enabled && notBlank(appId) && notBlank(secret);
    }

    /** 取该消息类型对应的模板 id，没配就返回 null。 */
    public String templateId(String noticeType) {
        if (noticeType == null) {
            return null;
        }
        String id = templateIds.get(noticeType);
        return notBlank(id) ? id.trim() : null;
    }

    private static boolean notBlank(String s) {
        return s != null && !s.isBlank();
    }
}
