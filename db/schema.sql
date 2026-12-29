CREATE DATABASE IF NOT EXISTS moxi_billing DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
USE moxi_billing;

CREATE TABLE IF NOT EXISTS sys_store (
    id BIGINT NOT NULL AUTO_INCREMENT,
    name VARCHAR(100) NOT NULL,
    status TINYINT NOT NULL DEFAULT 1,
    pay_qr_path VARCHAR(255) DEFAULT NULL COMMENT '门店静态收款码图片相对路径，空表示未配置',
    create_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    update_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    deleted TINYINT NOT NULL DEFAULT 0,
    PRIMARY KEY (id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE IF NOT EXISTS sys_user (
    id BIGINT NOT NULL AUTO_INCREMENT,
    store_id BIGINT NOT NULL DEFAULT 1,
    username VARCHAR(64) NOT NULL,
    password_hash VARCHAR(200) NOT NULL,
    real_name VARCHAR(64) NOT NULL,
    role_code VARCHAR(64) NOT NULL,
    status TINYINT NOT NULL DEFAULT 1,
    avatar_path VARCHAR(255) DEFAULT NULL COMMENT '头像图片相对路径，空表示用姓名首字',
    create_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    update_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    deleted TINYINT NOT NULL DEFAULT 0,
    PRIMARY KEY (id),
    UNIQUE KEY uk_sys_user_username (username)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE IF NOT EXISTS sys_role (
    id BIGINT NOT NULL AUTO_INCREMENT,
    role_code VARCHAR(64) NOT NULL,
    role_name VARCHAR(64) NOT NULL,
    create_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    update_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    deleted TINYINT NOT NULL DEFAULT 0,
    PRIMARY KEY (id),
    UNIQUE KEY uk_sys_role_code (role_code)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE IF NOT EXISTS sys_user_role (
    id BIGINT NOT NULL AUTO_INCREMENT,
    user_id BIGINT NOT NULL,
    role_id BIGINT NOT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_user_role (user_id, role_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE IF NOT EXISTS sys_role_permission (
    id BIGINT NOT NULL AUTO_INCREMENT,
    role_id BIGINT NOT NULL,
    permission VARCHAR(128) NOT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_role_permission (role_id, permission)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE IF NOT EXISTS mbr_member (
    id BIGINT NOT NULL AUTO_INCREMENT,
    store_id BIGINT NOT NULL DEFAULT 1,
    openid VARCHAR(64) NOT NULL,
    unionid VARCHAR(64) DEFAULT NULL,
    phone VARCHAR(20) DEFAULT NULL,
    level_id BIGINT NOT NULL DEFAULT 0,
    points INT NOT NULL DEFAULT 0,
    balance DECIMAL(10,2) NOT NULL DEFAULT 0.00,
    invite_by BIGINT DEFAULT NULL,
    version INT NOT NULL DEFAULT 0,
    create_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    update_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    deleted TINYINT NOT NULL DEFAULT 0,
    PRIMARY KEY (id),
    UNIQUE KEY uk_mbr_member_openid (openid),
    UNIQUE KEY uk_mbr_member_phone (phone)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

-- ============================================================
-- 项目与卡项（moxi-goods）
-- ============================================================

-- 服务项目（单次项目）
CREATE TABLE IF NOT EXISTS prd_project (
    id BIGINT NOT NULL AUTO_INCREMENT,
    store_id BIGINT NOT NULL DEFAULT 1,
    name VARCHAR(100) NOT NULL,
    category VARCHAR(50) DEFAULT NULL,
    price DECIMAL(10,2) NOT NULL DEFAULT 0.00,
    duration_min INT NOT NULL DEFAULT 60,
    points_eligible TINYINT NOT NULL DEFAULT 1,
    commission_eligible TINYINT NOT NULL DEFAULT 1,
    status TINYINT NOT NULL DEFAULT 1,
    remark VARCHAR(500) DEFAULT NULL,
    create_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    update_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    deleted TINYINT NOT NULL DEFAULT 0,
    PRIMARY KEY (id),
    KEY idx_prd_project_store (store_id),
    KEY idx_prd_project_status (status)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

-- 卡项：次卡 / 储值卡 / 套餐
CREATE TABLE IF NOT EXISTS prd_card (
    id BIGINT NOT NULL AUTO_INCREMENT,
    store_id BIGINT NOT NULL DEFAULT 1,
    name VARCHAR(100) NOT NULL,
    card_type VARCHAR(20) NOT NULL COMMENT 'TIMES 次卡 / STORED 储值卡 / PACKAGE 套餐',
    price DECIMAL(10,2) NOT NULL DEFAULT 0.00,
    face_value DECIMAL(10,2) NOT NULL DEFAULT 0.00 COMMENT '储值卡到账金额',
    times INT NOT NULL DEFAULT 0 COMMENT '次卡总次数，0 表示不适用',
    valid_days INT NOT NULL DEFAULT 0 COMMENT '有效期天数，0 表示永久有效',
    rules JSON DEFAULT NULL,
    points_eligible TINYINT NOT NULL DEFAULT 1,
    commission_eligible TINYINT NOT NULL DEFAULT 1,
    status TINYINT NOT NULL DEFAULT 1,
    sort_no INT NOT NULL DEFAULT 0,
    create_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    update_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    deleted TINYINT NOT NULL DEFAULT 0,
    PRIMARY KEY (id),
    KEY idx_prd_card_store (store_id),
    KEY idx_prd_card_type (card_type)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

-- 卡可用项目范围
CREATE TABLE IF NOT EXISTS prd_card_project (
    id BIGINT NOT NULL AUTO_INCREMENT,
    card_id BIGINT NOT NULL,
    project_id BIGINT NOT NULL,
    times INT NOT NULL DEFAULT 0 COMMENT '该卡含此项目次数，0 表示不限',
    PRIMARY KEY (id),
    UNIQUE KEY uk_card_project (card_id, project_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

-- 项目物料消耗清单
CREATE TABLE IF NOT EXISTS prd_project_material (
    id BIGINT NOT NULL AUTO_INCREMENT,
    project_id BIGINT NOT NULL,
    sku_id BIGINT NOT NULL,
    quantity DECIMAL(10,3) NOT NULL DEFAULT 1.000 COMMENT '每次服务消耗数量',
    PRIMARY KEY (id),
    UNIQUE KEY uk_project_material (project_id, sku_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

-- ============================================================
-- 商品与库存（moxi-goods）
-- ============================================================

CREATE TABLE IF NOT EXISTS goods_category (
    id BIGINT NOT NULL AUTO_INCREMENT,
    store_id BIGINT NOT NULL DEFAULT 1,
    name VARCHAR(64) NOT NULL,
    parent_id BIGINT NOT NULL DEFAULT 0,
    sort_no INT NOT NULL DEFAULT 0,
    status TINYINT NOT NULL DEFAULT 1,
    create_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    update_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    deleted TINYINT NOT NULL DEFAULT 0,
    PRIMARY KEY (id),
    KEY idx_goods_category_store (store_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE IF NOT EXISTS goods_spu (
    id BIGINT NOT NULL AUTO_INCREMENT,
    store_id BIGINT NOT NULL DEFAULT 1,
    category_id BIGINT NOT NULL DEFAULT 0,
    name VARCHAR(100) NOT NULL,
    subtitle VARCHAR(200) DEFAULT NULL,
    main_image VARCHAR(255) DEFAULT NULL,
    detail TEXT,
    status TINYINT NOT NULL DEFAULT 1 COMMENT '1 上架 / 0 下架',
    sort_no INT NOT NULL DEFAULT 0,
    create_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    update_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    deleted TINYINT NOT NULL DEFAULT 0,
    PRIMARY KEY (id),
    KEY idx_goods_spu_category (category_id),
    KEY idx_goods_spu_store (store_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE IF NOT EXISTS goods_sku (
    id BIGINT NOT NULL AUTO_INCREMENT,
    spu_id BIGINT NOT NULL,
    sku_name VARCHAR(100) NOT NULL,
    barcode VARCHAR(64) DEFAULT NULL,
    spec VARCHAR(100) DEFAULT NULL,
    price DECIMAL(10,2) NOT NULL DEFAULT 0.00,
    cost_price DECIMAL(10,2) NOT NULL DEFAULT 0.00,
    warn_stock INT NOT NULL DEFAULT 0 COMMENT '库存预警值',
    status TINYINT NOT NULL DEFAULT 1,
    create_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    update_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    deleted TINYINT NOT NULL DEFAULT 0,
    PRIMARY KEY (id),
    UNIQUE KEY uk_goods_sku_barcode (barcode),
    KEY idx_goods_sku_spu (spu_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

-- 门店库存（version 乐观锁防超卖）
CREATE TABLE IF NOT EXISTS inv_stock (
    id BIGINT NOT NULL AUTO_INCREMENT,
    store_id BIGINT NOT NULL DEFAULT 1,
    sku_id BIGINT NOT NULL,
    quantity DECIMAL(12,3) NOT NULL DEFAULT 0.000,
    locked_quantity DECIMAL(12,3) NOT NULL DEFAULT 0.000,
    version INT NOT NULL DEFAULT 0,
    create_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    update_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uk_inv_stock_store_sku (store_id, sku_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

-- 库存流水
CREATE TABLE IF NOT EXISTS inv_transaction (
    id BIGINT NOT NULL AUTO_INCREMENT,
    store_id BIGINT NOT NULL DEFAULT 1,
    sku_id BIGINT NOT NULL,
    biz_type VARCHAR(32) NOT NULL COMMENT 'PURCHASE_IN/SALE_OUT/SERVICE_CONSUME/STOCKTAKE/REFUND_IN',
    change_qty DECIMAL(12,3) NOT NULL,
    before_qty DECIMAL(12,3) NOT NULL DEFAULT 0.000,
    after_qty DECIMAL(12,3) NOT NULL DEFAULT 0.000,
    biz_no VARCHAR(64) DEFAULT NULL,
    remark VARCHAR(255) DEFAULT NULL,
    operator VARCHAR(64) DEFAULT NULL,
    create_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    KEY idx_inv_trans_sku (sku_id),
    KEY idx_inv_trans_biz_no (biz_no)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

-- ============================================================
-- 会员权益（moxi-account）
-- ============================================================

-- 会员持有卡实例：次卡记 remaining_times，储值卡记 balance
CREATE TABLE IF NOT EXISTS acc_member_card (
    id BIGINT NOT NULL AUTO_INCREMENT,
    store_id BIGINT NOT NULL DEFAULT 1,
    member_id BIGINT NOT NULL,
    card_id BIGINT NOT NULL COMMENT '来源卡项 prd_card.id',
    card_name VARCHAR(100) NOT NULL,
    card_type VARCHAR(20) NOT NULL COMMENT 'TIMES / STORED / PACKAGE',
    order_id BIGINT DEFAULT NULL COMMENT '购买来源订单',
    total_times INT NOT NULL DEFAULT 0,
    remaining_times INT NOT NULL DEFAULT 0,
    balance DECIMAL(12,2) NOT NULL DEFAULT 0.00,
    total_amount DECIMAL(12,2) NOT NULL DEFAULT 0.00 COMMENT '实付金额',
    status TINYINT NOT NULL DEFAULT 1 COMMENT '1 生效 / 2 已用完 / 3 已过期 / 4 已退款',
    expire_time DATETIME DEFAULT NULL COMMENT 'NULL 表示永久有效',
    version INT NOT NULL DEFAULT 0,
    create_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    update_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    KEY idx_acc_member_card_member (member_id),
    KEY idx_acc_member_card_status (member_id, status)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

-- 账户流水：次卡扣次 / 储值扣款 / 充值 / 退款，全部留痕
CREATE TABLE IF NOT EXISTS acc_transaction (
    id BIGINT NOT NULL AUTO_INCREMENT,
    store_id BIGINT NOT NULL DEFAULT 1,
    member_id BIGINT NOT NULL,
    member_card_id BIGINT DEFAULT NULL,
    biz_type VARCHAR(32) NOT NULL COMMENT 'CARD_CONSUME/DEPOSIT/CONSUME_BALANCE/REFUND/ADJUST',
    change_times INT NOT NULL DEFAULT 0,
    change_amount DECIMAL(12,2) NOT NULL DEFAULT 0.00,
    before_times INT NOT NULL DEFAULT 0,
    after_times INT NOT NULL DEFAULT 0,
    before_amount DECIMAL(12,2) NOT NULL DEFAULT 0.00,
    after_amount DECIMAL(12,2) NOT NULL DEFAULT 0.00,
    biz_no VARCHAR(64) DEFAULT NULL COMMENT '关联订单号/核销单号',
    remark VARCHAR(255) DEFAULT NULL,
    operator VARCHAR(64) DEFAULT NULL,
    create_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    KEY idx_acc_trans_member (member_id),
    KEY idx_acc_trans_card (member_card_id),
    KEY idx_acc_trans_biz_no (biz_no)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

-- 会员等级
CREATE TABLE IF NOT EXISTS mbr_level (
    id BIGINT NOT NULL AUTO_INCREMENT,
    store_id BIGINT NOT NULL DEFAULT 1,
    name VARCHAR(64) NOT NULL,
    level_no INT NOT NULL DEFAULT 1,
    upgrade_amount DECIMAL(12,2) NOT NULL DEFAULT 0.00 COMMENT '累计消费门槛',
    discount_rate DECIMAL(5,2) NOT NULL DEFAULT 1.00 COMMENT '折扣率，1.00 为不打折',
    points_rate DECIMAL(5,2) NOT NULL DEFAULT 1.00 COMMENT '积分倍率',
    status TINYINT NOT NULL DEFAULT 1,
    create_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    update_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uk_mbr_level_no (store_id, level_no)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

-- 积分流水
CREATE TABLE IF NOT EXISTS mbr_points_log (
    id BIGINT NOT NULL AUTO_INCREMENT,
    store_id BIGINT NOT NULL DEFAULT 1,
    member_id BIGINT NOT NULL,
    change_points INT NOT NULL,
    before_points INT NOT NULL DEFAULT 0,
    after_points INT NOT NULL DEFAULT 0,
    biz_type VARCHAR(32) NOT NULL COMMENT 'CONSUME_GAIN/EXCHANGE/ADJUST/EXPIRE',
    biz_no VARCHAR(64) DEFAULT NULL,
    remark VARCHAR(255) DEFAULT NULL,
    create_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    KEY idx_mbr_points_member (member_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

-- ============================================================
-- 订单与支付（moxi-order / moxi-pay）
-- ============================================================

CREATE TABLE IF NOT EXISTS ord_order (
    id BIGINT NOT NULL AUTO_INCREMENT,
    order_no VARCHAR(32) NOT NULL,
    store_id BIGINT NOT NULL DEFAULT 1,
    member_id BIGINT DEFAULT NULL COMMENT '散客为 NULL',
    order_type VARCHAR(20) NOT NULL COMMENT 'PROJECT 项目 / CARD 卡项 / GOODS 商品 / RECHARGE 充值',
    total_amount DECIMAL(12,2) NOT NULL DEFAULT 0.00,
    discount_amount DECIMAL(12,2) NOT NULL DEFAULT 0.00,
    pay_amount DECIMAL(12,2) NOT NULL DEFAULT 0.00,
    paid_amount DECIMAL(12,2) NOT NULL DEFAULT 0.00,
    refund_amount DECIMAL(12,2) NOT NULL DEFAULT 0.00,
    status TINYINT NOT NULL DEFAULT 0 COMMENT '0 待支付 / 1 已支付 / 2 部分退款 / 3 已退款 / 4 已取消',
    pay_type VARCHAR(20) DEFAULT NULL COMMENT 'WECHAT/ALIPAY/CASH/BALANCE/CARD/QRCODE',
    cashier VARCHAR(64) DEFAULT NULL,
    seller_id BIGINT DEFAULT NULL COMMENT '销售员 sys_user.id，用于计提提成',
    seller_name VARCHAR(64) DEFAULT NULL,
    remark VARCHAR(255) DEFAULT NULL,
    pay_time DATETIME DEFAULT NULL,
    version INT NOT NULL DEFAULT 0,
    create_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    update_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    deleted TINYINT NOT NULL DEFAULT 0,
    PRIMARY KEY (id),
    UNIQUE KEY uk_ord_order_no (order_no),
    KEY idx_ord_order_member (member_id),
    KEY idx_ord_order_status (store_id, status),
    KEY idx_ord_order_create (create_time)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE IF NOT EXISTS ord_order_item (
    id BIGINT NOT NULL AUTO_INCREMENT,
    order_id BIGINT NOT NULL,
    item_type VARCHAR(20) NOT NULL COMMENT 'PROJECT / CARD / GOODS',
    item_id BIGINT NOT NULL COMMENT '项目/卡项/SKU id',
    item_name VARCHAR(100) NOT NULL,
    price DECIMAL(12,2) NOT NULL DEFAULT 0.00,
    quantity INT NOT NULL DEFAULT 1,
    amount DECIMAL(12,2) NOT NULL DEFAULT 0.00,
    PRIMARY KEY (id),
    KEY idx_ord_item_order (order_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

-- 支付单：一个订单可有多条（分次支付/混合支付）
CREATE TABLE IF NOT EXISTS pay_payment (
    id BIGINT NOT NULL AUTO_INCREMENT,
    pay_no VARCHAR(32) NOT NULL,
    order_id BIGINT NOT NULL,
    order_no VARCHAR(32) NOT NULL,
    store_id BIGINT NOT NULL DEFAULT 1,
    member_id BIGINT DEFAULT NULL,
    pay_type VARCHAR(20) NOT NULL,
    amount DECIMAL(12,2) NOT NULL DEFAULT 0.00,
    status TINYINT NOT NULL DEFAULT 0 COMMENT '0 待支付 / 1 成功 / 2 失败 / 3 已退款',
    transaction_id VARCHAR(64) DEFAULT NULL COMMENT '第三方流水号',
    callback_time DATETIME DEFAULT NULL,
    create_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    update_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uk_pay_no (pay_no),
    KEY idx_pay_order (order_id),
    KEY idx_pay_transaction (transaction_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

-- 支付回调幂等表：同一 transaction_id 只能处理一次
CREATE TABLE IF NOT EXISTS pay_callback_log (
    id BIGINT NOT NULL AUTO_INCREMENT,
    pay_type VARCHAR(20) NOT NULL,
    transaction_id VARCHAR(64) NOT NULL,
    pay_no VARCHAR(32) DEFAULT NULL,
    raw_body TEXT,
    process_status TINYINT NOT NULL DEFAULT 0 COMMENT '0 待处理 / 1 已处理 / 2 处理失败',
    error_msg VARCHAR(500) DEFAULT NULL,
    create_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    update_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uk_callback_tx (pay_type, transaction_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

-- ============================================================
-- 预约与核销（moxi-appointment）
-- ============================================================

CREATE TABLE IF NOT EXISTS app_appointment (
    id BIGINT NOT NULL AUTO_INCREMENT,
    appoint_no VARCHAR(32) NOT NULL,
    store_id BIGINT NOT NULL DEFAULT 1,
    member_id BIGINT NOT NULL,
    project_id BIGINT NOT NULL,
    project_name VARCHAR(100) NOT NULL,
    therapist_id BIGINT DEFAULT NULL COMMENT '技师 sys_user.id',
    therapist_name VARCHAR(64) DEFAULT NULL,
    appoint_date DATE NOT NULL,
    start_time TIME NOT NULL,
    end_time TIME NOT NULL,
    status TINYINT NOT NULL DEFAULT 0 COMMENT '0 待确认 / 1 已确认 / 2 已到店 / 3 已完成 / 4 已取消 / 5 爽约',
    source VARCHAR(20) NOT NULL DEFAULT 'APP' COMMENT 'APP / ADMIN / PHONE',
    remark VARCHAR(255) DEFAULT NULL,
    cancel_reason VARCHAR(255) DEFAULT NULL,
    version INT NOT NULL DEFAULT 0,
    create_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    update_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uk_app_no (appoint_no),
    KEY idx_app_date (store_id, appoint_date, status),
    KEY idx_app_member (member_id),
    KEY idx_app_therapist (therapist_id, appoint_date)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

-- 核销单：一次到店消费，可能同时扣卡次数 + 扣商品库存
-- 技师排班：一行 = 一个班次。某天没有记录即视为休息。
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

CREATE TABLE IF NOT EXISTS app_checkout (
    id BIGINT NOT NULL AUTO_INCREMENT,
    checkout_no VARCHAR(32) NOT NULL,
    store_id BIGINT NOT NULL DEFAULT 1,
    member_id BIGINT NOT NULL,
    appointment_id BIGINT DEFAULT NULL,
    order_id BIGINT DEFAULT NULL,
    project_id BIGINT DEFAULT NULL,
    project_name VARCHAR(100) DEFAULT NULL,
    member_card_id BIGINT DEFAULT NULL COMMENT '扣次的会员卡',
    deduct_times INT NOT NULL DEFAULT 0,
    therapist_id BIGINT DEFAULT NULL,
    therapist_name VARCHAR(64) DEFAULT NULL,
    status TINYINT NOT NULL DEFAULT 0 COMMENT '0 待核销 / 1 已核销 / 2 已撤销',
    remark VARCHAR(255) DEFAULT NULL,
    operator VARCHAR(64) DEFAULT NULL,
    checkout_time DATETIME DEFAULT NULL,
    create_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    update_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uk_checkout_no (checkout_no),
    KEY idx_checkout_member (member_id),
    KEY idx_checkout_time (store_id, checkout_time)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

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
    item_type VARCHAR(20) NOT NULL DEFAULT 'PROJECT' COMMENT 'PROJECT/CARD/GOODS，与 item_id 一起唯一标识计提对象',
    item_id BIGINT DEFAULT NULL COMMENT '项目、卡项或 SKU 的 id',
    project_name VARCHAR(100) DEFAULT NULL COMMENT '计提对象名称快照',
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
    UNIQUE KEY uk_comm_record_biz (biz_type, biz_no, staff_id, item_type, item_id),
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

-- ============================================================
-- 储值充值（moxi-account）
-- ============================================================

-- 充值规则：按「充值金额」等额命中，命中后赠送金额自动带出
CREATE TABLE IF NOT EXISTS acc_recharge_rule (
    id BIGINT NOT NULL AUTO_INCREMENT,
    store_id BIGINT NOT NULL DEFAULT 1,
    threshold_amount DECIMAL(12,2) NOT NULL COMMENT '充值金额（命中门槛）',
    gift_amount DECIMAL(12,2) NOT NULL DEFAULT 0.00 COMMENT '赠送金额',
    scope VARCHAR(64) NOT NULL DEFAULT '全店通用' COMMENT '适用范围说明',
    remark VARCHAR(255) DEFAULT NULL,
    status TINYINT NOT NULL DEFAULT 1 COMMENT '1 启用 / 0 停用',
    create_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    update_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uk_acc_recharge_rule_amount (store_id, threshold_amount)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

-- 充值记录：一张单 = 充值金额 + 赠送金额，确认后才真正入账到储值卡
CREATE TABLE IF NOT EXISTS acc_recharge (
    id BIGINT NOT NULL AUTO_INCREMENT,
    recharge_no VARCHAR(32) NOT NULL COMMENT '充值单号',
    store_id BIGINT NOT NULL DEFAULT 1,
    member_id BIGINT NOT NULL,
    member_phone VARCHAR(20) DEFAULT NULL COMMENT '下单时手机号快照',
    member_card_id BIGINT DEFAULT NULL COMMENT '入账的储值卡，确认后回填',
    amount DECIMAL(12,2) NOT NULL DEFAULT 0.00 COMMENT '充值金额',
    gift_amount DECIMAL(12,2) NOT NULL DEFAULT 0.00 COMMENT '赠送金额',
    paid_amount DECIMAL(12,2) NOT NULL DEFAULT 0.00 COMMENT '实收金额',
    pay_method VARCHAR(20) NOT NULL DEFAULT '手动' COMMENT '扫码 / 手动 / 现金',
    status TINYINT NOT NULL DEFAULT 2 COMMENT '1 已完成 / 2 待确认 / 3 已作废',
    rule_id BIGINT DEFAULT NULL COMMENT '命中的充值规则',
    remark VARCHAR(255) DEFAULT NULL,
    operator VARCHAR(64) DEFAULT NULL,
    create_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    update_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uk_acc_recharge_no (recharge_no),
    KEY idx_acc_recharge_member (member_id, create_time),
    KEY idx_acc_recharge_phone (member_phone),
    KEY idx_acc_recharge_status (status, create_time)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

-- ============================================================
-- 初始化数据（INSERT IGNORE 保证脚本可重复执行）
-- ============================================================
INSERT IGNORE INTO sys_store (id, name) VALUES (1, '艾灸养生店');
INSERT IGNORE INTO sys_role (id, role_code, role_name) VALUES (1, 'ADMIN', '总部管理员'), (2, 'STORE_MANAGER', '店长'), (3, 'CASHIER', '收银员'), (4, 'THERAPIST', '技师');
INSERT IGNORE INTO sys_user (id, store_id, username, password_hash, real_name, role_code) VALUES (1, 1, 'admin', '{noop}admin123', '店长', 'ADMIN');
INSERT IGNORE INTO sys_user_role (user_id, role_id) VALUES (1, 1);

-- 示例项目
INSERT IGNORE INTO prd_project (id, store_id, name, category, price, duration_min) VALUES
    (1, 1, '艾灸调理（单次）', '艾灸', 128.00, 60),
    (2, 1, '经络推拿（单次）', '推拿', 168.00, 60),
    (3, 1, '拔罐（单次）', '理疗', 88.00, 30);

-- 示例卡项
INSERT IGNORE INTO prd_card (id, store_id, name, card_type, price, face_value, times, valid_days, sort_no) VALUES
    (1, 1, '艾灸 10 次卡', 'TIMES', 1080.00, 0.00, 10, 365, 1),
    (2, 1, '储值 1000 元', 'STORED', 1000.00, 1100.00, 0, 0, 2);

INSERT IGNORE INTO prd_card_project (card_id, project_id, times) VALUES (1, 1, 10);

-- 示例提成规则：技师按项目 15%，商品固定 5 元，卡项 8%
INSERT IGNORE INTO comm_rule (id, store_id, rule_name, role_code, biz_type, target_id, calc_type, rate, fixed_amount, priority) VALUES
    (1, 1, '技师项目提成 15%', 'THERAPIST', 'PROJECT', NULL, 'RATE', 0.1500, 0.00, 10),
    (2, 1, '技师卡项提成 8%', 'THERAPIST', 'CARD', NULL, 'RATE', 0.0800, 0.00, 10),
    (3, 1, '技师商品提成 5 元/件', 'THERAPIST', 'GOODS', NULL, 'FIXED', 0.0000, 5.00, 10);

-- 示例技师账号（密码同为 admin123）
INSERT IGNORE INTO sys_user (id, store_id, username, password_hash, real_name, role_code) VALUES
    (2, 1, 'therapist01', '{noop}admin123', '李技师', 'THERAPIST'),
    (3, 1, 'therapist02', '{noop}admin123', '王技师', 'THERAPIST');

-- 示例充值规则：充 1000 送 150、充 2000 送 400、充 5000 送 1200
INSERT IGNORE INTO acc_recharge_rule (id, store_id, threshold_amount, gift_amount, scope, remark, status) VALUES
    (1, 1, 1000.00, 150.00, '全店通用', '常规储值档', 1),
    (2, 1, 2000.00, 400.00, '全店通用', '中额储值档', 1),
    (3, 1, 5000.00, 1200.00, '全店通用', '高额储值档', 1);

-- 示例会员等级：按累计消费自动升档，只升不降
INSERT IGNORE INTO mbr_level (id, store_id, name, level_no, upgrade_amount, discount_rate, points_rate, status) VALUES
    (1, 1, '普通会员', 1, 0.00, 1.00, 1.00, 1),
    (2, 1, '银卡会员', 2, 1000.00, 0.95, 1.20, 1),
    (3, 1, '金卡会员', 3, 3000.00, 0.90, 1.50, 1),
    (4, 1, '黑卡会员', 4, 8000.00, 0.85, 2.00, 1);
