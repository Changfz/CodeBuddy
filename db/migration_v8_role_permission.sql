-- ============================================================
-- 八期迁移：角色权限表初始化
-- 已建库的环境执行本文件；全新环境直接跑 schema.sql 即可。
--
-- 这张表之前就建好了但一直是空的：角色规则硬编码在 SecurityConfig 里。
-- 现在规则落库，权限维护页（/permissions.html）能改。本脚本把迁移前的
-- 硬编码矩阵写进来，升级上来行为不变——不跑这个脚本也能用，
-- 服务端在表里查不到某角色的行时按同一份出厂默认兜底。
-- ============================================================
USE moxi_billing;

-- 只写「该角色有哪些权限」的既有事实，不删任何数据；
-- 已经手工调过的环境再跑一次，也只是把缺的行补上。
DROP PROCEDURE IF EXISTS grant_permission;
DELIMITER $$
CREATE PROCEDURE grant_permission(IN p_role_code VARCHAR(64), IN p_permission VARCHAR(128))
BEGIN
    DECLARE v_role_id BIGINT DEFAULT NULL;
    -- 两边的排序规则显式对齐：存储过程参数跟的是连接/建库的默认排序规则，
    -- 而表列可能来自另一套（本机列是 utf8mb4_0900_ai_ci、库是 utf8mb4_unicode_ci），
    -- 不指定会报 Illegal mix of collations。utf8mb4_unicode_ci 在 5.7 / 8.0 都有，
    -- 比写死 8.0 才有的 0900_ai_ci 更稳。
    SELECT id INTO v_role_id FROM sys_role
     WHERE role_code COLLATE utf8mb4_unicode_ci = p_role_code COLLATE utf8mb4_unicode_ci
       AND deleted = 0 LIMIT 1;
    IF v_role_id IS NOT NULL THEN
        INSERT IGNORE INTO sys_role_permission (role_id, permission) VALUES (v_role_id, p_permission);
    END IF;
END$$
DELIMITER ;

-- ---------- 店长：全部权限（总部管理员不落库，恒为全部） ----------
CALL grant_permission('STORE_MANAGER', 'dashboard.view');
CALL grant_permission('STORE_MANAGER', 'cashier.operate');
CALL grant_permission('STORE_MANAGER', 'order.view');
CALL grant_permission('STORE_MANAGER', 'appointment.view');
CALL grant_permission('STORE_MANAGER', 'appointment.manage');
CALL grant_permission('STORE_MANAGER', 'schedule.view');
CALL grant_permission('STORE_MANAGER', 'schedule.manage');
CALL grant_permission('STORE_MANAGER', 'notice.view');
CALL grant_permission('STORE_MANAGER', 'notice.send');
CALL grant_permission('STORE_MANAGER', 'member.view');
CALL grant_permission('STORE_MANAGER', 'member.manage');
CALL grant_permission('STORE_MANAGER', 'recharge.view');
CALL grant_permission('STORE_MANAGER', 'recharge.manage');
CALL grant_permission('STORE_MANAGER', 'points.adjust');
CALL grant_permission('STORE_MANAGER', 'catalog.view');
CALL grant_permission('STORE_MANAGER', 'catalog.manage');
CALL grant_permission('STORE_MANAGER', 'inventory.view');
CALL grant_permission('STORE_MANAGER', 'inventory.adjust');
CALL grant_permission('STORE_MANAGER', 'report.view');
CALL grant_permission('STORE_MANAGER', 'commission.view');
CALL grant_permission('STORE_MANAGER', 'commission.manage');
CALL grant_permission('STORE_MANAGER', 'memberLevel.manage');
CALL grant_permission('STORE_MANAGER', 'rechargeRule.manage');
CALL grant_permission('STORE_MANAGER', 'staff.manage');
CALL grant_permission('STORE_MANAGER', 'store.manage');
CALL grant_permission('STORE_MANAGER', 'permission.manage');

-- ---------- 收银员：日常业务，不碰规则、账号、权限 ----------
CALL grant_permission('CASHIER', 'dashboard.view');
CALL grant_permission('CASHIER', 'cashier.operate');
CALL grant_permission('CASHIER', 'order.view');
CALL grant_permission('CASHIER', 'appointment.view');
CALL grant_permission('CASHIER', 'appointment.manage');
CALL grant_permission('CASHIER', 'schedule.view');
CALL grant_permission('CASHIER', 'schedule.manage');
CALL grant_permission('CASHIER', 'notice.view');
CALL grant_permission('CASHIER', 'notice.send');
CALL grant_permission('CASHIER', 'member.view');
CALL grant_permission('CASHIER', 'member.manage');
CALL grant_permission('CASHIER', 'recharge.view');
CALL grant_permission('CASHIER', 'recharge.manage');
CALL grant_permission('CASHIER', 'catalog.view');
CALL grant_permission('CASHIER', 'catalog.manage');
CALL grant_permission('CASHIER', 'inventory.view');
CALL grant_permission('CASHIER', 'inventory.adjust');
CALL grant_permission('CASHIER', 'report.view');

-- ---------- 技师：只看自己今天的活，全部只读 ----------
CALL grant_permission('THERAPIST', 'dashboard.view');
CALL grant_permission('THERAPIST', 'appointment.view');
CALL grant_permission('THERAPIST', 'schedule.view');
CALL grant_permission('THERAPIST', 'member.view');
CALL grant_permission('THERAPIST', 'catalog.view');
CALL grant_permission('THERAPIST', 'notice.view');

DROP PROCEDURE grant_permission;
