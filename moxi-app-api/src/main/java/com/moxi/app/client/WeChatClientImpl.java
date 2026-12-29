package com.moxi.app.client;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestTemplate;
import org.springframework.web.util.UriComponentsBuilder;

/**
 * 微信小程序登录客户端：用 code 换取 openid，配置 wechat.mock-openid 时走本地桩。
 */
@Component
public class WeChatClientImpl implements WeChatClient {
    private static final Logger log = LoggerFactory.getLogger(WeChatClientImpl.class);

    private final String appid;
    private final String secret;
    private final String mockOpenid;
    private final RestTemplate restTemplate = new RestTemplate();
    private final ObjectMapper objectMapper = new ObjectMapper();

    public WeChatClientImpl(@Value("${wechat.appid}") String appid,
                            @Value("${wechat.secret}") String secret,
                            @Value("${wechat.mock-openid:}") String mockOpenid) {
        this.appid = appid;
        this.secret = secret;
        this.mockOpenid = mockOpenid;
    }

    @Override
    public String getOpenid(String code) {
        // 本地联调桩：配置 wechat.mock-openid 后跳过真实微信 API；
        // 用 code 作后缀，让不同测试 code 对应不同 openid，便于验证新建会员分支。
        if (mockOpenid != null && !mockOpenid.isEmpty()) {
            return mockOpenid + "_" + code;
        }
        String url = UriComponentsBuilder
                .fromHttpUrl("https://api.weixin.qq.com/sns/jscode2session")
                .queryParam("appid", appid)
                .queryParam("secret", secret)
                .queryParam("js_code", code)
                .queryParam("grant_type", "authorization_code")
                .toUriString();
        String body = restTemplate.getForObject(url, String.class);
        if (body == null) {
            log.warn("微信 jscode2session 接口返回空响应");
            return null;
        }
        try {
            JsonNode root = objectMapper.readTree(body);
            JsonNode openid = root.get("openid");
            if (openid == null) {
                log.warn("微信 jscode2session 响应缺少 openid");
            }
            return openid == null ? null : openid.asText();
        } catch (Exception e) {
            log.error("解析微信 jscode2session 响应失败", e);
            return null;
        }
    }
}
