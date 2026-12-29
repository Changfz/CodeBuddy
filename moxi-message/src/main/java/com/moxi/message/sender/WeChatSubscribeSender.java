package com.moxi.message.sender;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.moxi.common.BusinessException;
import com.moxi.common.ErrorCode;
import com.moxi.message.config.WeChatSubscribeProperties;
import com.moxi.message.entity.Notice;
import com.moxi.message.mapper.NoticeQueryMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestTemplate;

/**
 * 微信小程序订阅消息通道。
 *
 * <p>只有 {@code moxi.message.wechat.enabled=true} 时才注册成 Bean。开关关着的时候
 * 调度器拿不到 WECHAT 通道，消息会一直留在待发队列里——这正是「实现上线后自动补发」
 * 想要的效果：先把提醒排进队列，等凭证配好再一起发出去，而不是提前把消息打成失败。
 *
 * <p>开关打开但凭证不全、或某类消息没配模板，则按条报错并记进失败原因，
 * 让管理员在消息中心一眼看到「为什么没发出去」，而不是静默卡住。
 */
@Component
@ConditionalOnProperty(prefix = "moxi.message.wechat", name = "enabled", havingValue = "true")
public class WeChatSubscribeSender implements NoticeSender {

    private static final Logger log = LoggerFactory.getLogger(WeChatSubscribeSender.class);

    private static final String TOKEN_URL = "https://api.weixin.qq.com/cgi-bin/token";
    private static final String SEND_URL = "https://api.weixin.qq.com/cgi-bin/message/subscribe/send";
    /** 微信给 7200 秒，提前 200 秒换新的，避免边界上拿到刚过期的 token。 */
    private static final long TOKEN_TTL_MILLIS = (7200 - 200) * 1000L;
    /** 柜台建档的占位 openid 前缀，与 MemberServiceImpl 保持一致。 */
    private static final String STAFF_OPENID_PREFIX = "staff:";

    private final WeChatSubscribeProperties properties;
    private final NoticeQueryMapper noticeQueryMapper;
    private final RestTemplate restTemplate;
    private final ObjectMapper objectMapper = new ObjectMapper();

    private volatile String cachedToken;
    private volatile long tokenExpireAt;

    @Autowired
    public WeChatSubscribeSender(WeChatSubscribeProperties properties, NoticeQueryMapper noticeQueryMapper) {
        this(properties, noticeQueryMapper, new RestTemplate());
    }

    /** 测试用：把 RestTemplate 换掉，不打真网络。 */
    WeChatSubscribeSender(WeChatSubscribeProperties properties, NoticeQueryMapper noticeQueryMapper,
                          RestTemplate restTemplate) {
        this.properties = properties;
        this.noticeQueryMapper = noticeQueryMapper;
        this.restTemplate = restTemplate;
    }

    @Override
    public String channel() {
        return "WECHAT";
    }

    @Override
    public void send(Notice notice) {
        if (!properties.usable()) {
            log.warn("微信订阅消息未配置 appId/secret，无法发送 noticeId={}", notice.getId());
            throw new BusinessException(ErrorCode.WECHAT_ERROR,
                    "微信订阅消息未配置 appId 或 secret，请在环境变量里补齐");
        }
        String templateId = properties.templateId(notice.getNoticeType());
        if (templateId == null) {
            log.warn("微信订阅消息模板未配置 noticeId={} type={}",
                    notice.getId(), notice.getNoticeType());
            throw new BusinessException(ErrorCode.WECHAT_ERROR,
                    "消息类型「" + notice.getNoticeType() + "」还没配订阅消息模板 id");
        }
        String openid = noticeQueryMapper.selectOpenid(notice.getMemberId());
        if (openid == null || openid.isBlank()) {
            log.warn("会员无微信 openid，订阅消息不可达 noticeId={} member={}",
                    notice.getId(), notice.getMemberId());
            throw new ChannelUnreachableException("该会员还没在小程序登录过，没有微信 openid");
        }
        if (openid.startsWith(STAFF_OPENID_PREFIX)) {
            // 柜台建档造的占位 openid，微信不认识，硬发只会拿回 40003
            log.warn("会员仅有占位 openid，订阅消息不可达 noticeId={} member={}",
                    notice.getId(), notice.getMemberId());
            throw new ChannelUnreachableException("该会员还没在小程序登录过，只有柜台建档的手机号");
        }

        String token = accessToken();
        String payload = buildPayload(notice, templateId, openid);
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        String body;
        try {
            body = restTemplate.postForObject(SEND_URL + "?access_token=" + token,
                    new HttpEntity<>(payload, headers), String.class);
        } catch (RestClientException e) {
            log.error("调用微信订阅消息接口异常 noticeId={} type={} err={}",
                    notice.getId(), notice.getNoticeType(), e.getClass().getSimpleName());
            throw new BusinessException(ErrorCode.WECHAT_ERROR, "调用微信接口失败：" + e.getMessage());
        }
        String error = parseError(body);
        if (error != null) {
            log.warn("微信订阅消息发送失败 noticeId={} type={} reason={}",
                    notice.getId(), notice.getNoticeType(), error);
            throw new BusinessException(ErrorCode.WECHAT_ERROR, error);
        }
        log.info("微信订阅消息已发出 noticeId={} type={} template={}",
                notice.getId(), notice.getNoticeType(), templateId);
    }

