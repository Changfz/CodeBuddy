package com.moxi.system.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.moxi.common.BusinessException;
import com.moxi.common.ErrorCode;
import com.moxi.system.entity.SysRole;
import com.moxi.system.entity.SysRolePermission;
import com.moxi.system.mapper.SysRoleMapper;
import com.moxi.system.mapper.SysRolePermissionMapper;
import com.moxi.system.service.RolePermissionService;
import com.moxi.system.support.PermissionCatalog;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 角色权限：查询、覆盖保存与出厂默认兜底。
 */
@Service
public class RolePermissionServiceImpl implements RolePermissionService {

    private static final Logger log = LoggerFactory.getLogger(RolePermissionServiceImpl.class);

    /** 总部管理员恒有全部权限，不落库也不可改：他是最后一道保险。 */
    private static final String ADMIN = "ADMIN";
    private static final String STORE_MANAGER = "STORE_MANAGER";
    private static final String CASHIER = "CASHIER";
    private static final String THERAPIST = "THERAPIST";

    private final SysRoleMapper roleMapper;
    private final SysRolePermissionMapper rolePermissionMapper;

    public RolePermissionServiceImpl(SysRoleMapper roleMapper,
                                     SysRolePermissionMapper rolePermissionMapper) {
        this.roleMapper = roleMapper;
        this.rolePermissionMapper = rolePermissionMapper;
    }

    @Override
    public Set<String> codesOf(String roleCode) {
        if (roleCode == null || roleCode.isBlank()) {
            return Set.of();
        }
        if (ADMIN.equals(roleCode)) {
            return allCodes();
        }
        SysRole role = findRole(roleCode);
        if (role == null) {
            return Set.of();
        }
        List<SysRolePermission> rows = rolePermissionMapper.selectList(
                new LambdaQueryWrapper<SysRolePermission>()
                        .eq(SysRolePermission::getRoleId, role.getId()));
        if (rows.isEmpty()) {
            // 表里没这一行：老环境还没跑初始化脚本，按出厂默认兜底。
            // 空集合会让所有人立刻失去权限，比「用默认值」危险得多。
            return new LinkedHashSet<>(defaultsOf(roleCode));
        }
        Set<String> out = new LinkedHashSet<>();
        for (SysRolePermission row : rows) {
            // 清单里已删掉的旧权限码忽略掉，不让它继续生效
            if (PermissionCatalog.exists(row.getPermission())) {
                out.add(row.getPermission());
            }
        }
        return out;
    }

    @Override
    public boolean has(String roleCode, String permission) {
        if (permission == null || permission.isBlank()) {
            return true;
        }
        if (ADMIN.equals(roleCode)) {
            return true;
        }
        return codesOf(roleCode).contains(permission);
    }

