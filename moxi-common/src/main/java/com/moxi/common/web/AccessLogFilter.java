package com.moxi.common.web;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

/**
 * 接口访问日志：每个业务接口请求记一行「谁、调了什么、耗时、HTTP 状态」。
 *
 * <p>只覆盖 {@code /admin/**}、{@code /app/**}、{@code /pay/**} 三类接口；
 * 页面、样式、脚本、图片等静态资源不记，避免把日志刷满。
 *
 * <p>排在 Spring Security 过滤器链之后（{@link Ordered#LOWEST_PRECEDENCE}），
 * 这样能拿到已登录的用户名 / 会员 id。需要关闭时在配置里加
 * {@code moxi.access-log.enabled=false} 即可。
 */
@Component
@Order(Ordered.LOWEST_PRECEDENCE)
@ConditionalOnProperty(prefix = "moxi.access-log", name = "enabled", havingValue = "true", matchIfMissing = true)
public class AccessLogFilter extends OncePerRequestFilter {

    private static final Logger log = LoggerFactory.getLogger(AccessLogFilter.class);

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        String uri = request.getRequestURI();
        return !(uri.startsWith("/admin/") || uri.startsWith("/app/") || uri.startsWith("/pay/"));
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                                    FilterChain filterChain) throws ServletException, IOException {
        long start = System.currentTimeMillis();
        try {
            filterChain.doFilter(request, response);
        } finally {
            long cost = System.currentTimeMillis() - start;
            log.info("{} {} -> {} ({}ms) user={} ip={}",
                    request.getMethod(), request.getRequestURI(), response.getStatus(), cost,
                    currentUser(request), clientIp(request));
        }
    }

    /** 登录后 principal 为用户名（后台）或会员 id（小程序），未登录记 "-"。 */
    private static String currentUser(HttpServletRequest request) {
        java.security.Principal principal = request.getUserPrincipal();
        return principal == null ? "-" : principal.getName();
    }

    /** 经过反向代理时优先取 X-Forwarded-For 的第一个地址，本地直连退回 remoteAddr。 */
    private static String clientIp(HttpServletRequest request) {
        String forwarded = request.getHeader("X-Forwarded-For");
        if (forwarded != null && !forwarded.isBlank()) {
            int comma = forwarded.indexOf(',');
            return (comma > 0 ? forwarded.substring(0, comma) : forwarded).trim();
        }
        return request.getRemoteAddr();
    }
}
