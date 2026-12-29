-- ============================================================
-- 二期迁移：提成与业绩统计
-- 已建库的环境执行本文件；全新环境直接跑 schema.sql 即可。
-- MySQL 8.0 不支持 ADD COLUMN IF NOT EXISTS，这里用存储过程做幂等。
-- ============================================================
USE moxi_billing;

DROP PROCEDURE IF EXISTS add_column_if_absent;

DELIMITER $$
CREATE PROCEDURE add_column_if_absent(
    IN p_table VARCHAR(64), IN p_column VARCHAR(64), IN p_definition VARCHAR(255))
BEGIN
    IF NOT EXISTS (SELECT 1 FROM information_schema.COLUMNS
                   WHERE TABLE_SCHEMA = DATABASE()
                     AND TABLE_NAME = p_table AND COLUMN_NAME = p_column) THEN
        SET @ddl = CONCAT('ALTER TABLE `', p_table, '` ADD COLUMN `', p_column, '` ', p_definition);
        PREPARE stmt FROM @ddl;
        EXECUTE stmt;
        DEALLOCATE PREPARE stmt;
    END IF;
END$$
DELIMITER ;

CALL add_column_if_absent('ord_order', 'seller_id',
     'BIGINT DEFAULT NULL COMMENT ''销售员 sys_user.id，用于计提提成''');
CALL add_column_if_absent('ord_order', 'seller_name', 'VARCHAR(64) DEFAULT NULL');

DROP PROCEDURE add_column_if_absent;

-- comm_record 需要 item_type/item_id 区分同一单据里的多个计提对象（卡项 + 多个商品）
CALL add_column_if_absent('comm_record', 'item_type',
     'VARCHAR(20) NOT NULL DEFAULT ''PROJECT'' COMMENT ''PROJECT/CARD/GOODS''');
CALL add_column_if_absent('comm_record', 'item_id', 'BIGINT DEFAULT NULL');

DROP PROCEDURE IF EXISTS fix_comm_record_uk;
DELIMITER $$
CREATE PROCEDURE fix_comm_record_uk()
BEGIN
    IF EXISTS (SELECT 1 FROM information_schema.STATISTICS
               WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'comm_record'
                 AND INDEX_NAME = 'uk_comm_record_biz') THEN
        ALTER TABLE comm_record DROP INDEX uk_comm_record_biz;
    END IF;
    ALTER TABLE comm_record
        ADD UNIQUE KEY uk_comm_record_biz (biz_type, biz_no, staff_id, item_type, item_id);
END$$
DELIMITER ;

CALL fix_comm_record_uk();
DROP PROCEDURE fix_comm_record_uk;

