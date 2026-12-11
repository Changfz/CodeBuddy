package com.moxi.admin.controller;

import com.moxi.system.entity.SysUser;
import com.moxi.system.service.SysUserService;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.TestingAuthenticationToken;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class ProfileControllerTest {

    private final SysUserService userService = mock(SysUserService.class);
    private final ProfileController controller = new ProfileController(userService);

    private TestingAuthenticationToken auth(String username) {
        return new TestingAuthenticationToken(username, "n/a");
    }

    @Test
    void meReturnsRoleSoPagesCanFilterMenus() {
        SysUser user = new SysUser();
        user.setUsername("therapist01");
        user.setRealName("李技师");
        user.setRoleCode("THERAPIST");
        when(userService.findByUsername("therapist01")).thenReturn(user);

        var res = controller.me(auth("therapist01"));

        assertEquals(0, res.getCode());
        Map<String, String> data = res.getData();
        assertEquals("therapist01", data.get("username"));
        assertEquals("李技师", data.get("realName"));
        assertEquals("THERAPIST", data.get("roleCode"));
    }

    /**
     * 用户记录被删了也得回得出东西：页面拿不到 roleCode 就按默认角色显示菜单，
     * 不能因为查不到人就直接 500 把登录后的首页打死。
     */
    @Test
    void meToleratesMissingUserRecord() {
        when(userService.findByUsername("ghost")).thenReturn(null);

        var res = controller.me(auth("ghost"));

        assertEquals(0, res.getCode());
        assertEquals("ghost", res.getData().get("username"));
        assertNull(res.getData().get("roleCode"));
    }
}
