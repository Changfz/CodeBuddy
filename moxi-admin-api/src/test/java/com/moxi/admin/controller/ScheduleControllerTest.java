package com.moxi.admin.controller;

import com.moxi.system.entity.SysUser;
import com.moxi.system.service.SysUserService;
import com.moxi.appointment.service.ScheduleService;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class ScheduleControllerTest {

    private final ScheduleService scheduleService = mock(ScheduleService.class);
    private final SysUserService sysUserService = mock(SysUserService.class);
    private final ScheduleController controller =
            new ScheduleController(scheduleService, sysUserService);

    /**
     * 技师下拉框只需要 id 和姓名。直接返回 SysUser 会把 passwordHash
     * 原样发给浏览器，等于把账号口令交给任何能打开排班页的人。
     */
    @Test
    void therapistListDoesNotLeakPasswordHash() {
        SysUser u = new SysUser();
        u.setId(2L);
        u.setRealName("李技师");
        u.setPasswordHash("{noop}admin123");
        when(sysUserService.listTherapists(1L)).thenReturn(List.of(u));

        var result = controller.therapists(1L);

        assertEquals(0, result.getCode());
        assertEquals(1, result.getData().size());
        assertEquals(2L, result.getData().get(0).id());
        assertEquals("李技师", result.getData().get(0).name());
    }
}
