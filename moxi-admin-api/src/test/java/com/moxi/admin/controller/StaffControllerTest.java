package com.moxi.admin.controller;

import com.moxi.common.BusinessException;
import com.moxi.system.dto.StaffRequest;
import com.moxi.system.entity.SysRole;
import com.moxi.system.entity.SysUser;
import com.moxi.system.service.SysUserService;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class StaffControllerTest {

    private final SysUserService service = mock(SysUserService.class);
    private final StaffController controller = new StaffController(service);

    private SysRole role(String code, String name) {
        SysRole r = new SysRole();
        r.setRoleCode(code);
        r.setRoleName(name);
        return r;
    }

    private SysUser user(Long id, String username, String realName, String roleCode, int status) {
        SysUser u = new SysUser();
        u.setId(id);
        u.setUsername(username);
        u.setRealName(realName);
        u.setRoleCode(roleCode);
        u.setStatus(status);
        u.setPasswordHash("{noop}admin123");
        return u;
    }

    private void stubRoles() {
        when(service.listRoles()).thenReturn(List.of(
                role("ADMIN", "总部管理员"),
                role("STORE_MANAGER", "店长"),
                role("CASHIER", "收银员"),
                role("THERAPIST", "技师")));
    }

    @Test
    void listCarriesRoleNameAndHidesPasswordHash() {
        stubRoles();
        when(service.listStaff(eq(1L), isNull(), isNull(), isNull()))
                .thenReturn(List.of(user(2L, "therapist01", "李技师", "THERAPIST", 1)));

        var res = controller.list(1L, null, null, null);

        assertEquals(0, res.getCode());
        assertEquals(1, res.getData().size());
        var v = res.getData().get(0);
        assertEquals("技师", v.roleName());
        assertEquals("李技师", v.realName());
        // 视图里没有 passwordHash 字段，编译期就挡住了；这里再确认序列化面收窄
        assertFalse(v.toString().contains("admin123"));
    }

    /** admin 是初始店长账号，页面要标出来并禁掉删除按钮。 */
    @Test
    void adminIsMarkedBuiltin() {
        stubRoles();
        when(service.listStaff(any(), any(), any(), any()))
                .thenReturn(List.of(user(1L, "admin", "店长", "ADMIN", 1)));

        var res = controller.list(1L, null, null, null);

        assertTrue(res.getData().get(0).builtin());
    }

    @Test
    void statsFlattensRecord() {
        when(service.stats(1L)).thenReturn(new SysUserService.StaffStats(5, 4, 3, 1));

        Map<String, Object> data = controller.stats(1L).getData();

        assertEquals(5L, data.get("total"));
        assertEquals(4L, data.get("active"));
        assertEquals(3L, data.get("therapists"));
        assertEquals(1L, data.get("disabled"));
    }

    @Test
    void createReturnsViewWithRoleName() {
        stubRoles();
        StaffRequest req = new StaffRequest();
        req.setUsername("cashier01");
        req.setRealName("张三");
        req.setRoleCode("CASHIER");
        req.setPassword("123456");
        when(service.createStaff(req)).thenReturn(user(9L, "cashier01", "张三", "CASHIER", 1));

        var res = controller.create(req);

        assertEquals(0, res.getCode());
        assertEquals("收银员", res.getData().roleName());
        assertFalse(res.getData().builtin());
    }

    @Test
    void updatePassesIdAndReturnsView() {
        stubRoles();
        StaffRequest req = new StaffRequest();
        req.setRealName("李四");
        when(service.updateStaff(eq(3L), any())).thenReturn(user(3L, "therapist02", "李四", "THERAPIST", 1));

        var res = controller.update(3L, req);

        assertEquals("李四", res.getData().realName());
        verify(service).updateStaff(3L, req);
    }

    /** 重置密码只认 body 里的 password，缺了就交给 service 报「请填写密码」。 */
    @Test
    void resetPasswordReadsPasswordFromBody() {
        var res = controller.resetPassword(2L, Map.of("password", "newpass123"));

        assertEquals(0, res.getCode());
        verify(service).resetPassword(2L, "newpass123");
    }

    @Test
    void resetPasswordToleratesMissingBody() {
        var res = controller.resetPassword(2L, null);

        assertEquals(0, res.getCode());
        verify(service).resetPassword(2L, null);
    }

    @Test
    void setStatusDelegates() {
        stubRoles();
        when(service.setStatus(2L, 0)).thenReturn(user(2L, "therapist01", "李技师", "THERAPIST", 0));

        var res = controller.setStatus(2L, 0);

        assertEquals(0, res.getData().status());
    }

    @Test
    void deleteDelegates() {
        var res = controller.delete(3L);

        assertEquals(0, res.getCode());
        verify(service).deleteStaff(3L);
    }

    @Test
    void detailOnMissingStaffRaises404() {
        when(service.findById(77L)).thenReturn(null);

        BusinessException e = assertThrows(BusinessException.class, () -> controller.detail(77L));

        assertEquals(404, e.getCode());
    }

    /** 角色字典原样返回，页面靠它渲染下拉与筛选。 */
    @Test
    void rolesReturnsDictionary() {
        stubRoles();

        var res = controller.roles();

        assertEquals(4, res.getData().size());
        assertEquals("技师", res.getData().get(3).getRoleName());
    }
}
