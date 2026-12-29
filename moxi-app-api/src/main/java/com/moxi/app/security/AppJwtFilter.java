package com.moxi.app.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.List;

/**
 * 把 Authorization: Bearer &lt;token&gt; 解析成 SecurityContext 里的会员身份。
 * 解析失败不拦截，交给 SecurityConfig 决定哪些路径需要登录。
 */
@Component
public class AppJwtFilter extends OncePerRequestFilter {

    private final AppJwtUtil jwtUtil;

    public AppJwtFilter(AppJwtUtil jwtUtil) {
        this.jwtUtil = jwtUtil;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                                    FilterChain chain) throws ServletException, IOException {
        String header = request.getHeader("Authorization");
        if (header != null && header.startsWith("Bearer ")) {
            Long memberId = jwtUtil.parseMemberId(header.substring(7).trim());
            if (memberId != null) {
                // principal 直接放 memberId，控制器用 @AuthenticationPrincipal 取
                SecurityContextHolder.getContext().setAuthentication(
                        new UsernamePasswordAuthenticationToken(memberId, null, List.of()));
            }
        }
        chain.doFilter(request, response);
    }
}
