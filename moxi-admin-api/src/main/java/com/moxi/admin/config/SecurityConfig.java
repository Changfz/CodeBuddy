package com.moxi.admin.config;

import com.moxi.admin.security.JwtAuthenticationFilter;
import com.moxi.admin.security.RestAuthEntryPoint;
import com.moxi.system.support.PermissionCatalog;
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
 * <p>这里只做一件事：把「哪个请求」映射到「哪个权限码」。谁能拥有这个权限码
 * 由 {@code sys_role_permission} 决定，在权限维护页（permissions.html）里改，
 * 不再硬编码角色——以前加一个角色就要改这个文件、重新发版。
 *
 * <p>权限码清单见 {@link PermissionCatalog}。改这里时务必同步那份清单：
 * 路径映射和清单对不上，会出现「页面勾了但还是 403」这种难查的问题。
 */
@Configuration
public class SecurityConfig {

    private final JwtAuthenticationFilter jwtFilter;

    public SecurityConfig(JwtAuthenticationFilter jwtFilter) {
        this.jwtFilter = jwtFilter;
    }

    /** 把权限码转成 Spring Security 的 authority 字符串，少写一堆 "PERM_" 前缀。 */
    private static String perm(String code) {
        return "PERM_" + code;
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
                                "/daterange.css", "/daterange.js", "/select.js",
                                "/moxa.css", "/moxa-icons.js", "/moxa.js",
                                "/moxa-sun.css", "/moxa-breeze.js", "/moxa-chart.js", "/assets/**").permitAll()
                        // 3D 登录页的样式、脚本与模型素材：登录前就要加载
                        .requestMatchers(HttpMethod.GET, "/login/**").permitAll()
                        // 图标、清单这类静态小文件同样不含数据；放行免得每个页面
                        // 都往日志里刷一条 403
                        .requestMatchers(HttpMethod.GET,
                                "/favicon.ico", "/favicon.svg", "/apple-touch-icon.png",
                                "/robots.txt", "/manifest.webmanifest").permitAll()
                        .requestMatchers(HttpMethod.GET, "/").permitAll()
                        // 门店静态收款码：收银台带 JWT 取图，顾客手机页面也可能直接展示，
                        // 故与 /pay/checkout/** 同级放行。图片本身不含顾客数据。
                        .requestMatchers(HttpMethod.GET, "/admin/stores/*/pay-qr/image").permitAll()

                        // ---- 员工账号：改别人的密码就是改别人的身份 ----
                        .requestMatchers("/admin/staff/**").hasAuthority(perm(PermissionCatalog.STAFF_MANAGE))
                        // ---- 权限维护页：能改权限的人当然也能给自己加权限，
                        //      所以这一项只该给店长以上，默认里也只有店长以上 ----
                        // /mine 例外：每个页面进来都要拿自己的菜单清单，
                        // 把这条也挡掉的话，收银员打开任意一页都只剩兜底菜单。
                        .requestMatchers(HttpMethod.GET, "/admin/permissions/mine").authenticated()
                        .requestMatchers("/admin/permissions/**")
                        .hasAuthority(perm(PermissionCatalog.PERMISSION_MANAGE))
                        // ---- 门店资料：收款码换错会让整店的钱进错账 ----
                        .requestMatchers("/admin/stores/**").hasAuthority(perm(PermissionCatalog.STORE_MANAGE))
                        // ---- 提成：规则、明细、结算都是工资信息 ----
                        .requestMatchers(HttpMethod.GET, "/admin/commission/**")
                        .hasAuthority(perm(PermissionCatalog.COMMISSION_VIEW))
                        .requestMatchers(HttpMethod.POST, "/admin/commission/**")
                        .hasAuthority(perm(PermissionCatalog.COMMISSION_MANAGE))
                        .requestMatchers(HttpMethod.PUT, "/admin/commission/**")
                        .hasAuthority(perm(PermissionCatalog.COMMISSION_MANAGE))
                        .requestMatchers(HttpMethod.DELETE, "/admin/commission/**")
                        .hasAuthority(perm(PermissionCatalog.COMMISSION_MANAGE))

