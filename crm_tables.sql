-- ============================================================
-- CRM 系统业务表 DDL
-- 在若依初始化 SQL (ry_20231130.sql) 执行完毕后运行本文件
-- 数据库：crm_db（utf8mb4）
-- ============================================================

-- ----------------------------
-- 客户管理
-- ----------------------------
CREATE TABLE IF NOT EXISTS `crm_customer` (
  `id`               BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
  `customer_manager` VARCHAR(50)  DEFAULT '' COMMENT '客户经理',
  `customer_name`    VARCHAR(100) NOT NULL DEFAULT '' COMMENT '客户名称',
  `customer_type`    VARCHAR(50)  DEFAULT '' COMMENT '客户机构类型',
  `customer_level`   VARCHAR(20)  DEFAULT '' COMMENT '客户级别',
  `customer_area`    VARCHAR(50)  DEFAULT '' COMMENT '客户地区',
  `product_module`   VARCHAR(200) NOT NULL DEFAULT '' COMMENT '产品模块',
  `version`          VARCHAR(50)  DEFAULT '' COMMENT '版本',
  `is_paid_module`   VARCHAR(20)  DEFAULT '' COMMENT '是否收费模块',
  `current_patch`    VARCHAR(100) DEFAULT '' COMMENT '目前补丁',
  `maintain_start`   DATE         DEFAULT NULL COMMENT '维护开始时间',
  `maintain_end`     DATE         DEFAULT NULL COMMENT '维护结束时间',
  `maintain_amount`  DECIMAL(15,2) DEFAULT 0 COMMENT '维护金额',
  `status`           VARCHAR(10)  DEFAULT '0' COMMENT '状态（0正常 1停用）',
  `remark`           VARCHAR(500) DEFAULT '' COMMENT '备注',
  `create_time`      DATETIME     DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `update_time`      DATETIME     DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_crm_customer_name_module` (`customer_name`, `product_module`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='客户管理';

-- ----------------------------
-- 合同管理
-- ----------------------------
CREATE TABLE IF NOT EXISTS `crm_contract` (
  `id`               BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
  `customer_name`    VARCHAR(100) NOT NULL COMMENT '客户名称',
  `product_mode`     VARCHAR(50)  DEFAULT '' COMMENT '产品模式',
  `contract_no`      VARCHAR(100) DEFAULT '' COMMENT '合同编号',
  `sign_date`        DATE         DEFAULT NULL COMMENT '预估签约时间',
  `estimated_amount` DECIMAL(15,2) DEFAULT 0 COMMENT '预估维护数量',
  `actual_amount`    DECIMAL(15,2) DEFAULT 0 COMMENT '实际签约金额',
  `diff_amount`      DECIMAL(15,2) DEFAULT 0 COMMENT '差异金额',
  `maintain_start`   DATE         DEFAULT NULL COMMENT '维护开始时间',
  `maintain_end`     DATE         DEFAULT NULL COMMENT '维护结束时间',
  `period`           VARCHAR(20)  DEFAULT '' COMMENT '期限',
  `task90d`          VARCHAR(5)   DEFAULT '否' COMMENT '维护90D是否完成',
  `task60d`          VARCHAR(5)   DEFAULT '否' COMMENT '维护60D是否完成',
  `task30d`          VARCHAR(5)   DEFAULT '否' COMMENT '维护30D是否完成',
  `task0d`           VARCHAR(5)   DEFAULT '否' COMMENT '维护0D是否完成',
  `current_status`   VARCHAR(50)  DEFAULT '' COMMENT '目前状态',
  `responsible`      VARCHAR(50)  DEFAULT '' COMMENT '负责人',
  `weekly_status`    VARCHAR(20)  DEFAULT '未更新' COMMENT '周报状态',
  `focus`            TINYINT(1)   DEFAULT 0 COMMENT '关注标识',
  `create_time`      DATETIME     DEFAULT CURRENT_TIMESTAMP,
  `update_time`      DATETIME     DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='合同管理';

-- ----------------------------
-- 发票管理
-- ----------------------------
CREATE TABLE IF NOT EXISTS `crm_invoice` (
  `id`             BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
  `customer_name`  VARCHAR(100) NOT NULL COMMENT '客户名称',
  `payment_type`   VARCHAR(30)  DEFAULT '' COMMENT '款项类型（维护/项目补差/维修/折扣安/其他）',
  `payment_round`  VARCHAR(100) DEFAULT '' COMMENT '回款笔次',
  `amount`         DECIMAL(15,2) DEFAULT 0 COMMENT '金额',
  `invoice_amount` DECIMAL(15,2) DEFAULT 0 COMMENT '开票金额',
  `invoiced`       VARCHAR(5)   DEFAULT '否' COMMENT '是否需要发票（是/否）',
  `invoice_date`   DATE         DEFAULT NULL COMMENT '开票日期',
  `responsible`    VARCHAR(50)  DEFAULT '' COMMENT '负责人',
  `weekly_status`  VARCHAR(20)  DEFAULT '未更新' COMMENT '周报状态',
  `remark`         VARCHAR(500) DEFAULT '' COMMENT '备注',
  `create_time`    DATETIME     DEFAULT CURRENT_TIMESTAMP,
  `update_time`    DATETIME     DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='发票管理';

-- ----------------------------
-- 回款管理
-- ----------------------------
CREATE TABLE IF NOT EXISTS `crm_payment` (
  `id`            BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
  `customer_name` VARCHAR(100) NOT NULL COMMENT '客户名称',
  `payment_type`  VARCHAR(30)  DEFAULT '' COMMENT '款项类型（维护/项目补差/维修/折扣安/其他）',
  `payment_round` VARCHAR(100) DEFAULT '' COMMENT '回款笔次',
  `amount`        DECIMAL(15,2) DEFAULT 0 COMMENT '金额',
  `paid_amount`   DECIMAL(15,2) DEFAULT 0 COMMENT '实际回款金额',
  `paid`          VARCHAR(5)   DEFAULT '否' COMMENT '是否需要回款（是/否）',
  `payment_date`  DATE         DEFAULT NULL COMMENT '回款日期',
  `responsible`   VARCHAR(50)  DEFAULT '' COMMENT '负责人',
  `weekly_status` VARCHAR(20)  DEFAULT '未更新' COMMENT '周报状态',
  `remark`        VARCHAR(500) DEFAULT '' COMMENT '备注',
  `create_time`   DATETIME     DEFAULT CURRENT_TIMESTAMP,
  `update_time`   DATETIME     DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='回款管理';

-- 回款管理新增字段（与开票管理保持一致）
ALTER TABLE crm_payment
  ADD COLUMN need_change VARCHAR(5) DEFAULT '否' COMMENT '是否需要变更(是/否)',
  ADD COLUMN expected_change_time DATE DEFAULT NULL COMMENT '预计变更时间',
  ADD COLUMN change_reason VARCHAR(2000) DEFAULT '' COMMENT '变更原因',
  ADD COLUMN change_count INT DEFAULT 0 COMMENT '本次变更次数',
  ADD COLUMN cumulative_change_time VARCHAR(50) DEFAULT '' COMMENT '累积变更时间',
  ADD COLUMN focus VARCHAR(20) DEFAULT NULL COMMENT '关注标识',
  ADD COLUMN payment_due_date DATE DEFAULT NULL COMMENT '应回款时间',
  ADD COLUMN contract_no VARCHAR(100) DEFAULT '' COMMENT '合同编号',
  ADD COLUMN contract_name VARCHAR(200) DEFAULT '' COMMENT '合同名称',
  ADD COLUMN contract_amount DECIMAL(15,2) DEFAULT 0 COMMENT '合同金额',
  ADD COLUMN payment_condition VARCHAR(200) DEFAULT '' COMMENT '支付条件';

-- ----------------------------
-- 补丁管理
-- ----------------------------
CREATE TABLE IF NOT EXISTS `crm_patch` (
  `id`                  BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
  `customer_name`       VARCHAR(100) NOT NULL COMMENT '客户名称',
  `product_module`      VARCHAR(50)  DEFAULT '' COMMENT '产品模块',
  `version`             VARCHAR(20)  DEFAULT '' COMMENT '版本（UPRR/UPS/NUPS/SUPS/SUPRR/其他）',
  `patch_version`       VARCHAR(50)  DEFAULT '' COMMENT '补丁版本号',
  `delivery_date`       DATE         DEFAULT NULL COMMENT '交货日期',
  `delivery_time`       DATETIME     DEFAULT NULL COMMENT '交货时间',
  `receiver`            VARCHAR(50)  DEFAULT '' COMMENT '接收人',
  `delivery_confirmed`  VARCHAR(5)   DEFAULT '否' COMMENT '交货是否确认（是/否）',
  `suggest_deploy_date` DATE         DEFAULT NULL COMMENT '建议部署时间',
  `estimate_deploy_date` DATE        DEFAULT NULL COMMENT '预测部署时间',
  `completed`           VARCHAR(5)   DEFAULT '否' COMMENT '是否完结（是/否）',
  `responsible`         VARCHAR(50)  DEFAULT '' COMMENT '责任人',
  `weekly_status`       VARCHAR(20)  DEFAULT '未更新' COMMENT '周报状态',
  `create_time`         DATETIME     DEFAULT CURRENT_TIMESTAMP,
  `update_time`         DATETIME     DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='补丁管理';

-- ----------------------------
-- 回访管理
-- ----------------------------
CREATE TABLE IF NOT EXISTS `crm_visit` (
  `id`            BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
  `customer_name` VARCHAR(100) NOT NULL COMMENT '客户名称',
  `city`          VARCHAR(50)  DEFAULT '' COMMENT '客户城市',
  `frequency`     VARCHAR(20)  DEFAULT '' COMMENT '回访频率（月/季度/半年/年）',
  `visit_time1`   DATE         DEFAULT NULL COMMENT '第一次回访时间',
  `visit_time2`   DATE         DEFAULT NULL COMMENT '第二次回访时间',
  `visit_time3`   DATE         DEFAULT NULL COMMENT '第三次回访时间',
  `visit_time4`   DATE         DEFAULT NULL COMMENT '第四次回访时间',
  `responsible`   VARCHAR(50)  DEFAULT '' COMMENT '责任人',
  `weekly_status` VARCHAR(20)  DEFAULT '未更新' COMMENT '周报状态',
  `create_time`   DATETIME     DEFAULT CURRENT_TIMESTAMP,
  `update_time`   DATETIME     DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='回访管理';

-- ----------------------------
-- 走访巡检
-- ----------------------------
CREATE TABLE IF NOT EXISTS `crm_inspection` (
  `id`                  BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
  `customer_name`       VARCHAR(100) NOT NULL COMMENT '客户名称',
  `city`                VARCHAR(50)  DEFAULT '' COMMENT '客户城市',
  `frequency`           VARCHAR(20)  DEFAULT '' COMMENT '走访频率（月/季度/半年/年）',
  `visit_method`        VARCHAR(20)  DEFAULT '' COMMENT '走访形式（线上/线下）',
  `visit_date`          DATE         DEFAULT NULL COMMENT '走访时间',
  `contact`             VARCHAR(50)  DEFAULT '' COMMENT '客户接待',
  `customer_satisfied`  VARCHAR(5)   DEFAULT '' COMMENT '客户满意度（是/否）',
  `responsible`         VARCHAR(50)  DEFAULT '' COMMENT '责任人',
  `weekly_status`       VARCHAR(20)  DEFAULT '未更新' COMMENT '周报状态',
  `create_time`         DATETIME     DEFAULT CURRENT_TIMESTAMP,
  `update_time`         DATETIME     DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='走访巡检';

-- ----------------------------
-- 其他服务
-- ----------------------------
CREATE TABLE IF NOT EXISTS `crm_other_service` (
  `id`            BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
  `customer_name` VARCHAR(100) NOT NULL COMMENT '客户名称',
  `city`          VARCHAR(50)  DEFAULT '' COMMENT '客户城市',
  `service_type`  VARCHAR(50)  DEFAULT '' COMMENT '服务类型（产品满意度/追踪回访记录/问卷调查）',
  `method`        VARCHAR(20)  DEFAULT '' COMMENT '应用方式（线下/远程）',
  `contract_date` DATE         DEFAULT NULL COMMENT '合同时间',
  `contact`       VARCHAR(50)  DEFAULT '' COMMENT '客户接待',
  `responsible`   VARCHAR(50)  DEFAULT '' COMMENT '负责人',
  `weekly_status` VARCHAR(20)  DEFAULT '未更新' COMMENT '周报状态',
  `create_time`   DATETIME     DEFAULT CURRENT_TIMESTAMP,
  `update_time`   DATETIME     DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='其他服务';

-- ----------------------------
-- 新签异常
-- ----------------------------
CREATE TABLE IF NOT EXISTS `crm_contract_anomaly` (
  `id`               BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
  `contract_id`      BIGINT       NOT NULL COMMENT '关联合同ID',
  `anomaly_category` VARCHAR(10)  DEFAULT '' COMMENT '异常类别(一类/二类/三类)',
  `anomaly_detail`   VARCHAR(200) DEFAULT '' COMMENT '异常明细',
  `progress`         VARCHAR(2000) DEFAULT '' COMMENT '目前进度(下属填写)',
  `leader_note`      VARCHAR(2000) DEFAULT '' COMMENT '领导批注',
  `status`           VARCHAR(20)  DEFAULT '待提交' COMMENT '状态(待提交/已提交/已批注/已办结)',
  `create_time`      DATETIME     DEFAULT CURRENT_TIMESTAMP,
  `update_time`      DATETIME     DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  KEY `idx_contract_id` (`contract_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='新签异常';

-- ----------------------------
-- 合同表 focus 字段类型修正（tinyint → VARCHAR）
-- ----------------------------
ALTER TABLE crm_contract MODIFY COLUMN focus VARCHAR(20) DEFAULT NULL COMMENT '关注标识';

-- ----------------------------
-- 开票信息表结构变更（新增字段）
-- ----------------------------
ALTER TABLE crm_invoice
  ADD COLUMN need_change VARCHAR(5) DEFAULT '否' COMMENT '是否需要变更(是/否)',
  ADD COLUMN expected_change_time DATE DEFAULT NULL COMMENT '预计变更时间',
  ADD COLUMN change_reason VARCHAR(2000) DEFAULT '' COMMENT '变更原因',
  ADD COLUMN change_count INT DEFAULT 0 COMMENT '本次变更次数',
  ADD COLUMN cumulative_change_time VARCHAR(50) DEFAULT '' COMMENT '累积变更时间',
  ADD COLUMN focus VARCHAR(20) DEFAULT NULL COMMENT '关注标识',
  ADD COLUMN invoice_due_date DATE DEFAULT NULL COMMENT '应开票时间',
  ADD COLUMN contract_no VARCHAR(100) DEFAULT '' COMMENT '合同编号',
  ADD COLUMN contract_name VARCHAR(200) DEFAULT '' COMMENT '合同名称',
  ADD COLUMN contract_amount DECIMAL(15,2) DEFAULT 0 COMMENT '合同金额',
  ADD COLUMN payment_condition VARCHAR(200) DEFAULT '' COMMENT '支付条件';

-- 开票异常表
CREATE TABLE IF NOT EXISTS `crm_invoice_anomaly` (
  `id`               BIGINT       NOT NULL AUTO_INCREMENT,
  `invoice_id`       BIGINT       NOT NULL COMMENT '关联发票ID',
  `anomaly_category` VARCHAR(10)  DEFAULT '' COMMENT '异常类别(一类/二类)',
  `anomaly_detail`   VARCHAR(200) DEFAULT '' COMMENT '异常明细',
  `progress`         VARCHAR(2000) DEFAULT '' COMMENT '目前进度',
  `leader_note`      VARCHAR(2000) DEFAULT '' COMMENT '领导批注',
  `status`           VARCHAR(20)  DEFAULT '待提交' COMMENT '状态(待提交/已提交/已批注/已办结)',
  `create_time`      DATETIME     DEFAULT CURRENT_TIMESTAMP,
  `update_time`      DATETIME     DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  KEY `idx_invoice_id` (`invoice_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='开票异常';

-- ----------------------------
-- 回款表新增开票时间字段
-- ----------------------------
ALTER TABLE crm_payment ADD COLUMN invoice_time DATE DEFAULT NULL COMMENT '开票时间';

-- ----------------------------
-- 回款异常表
-- ----------------------------
CREATE TABLE IF NOT EXISTS `crm_payment_anomaly` (
  `id`               BIGINT       NOT NULL AUTO_INCREMENT,
  `payment_id`       BIGINT       NOT NULL COMMENT '关联回款ID',
  `anomaly_category` VARCHAR(10)  DEFAULT '' COMMENT '异常类别(一类/二类)',
  `anomaly_detail`   VARCHAR(200) DEFAULT '' COMMENT '异常明细',
  `progress`         VARCHAR(2000) DEFAULT '' COMMENT '目前进度',
  `leader_note`      VARCHAR(2000) DEFAULT '' COMMENT '领导批注',
  `status`           VARCHAR(20)  DEFAULT '待提交' COMMENT '状态(待提交/已提交/已批注/已办结)',
  `create_time`      DATETIME     DEFAULT CURRENT_TIMESTAMP,
  `update_time`      DATETIME     DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  KEY `idx_payment_id` (`payment_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='回款异常';

-- --------------------------------------------------
-- 补丁异常表
-- --------------------------------------------------
CREATE TABLE IF NOT EXISTS `crm_patch_anomaly` (
  `id`               BIGINT AUTO_INCREMENT PRIMARY KEY COMMENT '主键',
  `patch_id`         BIGINT NOT NULL COMMENT '关联补丁ID',
  `anomaly_category` VARCHAR(20) DEFAULT NULL COMMENT '异常类别(一级/二级)',
  `anomaly_detail`   VARCHAR(200) DEFAULT NULL COMMENT '异常明细',
  `progress`         TEXT DEFAULT NULL COMMENT '目前进度(下属填写)',
  `leader_note`      TEXT DEFAULT NULL COMMENT '领导批注',
  `status`           VARCHAR(20) NOT NULL DEFAULT '待提交' COMMENT '状态(待提交/已提交/已批注/已办结)',
  `create_time`      DATETIME DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `update_time`      DATETIME DEFAULT NULL COMMENT '更新时间',
  INDEX `idx_patch_id` (`patch_id`),
  INDEX `idx_status` (`status`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='补丁异常表';

-- --------------------------------------------------
-- 补丁推送任务
-- --------------------------------------------------
CREATE TABLE IF NOT EXISTS `crm_patch_task` (
  `id`                BIGINT AUTO_INCREMENT PRIMARY KEY COMMENT '主键',
  `product_module`    VARCHAR(100) NOT NULL DEFAULT '' COMMENT '产品模块',
  `patch_version`     VARCHAR(100) NOT NULL DEFAULT '' COMMENT '补丁版本编号',
  `version`           VARCHAR(20)  NOT NULL DEFAULT '' COMMENT '版本(UPRR/UPS/NUPS/SUPS/SUPRR/其他)',
  `ops_patch_version` VARCHAR(100) DEFAULT '' COMMENT '运维补丁版本号',
  `status`            VARCHAR(20)  NOT NULL DEFAULT '已下发' COMMENT '状态(已下发/已完成)',
  `create_by`         VARCHAR(64)  DEFAULT '' COMMENT '创建人',
  `create_time`       DATETIME DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `update_time`       DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  INDEX `idx_status` (`status`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='补丁推送任务';

-- --------------------------------------------------
-- 补丁推送任务明细（代办）
-- --------------------------------------------------
CREATE TABLE IF NOT EXISTS `crm_patch_task_detail` (
  `id`                BIGINT AUTO_INCREMENT PRIMARY KEY COMMENT '主键',
  `task_id`           BIGINT NOT NULL COMMENT '关联任务ID',
  `service_manager`   VARCHAR(100) DEFAULT '' COMMENT '客服经理',
  `customer_name`     VARCHAR(200) DEFAULT '' COMMENT '客户名称',
  `product_module`    VARCHAR(100) DEFAULT '' COMMENT '产品模块',
  `version`           VARCHAR(20)  DEFAULT '' COMMENT '版本',
  `patch_version`     VARCHAR(100) DEFAULT '' COMMENT '补丁版本编号',
  `ops_patch_version` VARCHAR(100) DEFAULT '' COMMENT '运维补丁版本号',
  `status`            VARCHAR(20)  NOT NULL DEFAULT '待确认' COMMENT '状态(待确认/已确认)',
  `confirm_time`      DATETIME DEFAULT NULL COMMENT '确认时间',
  `create_time`       DATETIME DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `update_time`       DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  INDEX `idx_task_id` (`task_id`),
  INDEX `idx_service_manager` (`service_manager`),
  INDEX `idx_status` (`status`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='补丁推送任务明细';
