-- ============================================================
-- 三期迁移：技师排班
-- 已建库的环境执行本文件；全新环境直接跑 schema.sql 即可。
-- ============================================================
USE moxi_billing;

CREATE TABLE IF NOT EXISTS app_schedule (
    id BIGINT NOT NULL AUTO_INCREMENT,
    store_id BIGINT NOT NULL DEFAULT 1,
    therapist_id BIGINT NOT NULL COMMENT '技师 sys_user.id',
    therapist_name VARCHAR(64) NOT NULL,
    schedule_date DATE NOT NULL,
    start_time TIME NOT NULL,
    end_time TIME NOT NULL,
    remark VARCHAR(255) DEFAULT NULL,
    create_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    update_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uk_schedule_shift (therapist_id, schedule_date, start_time),
    KEY idx_schedule_date (store_id, schedule_date)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;
