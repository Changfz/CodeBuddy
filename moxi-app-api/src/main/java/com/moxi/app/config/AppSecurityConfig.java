package com.moxi.app.config;

import com.moxi.app.security.AppAuthEntryPoint;
import com.moxi.app.security.AppJwtFilter;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;

/**
 * 小程序端安全策略：
 * 登录、商品目录、项目列表这类公开信息放行，其余一律要登录。
 * 会员只能看自己的数据，越权在 service 层用 memberId 比对拦截。
 */
@Configuration
public class AppSecurityConfig {

    private final AppJwtFilter jwtFilter;
    private final AppAuthEntryPoint authEntryPoint;

    public AppSecurityConfig(AppJwtFilter jwtFilter, AppAuthEntryPoint authEntryPoint) {
        this.jwtFilter = jwtFilter;
        this.authEntryPoint = authEntryPoint;
    }

    @Bean
    public SecurityFilterChain filterChain(HttpSecurity http) throws Exception {
        http.csrf(csrf -> csrf.disable())
                .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers(HttpMethod.POST, "/app/auth/login").permitAll()
                        .requestMatchers(HttpMethod.GET, "/app/catalog/**").permitAll()
                        .anyRequest().authenticated())
                // 必须显式给 entryPoint，否则未登录是 403 + 空响应体，
                // 前端识别不出「该重新登录」还是「接口坏了」
                .exceptionHandling(e -> e.authenticationEntryPoint(authEntryPoint))
                .addFilterBefore(jwtFilter, UsernamePasswordAuthenticationFilter.class);
        return http.build();
    }
}
