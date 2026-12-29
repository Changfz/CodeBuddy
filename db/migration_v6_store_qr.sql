-- ============================================================
-- 六期迁移：门店静态收款码图片
-- 已建库的环境执行本文件；全新环境直接跑 schema.sql 即可。
-- ============================================================
USE moxi_billing;

-- 只存相对路径（相对 moxi.upload.dir），换域名/换机器都不用改库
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

CALL add_column_if_absent('sys_store', 'pay_qr_path',
     'VARCHAR(255) DEFAULT NULL COMMENT ''门店静态收款码图片相对路径，空表示未配置''');

DROP PROCEDURE add_column_if_absent;
