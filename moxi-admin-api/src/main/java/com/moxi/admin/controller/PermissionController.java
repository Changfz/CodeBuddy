package com.moxi.admin.controller;

import com.moxi.common.BusinessException;
import com.moxi.common.ErrorCode;
import com.moxi.common.Result;
import com.moxi.system.entity.SysRole;
import com.moxi.system.service.RolePermissionService;
import com.moxi.system.service.SysUserService;
import com.moxi.system.support.PermissionCatalog;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.web.bind.annotation.*;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 权限维护：查看矩阵、给角色重新分配、恢复出厂默认。
 *
 * <p>以前角色规则硬编码在 SecurityConfig，加一个角色要改代码发版。
 * 现在矩阵落在 {@code sys_role_permission}，店长自己就能调；
 * 保存后下一个请求立即生效（JWT 过滤器每请求查库取权限）。
 */
@RestController
@RequestMapping("/admin/permissions")
public class PermissionController {

    private final RolePermissionService rolePermissionService;
    private final SysUserService sysUserService;

    public PermissionController(RolePermissionService rolePermissionService,
                                SysUserService sysUserService) {
        this.rolePermissionService = rolePermissionService;
        this.sysUserService = sysUserService;
    }

    /**
     * 权限目录 + 角色 + 矩阵，一次给全。
     *
     * <p>页面要画「角色 × 权限」的表格，三份数据分三次取只会让表格先空着再抖一下。
     */
    @GetMapping
    public Result<Map<String, Object>> all() {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("catalog", catalogView());
        out.put("roles", roleView());
        out.put("matrix", rolePermissionService.matrix());
        return Result.ok(out);
    }

    /**
     * 当前登录人有哪些权限码、能看哪些页面。
     *
     * <p>页面拿这个决定导航显示哪些项，不再在前端抄一份「角色 → 页面」表：
     * 那张表和后端规则是两份数据，改一处忘一处就会出现「菜单里有、点开 403」。
     * {@code pages} 由后端按权限码算好，前端只做包含判断。
     */
    @GetMapping("/mine")
    public Result<Map<String, Object>> mine(Authentication authentication) {
        Map<String, Object> out = new LinkedHashMap<>();
        List<String> codes = new ArrayList<>();
        List<String> pages = new ArrayList<>();
        if (authentication != null) {
            for (GrantedAuthority authority : authentication.getAuthorities()) {
                String a = authority.getAuthority();
                if (a != null && a.startsWith("PERM_")) {
                    String code = a.substring(5);
                    codes.add(code);
                    PermissionCatalog.Permission p = PermissionCatalog.of(code);
                    if (p != null && p.page() != null) {
                        pages.add(p.page());
                    }
                }
            }
        }
        out.put("codes", codes);
        out.put("pages", pages);
        return Result.ok(out);
    }

    /**
     * 覆盖保存某个角色的权限。
     *
     * <p>整体替换而不是增删单条：页面是一张勾选表，提交的是「最终该有哪些」，
     * 逐条 diff 反而容易在并发下把别人的改动吞掉。
     */
    @PutMapping("/roles/{roleCode}")
    public Result<Map<String, Object>> save(@PathVariable String roleCode,
                                            @RequestBody SaveRequest request) {
        if (request == null || request.getCodes() == null) {
            throw new BusinessException(ErrorCode.PARAM_ERROR, "请提交权限清单");
        }
        var saved = rolePermissionService.save(roleCode, request.getCodes());
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("roleCode", roleCode);
        out.put("codes", saved);
        return Result.ok(out);
    }

    /** 恢复某个角色的出厂默认。改乱了、想退回原样时用。 */
    @PostMapping("/roles/{roleCode}/reset")
    public Result<Map<String, Object>> reset(@PathVariable String roleCode) {
        List<String> codes = new ArrayList<>();
        for (Map.Entry<String, List<String>> e : rolePermissionService.defaults().entrySet()) {
            if (e.getValue().contains(roleCode)) {
                codes.add(e.getKey());
            }
        }
        var saved = rolePermissionService.save(roleCode, codes);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("roleCode", roleCode);
        out.put("codes", saved);
        return Result.ok(out);
    }

    /* ===================== 视图 ===================== */

    private List<Map<String, Object>> catalogView() {
        List<Map<String, Object>> rows = new ArrayList<>();
        for (PermissionCatalog.Permission p : PermissionCatalog.all()) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("code", p.code());
            row.put("name", p.name());
            row.put("group", p.group());
            row.put("page", p.page());
            row.put("note", p.note());
            rows.add(row);
        }
        return rows;
    }

    private List<Map<String, Object>> roleView() {
        List<Map<String, Object>> rows = new ArrayList<>();
        for (SysRole role : sysUserService.listRoles()) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("roleCode", role.getRoleCode());
            row.put("roleName", role.getRoleName());
            // 总部管理员的权限固定为全部，页面上把这一列锁掉
            row.put("locked", "ADMIN".equals(role.getRoleCode()));
            rows.add(row);
        }
        return rows;
    }

    /** 保存入参。 */
    @lombok.Data
    public static class SaveRequest {
        private List<String> codes;
    }
}
