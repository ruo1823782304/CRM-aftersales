-- ============================================================
-- CRM 系统业务表最终结构（合并所有历史迁移后的最终版）
-- 数据库：crm_db（utf8mb4）
-- 前置：先执行 01_ruoyi_base.sql（若依基础表）
-- 后续：执行 03_crm_init_data.sql（菜单权限）
-- ============================================================

-- ============================================================
-- 〇、若依基础表的项目定制补丁
--   原因：本项目 SysUser 实体类增加了 dataScope 字段，
--   但若依标准 SQL（ry_20260320.sql）的 sys_user 表没有这个字段，
--   登录时 SysUserMapper 查 u.data_scope 会报 Unknown column。
-- ============================================================

SET @col_exists := (SELECT COUNT(*) FROM information_schema.COLUMNS
                    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'sys_user' AND COLUMN_NAME = 'data_scope');
SET @ddl := IF(@col_exists = 0,
    'ALTER TABLE sys_user ADD COLUMN data_scope CHAR(1) DEFAULT ''5'' COMMENT ''数据范围（1全部 2自定义 3本部门 4本部门及以下 5仅本人）'' AFTER remark',
    'SELECT ''sys_user.data_scope already exists'' AS msg');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- admin 用户给全数据权限
UPDATE sys_user SET data_scope = '1' WHERE user_id = 1;

-- 禁用登录验证码（避免每次重置 DB 又开回 true）
UPDATE sys_config SET config_value = 'false' WHERE config_key = 'sys.account.captchaEnabled';


-- ============================================================
-- 一、客户与合同模块
-- ============================================================

-- 1. 客户管理（含 product_module 唯一键 + 客户经理/级别/地区/版本/补丁等）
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

