package com.moxi.system.service;

import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 角色权限：查询某个角色有哪些权限码、给角色重新分配、恢复出厂默认。
 *
 * <p>数据落在 {@code sys_role_permission}。表为空时按 {@link #defaults()} 兜底，
 * 这样老环境升级上来不用先跑脚本就能正常用，也不会因为「空表 = 谁都没权限」
 * 把所有人挡在门外。
 */
public interface RolePermissionService {

    /** 某个角色的权限码集合。 */
    Set<String> codesOf(String roleCode);

    /**
     * 某个角色是否有这个权限。
     *
     * <p>ADMIN 恒为 true：总部管理员是最后一道保险，把他锁在外面就没人能改回来了。
     */
    boolean has(String roleCode, String permission);

    /** 全部角色的权限矩阵，键为角色码，值为权限码集合。 */
    Map<String, Set<String>> matrix();

    /**
     * 覆盖保存某个角色的权限。
     *
     * <p>先删后插而不是逐条比对：权限集合很小，一次全量写更好推理，
     * 也不用担心「先删再插」中间态被读到——整个方法在一个事务里。
     *
     * @return 保存后的权限码集合
     */
    Set<String> save(String roleCode, List<String> codes);

    /** 出厂默认矩阵：权限码 → 拥有它的角色码列表。 */
    Map<String, List<String>> defaults();
}
