package com.moxi.app.client;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestTemplate;
import org.springframework.web.util.UriComponentsBuilder;

import java.util.Map;

/**
 * 微信小程序客户端：用 code 换 openid、用手机号授权 code 换手机号。
 *
 * <p>配置 wechat.mock-openid 时整体走本地桩：openid = mock-openid + "_" + code，
 * 手机号固定返回 wechat.mock-phone（未配置则返回 null，提示手动输入）。
 * 生产环境务必把这两个桩配置留空。
 */
@Component
public class WeChatClientImpl implements WeChatClient {
    private static final Logger log = LoggerFactory.getLogger(WeChatClientImpl.class);

    private static final String TOKEN_URL = "https://api.weixin.qq.com/cgi-bin/token";
    private static final String PHONE_URL = "https://api.weixin.qq.com/wxa/business/getuserphonenumber";
    /** 微信给 7200 秒，提前 200 秒换新的，避免边界上拿到刚过期的 token。 */
    private static final long TOKEN_TTL_MILLIS = (7200 - 200) * 1000L;

    private final String appid;
    private final String secret;
    private final String mockOpenid;
    private final String mockPhone;
    private final RestTemplate restTemplate;
    private final ObjectMapper objectMapper = new ObjectMapper();

    /** access_token 缓存，避免每次换手机号都多打一次微信接口。 */
    private volatile String cachedToken;
    private volatile long tokenExpireAt;

    @Autowired
    public WeChatClientImpl(@Value("${wechat.appid}") String appid,
                            @Value("${wechat.secret}") String secret,
                            @Value("${wechat.mock-openid:}") String mockOpenid,
                            @Value("${wechat.mock-phone:}") String mockPhone) {
        this(appid, secret, mockOpenid, mockPhone, new RestTemplate());
    }

    /** 测试用：替换 RestTemplate，不打真网络。 */
    WeChatClientImpl(String appid, String secret, String mockOpenid, String mockPhone,
                     RestTemplate restTemplate) {
        this.appid = appid;
        this.secret = secret;
        this.mockOpenid = mockOpenid;
        this.mockPhone = mockPhone;
        this.restTemplate = restTemplate;
    }

    private boolean mockMode() {
        return mockOpenid != null && !mockOpenid.isEmpty();
    }

    @Override
    public String getOpenid(String code) {
        // 本地联调桩：配置 wechat.mock-openid 后跳过真实微信 API；
        // 用 code 作后缀，让不同测试 code 对应不同 openid，便于验证新建会员分支。
        if (mockMode()) {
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

    @Override
    public String getPhoneNumber(String code) {
        // 本地联调桩：mock 模式下固定返回配置的模拟手机号，不请求微信。
        if (mockMode()) {
            if (mockPhone != null && !mockPhone.isEmpty()) {
                return mockPhone;
            }
            log.warn("mock 模式未配置 wechat.mock-phone，无法返回模拟手机号");
            return null;
        }
        String token = accessToken();
        if (token == null) {
            return null;
        }
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        String url = PHONE_URL + "?access_token=" + token;
        try {
            String body = restTemplate.postForObject(url, new HttpEntity<>(Map.of("code", code), headers), String.class);
            if (body == null) {
                log.warn("微信 getuserphonenumber 接口返回空响应");
                return null;
            }
            JsonNode root = objectMapper.readTree(body);
            int errcode = root.path("errcode").asInt(0);
            if (errcode != 0) {
                log.warn("微信 getuserphonenumber 失败 errcode={} errmsg={}",
                        errcode, root.path("errmsg").asText(""));
                return null;
            }
            String phone = root.path("phone_info").path("phoneNumber").asText(null);
            if (phone == null || phone.isEmpty()) {
                log.warn("微信 getuserphonenumber 响应缺少 phoneNumber");
                return null;
            }
            return phone;
        } catch (Exception e) {
            log.error("调用微信 getuserphonenumber 失败", e);
            return null;
        }
    }

    private String accessToken() {
        long now = System.currentTimeMillis();
        if (cachedToken != null && now < tokenExpireAt) {
            return cachedToken;
        }
        String url = UriComponentsBuilder
                .fromHttpUrl(TOKEN_URL)
                .queryParam("grant_type", "client_credential")
                .queryParam("appid", appid)
                .queryParam("secret", secret)
                .toUriString();
        try {
            String body = restTemplate.getForObject(url, String.class);
            if (body == null) {
                log.warn("微信 access_token 接口返回空响应");
                return null;
            }
            JsonNode root = objectMapper.readTree(body);
            String token = root.path("access_token").asText(null);
            if (token == null || token.isEmpty()) {
                log.warn("微信 access_token 响应缺少 access_token errcode={} errmsg={}",
                        root.path("errcode").asInt(0), root.path("errmsg").asText(""));
                return null;
            }
            long expiresIn = root.path("expires_in").asLong(7200);
            cachedToken = token;
            tokenExpireAt = now + Math.max(60, expiresIn - 200) * 1000L;
            return token;
        } catch (Exception e) {
            log.error("获取微信 access_token 失败", e);
            return null;
        }
    }
}