                        // ---- 会员等级与充值规则：改错一次影响所有后续交易 ----
                        .requestMatchers(HttpMethod.POST, "/admin/member-levels",
                                "/admin/member-levels/*").hasAuthority(perm(PermissionCatalog.MEMBER_LEVEL_MANAGE))
                        .requestMatchers(HttpMethod.PUT, "/admin/member-levels/*",
                                "/admin/member-levels/*/status")
                        .hasAuthority(perm(PermissionCatalog.MEMBER_LEVEL_MANAGE))
                        .requestMatchers(HttpMethod.DELETE, "/admin/member-levels/*")
                        .hasAuthority(perm(PermissionCatalog.MEMBER_LEVEL_MANAGE))
                        .requestMatchers(HttpMethod.POST, "/admin/recharge-rules")
                        .hasAuthority(perm(PermissionCatalog.RECHARGE_RULE_MANAGE))
                        .requestMatchers(HttpMethod.PUT, "/admin/recharge-rules/*",
                                "/admin/recharge-rules/*/status")
                        .hasAuthority(perm(PermissionCatalog.RECHARGE_RULE_MANAGE))
                        .requestMatchers(HttpMethod.DELETE, "/admin/recharge-rules/*")
                        .hasAuthority(perm(PermissionCatalog.RECHARGE_RULE_MANAGE))

                        // ---- 钱相关：收银、退款、订单 ----
                        .requestMatchers("/admin/cashier/**", "/admin/checkout/**")
                        .hasAuthority(perm(PermissionCatalog.CASHIER_OPERATE))
                        .requestMatchers("/admin/orders/**").hasAuthority(perm(PermissionCatalog.ORDER_VIEW))
                        // 开卡、储值、扣次都会动到顾客的钱
                        .requestMatchers(HttpMethod.POST, "/admin/member-cards/**")
                        .hasAuthority(perm(PermissionCatalog.MEMBER_MANAGE))
                        // 替顾客建档、改档案本身不动钱，但档案是所有权益的挂靠点，仍归会员管理岗
                        .requestMatchers(HttpMethod.POST, "/admin/members")
                        .hasAuthority(perm(PermissionCatalog.MEMBER_MANAGE))
                        // 改档案能换等级，等于改这个人享受的折扣，同样归会员管理岗
                        .requestMatchers(HttpMethod.PUT, "/admin/members/*")
                        .hasAuthority(perm(PermissionCatalog.MEMBER_MANAGE))
                        // 充值确认与作废
                        .requestMatchers(HttpMethod.POST, "/admin/recharges",
                                "/admin/recharges/*/confirm", "/admin/recharges/*/void")
                        .hasAuthority(perm(PermissionCatalog.RECHARGE_MANAGE))
                        // 人工调积分等于凭空改会员权益
                        .requestMatchers(HttpMethod.POST, "/admin/points/*/adjust")
                        .hasAuthority(perm(PermissionCatalog.POINTS_ADJUST))
                        // 日报表收银员要用来核账
                        .requestMatchers("/admin/report/**").hasAuthority(perm(PermissionCatalog.REPORT_VIEW))
                        // 库存调整要动钱，盘点归前台岗；查询对所有人开放
                        .requestMatchers(HttpMethod.POST, "/admin/inventory/**")
                        .hasAuthority(perm(PermissionCatalog.INVENTORY_ADJUST))

                        // ---- 消息：发出去就是给顾客发短信，代表门店说话 ----
                        .requestMatchers(HttpMethod.POST, "/admin/notices", "/admin/notices/**")
                        .hasAuthority(perm(PermissionCatalog.NOTICE_SEND))

                        // ---- 预约：代客下单和取消影响排期与收入；确认与到店留给所有人 ----
                        .requestMatchers(HttpMethod.POST, "/admin/appointments")
                        .hasAuthority(perm(PermissionCatalog.APPOINTMENT_MANAGE))
                        .requestMatchers(HttpMethod.POST, "/admin/appointments/*/cancel",
                                "/admin/appointments/*/no-show")
                        .hasAuthority(perm(PermissionCatalog.APPOINTMENT_MANAGE))

                        // ---- 排班与项目维护：技师要看要查，但不能改 ----
                        .requestMatchers(HttpMethod.POST, "/admin/schedules", "/admin/schedules/**")
                        .hasAuthority(perm(PermissionCatalog.SCHEDULE_MANAGE))
                        .requestMatchers(HttpMethod.PUT, "/admin/schedules/**")
                        .hasAuthority(perm(PermissionCatalog.SCHEDULE_MANAGE))
                        .requestMatchers(HttpMethod.DELETE, "/admin/schedules/**")
                        .hasAuthority(perm(PermissionCatalog.SCHEDULE_MANAGE))
                        .requestMatchers(HttpMethod.POST, "/admin/catalog-admin/**")
                        .hasAuthority(perm(PermissionCatalog.CATALOG_MANAGE))
                        .requestMatchers(HttpMethod.PUT, "/admin/catalog-admin/**")
                        .hasAuthority(perm(PermissionCatalog.CATALOG_MANAGE))
                        .requestMatchers(HttpMethod.DELETE, "/admin/catalog-admin/**")
                        .hasAuthority(perm(PermissionCatalog.CATALOG_MANAGE))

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
