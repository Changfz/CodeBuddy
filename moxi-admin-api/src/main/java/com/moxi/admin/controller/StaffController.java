package com.moxi.admin.controller;

import com.moxi.admin.dto.StaffView;
import com.moxi.common.BusinessException;
import com.moxi.common.ErrorCode;
import com.moxi.common.Result;
import com.moxi.system.dto.StaffRequest;
import com.moxi.system.entity.SysRole;
import com.moxi.system.entity.SysUser;
import com.moxi.system.service.SysUserService;
import org.springframework.web.bind.annotation.*;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import java.util.stream.Collectors;

/**
 * 员工账号维护：账号、姓名、角色、启停、重置密码。
 *
 * <p>排班页的技师下拉、提成的员工归属都读 sys_user。之前只能在库里改，
 * 现在店长自己就能加人。
 */
@RestController
@RequestMapping("/admin/staff")
public class StaffController {

    private final SysUserService sysUserService;

    public StaffController(SysUserService sysUserService) {
        this.sysUserService = sysUserService;
    }

    /** 员工列表。keyword 同时匹配账号与姓名，roleCode / status 为空表示不限。 */
    @GetMapping
    public Result<List<StaffView>> list(@RequestParam(required = false) Long storeId,
                                        @RequestParam(required = false) String keyword,
                                        @RequestParam(required = false) String roleCode,
                                        @RequestParam(required = false) Integer status) {
        Map<String, String> roleNames = roleNameMap();
        List<StaffView> rows = sysUserService.listStaff(storeId, keyword, roleCode, status)
                .stream()
                .map(u -> StaffView.of(u, roleNames.get(u.getRoleCode())))
                .toList();
        return Result.ok(rows);
    }

    /** 概览：总人数 / 在岗 / 技师 / 停用。 */
    @GetMapping("/stats")
    public Result<Map<String, Object>> stats(@RequestParam(required = false) Long storeId) {
        SysUserService.StaffStats s = sysUserService.stats(storeId);
        Map<String, Object> out = new HashMap<>();
        out.put("total", s.total());
        out.put("active", s.active());
        out.put("therapists", s.therapists());
        out.put("disabled", s.disabled());
        return Result.ok(out);
    }

    /** 角色字典，下拉用。 */
    @GetMapping("/roles")
    public Result<List<SysRole>> roles() {
        return Result.ok(sysUserService.listRoles());
    }

    @GetMapping("/{id}")
    public Result<StaffView> detail(@PathVariable Long id) {
        SysUser user = sysUserService.findById(id);
        if (user == null) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "员工不存在");
        }
        return Result.ok(StaffView.of(user, roleNameMap().get(user.getRoleCode())));
    }

    @PostMapping
    public Result<StaffView> create(@RequestBody StaffRequest request) {
        SysUser user = sysUserService.createStaff(request);
        return Result.ok(StaffView.of(user, roleNameMap().get(user.getRoleCode())));
    }

    /** 改资料。password 留空表示不动密码。 */
    @PutMapping("/{id}")
    public Result<StaffView> update(@PathVariable Long id, @RequestBody StaffRequest request) {
        SysUser user = sysUserService.updateStaff(id, request);
        return Result.ok(StaffView.of(user, roleNameMap().get(user.getRoleCode())));
    }

    /** 重置密码。 */
    @PutMapping("/{id}/password")
    public Result<Void> resetPassword(@PathVariable Long id,
                                      @RequestBody Map<String, String> body) {
        String password = body == null ? null : body.get("password");
        sysUserService.resetPassword(id, password);
        return Result.ok(null);
    }

    /** 启停。停用后登录失败，也不再出现在技师下拉里。 */
    @PutMapping("/{id}/status")
    public Result<StaffView> setStatus(@PathVariable Long id, @RequestParam Integer status) {
        SysUser user = sysUserService.setStatus(id, status);
        return Result.ok(StaffView.of(user, roleNameMap().get(user.getRoleCode())));
    }

    @DeleteMapping("/{id}")
    public Result<Void> delete(@PathVariable Long id) {
        sysUserService.deleteStaff(id);
        return Result.ok(null);
    }

    private Map<String, String> roleNameMap() {
        return sysUserService.listRoles().stream()
                .collect(Collectors.toMap(SysRole::getRoleCode,
                        r -> r.getRoleName() == null ? r.getRoleCode() : r.getRoleName(),
                        (a, b) -> a));
    }
}