CREATE TABLE IF NOT EXISTS comm_rule (
    id BIGINT NOT NULL AUTO_INCREMENT,
    store_id BIGINT NOT NULL DEFAULT 1,
    rule_name VARCHAR(100) NOT NULL,
    role_code VARCHAR(32) NOT NULL DEFAULT 'THERAPIST' COMMENT 'THERAPIST 技师 / CASHIER 收银员',
    biz_type VARCHAR(20) NOT NULL COMMENT 'PROJECT 项目 / CARD 卡项 / GOODS 商品 / ALL 全部',
    target_id BIGINT DEFAULT NULL COMMENT '项目/卡项/SKU id，NULL 表示该 biz_type 下全部',
    calc_type VARCHAR(10) NOT NULL COMMENT 'RATE 按比例 / FIXED 固定金额',
    rate DECIMAL(6,4) NOT NULL DEFAULT 0.0000 COMMENT '比例，0.15 表示 15%',
    fixed_amount DECIMAL(10,2) NOT NULL DEFAULT 0.00 COMMENT '固定提成金额',
    priority INT NOT NULL DEFAULT 0 COMMENT '越大越优先，用于同 target 多规则时择优',
    status TINYINT NOT NULL DEFAULT 1,
    create_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    update_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    deleted TINYINT NOT NULL DEFAULT 0,
    PRIMARY KEY (id),
    KEY idx_comm_rule_lookup (store_id, biz_type, target_id, status)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE IF NOT EXISTS comm_record (
    id BIGINT NOT NULL AUTO_INCREMENT,
    store_id BIGINT NOT NULL DEFAULT 1,
    biz_type VARCHAR(20) NOT NULL COMMENT 'CHECKOUT 核销 / ORDER 订单',
    biz_no VARCHAR(32) NOT NULL COMMENT '核销单号或订单号',
    biz_id BIGINT DEFAULT NULL,
    rule_id BIGINT DEFAULT NULL,
    member_id BIGINT DEFAULT NULL,
    staff_id BIGINT NOT NULL COMMENT '提成归属人 sys_user.id',
    staff_name VARCHAR(64) DEFAULT NULL,
    project_id BIGINT DEFAULT NULL,
    project_name VARCHAR(100) DEFAULT NULL,
    base_amount DECIMAL(12,2) NOT NULL DEFAULT 0.00 COMMENT '计提基数',
    calc_type VARCHAR(10) NOT NULL,
    rate DECIMAL(6,4) NOT NULL DEFAULT 0.0000,
    commission_amount DECIMAL(12,2) NOT NULL DEFAULT 0.00,
    settle_id BIGINT DEFAULT NULL COMMENT '结算单 id，NULL 表示未结算',
    status TINYINT NOT NULL DEFAULT 0 COMMENT '0 未结算 / 1 已结算 / 2 已作废',
    biz_time DATETIME NOT NULL,
    remark VARCHAR(255) DEFAULT NULL,
    create_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uk_comm_record_biz (biz_type, biz_no, staff_id, project_id),
    KEY idx_comm_record_staff (staff_id, status, biz_time),
    KEY idx_comm_record_settle (settle_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE IF NOT EXISTS comm_settlement (
    id BIGINT NOT NULL AUTO_INCREMENT,
    settle_no VARCHAR(32) NOT NULL,
    store_id BIGINT NOT NULL DEFAULT 1,
    staff_id BIGINT NOT NULL,
    staff_name VARCHAR(64) DEFAULT NULL,
    period_start DATE NOT NULL,
    period_end DATE NOT NULL,
    record_count INT NOT NULL DEFAULT 0,
    total_amount DECIMAL(12,2) NOT NULL DEFAULT 0.00,
    status TINYINT NOT NULL DEFAULT 1 COMMENT '1 已结算 / 2 已撤销',
    operator VARCHAR(64) DEFAULT NULL,
    remark VARCHAR(255) DEFAULT NULL,
    create_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uk_comm_settle_no (settle_no),
    KEY idx_comm_settle_staff (staff_id, period_start)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE IF NOT EXISTS msg_notice (
    id BIGINT NOT NULL AUTO_INCREMENT,
    store_id BIGINT NOT NULL DEFAULT 1,
    member_id BIGINT NOT NULL,
    notice_type VARCHAR(32) NOT NULL COMMENT 'APPOINT_REMIND 预约提醒 / CARD_EXPIRE 次卡到期 / CARD_EXHAUST 次数用尽',
    title VARCHAR(100) NOT NULL,
    content VARCHAR(500) NOT NULL,
    biz_no VARCHAR(32) DEFAULT NULL COMMENT '关联预约号/会员卡 id',
    channel VARCHAR(20) NOT NULL DEFAULT 'INAPP' COMMENT 'INAPP / WECHAT / SMS',
    send_status TINYINT NOT NULL DEFAULT 0 COMMENT '0 待发送 / 1 已发送 / 2 发送失败 / 3 已读',
    plan_time DATETIME DEFAULT NULL COMMENT '计划发送时间',
    send_time DATETIME DEFAULT NULL,
    fail_reason VARCHAR(255) DEFAULT NULL,
    create_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uk_msg_notice_dedup (notice_type, biz_no, member_id),
    KEY idx_msg_notice_member (member_id, send_status),
    KEY idx_msg_notice_plan (send_status, plan_time)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

INSERT IGNORE INTO comm_rule (id, store_id, rule_name, role_code, biz_type, target_id, calc_type, rate, fixed_amount, priority) VALUES
    (1, 1, '技师项目提成 15%', 'THERAPIST', 'PROJECT', NULL, 'RATE', 0.1500, 0.00, 10),
    (2, 1, '技师卡项提成 8%', 'THERAPIST', 'CARD', NULL, 'RATE', 0.0800, 0.00, 10),
    (3, 1, '技师商品提成 5 元/件', 'THERAPIST', 'GOODS', NULL, 'FIXED', 0.0000, 5.00, 10);

INSERT IGNORE INTO sys_user (id, store_id, username, password_hash, real_name, role_code) VALUES
    (2, 1, 'therapist01', '{noop}admin123', '李技师', 'THERAPIST'),
    (3, 1, 'therapist02', '{noop}admin123', '王技师', 'THERAPIST');
