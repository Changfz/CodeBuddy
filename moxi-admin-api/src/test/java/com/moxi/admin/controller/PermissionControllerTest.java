package com.moxi.admin.controller;

import com.moxi.common.BusinessException;
import com.moxi.system.entity.SysRole;
import com.moxi.system.service.RolePermissionService;
import com.moxi.system.service.SysUserService;
import com.moxi.system.support.PermissionCatalog;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.SimpleGrantedAuthority;

import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/**
 * 权限维护接口。
 *
 * <p>重点不在「能返回 JSON」，而在两件容易做错的事：
 * 管理员那一列必须锁住，以及 /mine 的 pages 必须由后端算出来
 * （前端不再抄一份角色表，否则菜单和接口权限会各说各话）。
 */
class PermissionControllerTest {

    private final RolePermissionService service = mock(RolePermissionService.class);
    private final SysUserService sysUserService = mock(SysUserService.class);
    private final PermissionController controller = new PermissionController(service, sysUserService);

    private SysRole role(String code, String name) {
        SysRole r = new SysRole();
        r.setRoleCode(code);
        r.setRoleName(name);
        return r;
    }

    private void stubRoles() {
        when(sysUserService.listRoles()).thenReturn(List.of(
                role("ADMIN", "总部管理员"),
                role("STORE_MANAGER", "店长"),
                role("CASHIER", "收银员"),
                role("THERAPIST", "技师")));
    }

    private Authentication auth(String... codes) {
        List<SimpleGrantedAuthority> authorities = new java.util.ArrayList<>();
        for (String c : codes) {
            authorities.add(new SimpleGrantedAuthority("PERM_" + c));
        }
        return new UsernamePasswordAuthenticationToken("admin", null, authorities);
    }

    @Test
    void allReturnsCatalogRolesAndMatrixInOneShot() {
        stubRoles();
        when(service.matrix()).thenReturn(Map.of(
                "ADMIN", Set.of(PermissionCatalog.ORDER_VIEW),
                "CASHIER", Set.of(PermissionCatalog.CASHIER_OPERATE)));

        var res = controller.all();

        assertEquals(0, res.getCode());
        @SuppressWarnings("unchecked")
        Map<String, Object> data = (Map<String, Object>) res.getData();
        // 三份数据一起给：分三次取会让表格先空着再抖一下
        assertTrue(data.containsKey("catalog"));
        assertTrue(data.containsKey("roles"));
        assertTrue(data.containsKey("matrix"));

        @SuppressWarnings("unchecked")
        List<Map<String, Object>> catalog = (List<Map<String, Object>>) data.get("catalog");
        assertEquals(PermissionCatalog.all().size(), catalog.size());
        // 每一行都要带上页面路径：前端靠它把权限码翻成菜单项
        Map<String, Object> first = catalog.get(0);
        assertNotNull(first.get("code"));
        assertNotNull(first.get("name"));
        assertNotNull(first.get("group"));
        assertNotNull(first.get("note"));
    }

    @Test
    void adminColumnIsLocked() {
        stubRoles();
        when(service.matrix()).thenReturn(Map.of());

        @SuppressWarnings("unchecked")
        List<Map<String, Object>> roles =
                (List<Map<String, Object>>) ((Map<String, Object>) controller.all().getData()).get("roles");

        assertEquals(4, roles.size());
        Map<String, Object> admin = roles.stream()
                .filter(r -> "ADMIN".equals(r.get("roleCode"))).findFirst().orElseThrow();
        // 锁住 = 页面把这一列画成只读，不让人把最后一道保险关掉
        assertEquals(Boolean.TRUE, admin.get("locked"));
        Map<String, Object> cashier = roles.stream()
                .filter(r -> "CASHIER".equals(r.get("roleCode"))).findFirst().orElseThrow();
        assertEquals(Boolean.FALSE, cashier.get("locked"));
        assertEquals("收银员", cashier.get("roleName"));
    }

    @Test
    void mineSplitsCodesFromPages() {
        var res = controller.mine(auth(
                PermissionCatalog.ORDER_VIEW,
                PermissionCatalog.STAFF_MANAGE,
                PermissionCatalog.POINTS_ADJUST));

        @SuppressWarnings("unchecked")
        Map<String, Object> data = (Map<String, Object>) res.getData();
        @SuppressWarnings("unchecked")
        List<String> codes = (List<String>) data.get("codes");
        @SuppressWarnings("unchecked")
        List<String> pages = (List<String>) data.get("pages");

        assertEquals(3, codes.size());
        assertTrue(codes.contains(PermissionCatalog.ORDER_VIEW));
        // 有页面的权限才进 pages；points.adjust 没有独立页面，不该混进去
        assertTrue(pages.contains("/orders.html"));
        assertTrue(pages.contains("/staff.html"));
        assertFalse(pages.contains(PermissionCatalog.POINTS_ADJUST));
        // 每个 page 都是登记过的路径，前端直接拿去比对 location.pathname
        for (String page : pages) {
            assertTrue(page.startsWith("/") && page.endsWith(".html"), page);
        }
    }

