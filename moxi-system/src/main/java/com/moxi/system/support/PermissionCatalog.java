package com.moxi.system.support;

import java.util.List;

/**
 * 权限码目录：这是「系统里一共有哪些权限」的唯一清单。
 *
 * <p>权限原先硬编码在 SecurityConfig 里，加一个角色就得改代码、重新发版。
 * 现在清单落在这里、勾选关系落在 {@code sys_role_permission}，店长在权限维护页
 * 自己就能调。清单本身仍然写在代码里，是因为权限码必须和「接口拦哪儿」
 * 「页面显不显示」对上，这三件事改一处不改另一处就会出错，不适合做成可自由增删的数据。
 *
 * <p>{@code page} 是这个权限对应的后台页面：给角色去掉某个权限时，
 * 导航里那一项跟着消失。为空表示纯接口权限，不对应页面。
 */
public final class PermissionCatalog {

    /** 一个权限码：编码、中文名、分组、对应页面。 */
    public record Permission(String code, String name, String group, String page, String note) {
    }

    public static final String GROUP_STORE = "门店";
    public static final String GROUP_CUSTOMER = "客户";
    public static final String GROUP_BUSINESS = "经营";
    public static final String GROUP_SYSTEM = "系统";

    public static final String DASHBOARD_VIEW = "dashboard.view";
    public static final String CASHIER_OPERATE = "cashier.operate";
    public static final String ORDER_VIEW = "order.view";
    public static final String APPOINTMENT_VIEW = "appointment.view";
    public static final String APPOINTMENT_MANAGE = "appointment.manage";
    public static final String SCHEDULE_VIEW = "schedule.view";
    public static final String SCHEDULE_MANAGE = "schedule.manage";
    public static final String NOTICE_VIEW = "notice.view";
    public static final String NOTICE_SEND = "notice.send";

    public static final String MEMBER_VIEW = "member.view";
    public static final String MEMBER_MANAGE = "member.manage";
    public static final String RECHARGE_VIEW = "recharge.view";
    public static final String RECHARGE_MANAGE = "recharge.manage";
    public static final String POINTS_ADJUST = "points.adjust";
    public static final String CATALOG_VIEW = "catalog.view";
    public static final String CATALOG_MANAGE = "catalog.manage";
    public static final String INVENTORY_VIEW = "inventory.view";
    public static final String INVENTORY_ADJUST = "inventory.adjust";

    public static final String REPORT_VIEW = "report.view";
    public static final String COMMISSION_VIEW = "commission.view";
    public static final String COMMISSION_MANAGE = "commission.manage";

    public static final String MEMBER_LEVEL_MANAGE = "memberLevel.manage";
    public static final String RECHARGE_RULE_MANAGE = "rechargeRule.manage";
    public static final String STAFF_MANAGE = "staff.manage";
    public static final String STORE_MANAGE = "store.manage";
    public static final String PERMISSION_MANAGE = "permission.manage";