    @Override
    public Map<String, Set<String>> matrix() {
        Map<String, Set<String>> out = new LinkedHashMap<>();
        for (SysRole role : roleMapper.selectList(new LambdaQueryWrapper<SysRole>()
                .eq(SysRole::getDeleted, 0)
                .orderByAsc(SysRole::getId))) {
            out.put(role.getRoleCode(), codesOf(role.getRoleCode()));
        }
        return out;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Set<String> save(String roleCode, List<String> codes) {
        if (roleCode == null || roleCode.isBlank()) {
            throw new BusinessException(ErrorCode.PARAM_ERROR, "请指定角色");
        }
        if (ADMIN.equals(roleCode)) {
            // 允许把管理员「降权」的话，改错一次就再也进不来这个页面了
            log.warn("修改角色权限被拒：总部管理员权限不可修改");
            throw new BusinessException(ErrorCode.PARAM_ERROR,
                    "总部管理员的权限固定为全部，不能修改");
        }
        SysRole role = findRole(roleCode);
        if (role == null) {
            log.warn("修改角色权限被拒：角色不存在 role={}", roleCode);
            throw new BusinessException(ErrorCode.NOT_FOUND, "角色不存在");
        }

        Set<String> wanted = new LinkedHashSet<>();
        if (codes != null) {
            for (String code : codes) {
                if (code == null || code.isBlank()) {
                    continue;
                }
                if (!PermissionCatalog.exists(code)) {
                    log.warn("修改角色权限被拒：未知权限 role={} permission={}", roleCode, code);
                    throw new BusinessException(ErrorCode.PARAM_ERROR, "未知的权限：" + code);
                }
                wanted.add(code);
            }
        }

        rolePermissionMapper.delete(new LambdaQueryWrapper<SysRolePermission>()
                .eq(SysRolePermission::getRoleId, role.getId()));
        for (String code : wanted) {
            SysRolePermission row = new SysRolePermission();
            row.setRoleId(role.getId());
            row.setPermission(code);
            rolePermissionMapper.insert(row);
        }
        log.info("角色权限保存成功 role={} count={} permissions={}",
                roleCode, wanted.size(), wanted);
        return wanted;
    }

    @Override
    public Map<String, List<String>> defaults() {
        Map<String, List<String>> out = new LinkedHashMap<>();
        for (PermissionCatalog.Permission p : PermissionCatalog.all()) {
            out.put(p.code(), rolesHaving(p.code()));
        }
        return out;
    }

    /* ===================== 内部 ===================== */

    private SysRole findRole(String roleCode) {
        return roleMapper.selectOne(new LambdaQueryWrapper<SysRole>()
                .eq(SysRole::getRoleCode, roleCode)
                .eq(SysRole::getDeleted, 0)
                .last("LIMIT 1"));
    }

    private Set<String> allCodes() {
        Set<String> out = new LinkedHashSet<>();
        for (PermissionCatalog.Permission p : PermissionCatalog.all()) {
            out.add(p.code());
        }
        return out;
    }

    /** 出厂默认：和迁到这张表之前的硬编码规则逐条对齐，升级上来行为不变。 */
    private List<String> defaultsOf(String roleCode) {
        List<String> out = new ArrayList<>();
        for (PermissionCatalog.Permission p : PermissionCatalog.all()) {
            if (rolesHaving(p.code()).contains(roleCode)) {
                out.add(p.code());
            }
        }
        return out;
    }

    /**
     * 某个权限默认给哪些角色。
     *
     * <p>这套默认值就是迁库之前 SecurityConfig 里的角色矩阵：
     * 技师只读业务数据，收银员跑日常业务，店长与总部管理员全开。
     */
    private static List<String> rolesHaving(String code) {
        List<String> both = List.of(ADMIN, STORE_MANAGER);
        List<String> frontDesk = List.of(ADMIN, STORE_MANAGER, CASHIER);
        return switch (code) {
            // 概览：三种岗位都要看今天的活
            case PermissionCatalog.DASHBOARD_VIEW -> List.of(ADMIN, STORE_MANAGER, CASHIER, THERAPIST);
            // 收银、退款、确认充值、开卡扣次：不碰钱的技师没有
            case PermissionCatalog.CASHIER_OPERATE,
                 PermissionCatalog.MEMBER_MANAGE,
                 PermissionCatalog.RECHARGE_MANAGE -> frontDesk;
            case PermissionCatalog.ORDER_VIEW,
                 PermissionCatalog.RECHARGE_VIEW,
                 PermissionCatalog.REPORT_VIEW,
                 PermissionCatalog.INVENTORY_ADJUST -> frontDesk;
            // 预约与排班：技师要看得见自己的班和活，但不能改
            case PermissionCatalog.APPOINTMENT_VIEW,
                 PermissionCatalog.SCHEDULE_VIEW,
                 PermissionCatalog.MEMBER_VIEW,
                 PermissionCatalog.CATALOG_VIEW,
                 PermissionCatalog.NOTICE_VIEW -> List.of(ADMIN, STORE_MANAGER, CASHIER, THERAPIST);
            case PermissionCatalog.APPOINTMENT_MANAGE,
                 PermissionCatalog.SCHEDULE_MANAGE,
                 PermissionCatalog.NOTICE_SEND,
                 PermissionCatalog.CATALOG_MANAGE,
                 PermissionCatalog.INVENTORY_VIEW -> frontDesk;
            // 提成是工资信息；规则、账号、门店、权限：只有店长以上
            case PermissionCatalog.COMMISSION_VIEW,
                 PermissionCatalog.COMMISSION_MANAGE,
                 PermissionCatalog.POINTS_ADJUST,
                 PermissionCatalog.MEMBER_LEVEL_MANAGE,
                 PermissionCatalog.RECHARGE_RULE_MANAGE,
                 PermissionCatalog.STAFF_MANAGE,
                 PermissionCatalog.STORE_MANAGE,
                 PermissionCatalog.PERMISSION_MANAGE -> both;
            default -> both;
        };
    }
}
