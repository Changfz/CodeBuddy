package com.moxi.admin.config;

import com.moxi.admin.security.JwtAuthenticationFilter;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.config.annotation.authentication.configuration.AuthenticationConfiguration;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.factory.PasswordEncoderFactories;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;

@Configuration
public class SecurityConfig {
    private final JwtAuthenticationFilter jwtFilter;

    public SecurityConfig(JwtAuthenticationFilter jwtFilter) {
        this.jwtFilter = jwtFilter;
    }

    @Bean
    public PasswordEncoder passwordEncoder() {
        return PasswordEncoderFactories.createDelegatingPasswordEncoder();
    }

    @Bean
    public AuthenticationManager authenticationManager(AuthenticationConfiguration config) throws Exception {
        return config.getAuthenticationManager();
    }

    @Bean
    public SecurityFilterChain filterChain(HttpSecurity http) throws Exception {
        http.csrf(csrf -> csrf.disable())
                .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers(HttpMethod.POST, "/admin/auth/login").permitAll()
                        // 支付宝异步通知：无 JWT，靠验签保证真实性
                        .requestMatchers(HttpMethod.POST, "/pay/notify/**").permitAll()
                        // 顾客手机上的收银台中转页：顾客没有收银员 JWT，
                        // 靠 payNo（时间戳+随机数）不可猜来保护
                        .requestMatchers(HttpMethod.GET, "/pay/checkout/**").permitAll()
                        // 后台页面本身是静态壳子，数据全靠带 JWT 的 /admin/* 接口，
                        // 所以放行 HTML 不构成越权；页面内的登录框自己换 token。
                        // 用通配而不是逐个列举，新增页面才不会莫名其妙 403。
                        .requestMatchers(HttpMethod.GET, "/*.html").permitAll()
                        // 公共样式与脚本：同样不含数据，但页面靠它们渲染，
                        // 漏放行的话页面会整片裸奔而不是报错
                        .requestMatchers(HttpMethod.GET, "/app.css", "/app.js").permitAll()
                        // 图标、清单这类静态小文件同样不含数据；放行免得每个页面
                        // 都往日志里刷一条 403
                        .requestMatchers(HttpMethod.GET,
                                "/favicon.ico", "/favicon.svg", "/apple-touch-icon.png",
                                "/robots.txt", "/manifest.webmanifest").permitAll()
                        .requestMatchers(HttpMethod.GET, "/").permitAll()
                        // 门店静态收款码：收银台带 JWT 取图，顾客手机页面也可能直接展示，
                        // 故与 /pay/checkout/** 同级放行。图片本身不含顾客数据。
                        .requestMatchers(HttpMethod.GET, "/admin/stores/*/pay-qr/image").permitAll()
                        .anyRequest().authenticated())
                .addFilterBefore(jwtFilter, UsernamePasswordAuthenticationFilter.class);
        return http.build();
    }
}