    /** 组装请求体，字段名按配置走；内容为空的可选字段不塞进去，避免模板字段不匹配报 47003。 */
    String buildPayload(Notice notice, String templateId, String openid) {
        ObjectNode root = objectMapper.createObjectNode();
        root.put("touser", openid);
        root.put("template_id", templateId);
        if (properties.getPage() != null && !properties.getPage().isBlank()) {
            root.put("page", properties.getPage());
        }
        root.put("miniprogram_state", properties.getMiniprogramState());
        root.put("lang", "zh_CN");

        ObjectNode data = objectMapper.createObjectNode();
        putIfPresent(data, properties.getTitleKey(), notice.getTitle());
        putIfPresent(data, properties.getContentKey(), notice.getContent());
        putIfPresent(data, properties.getTimeKey(),
                notice.getPlanTime() == null ? null : notice.getPlanTime().toString().replace('T', ' '));
        root.set("data", data);
        return root.toString();
    }

    private static void putIfPresent(ObjectNode data, String key, String value) {
        if (key == null || key.isBlank() || value == null || value.isBlank()) {
            return;
        }
        data.putObject(key).put("value", value);
    }

    /** 拿 access_token，带内存缓存；换 token 失败抛异常，由调度器记失败原因。 */
    private String accessToken() {
        if (cachedToken != null && System.currentTimeMillis() < tokenExpireAt) {
            return cachedToken;
        }
        synchronized (this) {
            if (cachedToken != null && System.currentTimeMillis() < tokenExpireAt) {
                return cachedToken;
            }
            String url = TOKEN_URL + "?grant_type=client_credential&appid=" + properties.getAppId()
                    + "&secret=" + properties.getSecret();
            String body;
            try {
                body = restTemplate.getForObject(url, String.class);
            } catch (RestClientException e) {
                log.error("获取微信 access_token 异常 err={}", e.getClass().getSimpleName());
                throw new BusinessException(ErrorCode.WECHAT_ERROR, "获取微信 access_token 失败：" + e.getMessage());
            }
            String token = parseToken(body);
            if (token == null) {
                log.warn("获取微信 access_token 失败 reason={}", parseError(body));
                throw new BusinessException(ErrorCode.WECHAT_ERROR, "获取微信 access_token 失败：" + parseError(body));
            }
            cachedToken = token;
            tokenExpireAt = System.currentTimeMillis() + TOKEN_TTL_MILLIS;
            return token;
        }
    }

    /** 解析 token 响应；失败响应里没有 access_token，返回 null。 */
    static String parseToken(String body) {
        JsonNode root = readTree(body);
        if (root == null) {
            return null;
        }
        JsonNode token = root.get("access_token");
        return token == null || token.asText().isBlank() ? null : token.asText();
    }

    /** errcode=0 表示成功返回 null；否则把微信的 errmsg 翻成人话。 */
    static String parseError(String body) {
        JsonNode root = readTree(body);
        if (root == null) {
            return "微信返回内容无法解析";
        }
        JsonNode errcode = root.get("errcode");
        if (errcode == null || errcode.asInt() == 0) {
            return null;
        }
        int code = errcode.asInt();
        String errmsg = root.has("errmsg") ? root.get("errmsg").asText() : "";
        return switch (code) {
            case 43101 -> "会员没有订阅这条消息，微信拒收（43101）";
            case 40003 -> "openid 无效，会员可能换过微信号（40003）";
            case 40037 -> "订阅消息模板 id 不对（40037）";
            case 47003 -> "模板字段与内容对不上（47003）";
            case 42001, 40001 -> "access_token 失效（" + code + "），下一轮会自动换新的";
            default -> "微信返回错误 " + code + "：" + errmsg;
        };
    }

    private static JsonNode readTree(String body) {
        if (body == null || body.isBlank()) {
            return null;
        }
        try {
            return new ObjectMapper().readTree(body);
        } catch (Exception e) {
            return null;
        }
    }
}
