package com.moxi.app.config;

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

    public AppSecurityConfig(AppJwtFilter jwtFilter) {
        this.jwtFilter = jwtFilter;
    }

    @Bean
    public SecurityFilterChain filterChain(HttpSecurity http) throws Exception {
        http.csrf(csrf -> csrf.disable())
                .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers(HttpMethod.POST, "/app/auth/login").permitAll()
                        .requestMatchers(HttpMethod.GET, "/app/catalog/**").permitAll()
                        .anyRequest().authenticated())
                .addFilterBefore(jwtFilter, UsernamePasswordAuthenticationFilter.class);
        return http.build();
    }
}
