package com.moxi.system.service;

import com.moxi.common.BusinessException;
import com.moxi.system.dto.StaffRequest;
import com.moxi.system.entity.SysRole;
import com.moxi.system.entity.SysUser;
import com.moxi.system.mapper.SysRoleMapper;
import com.moxi.system.config.UploadProperties;
import com.moxi.system.mapper.SysUserMapper;
import com.moxi.system.service.impl.SysUserServiceImpl;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/**
 * 账号与角色的护栏。
 *
 * <p>这些规则的意义不在代码本身，而在「改错了能不能救回来」：
 * admin 被降级或停用之后没人有权限再改它，只能进数据库手改。
 */
@ExtendWith(MockitoExtension.class)
class SysUserServiceTest {

    @Mock
    private SysUserMapper userMapper;

    @Mock
    private SysRoleMapper roleMapper;

    private UploadProperties uploadProperties;

    private SysUserServiceImpl service;

    @BeforeEach
    void setUp() {
        uploadProperties = new UploadProperties();
        uploadProperties.setDir("target/test-uploads");
        service = spy(new SysUserServiceImpl(roleMapper, uploadProperties));
        lenient().doReturn(userMapper).when(service).getBaseMapper();
    }

    private SysUser staff(Long id, String username, String roleCode) {
        SysUser u = new SysUser();
        u.setId(id);
        u.setUsername(username);
        u.setRealName("某人");
        u.setRoleCode(roleCode);
        u.setStatus(1);
        u.setDeleted(0);
        return u;
    }

    private StaffRequest request(String username, String roleCode) {
        StaffRequest r = new StaffRequest();
        r.setUsername(username);
        r.setRealName("某人");
        r.setRoleCode(roleCode);
        return r;
    }

    private void stubRoleExists() {
        lenient().when(roleMapper.selectCount(any())).thenReturn(1L);
    }

    @Test
    void cannotDemoteAdminAccount() {
        stubRoleExists();
        SysUser admin = staff(1L, "admin", "ADMIN");
        doReturn(admin).when(service).findById(1L);

        BusinessException e = assertThrows(BusinessException.class,
                () -> service.updateStaff(1L, request("admin", "THERAPIST")));

        assertTrue(e.getMessage().contains("admin"));
        verify(service, never()).updateById(any());
    }

    @Test
    void adminMayKeepAdminRole() {
        stubRoleExists();
        SysUser admin = staff(1L, "admin", "ADMIN");
        doReturn(admin).when(service).findById(1L);
        doReturn(0L).when(service).count(any());

        SysUser saved = service.updateStaff(1L, request("admin", "ADMIN"));

        assertEquals("ADMIN", saved.getRoleCode());
        verify(service).updateById(admin);
    }

    @Test
    void cannotDisableAdminAccount() {
        SysUser admin = staff(1L, "admin", "ADMIN");
        doReturn(admin).when(service).findById(1L);

        BusinessException e = assertThrows(BusinessException.class,
                () -> service.setStatus(1L, 0));

        assertTrue(e.getMessage().contains("admin"));
        verify(service, never()).updateById(any());
    }

    @Test
    void canDisableOrdinaryStaff() {
        SysUser therapist = staff(2L, "therapist01", "THERAPIST");
        doReturn(therapist).when(service).findById(2L);

        SysUser saved = service.setStatus(2L, 0);

        assertEquals(0, saved.getStatus());
        verify(service).updateById(therapist);
    }

    @Test
    void rejectsUnknownRole() {
        lenient().when(roleMapper.selectCount(any())).thenReturn(0L);
        SysUser therapist = staff(2L, "therapist01", "THERAPIST");
        doReturn(therapist).when(service).findById(2L);

        BusinessException e = assertThrows(BusinessException.class,
                () -> service.updateStaff(2L, request("therapist01", "BOSS")));

        assertTrue(e.getMessage().contains("角色"));
    }

    @Test
    void findByUsernameIgnoresBlank() {
        assertNull(service.findByUsername("  "));
        assertNull(service.findByUsername(null));
    }

    /** 密码留空是「不改」，不能顺手把密码清成空的。 */
    @Test
    void blankPasswordKeepsExistingHash() {
        stubRoleExists();
        SysUser therapist = staff(2L, "therapist01", "THERAPIST");
        therapist.setPasswordHash("{noop}admin123");
        doReturn(therapist).when(service).findById(2L);
        doReturn(0L).when(service).count(any());

        StaffRequest r = request("therapist01", "THERAPIST");
        r.setPassword("   ");

        SysUser saved = service.updateStaff(2L, r);

        assertEquals("{noop}admin123", saved.getPasswordHash());
    }

    /** 停用状态只认 0/1，别的值写进库里后面谁都读不懂。 */
    @Test
    void setStatusRejectsOtherValues() {
        SysUser therapist = staff(2L, "therapist01", "THERAPIST");
        doReturn(therapist).when(service).findById(2L);

        assertThrows(BusinessException.class, () -> service.setStatus(2L, 7));
        assertThrows(BusinessException.class, () -> service.setStatus(2L, null));
    }
}