    /** 全量清单，顺序即页面上的显示顺序。 */
    private static final List<Permission> ALL = List.of(
            new Permission(DASHBOARD_VIEW, "查看概览", GROUP_STORE, "/index.html",
                    "首页的营业额、客流、待办都在这里"),
            new Permission(CASHIER_OPERATE, "收银与退款", GROUP_STORE, "/cashier.html",
                    "开单、收款、退款；没有这个权限的人不能碰钱"),
            new Permission(ORDER_VIEW, "查看订单", GROUP_STORE, "/orders.html",
                    "只读，不含退款"),
            new Permission(APPOINTMENT_VIEW, "查看预约", GROUP_STORE, "/appointments.html",
                    "看预约看板与顾客到店情况"),
            new Permission(APPOINTMENT_MANAGE, "代客预约与取消", GROUP_STORE, null,
                    "替顾客下单、取消、标记未到；影响排期与收入"),
            new Permission(SCHEDULE_VIEW, "查看排班", GROUP_STORE, "/schedule.html",
                    "看自己和同事的班"),
            new Permission(SCHEDULE_MANAGE, "编辑排班", GROUP_STORE, null,
                    "改班、批量排班、删班"),
            new Permission(NOTICE_VIEW, "查看消息", GROUP_STORE, "/notices.html",
                    "站内信与短信发送记录"),
            new Permission(NOTICE_SEND, "发送消息", GROUP_STORE, null,
                    "发出去就是给顾客发短信，代表门店说话"),

            new Permission(MEMBER_VIEW, "查看会员", GROUP_CUSTOMER, "/members.html",
                    "会员资料、余额、消费记录"),
            new Permission(MEMBER_MANAGE, "开卡与储值扣次", GROUP_CUSTOMER, null,
                    "开卡、充值到卡、扣次，都会动到顾客的钱"),
            new Permission(RECHARGE_VIEW, "查看充值", GROUP_CUSTOMER, "/recharge.html",
                    "充值记录与待确认单"),
            new Permission(RECHARGE_MANAGE, "确认与作废充值", GROUP_CUSTOMER, null,
                    "确认到账、作废错单"),
            new Permission(POINTS_ADJUST, "人工调整积分", GROUP_CUSTOMER, null,
                    "凭空加减积分等于改会员权益"),
            new Permission(CATALOG_VIEW, "查看项目", GROUP_CUSTOMER, "/catalog.html",
                    "项目、卡项、耗材清单"),
            new Permission(CATALOG_MANAGE, "维护项目与卡项", GROUP_CUSTOMER, null,
                    "改价、上下架、配耗材"),
            new Permission(INVENTORY_VIEW, "查看库存", GROUP_CUSTOMER, "/inventory.html",
                    "库存与出入库流水"),
            new Permission(INVENTORY_ADJUST, "库存调整", GROUP_CUSTOMER, null,
                    "盘盈盘亏、领用出库"),

            new Permission(REPORT_VIEW, "查看报表", GROUP_BUSINESS, "/report.html",
                    "日报、区间报表、项目与库存周转"),
            new Permission(COMMISSION_VIEW, "查看提成", GROUP_BUSINESS, "/commission.html",
                    "提成规则、业绩、结算单；属于工资信息"),
            new Permission(COMMISSION_MANAGE, "结算提成", GROUP_BUSINESS, null,
                    "生成与撤销结算单"),

            new Permission(MEMBER_LEVEL_MANAGE, "会员等级维护", GROUP_SYSTEM, "/member-levels.html",
                    "档位、折扣、积分倍率；改错一次影响所有后续交易"),
            new Permission(RECHARGE_RULE_MANAGE, "充值规则维护", GROUP_SYSTEM, "/recharge-rules.html",
                    "满赠档位"),
            new Permission(STAFF_MANAGE, "员工账号", GROUP_SYSTEM, "/staff.html",
                    "建号、改角色、重置密码、启停"),
            new Permission(STORE_MANAGE, "门店资料", GROUP_SYSTEM, "/store.html",
                    "门店收款码；换错会让整店的钱进错账"),
            new Permission(PERMISSION_MANAGE, "权限维护", GROUP_SYSTEM, "/permissions.html",
                    "就是本页：给角色分配权限"));

    private PermissionCatalog() {
    }

    /** 全部权限清单，按页面展示顺序返回。 */
    public static List<Permission> all() {
        return ALL;
    }

    /** 权限码是否存在。写入前校验，防止前端塞进来一个没人认识的码。 */
    public static boolean exists(String code) {
        return ALL.stream().anyMatch(p -> p.code().equals(code));
    }

    /** 按权限码取权限定义，不存在返回 null。 */
    public static Permission of(String code) {
        return ALL.stream().filter(p -> p.code().equals(code)).findFirst().orElse(null);
    }

    /** 页面路径对应的权限码；没有登记页面返回 null（例如 /permissions.html 之外的公共页）。 */
    public static Permission ofPage(String page) {
        return ALL.stream().filter(p -> page.equals(p.page())).findFirst().orElse(null);
    }
}
