package com.moxi.admin.controller;

import com.moxi.common.BusinessException;
import com.moxi.common.ErrorCode;
import com.moxi.system.entity.SysUser;
import com.moxi.system.service.SysUserService;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.TestingAuthenticationToken;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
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

    @Test
    void avatarUploadOnlyEverTouchesTheLoggedInUser() {
        SysUser user = new SysUser();
        user.setId(7L);
        user.setUsername("cashier01");
        user.setRoleCode("CASHIER");
        when(userService.findByUsername("cashier01")).thenReturn(user);
        SysUser saved = new SysUser();
        saved.setAvatarPath("avatar/avatar-7-1712.png");
        when(userService.saveAvatar(eq(7L), any())).thenReturn(saved);

        var file = new org.springframework.mock.web.MockMultipartFile(
                "file", "me.png", "image/png", new byte[]{1, 2, 3});
        var res = controller.uploadAvatar(auth("cashier01"), file);

        assertEquals(0, res.getCode());
        assertEquals("avatar/avatar-7-1712.png", res.getData().get("avatarVersion"));
        // 关键点：id 来自登录令牌而不是请求体，前端改不动
        verify(userService).saveAvatar(eq(7L), any());
    }

    /**
     * 账号被删了再点刷新：抛业务异常由统一异常处理翻成 404，
     * 而不是 NPE 变成 500 让页面以为是服务挂了。
     */
    @Test
    void avatarOfDeletedUserIsBusinessErrorRatherThanNullPointer() {
        when(userService.findByUsername("ghost")).thenReturn(null);

        BusinessException ex = assertThrows(BusinessException.class,
                () -> controller.avatar(auth("ghost")));

        assertEquals(ErrorCode.NOT_FOUND.getCode(), ex.getCode());
    }

    @Test
    void avatarWithoutImageIsNotFoundSoPageFallsBackToInitial() {
        SysUser user = new SysUser();
        user.setId(3L);
        user.setUsername("therapist01");
        when(userService.findByUsername("therapist01")).thenReturn(user);
        when(userService.readAvatar(3L)).thenReturn(null);

        var res = controller.avatar(auth("therapist01"));

        assertEquals(404, res.getStatusCode().value());
    }

    @Test
    void avatarCarriesRealContentTypeSoWebpDoesNotDecodeAsPng() {
        SysUser user = new SysUser();
        user.setId(3L);
        user.setUsername("therapist01");
        when(userService.findByUsername("therapist01")).thenReturn(user);
        when(userService.readAvatar(3L))
                .thenReturn(new SysUserService.AvatarImage(new byte[]{9}, "image/webp"));

        var res = controller.avatar(auth("therapist01"));

        assertEquals(200, res.getStatusCode().value());
        assertEquals("image/webp", res.getHeaders().getContentType().toString());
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
