package com.moxi.admin.config;

import com.moxi.admin.security.JwtAuthenticationFilter;
import com.moxi.admin.security.RestAuthEntryPoint;
import jakarta.servlet.http.HttpServletResponse;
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

/**
 * 后台安全配置。
 *
 * <p>此前的写法只区分「登录了」和「没登录」，于是技师登录后能重置店长密码、
 * 能看全店报表。这里补上按角色的分工，原则是：
 * <ul>
 *   <li>技师：只能读业务数据（预约、排班、会员、项目），不碰钱、不碰配置；</li>
 *   <li>收银员：日常业务全开（收银、订单、会员、充值、核销），不碰员工与门店配置；</li>
 *   <li>店长 / 总部管理员：全部。</li>
 * </ul>
 * 权限用角色码硬编码在配置里，是因为 sys_role_permission 表还没有页面去维护，
 * 做成数据驱动只会得到一张空表把所有人挡在门外。等权限维护页做出来再迁。
 */
@Configuration
public class SecurityConfig {

    /** 店长与总部管理员：能改配置、能管人。 */
    private static final String[] MANAGERS = {"ADMIN", "STORE_MANAGER"};

    /** 日常业务岗位：收银与核销。 */
    private static final String[] FRONT_DESK = {"ADMIN", "STORE_MANAGER", "CASHIER"};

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
                        .requestMatchers(HttpMethod.GET, "/app.css", "/app.js", "/role-guard.js",
                                "/shell.css", "/shell.js", "/icons.svg",
                                "/daterange.css", "/daterange.js", "/select.js").permitAll()
                        // 图标、清单这类静态小文件同样不含数据；放行免得每个页面
                        // 都往日志里刷一条 403
                        .requestMatchers(HttpMethod.GET,
                                "/favicon.ico", "/favicon.svg", "/apple-touch-icon.png",
                                "/robots.txt", "/manifest.webmanifest").permitAll()
                        .requestMatchers(HttpMethod.GET, "/").permitAll()
                        // 门店静态收款码：收银台带 JWT 取图，顾客手机页面也可能直接展示，
                        // 故与 /pay/checkout/** 同级放行。图片本身不含顾客数据。
                        .requestMatchers(HttpMethod.GET, "/admin/stores/*/pay-qr/image").permitAll()

                        // ---- 员工账号：改别人的密码就是改别人的身份，只给店长以上 ----
                        .requestMatchers("/admin/staff/**").hasAnyRole(MANAGERS)
                        // ---- 门店资料：收款码换错会让整店的钱进错账 ----
                        .requestMatchers("/admin/stores/**").hasAnyRole(MANAGERS)
                        // ---- 提成：规则、明细、结算都是工资信息，只有店长看 ----
                        .requestMatchers("/admin/commission/**").hasAnyRole(MANAGERS)
                        // ---- 会员等级与充值规则：改错一次影响所有后续交易 ----
                        .requestMatchers(HttpMethod.POST, "/admin/member-levels",
                                "/admin/member-levels/*", "/admin/recharge-rules").hasAnyRole(MANAGERS)
                        .requestMatchers(HttpMethod.PUT, "/admin/member-levels/*",
                                "/admin/member-levels/*/status",
                                "/admin/recharge-rules/*",
                                "/admin/recharge-rules/*/status").hasAnyRole(MANAGERS)
                        .requestMatchers(HttpMethod.DELETE, "/admin/member-levels/*",
                                "/admin/recharge-rules/*").hasAnyRole(MANAGERS)

                        // ---- 钱相关：技师不能收款、退款、充值 ----
                        .requestMatchers("/admin/cashier/**", "/admin/orders/**",
                                "/admin/checkout/**").hasAnyRole(FRONT_DESK)
                        .requestMatchers(HttpMethod.POST, "/admin/recharges",
                                "/admin/recharges/*/confirm", "/admin/recharges/*/void",
                                "/admin/member-cards/members/*/open",
                                "/admin/member-cards/*/deposit",
                                "/admin/member-cards/*/consume").hasAnyRole(FRONT_DESK)
                        // 人工调积分等于凭空改会员权益，只给店长
                        .requestMatchers(HttpMethod.POST, "/admin/points/*/adjust")
                        .hasAnyRole(MANAGERS)
                        // 提成明细与业绩：属于工资信息，只有店长看（规则已在上方统一拦掉）
                        // 日报表收银员要用来核账，放行
                        .requestMatchers("/admin/report/**").hasAnyRole(FRONT_DESK)
                        // 库存调整要动钱，盘点归前台岗；查询对所有人开放
                        .requestMatchers(HttpMethod.POST, "/admin/inventory/**").hasAnyRole(FRONT_DESK)

                        // ---- 消息：发出去就是给顾客发短信，技师不能代店里说话 ----
                        .requestMatchers(HttpMethod.POST, "/admin/notices", "/admin/notices/**")
                        .hasAnyRole(FRONT_DESK)

                        // ---- 预约：代客下单和取消影响排期与收入，归前台岗；
                        //      确认与到店技师要点（顾客到了他自己知道），留给所有人 ----
                        .requestMatchers(HttpMethod.POST, "/admin/appointments").hasAnyRole(FRONT_DESK)
                        .requestMatchers(HttpMethod.POST, "/admin/appointments/*/cancel",
                                "/admin/appointments/*/no-show").hasAnyRole(FRONT_DESK)

                        // ---- 排班与项目维护：技师要看要查，但不能改 ----
                        // 技师能看自己的班和项目说明，改班、调价、上下架得前台岗来。
                        // 只挡写方法，GET 落到最后的 authenticated()。
                        .requestMatchers(HttpMethod.POST, "/admin/schedules", "/admin/schedules/**",
                                "/admin/catalog-admin/**").hasAnyRole(FRONT_DESK)
                        .requestMatchers(HttpMethod.PUT, "/admin/schedules/**",
                                "/admin/catalog-admin/**").hasAnyRole(FRONT_DESK)
                        .requestMatchers(HttpMethod.DELETE, "/admin/schedules/**",
                                "/admin/catalog-admin/**").hasAnyRole(FRONT_DESK)

                        // 其余（预约、排班、会员、项目、消息、积分）登录即可，
                        // 技师要靠这些看自己今天的活
                        .anyRequest().authenticated())
                .exceptionHandling(e -> e
                        .authenticationEntryPoint(new RestAuthEntryPoint())
                        // 登录了但角色不够：回 403，别让前端以为要重新登录
                        .accessDeniedHandler((req, res, ex) ->
                                write(res, HttpServletResponse.SC_FORBIDDEN, "无权限执行该操作")))
                .addFilterBefore(jwtFilter, UsernamePasswordAuthenticationFilter.class);
        return http.build();
    }

    private static void write(HttpServletResponse res, int status, String message) throws java.io.IOException {
        res.setStatus(status);
        res.setContentType("application/json;charset=UTF-8");
        res.getWriter().write("{\"code\":" + status + ",\"message\":\"" + message + "\",\"data\":null}");
    }
}
