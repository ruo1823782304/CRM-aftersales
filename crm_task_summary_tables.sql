-- ============================================================
-- 任务汇总功能 - 数据库建表脚本
-- ============================================================

-- 1. 周报更新日志：跟踪每人每模块每周的更新情况
CREATE TABLE IF NOT EXISTS `crm_weekly_update_log` (
  `id`            BIGINT AUTO_INCREMENT PRIMARY KEY,
  `user_id`       BIGINT NOT NULL COMMENT '操作用户ID',
  `user_name`     VARCHAR(100) NOT NULL COMMENT '用户姓名(冗余)',
  `module_type`   VARCHAR(30) NOT NULL COMMENT '模块类型: contract/invoice/payment/issue/patch/customer_service',
  `week_key`      VARCHAR(10) NOT NULL COMMENT '周标识 yyyy-Wnn',
  `record_count`  INT DEFAULT 0 COMMENT '本次更新涉及记录数',
  `has_change`    TINYINT(1) DEFAULT 0 COMMENT '是否有数据变化(0无/1有)',
  `update_time`   DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '最后更新时间',
  `create_time`   DATETIME DEFAULT CURRENT_TIMESTAMP,
  UNIQUE KEY `uk_user_module_week` (`user_id`, `module_type`, `week_key`),
  KEY `idx_week_key` (`week_key`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='周报更新日志';

-- 2. 周报汇总快照：组长点击"汇总"后保存的快照
CREATE TABLE IF NOT EXISTS `crm_weekly_snapshot` (
  `id`            BIGINT AUTO_INCREMENT PRIMARY KEY,
  `week_key`      VARCHAR(10) NOT NULL COMMENT '周标识',
  `creator_id`    BIGINT NOT NULL COMMENT '汇总人用户ID',
  `creator_name`  VARCHAR(100) NOT NULL COMMENT '汇总人姓名',
  `dept_id`       BIGINT DEFAULT NULL COMMENT '部门ID',
  `status`        VARCHAR(20) DEFAULT NULL COMMENT '状态(已汇总/已提交/已接收)',
  `submit_to_id`  BIGINT DEFAULT NULL COMMENT '提交给谁(上级用户ID)',
  `submit_time`   DATETIME DEFAULT NULL COMMENT '提交时间',
  `file_path`     VARCHAR(500) DEFAULT '' COMMENT '生成的Excel文件路径',
  `summary_json`  TEXT COMMENT '汇总统计数据JSON',
  `create_time`   DATETIME DEFAULT CURRENT_TIMESTAMP,
  `update_time`   DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  KEY `idx_week_key` (`week_key`),
  KEY `idx_creator` (`creator_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='周报汇总快照';

-- 3. 周数据趋势：定时任务每周快照各模块数据量
CREATE TABLE IF NOT EXISTS `crm_weekly_trend` (
  `id`            BIGINT AUTO_INCREMENT PRIMARY KEY,
  `week_key`      VARCHAR(10) NOT NULL COMMENT '周标识',
  `module_type`   VARCHAR(30) NOT NULL COMMENT '模块类型',
  `total_count`   INT DEFAULT 0 COMMENT '总记录数',
  `new_count`     INT DEFAULT 0 COMMENT '本周新增数',
  `changed_count` INT DEFAULT 0 COMMENT '本周变更数',
  `create_time`   DATETIME DEFAULT CURRENT_TIMESTAMP,
  UNIQUE KEY `uk_week_module` (`week_key`, `module_type`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='周数据趋势统计';

-- 4. 已完成上传记录
CREATE TABLE IF NOT EXISTS `crm_completed_upload` (
  `id`            BIGINT AUTO_INCREMENT PRIMARY KEY,
  `uploader_id`   BIGINT NOT NULL COMMENT '上传者用户ID',
  `uploader_name` VARCHAR(100) NOT NULL COMMENT '上传者姓名',
  `dept_id`       BIGINT DEFAULT NULL COMMENT '部门ID',
  `batch_no`      VARCHAR(50) NOT NULL COMMENT '批次号(UUID)',
  `file_name`     VARCHAR(200) DEFAULT '' COMMENT '原始文件名',
  `status`        VARCHAR(20) DEFAULT NULL COMMENT '状态(已上传/已汇总)',
  `create_time`   DATETIME DEFAULT CURRENT_TIMESTAMP,
  `update_time`   DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  KEY `idx_uploader` (`uploader_id`),
  KEY `idx_batch` (`batch_no`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='已完成数据上传记录';

-- 5. 已完成数据明细（JSON行存储）
CREATE TABLE IF NOT EXISTS `crm_completed_data` (
  `id`            BIGINT AUTO_INCREMENT PRIMARY KEY,
  `upload_id`     BIGINT NOT NULL COMMENT '关联上传记录ID',
  `batch_no`      VARCHAR(50) NOT NULL COMMENT '批次号',
  `sheet_type`    VARCHAR(30) NOT NULL COMMENT '表类型: xinqian_standard/xinqian_product/xinqian_work_order/xinqian_commerce/kaipiao/huikuan',
  `row_index`     INT NOT NULL COMMENT '行号(从1开始)',
  `data_json`     JSON NOT NULL COMMENT '行数据JSON',
  `responsible`   VARCHAR(100) DEFAULT '' COMMENT '客服专员(冗余,供筛选)',
  `create_time`   DATETIME DEFAULT CURRENT_TIMESTAMP,
  KEY `idx_upload_id` (`upload_id`),
  KEY `idx_batch_sheet` (`batch_no`, `sheet_type`),
  KEY `idx_responsible` (`responsible`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='已完成数据明细';

-- 6. 透视表配置保存
CREATE TABLE IF NOT EXISTS `crm_pivot_config` (
  `id`            BIGINT AUTO_INCREMENT PRIMARY KEY,
  `user_id`       BIGINT NOT NULL COMMENT '用户ID',
  `page_type`     VARCHAR(30) NOT NULL COMMENT '页面类型: weekly_analysis/completed_analysis',
  `module_type`   VARCHAR(30) NOT NULL COMMENT '模块/sheet类型',
  `config_json`   JSON NOT NULL COMMENT '配置JSON',
  `create_time`   DATETIME DEFAULT CURRENT_TIMESTAMP,
  `update_time`   DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  UNIQUE KEY `uk_user_page_module` (`user_id`, `page_type`, `module_type`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='透视表配置';
