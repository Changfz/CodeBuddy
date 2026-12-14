package com.moxi.system.service;

import com.moxi.common.BusinessException;
import com.moxi.system.entity.SysRole;
import com.moxi.system.entity.SysRolePermission;
import com.moxi.system.mapper.SysRoleMapper;
import com.moxi.system.mapper.SysRolePermissionMapper;
import com.moxi.system.service.impl.RolePermissionServiceImpl;
import com.moxi.system.support.PermissionCatalog;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/**
 * 权限矩阵的护栏。
 *
 * <p>这里测的不是「能存能取」，而是几条「改错了就没人能救」的线：
 * 管理员不能被降权、空表不能把人锁在门外、未知权限码不能被写进去。
 */
@ExtendWith(MockitoExtension.class)
class RolePermissionServiceTest {

    @Mock
    private SysRoleMapper roleMapper;

    @Mock
    private SysRolePermissionMapper rolePermissionMapper;

    private RolePermissionServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new RolePermissionServiceImpl(roleMapper, rolePermissionMapper);
    }

    private SysRole role(long id, String code) {
        SysRole r = new SysRole();
        r.setId(id);
        r.setRoleCode(code);
        r.setRoleName(code);
        r.setDeleted(0);
        return r;
    }

    private SysRolePermission row(long roleId, String code) {
        SysRolePermission p = new SysRolePermission();
        p.setRoleId(roleId);
        p.setPermission(code);
        return p;
    }

    @Test
    void 管理员恒为全部权限且不落库() {
        // 表里一条都没有，管理员仍然要有全部：他是最后一道保险
        lenient().when(rolePermissionMapper.selectList(any())).thenReturn(List.of());

        Set<String> codes = service.codesOf("ADMIN");

        assertEquals(PermissionCatalog.all().size(), codes.size());
        assertTrue(service.has("ADMIN", PermissionCatalog.PERMISSION_MANAGE));
        // 不需要查表：管理员权限是算出来的，不是存的
        verify(rolePermissionMapper, never()).selectList(any());
    }

    @Test
    void 管理员权限不可修改() {
        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.save("ADMIN", List.of(PermissionCatalog.DASHBOARD_VIEW)));
        assertTrue(ex.getMessage().contains("不能修改"));
        // 抛出之前不该动数据库：删了不插会把管理员清空
        verify(rolePermissionMapper, never()).delete(any());
    }

    @Test
    void 表为空时按出厂默认兜底() {
        // 老环境升级上来还没跑 v8 脚本：空表不能等于谁都没权限
        when(roleMapper.selectOne(any())).thenReturn(role(3, "CASHIER"));
        when(rolePermissionMapper.selectList(any())).thenReturn(List.of());

        Set<String> codes = service.codesOf("CASHIER");

        assertFalse(codes.isEmpty(), "空表兜底不该返回空集合");
        assertTrue(codes.contains(PermissionCatalog.CASHIER_OPERATE), "收银员默认能收银");
        assertFalse(codes.contains(PermissionCatalog.STAFF_MANAGE), "收银员默认不能管账号");
    }

    @Test
    void 表里有行时以表为准() {
        // 店长手工把收银员的「收银」勾掉了：表里就只有一条报表权限
        when(roleMapper.selectOne(any())).thenReturn(role(3, "CASHIER"));
        when(rolePermissionMapper.selectList(any()))
                .thenReturn(List.of(row(3, PermissionCatalog.REPORT_VIEW)));

        Set<String> codes = service.codesOf("CASHIER");

        assertEquals(Set.of(PermissionCatalog.REPORT_VIEW), codes);
        assertFalse(service.has("CASHIER", PermissionCatalog.CASHIER_OPERATE),
                "表里有行就不能再拿默认值盖回来");
    }

    @Test
    void 已删除的旧权限码不再生效() {
        when(roleMapper.selectOne(any())).thenReturn(role(3, "CASHIER"));
        when(rolePermissionMapper.selectList(any()))
                .thenReturn(List.of(row(3, "legacy.someOldThing"), row(3, PermissionCatalog.ORDER_VIEW)));

        Set<String> codes = service.codesOf("CASHIER");

        assertEquals(Set.of(PermissionCatalog.ORDER_VIEW), codes);
    }

    @Test
    void 保存是覆盖式且忽略重复() {
        when(roleMapper.selectOne(any())).thenReturn(role(3, "CASHIER"));

        Set<String> saved = service.save("CASHIER", List.of(
                PermissionCatalog.ORDER_VIEW,
                PermissionCatalog.ORDER_VIEW,
                PermissionCatalog.REPORT_VIEW));

        assertEquals(Set.of(PermissionCatalog.ORDER_VIEW, PermissionCatalog.REPORT_VIEW), saved);
        verify(rolePermissionMapper).delete(any());
        verify(rolePermissionMapper, times(2)).insert(any(SysRolePermission.class));
    }

    @Test
    void 未知权限码被拒绝且不动数据库() {
        when(roleMapper.selectOne(any())).thenReturn(role(3, "CASHIER"));

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.save("CASHIER", List.of("no.such.permission")));

        assertTrue(ex.getMessage().contains("未知的权限"));
        // 先校验再删：校验失败时不该把现有权限清空
        verify(rolePermissionMapper, never()).delete(any());
    }

    @Test
    void 角色不存在时报找不到() {
        when(roleMapper.selectOne(any())).thenReturn(null);

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.save("GHOST", List.of(PermissionCatalog.ORDER_VIEW)));

        assertEquals(404, ex.getCode());
    }

    @Test
    void 保存空清单等于收回全部权限() {
        when(roleMapper.selectOne(any())).thenReturn(role(4, "THERAPIST"));

        Set<String> saved = service.save("THERAPIST", List.of());

        assertTrue(saved.isEmpty());
        verify(rolePermissionMapper).delete(any());
        verify(rolePermissionMapper, never()).insert(any(SysRolePermission.class));
    }

    @Test
    void 矩阵覆盖所有角色() {
        when(roleMapper.selectList(any())).thenReturn(List.of(
                role(1, "ADMIN"), role(2, "STORE_MANAGER"),
                role(3, "CASHIER"), role(4, "THERAPIST")));
        // matrix 按 id 顺序逐角色取行：ADMIN 不查表，后面三个依次查一次
        lenient().when(roleMapper.selectOne(any()))
                .thenReturn(role(2, "STORE_MANAGER"), role(3, "CASHIER"), role(4, "THERAPIST"));
        lenient().when(rolePermissionMapper.selectList(any())).thenReturn(List.of());

        Map<String, Set<String>> matrix = service.matrix();

        assertEquals(4, matrix.size());
        assertTrue(matrix.keySet().containsAll(
                Set.of("ADMIN", "STORE_MANAGER", "CASHIER", "THERAPIST")));
        assertEquals(PermissionCatalog.all().size(), matrix.get("ADMIN").size());
        // 店长默认全开；技师只读
        assertTrue(matrix.get("STORE_MANAGER").contains(PermissionCatalog.PERMISSION_MANAGE));
        assertFalse(matrix.get("THERAPIST").contains(PermissionCatalog.CASHIER_OPERATE));
        assertTrue(matrix.get("THERAPIST").contains(PermissionCatalog.SCHEDULE_VIEW));
    }

    @Test
    void 出厂默认覆盖每一条权限() {
        Map<String, List<String>> defaults = service.defaults();

        assertEquals(PermissionCatalog.all().size(), defaults.size());
        for (PermissionCatalog.Permission p : PermissionCatalog.all()) {
            List<String> roles = defaults.get(p.code());
            assertNotNull(roles, p.code() + " 没有默认角色");
            assertTrue(roles.contains("ADMIN"), p.code() + " 默认里没有管理员");
        }
    }

    @Test
    void 空权限码视为放行() {
        // 过滤器里 has(role, null) 会被调用到，别让它把正常请求挡掉
        assertTrue(service.has("CASHIER", null));
        assertTrue(service.has("CASHIER", ""));
    }

    @Test
    void 未知角色没有任何权限() {
        when(roleMapper.selectOne(any())).thenReturn(null);

        assertTrue(service.codesOf("GHOST").isEmpty());
        assertFalse(service.has("GHOST", PermissionCatalog.ORDER_VIEW));
    }

    @Test
    void 空角色码返回空集合() {
        assertTrue(service.codesOf(null).isEmpty());
        assertTrue(service.codesOf("").isEmpty());
        verifyNoInteractions(roleMapper);
    }
}