    @Test
    void mineIgnoresNonPermissionAuthorities() {
        Authentication a = new UsernamePasswordAuthenticationToken("admin", null, List.of(
                new SimpleGrantedAuthority("ROLE_ADMIN"),
                new SimpleGrantedAuthority("PERM_" + PermissionCatalog.DASHBOARD_VIEW)));

        @SuppressWarnings("unchecked")
        Map<String, Object> data = (Map<String, Object>) controller.mine(a).getData();
        @SuppressWarnings("unchecked")
        List<String> codes = (List<String>) data.get("codes");

        // ROLE_ 前缀不冒充权限码，否则前端会拿到一个查不到的键
        assertEquals(List.of(PermissionCatalog.DASHBOARD_VIEW), codes);
    }

    @Test
    void mineWithoutAuthenticationIsEmptyNotError() {
        // 过滤器没挂上时别抛空指针：页面拿空清单会退回本地兜底
        @SuppressWarnings("unchecked")
        Map<String, Object> data = (Map<String, Object>) controller.mine(null).getData();

        assertTrue(((List<?>) data.get("codes")).isEmpty());
        assertTrue(((List<?>) data.get("pages")).isEmpty());
    }

    @Test
    void mineWithNoAuthoritiesIsEmpty() {
        Authentication a = new UsernamePasswordAuthenticationToken("admin", null, List.of());

        @SuppressWarnings("unchecked")
        Map<String, Object> data = (Map<String, Object>) controller.mine(a).getData();

        assertTrue(((List<?>) data.get("codes")).isEmpty());
    }

    @Test
    void savePassesCodesThrough() {
        when(service.save(eq("CASHIER"), any()))
                .thenReturn(Set.of(PermissionCatalog.ORDER_VIEW, PermissionCatalog.CASHIER_OPERATE));

        PermissionController.SaveRequest req = new PermissionController.SaveRequest();
        req.setCodes(List.of(PermissionCatalog.ORDER_VIEW, PermissionCatalog.CASHIER_OPERATE));

        var res = controller.save("CASHIER", req);

        @SuppressWarnings("unchecked")
        Map<String, Object> data = (Map<String, Object>) res.getData();
        assertEquals("CASHIER", data.get("roleCode"));
        assertEquals(2, ((Set<?>) data.get("codes")).size());
        // 回的是服务端实际保存下来的清单，不是请求里那份：以服务端为准
        verify(service).save(eq("CASHIER"), eq(req.getCodes()));
    }

    @Test
    void saveWithoutCodesIsRejected() {
        PermissionController.SaveRequest req = new PermissionController.SaveRequest();

        BusinessException ex = assertThrows(BusinessException.class,
                () -> controller.save("CASHIER", req));

        assertEquals(400, ex.getCode());
        // 参数不合法就别往服务层走：那边一进去就会先删再插
        verify(service, never()).save(any(), any());
    }

    @Test
    void saveWithNullBodyIsRejected() {
        BusinessException ex = assertThrows(BusinessException.class,
                () -> controller.save("CASHIER", null));

        assertEquals(400, ex.getCode());
        verifyNoInteractions(service);
    }

    @Test
    void saveBubblesAdminLockFromService() {
        when(service.save(eq("ADMIN"), any()))
                .thenThrow(new BusinessException(com.moxi.common.ErrorCode.PARAM_ERROR,
                        "总部管理员的权限固定为全部，不能修改"));

        PermissionController.SaveRequest req = new PermissionController.SaveRequest();
        req.setCodes(List.of(PermissionCatalog.ORDER_VIEW));

        BusinessException ex = assertThrows(BusinessException.class,
                () -> controller.save("ADMIN", req));

        assertTrue(ex.getMessage().contains("不能修改"));
    }

    @Test
    void resetBuildsDefaultListForThatRole() {
        // 默认值是按「权限 → 角色」存的，重置时要反着筛出这个角色的清单
        when(service.defaults()).thenReturn(new java.util.LinkedHashMap<>() {{
            put(PermissionCatalog.DASHBOARD_VIEW, List.of("ADMIN", "STORE_MANAGER", "CASHIER", "THERAPIST"));
            put(PermissionCatalog.STAFF_MANAGE, List.of("ADMIN", "STORE_MANAGER"));
            put(PermissionCatalog.POINTS_ADJUST, List.of("ADMIN", "STORE_MANAGER"));
        }});
        when(service.save(eq("THERAPIST"), any()))
                .thenReturn(Set.of(PermissionCatalog.DASHBOARD_VIEW));

        var res = controller.reset("THERAPIST");

        assertEquals(0, res.getCode());
        @SuppressWarnings("unchecked")
        Map<String, Object> data = (Map<String, Object>) res.getData();
        assertEquals("THERAPIST", data.get("roleCode"));
        // 技师只该拿到概览那一条，店长专属的两条不能漏进去
        verify(service).save("THERAPIST", List.of(PermissionCatalog.DASHBOARD_VIEW));
    }

    @Test
    void resetForRoleWithNoDefaultsSavesEmptyList() {
        when(service.defaults()).thenReturn(Map.of(
                PermissionCatalog.STAFF_MANAGE, List.of("ADMIN", "STORE_MANAGER")));
        when(service.save(eq("GHOST"), any())).thenReturn(Set.of());

        controller.reset("GHOST");

        // 空清单也要真的提交一次，否则「恢复默认」对这个角色是空操作
        verify(service).save("GHOST", List.of());
    }
}
