-- ============================================================
-- CRM 数据库结构补丁（schema fixup）
-- 用途：补齐 crm_tables.sql 中缺失的 6 张表 + 给现有表加 responsible_user_id 字段
-- 执行顺序：在 crm_tables.sql 和 crm_task_summary_tables.sql 之后，所有 20260413/20260415/20260416 迁移之前
-- 幂等：可重复执行，不会因列已存在/表已存在报错
-- ============================================================

-- ----------------------------------------------------------------
-- 第一部分：给现有表补 responsible_user_id 字段（迁移 20260416 需要）
-- 用条件 ALTER 避免重复执行报错
-- ----------------------------------------------------------------

DELIMITER //

DROP PROCEDURE IF EXISTS add_col_if_missing //
CREATE PROCEDURE add_col_if_missing(
    IN tbl_name VARCHAR(64),
    IN col_name VARCHAR(64),
    IN col_def  VARCHAR(500)
)
BEGIN
    DECLARE col_count INT;
    SELECT COUNT(*) INTO col_count
    FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE()
      AND TABLE_NAME = tbl_name
      AND COLUMN_NAME = col_name;
    IF col_count = 0 THEN
        SET @sql = CONCAT('ALTER TABLE `', tbl_name, '` ADD COLUMN `', col_name, '` ', col_def);
        PREPARE stmt FROM @sql;
        EXECUTE stmt;
        DEALLOCATE PREPARE stmt;
    END IF;
END //

DELIMITER ;

CALL add_col_if_missing('crm_contract',      'responsible_user_id',     'BIGINT DEFAULT NULL COMMENT ''负责人用户ID''');
CALL add_col_if_missing('crm_invoice',       'responsible_user_id',     'BIGINT DEFAULT NULL COMMENT ''负责人用户ID''');
CALL add_col_if_missing('crm_payment',       'responsible_user_id',     'BIGINT DEFAULT NULL COMMENT ''负责人用户ID''');
CALL add_col_if_missing('crm_visit',         'responsible_user_id',     'BIGINT DEFAULT NULL COMMENT ''负责人用户ID''');
CALL add_col_if_missing('crm_inspection',    'responsible_user_id',     'BIGINT DEFAULT NULL COMMENT ''负责人用户ID''');
CALL add_col_if_missing('crm_other_service', 'responsible_user_id',     'BIGINT DEFAULT NULL COMMENT ''负责人用户ID''');
CALL add_col_if_missing('crm_patch',         'service_manager_user_id', 'BIGINT DEFAULT NULL COMMENT ''服务经理用户ID''');

DROP PROCEDURE IF EXISTS add_col_if_missing;


-- ----------------------------------------------------------------
-- 第二部分：补齐 crm_tables.sql 缺失的 6 张表
-- ----------------------------------------------------------------

