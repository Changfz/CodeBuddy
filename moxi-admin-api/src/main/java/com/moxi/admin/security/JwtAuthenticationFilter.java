package com.moxi.admin.security;

import com.moxi.system.entity.SysUser;
import com.moxi.system.service.RolePermissionService;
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
import java.util.ArrayList;
import java.util.List;

/**
 * 解析 Bearer 令牌并把当前登录人放进 SecurityContext。
 *
 * <p>角色与权限都取自**数据库**而不是令牌里的 claim：店长把某人从技师改成收银员，
 * 或在权限维护页给他加减一个权限，旧令牌还在有效期内，只信 claim 的话权限
 * 要等两小时才生效。每请求查两次库，对单店系统是可接受的代价，
 * 换来的是改权限立即生效。
 *
 * <p>授权时同时挂两种 authority：
 * <ul>
 *   <li>{@code ROLE_XXX}——角色本身，给「只按角色放行」的少量接口用；</li>
 *   <li>{@code PERM_xxx}——权限码，SecurityConfig 用它判权，这样加角色不用改代码。</li>
 * </ul>
 */
@Component
public class JwtAuthenticationFilter extends OncePerRequestFilter {
    private final JwtUtil jwtUtil;
    private final SysUserService userService;
    private final RolePermissionService rolePermissionService;

    public JwtAuthenticationFilter(JwtUtil jwtUtil, SysUserService userService,
                                   RolePermissionService rolePermissionService) {
        this.jwtUtil = jwtUtil;
        this.userService = userService;
        this.rolePermissionService = rolePermissionService;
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

        List<SimpleGrantedAuthority> authorities = new ArrayList<>();
        if (user.getRoleCode() != null) {
            authorities.add(new SimpleGrantedAuthority("ROLE_" + user.getRoleCode()));
            for (String code : rolePermissionService.codesOf(user.getRoleCode())) {
                authorities.add(new SimpleGrantedAuthority("PERM_" + code));
            }
        }
        UsernamePasswordAuthenticationToken auth =
                new UsernamePasswordAuthenticationToken(user.getUsername(), null, authorities);
        SecurityContextHolder.getContext().setAuthentication(auth);
    }
}