-- 2. 合同管理（focus 字段为 VARCHAR，含 responsible_user_id）
CREATE TABLE IF NOT EXISTS `crm_contract` (
  `id`                  BIGINT        NOT NULL AUTO_INCREMENT COMMENT '主键',
  `customer_name`       VARCHAR(100)  NOT NULL COMMENT '客户名称',
  `product_mode`        VARCHAR(50)   DEFAULT '' COMMENT '产品模式',
  `contract_no`         VARCHAR(100)  DEFAULT '' COMMENT '合同编号',
  `sign_date`           DATE          DEFAULT NULL COMMENT '预估签约时间',
  `estimated_amount`    DECIMAL(15,2) DEFAULT 0 COMMENT '预估维护数量',
  `actual_amount`       DECIMAL(15,2) DEFAULT 0 COMMENT '实际签约金额',
  `diff_amount`         DECIMAL(15,2) DEFAULT 0 COMMENT '差异金额',
  `maintain_start`      DATE          DEFAULT NULL COMMENT '维护开始时间',
  `maintain_end`        DATE          DEFAULT NULL COMMENT '维护结束时间',
  `period`              VARCHAR(20)   DEFAULT '' COMMENT '期限',
  `task90d`             VARCHAR(5)    DEFAULT '否' COMMENT '维护90D是否完成',
  `task60d`             VARCHAR(5)    DEFAULT '否' COMMENT '维护60D是否完成',
  `task30d`             VARCHAR(5)    DEFAULT '否' COMMENT '维护30D是否完成',
  `task0d`              VARCHAR(5)    DEFAULT '否' COMMENT '维护0D是否完成',
  `current_status`      VARCHAR(2000) DEFAULT '' COMMENT '目前状态',
  `responsible`         VARCHAR(50)   DEFAULT '' COMMENT '负责人',
  `responsible_user_id` BIGINT        DEFAULT NULL COMMENT '负责人用户ID',
  `weekly_status`       VARCHAR(20)   DEFAULT '未更新' COMMENT '周报状态',
  `focus`               VARCHAR(20)   DEFAULT NULL COMMENT '关注标识',
  `is_signed`           VARCHAR(5)    DEFAULT '否' COMMENT '是否签署',
  `is_concluded`        VARCHAR(20)   DEFAULT '未办结' COMMENT '是否办结',
  `create_time`         DATETIME      DEFAULT CURRENT_TIMESTAMP,
  `update_time`         DATETIME      DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='合同管理';

-- 3. 合同异常（新签异常）
CREATE TABLE IF NOT EXISTS `crm_contract_anomaly` (
  `id`               BIGINT        NOT NULL AUTO_INCREMENT COMMENT '主键',
  `contract_id`      BIGINT        NOT NULL COMMENT '关联合同ID',
  `anomaly_category` VARCHAR(10)   DEFAULT '' COMMENT '异常类别(一类/二类/三类)',
  `anomaly_detail`   VARCHAR(200)  DEFAULT '' COMMENT '异常明细',
  `progress`         VARCHAR(2000) DEFAULT '' COMMENT '目前进度(下属填写)',
  `leader_note`      VARCHAR(2000) DEFAULT '' COMMENT '领导批注',
  `status`           VARCHAR(20)   DEFAULT '待提交' COMMENT '状态(待提交/已提交/已批注/已办结)',
  `create_time`      DATETIME      DEFAULT CURRENT_TIMESTAMP,
  `update_time`     DATETIME      DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  KEY `idx_contract_id` (`contract_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='新签异常';


-- ============================================================
-- 二、开票/回款模块
-- ============================================================

-- 4. 开票管理（含变更字段、应开票时间、合同信息、关注标识、responsible_user_id）
CREATE TABLE IF NOT EXISTS `crm_invoice` (
  `id`                     BIGINT        NOT NULL AUTO_INCREMENT COMMENT '主键',
  `customer_name`          VARCHAR(100)  NOT NULL COMMENT '客户名称',
  `payment_type`           VARCHAR(30)   DEFAULT '' COMMENT '款项类型（维护/项目补差/维修/折扣安/其他）',
  `payment_round`          VARCHAR(100)  DEFAULT '' COMMENT '回款笔次',
  `amount`                 DECIMAL(15,2) DEFAULT 0 COMMENT '金额',
  `invoice_amount`         DECIMAL(15,2) DEFAULT 0 COMMENT '开票金额',
  `invoiced`               VARCHAR(5)    DEFAULT '否' COMMENT '是否需要发票（是/否）',
  `invoice_date`           DATE          DEFAULT NULL COMMENT '开票日期',
  `responsible`            VARCHAR(50)   DEFAULT '' COMMENT '负责人',
  `responsible_user_id`    BIGINT        DEFAULT NULL COMMENT '负责人用户ID',
  `weekly_status`          VARCHAR(20)   DEFAULT '未更新' COMMENT '周报状态',
  `need_change`            VARCHAR(5)    DEFAULT '否' COMMENT '是否需要变更(是/否)',
  `expected_change_time`   DATE          DEFAULT NULL COMMENT '预计变更时间',
  `change_reason`          VARCHAR(2000) DEFAULT '' COMMENT '变更原因',
  `change_count`           INT           DEFAULT 0 COMMENT '本次变更次数',
  `cumulative_change_time` VARCHAR(50)   DEFAULT '' COMMENT '累积变更时间',
  `focus`                  VARCHAR(20)   DEFAULT NULL COMMENT '关注标识',
  `invoice_due_date`       DATE          DEFAULT NULL COMMENT '应开票时间',
  `contract_no`            VARCHAR(100)  DEFAULT '' COMMENT '合同编号',
  `contract_name`          VARCHAR(200)  DEFAULT '' COMMENT '合同名称',
  `contract_amount`        DECIMAL(15,2) DEFAULT 0 COMMENT '合同金额',
  `payment_condition`      VARCHAR(200)  DEFAULT '' COMMENT '支付条件',
  `first_invoice_time`     DATE          DEFAULT NULL COMMENT '第一次应开票时间',
  `remark`                 VARCHAR(500)  DEFAULT '' COMMENT '备注',
  `create_time`            DATETIME      DEFAULT CURRENT_TIMESTAMP,
  `update_time`            DATETIME      DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='开票管理';

-- 5. 开票异常
CREATE TABLE IF NOT EXISTS `crm_invoice_anomaly` (
  `id`               BIGINT        NOT NULL AUTO_INCREMENT,
  `invoice_id`       BIGINT        NOT NULL COMMENT '关联发票ID',
  `anomaly_category` VARCHAR(10)   DEFAULT '' COMMENT '异常类别(一类/二类)',
  `anomaly_detail`   VARCHAR(200)  DEFAULT '' COMMENT '异常明细',
  `progress`         VARCHAR(2000) DEFAULT '' COMMENT '目前进度',
  `leader_note`      VARCHAR(2000) DEFAULT '' COMMENT '领导批注',
  `status`           VARCHAR(20)   DEFAULT '待提交' COMMENT '状态(待提交/已提交/已批注/已办结)',
  `create_time`      DATETIME      DEFAULT CURRENT_TIMESTAMP,
  `update_time`      DATETIME      DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  KEY `idx_invoice_id` (`invoice_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='开票异常';

-- 6. 开票变更
CREATE TABLE IF NOT EXISTS `crm_invoice_change` (
  `id`                     BIGINT        NOT NULL AUTO_INCREMENT COMMENT '主键',
  `invoice_id`             BIGINT        DEFAULT NULL COMMENT '关联开票ID',
  `change_round`           VARCHAR(100)  DEFAULT '' COMMENT '变更笔次',
  `change_amount`          DECIMAL(15,2) DEFAULT 0 COMMENT '变更金额',
  `change_count`           INT           DEFAULT 0 COMMENT '变更次数',
  `first_invoice_time`     DATE          DEFAULT NULL COMMENT '第一次应开票时间',
  `current_time`           DATE          DEFAULT NULL COMMENT '当前系统时间',
  `changed_time`           DATE          DEFAULT NULL COMMENT '变更后时间',
  `cumulative_change_time` VARCHAR(100)  DEFAULT '' COMMENT '累计变更时间',
  `change_reason`          VARCHAR(500)  DEFAULT '' COMMENT '变更原因',
  `approval_time`          DATETIME      DEFAULT NULL COMMENT '审批时间',
  `approval_result`        VARCHAR(50)   DEFAULT '' COMMENT '审批结果',
  `status`                 VARCHAR(20)   DEFAULT '待审批' COMMENT '状态',
  `create_time`            DATETIME      DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `update_time`            DATETIME      DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (`id`),
  KEY `idx_invoice_id` (`invoice_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='开票变更';

-- 7. 回款管理（含变更字段、应回款时间、合同信息、开票时间、responsible_user_id）
CREATE TABLE IF NOT EXISTS `crm_payment` (
  `id`                     BIGINT        NOT NULL AUTO_INCREMENT COMMENT '主键',
  `customer_name`          VARCHAR(100)  NOT NULL COMMENT '客户名称',
  `payment_type`           VARCHAR(30)   DEFAULT '' COMMENT '款项类型（维护/项目补差/维修/折扣安/其他）',
  `payment_round`          VARCHAR(100)  DEFAULT '' COMMENT '回款笔次',
  `amount`                 DECIMAL(15,2) DEFAULT 0 COMMENT '金额',
  `paid_amount`            DECIMAL(15,2) DEFAULT 0 COMMENT '实际回款金额',
  `paid`                   VARCHAR(5)    DEFAULT '否' COMMENT '是否需要回款（是/否）',
  `payment_date`           DATE          DEFAULT NULL COMMENT '回款日期',
  `responsible`            VARCHAR(50)   DEFAULT '' COMMENT '负责人',
  `responsible_user_id`    BIGINT        DEFAULT NULL COMMENT '负责人用户ID',
  `weekly_status`          VARCHAR(20)   DEFAULT '未更新' COMMENT '周报状态',
  `need_change`            VARCHAR(5)    DEFAULT '否' COMMENT '是否需要变更(是/否)',
  `expected_change_time`   DATE          DEFAULT NULL COMMENT '预计变更时间',
  `change_reason`          VARCHAR(2000) DEFAULT '' COMMENT '变更原因',
  `change_count`           INT           DEFAULT 0 COMMENT '本次变更次数',
  `cumulative_change_time` VARCHAR(50)   DEFAULT '' COMMENT '累积变更时间',
  `focus`                  VARCHAR(20)   DEFAULT NULL COMMENT '关注标识',
  `payment_due_date`       DATE          DEFAULT NULL COMMENT '应回款时间',
  `contract_no`            VARCHAR(100)  DEFAULT '' COMMENT '合同编号',
  `contract_name`          VARCHAR(200)  DEFAULT '' COMMENT '合同名称',
  `contract_amount`        DECIMAL(15,2) DEFAULT 0 COMMENT '合同金额',
  `payment_condition`      VARCHAR(200)  DEFAULT '' COMMENT '支付条件',
  `invoice_time`           DATE          DEFAULT NULL COMMENT '开票时间',
  `first_payment_time`     DATE          DEFAULT NULL COMMENT '第一次应回款时间',
  `remark`                 VARCHAR(500)  DEFAULT '' COMMENT '备注',
  `create_time`            DATETIME      DEFAULT CURRENT_TIMESTAMP,
  `update_time`            DATETIME      DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='回款管理';

-- 8. 回款异常
CREATE TABLE IF NOT EXISTS `crm_payment_anomaly` (
  `id`               BIGINT        NOT NULL AUTO_INCREMENT,
  `payment_id`       BIGINT        NOT NULL COMMENT '关联回款ID',
  `anomaly_category` VARCHAR(10)   DEFAULT '' COMMENT '异常类别(一类/二类)',
  `anomaly_detail`   VARCHAR(200)  DEFAULT '' COMMENT '异常明细',
  `progress`         VARCHAR(2000) DEFAULT '' COMMENT '目前进度',
  `leader_note`      VARCHAR(2000) DEFAULT '' COMMENT '领导批注',
  `status`           VARCHAR(20)   DEFAULT '待提交' COMMENT '状态(待提交/已提交/已批注/已办结)',
  `create_time`      DATETIME      DEFAULT CURRENT_TIMESTAMP,
  `update_time`      DATETIME      DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  KEY `idx_payment_id` (`payment_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='回款异常';

-- 9. 回款变更
CREATE TABLE IF NOT EXISTS `crm_payment_change` (
  `id`                     BIGINT        NOT NULL AUTO_INCREMENT COMMENT '主键',
  `payment_id`             BIGINT        DEFAULT NULL COMMENT '关联回款ID',
  `change_round`           VARCHAR(100)  DEFAULT '' COMMENT '变更笔次',
  `change_amount`          DECIMAL(15,2) DEFAULT 0 COMMENT '变更金额',
  `change_count`           INT           DEFAULT 0 COMMENT '变更次数',
  `first_payment_time`     DATE          DEFAULT NULL COMMENT '第一次应回款时间',
  `current_time`           DATE          DEFAULT NULL COMMENT '当前系统时间',
  `changed_time`           DATE          DEFAULT NULL COMMENT '变更后时间',
  `cumulative_change_time` VARCHAR(100)  DEFAULT '' COMMENT '累计变更时间',
  `change_reason`          VARCHAR(500)  DEFAULT '' COMMENT '变更原因',
  `approval_time`          DATETIME      DEFAULT NULL COMMENT '审批时间',
  `approval_result`        VARCHAR(50)   DEFAULT '' COMMENT '审批结果',
  `status`                 VARCHAR(20)   DEFAULT '待审批' COMMENT '状态',
  `create_time`            DATETIME      DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `update_time`            DATETIME      DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (`id`),
  KEY `idx_payment_id` (`payment_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='回款变更';


-- ============================================================
-- 三、补丁与售后服务模块
-- ============================================================

-- 10. 补丁管理（与最新 CrmPatch.java + CrmPatchMapper.xml 对齐）
CREATE TABLE IF NOT EXISTS `crm_patch` (
  `id`                       BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
  `service_manager`          VARCHAR(50)  DEFAULT '' COMMENT '服务经理',
  `service_manager_user_id`  BIGINT       DEFAULT NULL COMMENT '服务经理用户ID',
  `customer_name`            VARCHAR(100) NOT NULL COMMENT '客户名称',
  `product_module`           VARCHAR(50)  DEFAULT '' COMMENT '产品模块',
  `version`                  VARCHAR(20)  DEFAULT '' COMMENT '版本（UPRR/UPS/NUPS/SUPS/SUPRR/其他）',
  `patch_version`            VARCHAR(50)  DEFAULT '' COMMENT '补丁版本号',
  `ops_patch_version`        VARCHAR(100) DEFAULT '' COMMENT '运维补丁版本号',
  `patch_notify_time`        DATETIME     DEFAULT NULL COMMENT '补丁通知时间',
  `patch_push_time`          DATETIME     DEFAULT NULL COMMENT '补丁推送时间',
  `receiver`                 VARCHAR(50)  DEFAULT '' COMMENT '接收人',
  `receiver_confirmed`       VARCHAR(5)   DEFAULT '否' COMMENT '接收人是否确认',
  `suggest_update_time`      DATETIME     DEFAULT NULL COMMENT '建议更新时间',
  `customer_update_time`     DATETIME     DEFAULT NULL COMMENT '客户实际更新时间',
  `updated`                  VARCHAR(5)   DEFAULT '否' COMMENT '是否已更新',
  `remark`                   VARCHAR(1000) DEFAULT '' COMMENT '备注',
  `create_time`              DATETIME     DEFAULT CURRENT_TIMESTAMP,
  `update_time`              DATETIME     DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='补丁管理';

-- 11. 补丁异常
CREATE TABLE IF NOT EXISTS `crm_patch_anomaly` (
  `id`               BIGINT       AUTO_INCREMENT PRIMARY KEY COMMENT '主键',
  `patch_id`         BIGINT       NOT NULL COMMENT '关联补丁ID',
  `anomaly_category` VARCHAR(20)  DEFAULT NULL COMMENT '异常类别(一级/二级)',
  `anomaly_detail`   VARCHAR(200) DEFAULT NULL COMMENT '异常明细',
  `progress`         TEXT         DEFAULT NULL COMMENT '目前进度(下属填写)',
  `leader_note`      TEXT         DEFAULT NULL COMMENT '领导批注',
  `status`           VARCHAR(20)  NOT NULL DEFAULT '待提交' COMMENT '状态(待提交/已提交/已批注/已办结)',
  `create_time`      DATETIME     DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `update_time`      DATETIME     DEFAULT NULL COMMENT '更新时间',
  INDEX `idx_patch_id` (`patch_id`),
  INDEX `idx_status` (`status`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='补丁异常表';

-- 12. 补丁推送任务
CREATE TABLE IF NOT EXISTS `crm_patch_task` (
  `id`                BIGINT       AUTO_INCREMENT PRIMARY KEY COMMENT '主键',
  `product_module`    VARCHAR(100) NOT NULL DEFAULT '' COMMENT '产品模块',
  `patch_version`     VARCHAR(100) NOT NULL DEFAULT '' COMMENT '补丁版本编号',
  `version`           VARCHAR(20)  NOT NULL DEFAULT '' COMMENT '版本(UPRR/UPS/NUPS/SUPS/SUPRR/其他)',
  `ops_patch_version` VARCHAR(100) DEFAULT '' COMMENT '运维补丁版本号',
  `status`            VARCHAR(20)  NOT NULL DEFAULT '已下发' COMMENT '状态(已下发/已完成)',
  `create_by`         VARCHAR(64)  DEFAULT '' COMMENT '创建人',
  `create_time`       DATETIME     DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `update_time`       DATETIME     DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  INDEX `idx_status` (`status`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='补丁推送任务';

-- 13. 补丁推送任务明细
CREATE TABLE IF NOT EXISTS `crm_patch_task_detail` (
  `id`                BIGINT       AUTO_INCREMENT PRIMARY KEY COMMENT '主键',
  `task_id`           BIGINT       NOT NULL COMMENT '关联任务ID',
  `service_manager`   VARCHAR(100) DEFAULT '' COMMENT '客服经理',
  `customer_name`     VARCHAR(200) DEFAULT '' COMMENT '客户名称',
  `product_module`    VARCHAR(100) DEFAULT '' COMMENT '产品模块',
  `version`           VARCHAR(20)  DEFAULT '' COMMENT '版本',
  `patch_version`     VARCHAR(100) DEFAULT '' COMMENT '补丁版本编号',
  `ops_patch_version` VARCHAR(100) DEFAULT '' COMMENT '运维补丁版本号',
  `status`            VARCHAR(20)  NOT NULL DEFAULT '待确认' COMMENT '状态(待确认/已确认)',
  `confirm_time`      DATETIME     DEFAULT NULL COMMENT '确认时间',
  `create_time`       DATETIME     DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `update_time`       DATETIME     DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  INDEX `idx_task_id` (`task_id`),
  INDEX `idx_service_manager` (`service_manager`),
  INDEX `idx_status` (`status`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='补丁推送任务明细';

-- 14. 售后问题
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


-- ============================================================
-- 四、客户服务模块（已合并 20260413/20260415 迁移：去 training_freq + 新增 visit_email_feedback_time/remaining_issues）
-- ============================================================

-- 15. 客户服务要求（注：已删除 training_freq 字段）
CREATE TABLE IF NOT EXISTS `crm_customer_service` (
  `id`                        BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
  `responsible`               VARCHAR(50)  DEFAULT '' COMMENT '客户经理',
  `responsible_user_id`       BIGINT       DEFAULT NULL COMMENT '负责人用户ID',
  `customer_name`             VARCHAR(100) NOT NULL DEFAULT '' COMMENT '客户名称',
  `customer_grade`            VARCHAR(20)  DEFAULT '' COMMENT '客户分级',
  `visit_freq`                INT          DEFAULT 0 COMMENT '回访频率',
  `visit_done_count`          INT          DEFAULT 0 COMMENT '回访已完成次数',
  `inspection_freq`           INT          DEFAULT 0 COMMENT '巡检频率',
  `inspection_done_count`     INT          DEFAULT 0 COMMENT '巡检已完成次数',
  `issue_tracking_freq`       INT          DEFAULT 0 COMMENT '问题追踪记录表频率',
  `issue_tracking_done_count` INT          DEFAULT 0 COMMENT '问题追踪记录表已完成次数',
  `service_report_freq`       INT          DEFAULT 0 COMMENT '服务报告频率',
  `service_report_done_count` INT          DEFAULT 0 COMMENT '服务报告已完成次数',
  `service_year`              INT          DEFAULT NULL COMMENT '服务年份',
  `remark`                    VARCHAR(500) DEFAULT '' COMMENT '备注',
  `create_time`               DATETIME     DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `update_time`               DATETIME     DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (`id`),
  KEY `idx_customer_name` (`customer_name`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='客户服务要求';

-- 16. 客户服务异常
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

-- 17. 客户服务已完成（含 visit_email_feedback_time 和 remaining_issues 字段）
CREATE TABLE IF NOT EXISTS `crm_customer_service_done` (
  `id`                        BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
  `responsible`               VARCHAR(50)  DEFAULT '' COMMENT '客户经理',
  `responsible_user_id`       BIGINT       DEFAULT NULL COMMENT '负责人用户ID',
  `customer_name`             VARCHAR(100) NOT NULL DEFAULT '' COMMENT '客户名称',
  `service_type`              VARCHAR(50)  DEFAULT '' COMMENT '服务类型',
  `completion_method`         VARCHAR(100) DEFAULT '' COMMENT '完成方式',
  `completion_time`           DATE         DEFAULT NULL COMMENT '完成时间',
  `contact`                   VARCHAR(100) DEFAULT '' COMMENT '客户对接人',
  `visit_email_feedback_time` DATE         DEFAULT NULL COMMENT '回访邮件反馈时间',
  `remaining_issues`          VARCHAR(1000) DEFAULT NULL COMMENT '遗留事项',
  `create_time`               DATETIME     DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `update_time`               DATETIME     DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (`id`),
  KEY `idx_customer_name` (`customer_name`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='客户服务已完成';


-- ============================================================
-- 五、回访/巡检/其他服务模块
-- ============================================================

-- 18. 回访管理（含 responsible_user_id）
CREATE TABLE IF NOT EXISTS `crm_visit` (
  `id`                  BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
  `customer_name`       VARCHAR(100) NOT NULL COMMENT '客户名称',
  `city`                VARCHAR(50)  DEFAULT '' COMMENT '客户城市',
  `frequency`           VARCHAR(20)  DEFAULT '' COMMENT '回访频率（月/季度/半年/年）',
  `visit_time1`         DATE         DEFAULT NULL COMMENT '第一次回访时间',
  `visit_time2`         DATE         DEFAULT NULL COMMENT '第二次回访时间',
  `visit_time3`         DATE         DEFAULT NULL COMMENT '第三次回访时间',
  `visit_time4`         DATE         DEFAULT NULL COMMENT '第四次回访时间',
  `responsible`         VARCHAR(50)  DEFAULT '' COMMENT '责任人',
  `responsible_user_id` BIGINT       DEFAULT NULL COMMENT '负责人用户ID',
  `weekly_status`       VARCHAR(20)  DEFAULT '未更新' COMMENT '周报状态',
  `create_time`         DATETIME     DEFAULT CURRENT_TIMESTAMP,
  `update_time`         DATETIME     DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='回访管理';

-- 19. 走访巡检（含 responsible_user_id）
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
  `responsible_user_id` BIGINT       DEFAULT NULL COMMENT '负责人用户ID',
  `weekly_status`       VARCHAR(20)  DEFAULT '未更新' COMMENT '周报状态',
  `create_time`         DATETIME     DEFAULT CURRENT_TIMESTAMP,
  `update_time`         DATETIME     DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='走访巡检';

-- 20. 其他服务（含 responsible_user_id）
CREATE TABLE IF NOT EXISTS `crm_other_service` (
  `id`                  BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
  `customer_name`       VARCHAR(100) NOT NULL COMMENT '客户名称',
  `city`                VARCHAR(50)  DEFAULT '' COMMENT '客户城市',
  `service_type`        VARCHAR(50)  DEFAULT '' COMMENT '服务类型（产品满意度/追踪回访记录/问卷调查）',
  `method`              VARCHAR(20)  DEFAULT '' COMMENT '应用方式（线下/远程）',
  `contract_date`       DATE         DEFAULT NULL COMMENT '合同时间',
  `contact`             VARCHAR(50)  DEFAULT '' COMMENT '客户接待',
  `responsible`         VARCHAR(50)  DEFAULT '' COMMENT '负责人',
  `responsible_user_id` BIGINT       DEFAULT NULL COMMENT '负责人用户ID',
  `weekly_status`       VARCHAR(20)  DEFAULT '未更新' COMMENT '周报状态',
  `create_time`         DATETIME     DEFAULT CURRENT_TIMESTAMP,
  `update_time`         DATETIME     DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='其他服务';


-- ============================================================
-- 六、任务汇总模块
-- ============================================================

-- 21. 周报更新日志
CREATE TABLE IF NOT EXISTS `crm_weekly_update_log` (
  `id`           BIGINT       AUTO_INCREMENT PRIMARY KEY,
  `user_id`      BIGINT       NOT NULL COMMENT '操作用户ID',
  `user_name`    VARCHAR(100) NOT NULL COMMENT '用户姓名(冗余)',
  `module_type`  VARCHAR(30)  NOT NULL COMMENT '模块类型',
  `week_key`     VARCHAR(10)  NOT NULL COMMENT '周标识 yyyy-Wnn',
  `record_count` INT          DEFAULT 0 COMMENT '本次更新涉及记录数',
  `has_change`   TINYINT(1)   DEFAULT 0 COMMENT '是否有数据变化(0无/1有)',
  `update_time`  DATETIME     DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '最后更新时间',
  `create_time`  DATETIME     DEFAULT CURRENT_TIMESTAMP,
  UNIQUE KEY `uk_user_module_week` (`user_id`, `module_type`, `week_key`),
  KEY `idx_week_key` (`week_key`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='周报更新日志';

-- 22. 周报汇总快照
CREATE TABLE IF NOT EXISTS `crm_weekly_snapshot` (
  `id`           BIGINT       AUTO_INCREMENT PRIMARY KEY,
  `week_key`     VARCHAR(10)  NOT NULL COMMENT '周标识',
  `creator_id`   BIGINT       NOT NULL COMMENT '汇总人用户ID',
  `creator_name` VARCHAR(100) NOT NULL COMMENT '汇总人姓名',
  `dept_id`      BIGINT       DEFAULT NULL COMMENT '部门ID',
  `status`       VARCHAR(20)  DEFAULT NULL COMMENT '状态(已汇总/已提交/已接收)',
  `submit_to_id` BIGINT       DEFAULT NULL COMMENT '提交给谁(上级用户ID)',
  `submit_time`  DATETIME     DEFAULT NULL COMMENT '提交时间',
  `file_path`    VARCHAR(500) DEFAULT '' COMMENT '生成的Excel文件路径',
  `summary_json` TEXT         COMMENT '汇总统计数据JSON',
  `create_time`  DATETIME     DEFAULT CURRENT_TIMESTAMP,
  `update_time`  DATETIME     DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  KEY `idx_week_key` (`week_key`),
  KEY `idx_creator` (`creator_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='周报汇总快照';

-- 23. 周数据趋势
CREATE TABLE IF NOT EXISTS `crm_weekly_trend` (
  `id`            BIGINT      AUTO_INCREMENT PRIMARY KEY,
  `week_key`      VARCHAR(10) NOT NULL COMMENT '周标识',
  `module_type`   VARCHAR(30) NOT NULL COMMENT '模块类型',
  `total_count`   INT         DEFAULT 0 COMMENT '总记录数',
  `new_count`     INT         DEFAULT 0 COMMENT '本周新增数',
  `changed_count` INT         DEFAULT 0 COMMENT '本周变更数',
  `create_time`   DATETIME    DEFAULT CURRENT_TIMESTAMP,
  UNIQUE KEY `uk_week_module` (`week_key`, `module_type`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='周数据趋势统计';

-- 24. 已完成上传记录
CREATE TABLE IF NOT EXISTS `crm_completed_upload` (
  `id`            BIGINT       AUTO_INCREMENT PRIMARY KEY,
  `uploader_id`   BIGINT       NOT NULL COMMENT '上传者用户ID',
  `uploader_name` VARCHAR(100) NOT NULL COMMENT '上传者姓名',
  `dept_id`       BIGINT       DEFAULT NULL COMMENT '部门ID',
  `batch_no`      VARCHAR(50)  NOT NULL COMMENT '批次号(UUID)',
  `file_name`     VARCHAR(200) DEFAULT '' COMMENT '原始文件名',
  `status`        VARCHAR(20)  DEFAULT NULL COMMENT '状态(已上传/已汇总)',
  `create_time`   DATETIME     DEFAULT CURRENT_TIMESTAMP,
  `update_time`   DATETIME     DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  KEY `idx_uploader` (`uploader_id`),
  KEY `idx_batch` (`batch_no`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='已完成数据上传记录';

-- 25. 已完成数据明细
CREATE TABLE IF NOT EXISTS `crm_completed_data` (
  `id`          BIGINT       AUTO_INCREMENT PRIMARY KEY,
  `upload_id`   BIGINT       NOT NULL COMMENT '关联上传记录ID',
  `batch_no`    VARCHAR(50)  NOT NULL COMMENT '批次号',
  `sheet_type`  VARCHAR(30)  NOT NULL COMMENT '表类型',
  `row_index`   INT          NOT NULL COMMENT '行号(从1开始)',
  `data_json`   JSON         NOT NULL COMMENT '行数据JSON',
  `responsible` VARCHAR(100) DEFAULT '' COMMENT '客服专员(冗余,供筛选)',
  `create_time` DATETIME     DEFAULT CURRENT_TIMESTAMP,
  KEY `idx_upload_id` (`upload_id`),
  KEY `idx_batch_sheet` (`batch_no`, `sheet_type`),
  KEY `idx_responsible` (`responsible`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='已完成数据明细';

-- 26. 透视表配置保存
CREATE TABLE IF NOT EXISTS `crm_pivot_config` (
  `id`          BIGINT       AUTO_INCREMENT PRIMARY KEY,
  `user_id`     BIGINT       NOT NULL COMMENT '用户ID',
  `page_type`   VARCHAR(30)  NOT NULL COMMENT '页面类型',
  `module_type` VARCHAR(30)  NOT NULL COMMENT '模块/sheet类型',
  `config_json` JSON         NOT NULL COMMENT '配置JSON',
  `create_time` DATETIME     DEFAULT CURRENT_TIMESTAMP,
  `update_time` DATETIME     DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  UNIQUE KEY `uk_user_page_module` (`user_id`, `page_type`, `module_type`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='透视表配置';