-- 1. 客户服务要求
CREATE TABLE IF NOT EXISTS `crm_customer_service` (
  `id`                       BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
  `responsible`              VARCHAR(50)  DEFAULT '' COMMENT '客户经理',
  `responsible_user_id`      BIGINT       DEFAULT NULL COMMENT '负责人用户ID',
  `customer_name`            VARCHAR(100) NOT NULL DEFAULT '' COMMENT '客户名称',
  `customer_grade`           VARCHAR(20)  DEFAULT '' COMMENT '客户分级',
  `visit_freq`               INT          DEFAULT 0 COMMENT '回访频率',
  `visit_done_count`         INT          DEFAULT 0 COMMENT '回访已完成次数',
  `inspection_freq`          INT          DEFAULT 0 COMMENT '巡检频率',
  `inspection_done_count`    INT          DEFAULT 0 COMMENT '巡检已完成次数',
  `issue_tracking_freq`      INT          DEFAULT 0 COMMENT '问题追踪记录表频率',
  `issue_tracking_done_count` INT         DEFAULT 0 COMMENT '问题追踪记录表已完成次数',
  `service_report_freq`      INT          DEFAULT 0 COMMENT '服务报告频率',
  `service_report_done_count` INT         DEFAULT 0 COMMENT '服务报告已完成次数',
  `training_freq`            INT          DEFAULT 0 COMMENT '产品培训频率（迁移 20260413 会删除）',
  `service_year`             INT          DEFAULT NULL COMMENT '服务年份',
  `remark`                   VARCHAR(500) DEFAULT '' COMMENT '备注',
  `create_time`              DATETIME     DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `update_time`              DATETIME     DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (`id`),
  KEY `idx_customer_name` (`customer_name`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='客户服务要求';

-- 2. 客户服务异常
CREATE TABLE IF NOT EXISTS `crm_customer_service_anomaly` (
  `id`               BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
  `service_id`       BIGINT       DEFAULT NULL COMMENT '关联客户服务ID',
  `service_type`     VARCHAR(50)  DEFAULT '' COMMENT '服务类型',
  `deadline_date`    DATE         DEFAULT NULL COMMENT '触发异常的截止日期',
  `expected_count`   INT          DEFAULT 0 COMMENT '截止前应完成次数',
  `actual_count`     INT          DEFAULT 0 COMMENT '生成时实际完成次数',
  `anomaly_category` VARCHAR(20)  DEFAULT '' COMMENT '异常类别',
  `anomaly_detail`   VARCHAR(500) DEFAULT '' COMMENT '异常明细',
  `progress`         TEXT         COMMENT '目前进度',
  `leader_note`      TEXT         COMMENT '领导批注',
  `status`           VARCHAR(20)  DEFAULT '待提交' COMMENT '状态',
  `create_time`      DATETIME     DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `update_time`      DATETIME     DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (`id`),
  KEY `idx_service_id` (`service_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='客户服务异常';

-- 3. 客户服务已完成（迁移 20260415_customer_service_done_extra_fields 会加 visit_email_feedback_time / remaining_issues）
CREATE TABLE IF NOT EXISTS `crm_customer_service_done` (
  `id`                  BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
  `responsible`         VARCHAR(50)  DEFAULT '' COMMENT '客户经理',
  `responsible_user_id` BIGINT       DEFAULT NULL COMMENT '负责人用户ID',
  `customer_name`       VARCHAR(100) NOT NULL DEFAULT '' COMMENT '客户名称',
  `service_type`        VARCHAR(50)  DEFAULT '' COMMENT '服务类型',
  `completion_method`   VARCHAR(100) DEFAULT '' COMMENT '完成方式',
  `completion_time`     DATE         DEFAULT NULL COMMENT '完成时间',
  `contact`             VARCHAR(100) DEFAULT '' COMMENT '客户对接人',
  `create_time`         DATETIME     DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `update_time`         DATETIME     DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (`id`),
  KEY `idx_customer_name` (`customer_name`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='客户服务已完成';

-- 4. 开票变更
CREATE TABLE IF NOT EXISTS `crm_invoice_change` (
  `id`                     BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
  `invoice_id`             BIGINT       DEFAULT NULL COMMENT '关联开票ID',
  `change_round`           VARCHAR(100) DEFAULT '' COMMENT '变更笔次',
  `change_amount`          DECIMAL(15,2) DEFAULT 0 COMMENT '变更金额',
  `change_count`           INT          DEFAULT 0 COMMENT '变更次数',
  `first_invoice_time`     DATE         DEFAULT NULL COMMENT '第一次应开票时间',
  `current_time`           DATE         DEFAULT NULL COMMENT '当前系统时间',
  `changed_time`           DATE         DEFAULT NULL COMMENT '变更后时间',
  `cumulative_change_time` VARCHAR(100) DEFAULT '' COMMENT '累计变更时间',
  `change_reason`          VARCHAR(500) DEFAULT '' COMMENT '变更原因',
  `approval_time`          DATETIME     DEFAULT NULL COMMENT '审批时间',
  `approval_result`        VARCHAR(50)  DEFAULT '' COMMENT '审批结果',
  `status`                 VARCHAR(20)  DEFAULT '待审批' COMMENT '状态',
  `create_time`            DATETIME     DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `update_time`            DATETIME     DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (`id`),
  KEY `idx_invoice_id` (`invoice_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='开票变更';

-- 5. 回款变更
CREATE TABLE IF NOT EXISTS `crm_payment_change` (
  `id`                     BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
  `payment_id`             BIGINT       DEFAULT NULL COMMENT '关联回款ID',
  `change_round`           VARCHAR(100) DEFAULT '' COMMENT '变更笔次',
  `change_amount`          DECIMAL(15,2) DEFAULT 0 COMMENT '变更金额',
  `change_count`           INT          DEFAULT 0 COMMENT '变更次数',
  `first_payment_time`     DATE         DEFAULT NULL COMMENT '第一次应回款时间',
  `current_time`           DATE         DEFAULT NULL COMMENT '当前系统时间',
  `changed_time`           DATE         DEFAULT NULL COMMENT '变更后时间',
  `cumulative_change_time` VARCHAR(100) DEFAULT '' COMMENT '累计变更时间',
  `change_reason`          VARCHAR(500) DEFAULT '' COMMENT '变更原因',
  `approval_time`          DATETIME     DEFAULT NULL COMMENT '审批时间',
  `approval_result`        VARCHAR(50)  DEFAULT '' COMMENT '审批结果',
  `status`                 VARCHAR(20)  DEFAULT '待审批' COMMENT '状态',
  `create_time`            DATETIME     DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `update_time`            DATETIME     DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (`id`),
  KEY `idx_payment_id` (`payment_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='回款变更';

-- 6. 售后问题
CREATE TABLE IF NOT EXISTS `crm_issue` (
  `id`                          BIGINT        NOT NULL AUTO_INCREMENT COMMENT '主键',
  `anomaly_situation`           VARCHAR(500)  DEFAULT '' COMMENT '异常情况',
  `cause`                       TEXT          COMMENT '原因',
  `follow_up_plan`              TEXT          COMMENT '后续计划',
  `issue_category`              VARCHAR(50)   DEFAULT '' COMMENT '问题类型',
  `follow_responsibility`       VARCHAR(100)  DEFAULT '' COMMENT '跟进责任',
  `retain_days`                 BIGINT        DEFAULT NULL COMMENT '问题留存时间（天）',
  `retain_nature`               VARCHAR(100)  DEFAULT '' COMMENT '问题留存性质',
  `issue_status`                VARCHAR(50)   DEFAULT '' COMMENT '问题状态',
  `current_progress`            TEXT          COMMENT '目前进度',
  `primary_responsible`         VARCHAR(50)   DEFAULT '' COMMENT '首要责任人',
  `primary_responsible_user_id` BIGINT        DEFAULT NULL COMMENT '首要责任人用户ID',
  `issue_no`                    VARCHAR(100)  DEFAULT '' COMMENT '问题编号',
  `title`                       VARCHAR(200)  DEFAULT '' COMMENT '标题',
  `submit_time`                 DATETIME      DEFAULT NULL COMMENT '提出时间',
  `description`                 TEXT          COMMENT '问题描述',
  `assigner`                    VARCHAR(50)   DEFAULT '' COMMENT '分配人',
  `customer_name`               VARCHAR(100)  DEFAULT '' COMMENT '客户名称',
  `product_solution`            VARCHAR(200)  DEFAULT '' COMMENT '产品解决方案',
  `contract_name`               VARCHAR(200)  DEFAULT '' COMMENT '合同名称',
  `issue_type`                  VARCHAR(50)   DEFAULT '' COMMENT '问题类别',
  `current_status`              VARCHAR(50)   DEFAULT '' COMMENT '当前状态',
  `submitter`                   VARCHAR(50)   DEFAULT '' COMMENT '提出人',
  `assigner_solution`           TEXT          COMMENT '分配人解决方案',
  `register_time`               DATETIME      DEFAULT NULL COMMENT '登记时间',
  `close_time`                  DATETIME      DEFAULT NULL COMMENT '关闭时间',
  `resolve_time`                DATETIME      DEFAULT NULL COMMENT '解决时间',
  `estimated_hours`             DECIMAL(10,2) DEFAULT NULL COMMENT '预估工时',
  `leader_note`                 TEXT          COMMENT '领导批注',
  `submit_status`               VARCHAR(20)   DEFAULT '' COMMENT '提交状态',
  `create_time`                 DATETIME      DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `update_time`                 DATETIME      DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (`id`),
  KEY `idx_customer_name` (`customer_name`),
  KEY `idx_issue_no` (`issue_no`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='售后问题';
