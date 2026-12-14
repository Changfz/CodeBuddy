package com.moxi.message.sender;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.moxi.common.BusinessException;
import com.moxi.message.config.WeChatSubscribeProperties;
import com.moxi.message.entity.Notice;
import com.moxi.message.mapper.NoticeQueryMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestTemplate;

import java.time.LocalDateTime;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class WeChatSubscribeSenderTest {

    private static final String TOKEN_OK = "{\"access_token\":\"TOKEN-A\",\"expires_in\":7200}";
    private static final String SEND_OK = "{\"errcode\":0,\"errmsg\":\"ok\"}";

    private WeChatSubscribeProperties props;
    private NoticeQueryMapper queryMapper;
    private RestTemplate restTemplate;
    private WeChatSubscribeSender sender;

    @BeforeEach
    void setUp() {
        props = new WeChatSubscribeProperties();
        props.setEnabled(true);
        props.setAppId("wx-app");
        props.setSecret("wx-secret");
        props.setTemplateIds(Map.of("APPOINT_REMIND", "TPL-1"));

        queryMapper = mock(NoticeQueryMapper.class);
        restTemplate = mock(RestTemplate.class);
        sender = new WeChatSubscribeSender(props, queryMapper, restTemplate);

        when(restTemplate.getForObject(contains("cgi-bin/token"), eq(String.class))).thenReturn(TOKEN_OK);
        when(restTemplate.postForObject(anyString(), any(HttpEntity.class), eq(String.class)))
                .thenReturn(SEND_OK);
    }

    private Notice notice(String type) {
        Notice n = new Notice();
        n.setId(1L);
        n.setMemberId(9L);
        n.setNoticeType(type);
        n.setTitle("明天 10:00 有预约");
        n.setContent("王技师 · 肩颈放松");
        n.setPlanTime(LocalDateTime.of(2026, 12, 15, 9, 30));
        return n;
    }

    @Test
    void channelIsWechat() {
        assertEquals("WECHAT", sender.channel());
    }

    @Test
    void sendsWithTokenAndTemplate() {
        when(queryMapper.selectOpenid(9L)).thenReturn("openid-abc");

        sender.send(notice("APPOINT_REMIND"));

        verify(restTemplate).postForObject(contains("access_token=TOKEN-A"),
                any(HttpEntity.class), eq(String.class));
    }

    @Test
    void tokenIsCachedAcrossSends() {
        when(queryMapper.selectOpenid(9L)).thenReturn("openid-abc");

        sender.send(notice("APPOINT_REMIND"));
        sender.send(notice("APPOINT_REMIND"));

        // 两次发送只换一次 token，避免每次发送都打一次微信接口
        verify(restTemplate, times(1)).getForObject(contains("cgi-bin/token"), eq(String.class));
        verify(restTemplate, times(2)).postForObject(anyString(), any(HttpEntity.class), eq(String.class));
    }

    @Test
    void payloadCarriesOpenidTemplateAndFields() throws Exception {
        String payload = sender.buildPayload(notice("APPOINT_REMIND"), "TPL-1", "openid-abc");
        JsonNode root = new ObjectMapper().readTree(payload);

        assertEquals("openid-abc", root.get("touser").asText());
        assertEquals("TPL-1", root.get("template_id").asText());
        assertEquals("pages/index/index", root.get("page").asText());
        assertEquals("formal", root.get("miniprogram_state").asText());
        assertEquals("明天 10:00 有预约", root.at("/data/thing1/value").asText());
        assertEquals("王技师 · 肩颈放松", root.at("/data/thing2/value").asText());
        // 时间按微信的「yyyy-MM-dd HH:mm:ss」写法，不能带 T
        assertEquals("2026-12-15 09:30", root.at("/data/time3/value").asText());
    }

    @Test
    void blankFieldKeyIsOmitted() throws Exception {
        props.setTimeKey("");

        String payload = sender.buildPayload(notice("APPOINT_REMIND"), "TPL-1", "openid-abc");
        JsonNode data = new ObjectMapper().readTree(payload).get("data");

        // 留空的字段不塞进请求，否则模板没这个字段会报 47003
        assertFalse(data.has("time3"));
        assertTrue(data.has("thing1"));
    }

    @Test
    void rejectsWhenCredentialsMissing() {
        props.setSecret("");
        assertFalse(props.usable());

        BusinessException e = assertThrows(BusinessException.class, () -> sender.send(notice("APPOINT_REMIND")));
        assertTrue(e.getMessage().contains("appId"));
        verifyNoInteractions(restTemplate);
    }

    @Test
    void rejectsWhenTemplateMissingForType() {
        when(queryMapper.selectOpenid(9L)).thenReturn("openid-abc");

        BusinessException e = assertThrows(BusinessException.class, () -> sender.send(notice("CARD_EXPIRE")));
        assertTrue(e.getMessage().contains("CARD_EXPIRE"));
        verifyNoInteractions(restTemplate);
    }

    @Test
    void rejectsWhenMemberHasNoOpenid() {
        when(queryMapper.selectOpenid(9L)).thenReturn(null);

        // 没绑微信不是「发送失败」，是这条路走不通，调度器会改发站内信
        ChannelUnreachableException e =
                assertThrows(ChannelUnreachableException.class, () -> sender.send(notice("APPOINT_REMIND")));
        assertTrue(e.getMessage().contains("openid"));
        verifyNoInteractions(restTemplate);
    }

    @Test
    void rejectsPlaceholderOpenidFromCounterSignup() {
        // 柜台建档只留了手机号，openid 是 staff: 开头的占位串，发给微信只会拿回 40003
        when(queryMapper.selectOpenid(9L)).thenReturn("staff:13800000000");

        ChannelUnreachableException e =
                assertThrows(ChannelUnreachableException.class, () -> sender.send(notice("APPOINT_REMIND")));
        assertTrue(e.getMessage().contains("小程序"));
        verifyNoInteractions(restTemplate);
    }

    @Test
    void surfacesWechatErrorCode() {
        when(queryMapper.selectOpenid(9L)).thenReturn("openid-abc");
        when(restTemplate.postForObject(anyString(), any(HttpEntity.class), eq(String.class)))
                .thenReturn("{\"errcode\":43101,\"errmsg\":\"user refuse to accept the msg\"}");

        BusinessException e = assertThrows(BusinessException.class, () -> sender.send(notice("APPOINT_REMIND")));
        // 43101 是最常见的一种：顾客当时没点「允许」，要翻成收银员看得懂的话
        assertTrue(e.getMessage().contains("没有订阅"));
    }

    @Test
    void networkFailureBecomesBusinessException() {
        when(queryMapper.selectOpenid(9L)).thenReturn("openid-abc");
        when(restTemplate.postForObject(anyString(), any(HttpEntity.class), eq(String.class)))
                .thenThrow(new RestClientException("连接超时"));

        BusinessException e = assertThrows(BusinessException.class, () -> sender.send(notice("APPOINT_REMIND")));
        assertTrue(e.getMessage().contains("连接超时"));
    }

    @Test
    void tokenFailureIsReported() {
        when(queryMapper.selectOpenid(9L)).thenReturn("openid-abc");
        when(restTemplate.getForObject(contains("cgi-bin/token"), eq(String.class)))
                .thenReturn("{\"errcode\":40013,\"errmsg\":\"invalid appid\"}");

        BusinessException e = assertThrows(BusinessException.class, () -> sender.send(notice("APPOINT_REMIND")));
        assertTrue(e.getMessage().contains("access_token"));
    }

    @Test
    void parseTokenAndErrorHandleGarbage() {
        assertNull(WeChatSubscribeSender.parseToken("not json"));
        assertNull(WeChatSubscribeSender.parseToken(null));
        assertEquals("微信返回内容无法解析", WeChatSubscribeSender.parseError("<<<"));
        assertNull(WeChatSubscribeSender.parseError("{\"errcode\":0}"));
    }
}
