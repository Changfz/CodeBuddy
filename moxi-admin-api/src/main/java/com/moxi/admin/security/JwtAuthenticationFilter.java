package com.moxi.admin.security;

import com.moxi.system.entity.SysUser;
import com.moxi.system.service.SysUserService;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.List;

/**
 * 解析 Bearer 令牌并把当前登录人放进 SecurityContext。
 *
 * <p>角色取自**数据库**而不是令牌里的 claim：店长把某人从技师改成收银员，
 * 或直接停用账号，旧令牌还在有效期内，只信 claim 的话权限要等两小时才生效。
 * 每请求一次主键查询，对单店系统是可接受的代价，换来的是改权限立即生效。
 */
@Component
public class JwtAuthenticationFilter extends OncePerRequestFilter {
    private final JwtUtil jwtUtil;
    private final SysUserService userService;

    public JwtAuthenticationFilter(JwtUtil jwtUtil, SysUserService userService) {
        this.jwtUtil = jwtUtil;
        this.userService = userService;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request,
                                    HttpServletResponse response,
                                    FilterChain filterChain)
            throws ServletException, IOException {
        String header = request.getHeader("Authorization");
        if (header != null && header.startsWith("Bearer ")) {
            authenticate(header.substring(7).trim());
        }
        filterChain.doFilter(request, response);
    }

    private void authenticate(String token) {
        String username;
        try {
            username = jwtUtil.parse(token).username();
        } catch (Exception ignored) {
            // 令牌过期、被篡改、格式不对：都当没登录，交给后面的入口点回 401
            SecurityContextHolder.clearContext();
            return;
        }
        SysUser user = userService.findByUsername(username);
        if (user == null || !Integer.valueOf(1).equals(user.getStatus())) {
            // 账号被删或停用，手里的令牌立即作废
            SecurityContextHolder.clearContext();
            return;
        }
        List<SimpleGrantedAuthority> authorities = user.getRoleCode() == null
                ? List.of()
                : List.of(new SimpleGrantedAuthority("ROLE_" + user.getRoleCode()));
        UsernamePasswordAuthenticationToken auth =
                new UsernamePasswordAuthenticationToken(user.getUsername(), null, authorities);
        SecurityContextHolder.getContext().setAuthentication(auth);
    }
}
