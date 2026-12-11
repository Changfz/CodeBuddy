package com.moxi.system.service;

import com.moxi.system.dto.StaffRequest;
import com.moxi.system.entity.SysRole;
import com.moxi.system.entity.SysUser;
import org.springframework.security.core.userdetails.UserDetailsService;

import java.util.List;

public interface SysUserService extends UserDetailsService {

    /** 在岗技师列表，排班与可预约时段都以此为准。 */
    List<SysUser> listTherapists(Long storeId);

    SysUser findById(Long id);

    /**
     * 按账号查未删除的员工，不校验状态。
     *
     * <p>登录校验走 {@link #loadUserByUsername}，那里会过滤掉停用账号；
     * 而 JWT 过滤器需要「查得到但可能是停用」的原始记录，好判断这个 token 还算不算数。
     */
    SysUser findByUsername(String username);

    /**
     * 员工账号列表。keyword 同时匹配账号与姓名，roleCode / status 为空表示不限。
     *
     * <p>排班页的技师下拉、提成的员工归属都读 sys_user，所以账号必须先能建出来，
     * 否则「请先在基础数据里添加技师账号」这句提示指向一个不存在的页面。
     */
    List<SysUser> listStaff(Long storeId, String keyword, String roleCode, Integer status);

    /** 角色字典，页面下拉用。 */
    List<SysRole> listRoles();

    SysUser createStaff(StaffRequest request);

    /** 改资料。password 留空表示不动密码。 */
    SysUser updateStaff(Long id, StaffRequest request);

    /** 重置密码。 */
    SysUser resetPassword(Long id, String rawPassword);

    /** 启停账号。停用后登录失败，也不再出现在技师下拉里。 */
    SysUser setStatus(Long id, Integer status);

    /** 逻辑删除。 */
    void deleteStaff(Long id);

    /** 概览：总人数 / 在岗 / 技师 / 停用。 */
    StaffStats stats(Long storeId);

    record StaffStats(long total, long active, long therapists, long disabled) {
    }
}
