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


-- ------------------------------------------------------------
-- CRM 业务表「加列」幂等补丁
--   原因：CREATE TABLE IF NOT EXISTS 不会修改已存在的表，
--   既有部署库不会因下方 CREATE TABLE 的新列而自动补列。
--   故对「给既有表新增的列」用 information_schema 判断后再 ALTER，
--   保证：新装库（表未创建时跳过，后续 CREATE TABLE 已含该列）；旧库补列。不删旧列、不 DROP 表。
-- ------------------------------------------------------------

SET @crm_contract_exists := (SELECT COUNT(*) FROM information_schema.TABLES
                             WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'crm_contract');
SET @crm_patch_exists := (SELECT COUNT(*) FROM information_schema.TABLES
                          WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'crm_patch');
SET @crm_patch_anomaly_exists := (SELECT COUNT(*) FROM information_schema.TABLES
                                  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'crm_patch_anomaly');
SET @crm_weekly_update_log_exists := (SELECT COUNT(*) FROM information_schema.TABLES
                                      WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'crm_weekly_update_log');
SET @crm_weekly_snapshot_exists := (SELECT COUNT(*) FROM information_schema.TABLES
                                    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'crm_weekly_snapshot');
SET @crm_patch_task_detail_exists := (SELECT COUNT(*) FROM information_schema.TABLES
                                      WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'crm_patch_task_detail');
SET @crm_patch_task_exists := (SELECT COUNT(*) FROM information_schema.TABLES
                               WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'crm_patch_task');
SET @crm_forecast_data_exists := (SELECT COUNT(*) FROM information_schema.TABLES
                                  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'crm_forecast_data');
SET @crm_customer_service_done_exists := (SELECT COUNT(*) FROM information_schema.TABLES
                                          WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'crm_customer_service_done');

-- crm_customer_service_done 关注标识持久化：非周五保留用户值，每周五按完成日期刷新
SET @col_exists := (SELECT COUNT(*) FROM information_schema.COLUMNS
                    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'crm_customer_service_done' AND COLUMN_NAME = 'focus');
SET @ddl := IF(@crm_customer_service_done_exists > 0 AND @col_exists = 0,
    'ALTER TABLE crm_customer_service_done ADD COLUMN focus VARCHAR(20) DEFAULT '''' COMMENT ''关注标识(非周五保留用户值，每周五按完成日期刷新)'' AFTER id',
    'SELECT ''crm_customer_service_done.focus already exists'' AS msg');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- crm_weekly_snapshot 完整周报快照可能包含各模块原始数据，TEXT 容量不足，安全扩为 LONGTEXT
SET @summary_json_type := (SELECT DATA_TYPE FROM information_schema.COLUMNS
                           WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'crm_weekly_snapshot' AND COLUMN_NAME = 'summary_json');
SET @ddl := IF(@crm_weekly_snapshot_exists > 0 AND COALESCE(@summary_json_type, '') <> 'longtext',
    'ALTER TABLE crm_weekly_snapshot MODIFY COLUMN summary_json LONGTEXT COMMENT ''完整周报快照JSON''',
    'SELECT ''crm_weekly_snapshot.summary_json already LONGTEXT'' AS msg');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- crm_contract 新增「是否能正常签署」列
SET @col_exists := (SELECT COUNT(*) FROM information_schema.COLUMNS
                    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'crm_contract' AND COLUMN_NAME = 'can_sign');
SET @ddl := IF(@crm_contract_exists > 0 AND @col_exists = 0,
    'ALTER TABLE crm_contract ADD COLUMN can_sign VARCHAR(5) DEFAULT ''是'' COMMENT ''是否能正常签署'' AFTER focus',
    'SELECT ''crm_contract.can_sign already exists'' AS msg');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- crm_contract 模块C 新增列：特殊异常确认(C-1)、预售(C-3)、签署金额变更原因结构化(C-7)
SET @col_exists := (SELECT COUNT(*) FROM information_schema.COLUMNS
                    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'crm_contract' AND COLUMN_NAME = 'special_anomaly_confirm');
SET @ddl := IF(@crm_contract_exists > 0 AND @col_exists = 0,
    'ALTER TABLE crm_contract ADD COLUMN special_anomaly_confirm VARCHAR(20) DEFAULT ''无需确认'' COMMENT ''特殊异常确认(无需确认/已确认)'' AFTER can_sign',
    'SELECT ''crm_contract.special_anomaly_confirm already exists'' AS msg');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @col_exists := (SELECT COUNT(*) FROM information_schema.COLUMNS
                    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'crm_contract' AND COLUMN_NAME = 'presale_signed');
SET @ddl := IF(@crm_contract_exists > 0 AND @col_exists = 0,
    'ALTER TABLE crm_contract ADD COLUMN presale_signed VARCHAR(5) DEFAULT '''' COMMENT ''是否签署预售(是/否)'' AFTER special_anomaly_confirm',
    'SELECT 1'); PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @col_exists := (SELECT COUNT(*) FROM information_schema.COLUMNS
                    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'crm_contract' AND COLUMN_NAME = 'presale_expire_date');
SET @ddl := IF(@crm_contract_exists > 0 AND @col_exists = 0,
    'ALTER TABLE crm_contract ADD COLUMN presale_expire_date DATE DEFAULT NULL COMMENT ''预售到期时间'' AFTER presale_signed',
    'SELECT 1'); PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @col_exists := (SELECT COUNT(*) FROM information_schema.COLUMNS
                    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'crm_contract' AND COLUMN_NAME = 'amount_change_direction');
SET @ddl := IF(@crm_contract_exists > 0 AND @col_exists = 0,
    'ALTER TABLE crm_contract ADD COLUMN amount_change_direction VARCHAR(10) DEFAULT '''' COMMENT ''签署金额变更方向(增加/减少/相等)'' AFTER presale_expire_date',
    'SELECT 1'); PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @col_exists := (SELECT COUNT(*) FROM information_schema.COLUMNS
                    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'crm_contract' AND COLUMN_NAME = 'amount_change_reason');
SET @ddl := IF(@crm_contract_exists > 0 AND @col_exists = 0,
    'ALTER TABLE crm_contract ADD COLUMN amount_change_reason VARCHAR(500) DEFAULT '''' COMMENT ''签署金额变更原因'' AFTER amount_change_direction',
    'SELECT 1'); PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- crm_patch 补齐现行 mapper/domain 所需、但旧表结构缺失的列
-- （旧表 crm_tables.sql 用的是 delivery_*/completed/responsible/... 等列名）
SET @col_exists := (SELECT COUNT(*) FROM information_schema.COLUMNS
                    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'crm_patch' AND COLUMN_NAME = 'service_manager');
SET @ddl := IF(@crm_patch_exists > 0 AND @col_exists = 0,
    'ALTER TABLE crm_patch ADD COLUMN service_manager VARCHAR(50) DEFAULT '''' COMMENT ''服务经理''',
    'SELECT 1'); PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- crm_forecast_data 预测导入主键与责任人部门冗余列
SET @col_exists := (SELECT COUNT(*) FROM information_schema.COLUMNS
                    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'crm_forecast_data' AND COLUMN_NAME = 'business_key');
SET @ddl := IF(@crm_forecast_data_exists > 0 AND @col_exists = 0,
    'ALTER TABLE crm_forecast_data ADD COLUMN business_key VARCHAR(500) DEFAULT '''' COMMENT ''业务主键(导入去重/覆盖用)'' AFTER complete_status',
    'SELECT 1'); PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @col_exists := (SELECT COUNT(*) FROM information_schema.COLUMNS
                    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'crm_forecast_data' AND COLUMN_NAME = 'responsible_user_id');
SET @ddl := IF(@crm_forecast_data_exists > 0 AND @col_exists = 0,
    'ALTER TABLE crm_forecast_data ADD COLUMN responsible_user_id BIGINT DEFAULT NULL COMMENT ''责任人用户ID(冗余)'' AFTER responsible',
    'SELECT 1'); PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @col_exists := (SELECT COUNT(*) FROM information_schema.COLUMNS
                    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'crm_forecast_data' AND COLUMN_NAME = 'responsible_dept_id');
SET @ddl := IF(@crm_forecast_data_exists > 0 AND @col_exists = 0,
    'ALTER TABLE crm_forecast_data ADD COLUMN responsible_dept_id BIGINT DEFAULT NULL COMMENT ''责任人部门ID(冗余)'' AFTER responsible_user_id',
    'SELECT 1'); PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @col_exists := (SELECT COUNT(*) FROM information_schema.COLUMNS
                    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'crm_patch' AND COLUMN_NAME = 'service_manager_user_id');
SET @ddl := IF(@crm_patch_exists > 0 AND @col_exists = 0,
    'ALTER TABLE crm_patch ADD COLUMN service_manager_user_id BIGINT DEFAULT NULL COMMENT ''服务经理用户ID''',
    'SELECT 1'); PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @col_exists := (SELECT COUNT(*) FROM information_schema.COLUMNS
                    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'crm_patch' AND COLUMN_NAME = 'ops_patch_version');
SET @ddl := IF(@crm_patch_exists > 0 AND @col_exists = 0,
    'ALTER TABLE crm_patch ADD COLUMN ops_patch_version VARCHAR(100) DEFAULT '''' COMMENT ''运维补丁版本号''',
    'SELECT 1'); PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @col_exists := (SELECT COUNT(*) FROM information_schema.COLUMNS
                    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'crm_patch' AND COLUMN_NAME = 'patch_notify_time');
SET @ddl := IF(@crm_patch_exists > 0 AND @col_exists = 0,
    'ALTER TABLE crm_patch ADD COLUMN patch_notify_time DATETIME DEFAULT NULL COMMENT ''补丁通知时间''',
    'SELECT 1'); PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @col_exists := (SELECT COUNT(*) FROM information_schema.COLUMNS
                    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'crm_patch' AND COLUMN_NAME = 'patch_push_time');
SET @ddl := IF(@crm_patch_exists > 0 AND @col_exists = 0,
    'ALTER TABLE crm_patch ADD COLUMN patch_push_time DATETIME DEFAULT NULL COMMENT ''补丁推送时间''',
    'SELECT 1'); PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @col_exists := (SELECT COUNT(*) FROM information_schema.COLUMNS
                    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'crm_patch' AND COLUMN_NAME = 'receiver_confirmed');
SET @ddl := IF(@crm_patch_exists > 0 AND @col_exists = 0,
    'ALTER TABLE crm_patch ADD COLUMN receiver_confirmed VARCHAR(5) DEFAULT ''否'' COMMENT ''接收人是否确认''',
    'SELECT 1'); PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @col_exists := (SELECT COUNT(*) FROM information_schema.COLUMNS
                    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'crm_patch' AND COLUMN_NAME = 'suggest_update_time');
SET @ddl := IF(@crm_patch_exists > 0 AND @col_exists = 0,
    'ALTER TABLE crm_patch ADD COLUMN suggest_update_time DATETIME DEFAULT NULL COMMENT ''建议更新时间''',
    'SELECT 1'); PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @col_exists := (SELECT COUNT(*) FROM information_schema.COLUMNS
                    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'crm_patch' AND COLUMN_NAME = 'customer_update_time');
SET @ddl := IF(@crm_patch_exists > 0 AND @col_exists = 0,
    'ALTER TABLE crm_patch ADD COLUMN customer_update_time DATETIME DEFAULT NULL COMMENT ''客户实际更新时间''',
    'SELECT 1'); PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @col_exists := (SELECT COUNT(*) FROM information_schema.COLUMNS
                    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'crm_patch' AND COLUMN_NAME = 'updated');
SET @ddl := IF(@crm_patch_exists > 0 AND @col_exists = 0,
    'ALTER TABLE crm_patch ADD COLUMN updated VARCHAR(5) DEFAULT ''否'' COMMENT ''是否已更新''',
    'SELECT 1'); PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @col_exists := (SELECT COUNT(*) FROM information_schema.COLUMNS
                    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'crm_patch' AND COLUMN_NAME = 'remark');
SET @ddl := IF(@crm_patch_exists > 0 AND @col_exists = 0,
    'ALTER TABLE crm_patch ADD COLUMN remark VARCHAR(1000) DEFAULT '''' COMMENT ''备注''',
    'SELECT 1'); PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- crm_patch_task_detail 补齐现行 mapper 所需、但旧表结构缺失的列
-- （旧库该表建于补丁下发明细加列之前，缺 version/ops_patch_version/suggest_update_time，
--   导致 selectDetailsByServiceManager 与 selectUnifiedMyTasks 的 UNION 报 Unknown column）
SET @col_exists := (SELECT COUNT(*) FROM information_schema.COLUMNS
                    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'crm_patch_task_detail' AND COLUMN_NAME = 'version');
SET @ddl := IF(@crm_patch_task_detail_exists > 0 AND @col_exists = 0,
    'ALTER TABLE crm_patch_task_detail ADD COLUMN version VARCHAR(20) DEFAULT '''' COMMENT ''版本'' AFTER product_module',
    'SELECT 1'); PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @col_exists := (SELECT COUNT(*) FROM information_schema.COLUMNS
                    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'crm_patch_task_detail' AND COLUMN_NAME = 'ops_patch_version');
SET @ddl := IF(@crm_patch_task_detail_exists > 0 AND @col_exists = 0,
    'ALTER TABLE crm_patch_task_detail ADD COLUMN ops_patch_version VARCHAR(100) DEFAULT '''' COMMENT ''运维补丁版本号'' AFTER patch_version',
    'SELECT 1'); PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @col_exists := (SELECT COUNT(*) FROM information_schema.COLUMNS
                    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'crm_patch_task_detail' AND COLUMN_NAME = 'suggest_update_time');
SET @ddl := IF(@crm_patch_task_detail_exists > 0 AND @col_exists = 0,
    'ALTER TABLE crm_patch_task_detail ADD COLUMN suggest_update_time DATETIME DEFAULT NULL COMMENT ''建议更新时间'' AFTER ops_patch_version',
    'SELECT 1'); PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- 补丁代办改为未下发/已下发/废弃，并记录废弃原因
SET @col_exists := (SELECT COUNT(*) FROM information_schema.COLUMNS
                    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'crm_patch_task_detail' AND COLUMN_NAME = 'discard_reason');
SET @ddl := IF(@crm_patch_task_detail_exists > 0 AND @col_exists = 0,
    'ALTER TABLE crm_patch_task_detail ADD COLUMN discard_reason VARCHAR(500) DEFAULT '''' COMMENT ''废弃原因'' AFTER confirm_time',
    'SELECT 1'); PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- 补丁任务按客户机构类型多选匹配，保存创建任务时的匹配条件
SET @col_exists := (SELECT COUNT(*) FROM information_schema.COLUMNS
                    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'crm_patch_task' AND COLUMN_NAME = 'customer_type_list');
SET @ddl := IF(@crm_patch_task_exists > 0 AND @col_exists = 0,
    'ALTER TABLE crm_patch_task ADD COLUMN customer_type_list VARCHAR(1000) NOT NULL DEFAULT '''' COMMENT ''客户机构类型列表(逗号分隔)'' AFTER suggest_update_time',
    'SELECT 1'); PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- 补丁任务版本改为多选条件，沿用 version 列以逗号分隔保存
SET @ddl := IF(@crm_patch_task_exists > 0,
    'ALTER TABLE crm_patch_task MODIFY COLUMN version VARCHAR(1000) NOT NULL DEFAULT '''' COMMENT ''版本列表(逗号分隔)''',
    'SELECT 1'); PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @ddl := IF(@crm_patch_task_exists > 0,
    'ALTER TABLE crm_patch_task MODIFY COLUMN status VARCHAR(20) NOT NULL DEFAULT ''未下发'' COMMENT ''状态(未下发/已下发)''',
    'SELECT 1'); PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;
SET @ddl := IF(@crm_patch_task_detail_exists > 0,
    'ALTER TABLE crm_patch_task_detail MODIFY COLUMN status VARCHAR(20) NOT NULL DEFAULT ''未下发'' COMMENT ''状态(未下发/已下发/废弃)'', MODIFY COLUMN confirm_time DATETIME DEFAULT NULL COMMENT ''下发时间''',
    'SELECT 1'); PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;
SET @ddl := IF(@crm_patch_task_detail_exists > 0,
    'UPDATE crm_patch_task_detail SET status = CASE WHEN status = ''待确认'' THEN ''未下发'' WHEN status = ''已确认'' THEN ''已下发'' ELSE status END WHERE status IN (''待确认'', ''已确认'')',
    'SELECT 1'); PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;
SET @ddl := IF(@crm_patch_task_exists > 0 AND @crm_patch_task_detail_exists > 0,
    'UPDATE crm_patch_task t SET t.status = CASE WHEN EXISTS (SELECT 1 FROM crm_patch_task_detail d WHERE d.task_id = t.id AND d.status = ''未下发'') OR NOT EXISTS (SELECT 1 FROM crm_patch_task_detail d WHERE d.task_id = t.id AND d.status = ''已下发'') THEN ''未下发'' ELSE ''已下发'' END',
    'SELECT 1'); PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- crm_weekly_update_log 补齐「显式提交」相关列
-- （旧库建表时无 submitted/submit_time，导致各页面「提交」insert 报 Unknown column）
SET @col_exists := (SELECT COUNT(*) FROM information_schema.COLUMNS
                    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'crm_weekly_update_log' AND COLUMN_NAME = 'submitted');
SET @ddl := IF(@crm_weekly_update_log_exists > 0 AND @col_exists = 0,
    'ALTER TABLE crm_weekly_update_log ADD COLUMN submitted TINYINT(1) DEFAULT 0 COMMENT ''是否已显式提交本周数据(0未/1已)'' AFTER has_change',
    'SELECT 1'); PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @col_exists := (SELECT COUNT(*) FROM information_schema.COLUMNS
                    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'crm_weekly_update_log' AND COLUMN_NAME = 'submit_time');
SET @ddl := IF(@crm_weekly_update_log_exists > 0 AND @col_exists = 0,
    'ALTER TABLE crm_weekly_update_log ADD COLUMN submit_time DATETIME DEFAULT NULL COMMENT ''提交本周数据的时间'' AFTER submitted',
    'SELECT 1'); PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- 清理孤儿补丁异常（关联补丁已不存在）
SET @ddl := IF(@crm_patch_exists > 0 AND @crm_patch_anomaly_exists > 0,
    'DELETE FROM crm_patch_anomaly WHERE patch_id NOT IN (SELECT id FROM crm_patch)',
    'SELECT 1');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- crm_project_handover（结项转售后）补齐「关注标识」底层列（沿用 adjust_type 技术列名）
--   旧库该表早于本列创建，CREATE TABLE IF NOT EXISTS 不会补列，
--   定时任务 selectAnomalyHandovers / 列表页查询 adjust_type 会报 Unknown column。
SET @crm_project_handover_exists := (SELECT COUNT(*) FROM information_schema.TABLES
                                     WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'crm_project_handover');
SET @col_exists := (SELECT COUNT(*) FROM information_schema.COLUMNS
                    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'crm_project_handover' AND COLUMN_NAME = 'adjust_type');
SET @ddl := IF(@crm_project_handover_exists > 0 AND @col_exists = 0,
    'ALTER TABLE crm_project_handover ADD COLUMN adjust_type VARCHAR(20) DEFAULT '''' COMMENT ''关注标识(本周新增/历史完成，导入原样保存)'' AFTER legacy_issue_solution',
    'SELECT ''crm_project_handover.adjust_type already exists'' AS msg');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;
-- 仅在首次加列时，把功能上线前的存量行归为历史完成。
SET @ddl := IF(@crm_project_handover_exists > 0 AND @col_exists = 0,
    'UPDATE crm_project_handover SET adjust_type = ''历史完成'' WHERE adjust_type IS NULL OR adjust_type = ''''',
    'SELECT ''crm_project_handover.adjust_type backfill skipped'' AS msg');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- 统一业务字段注释/默认值；保留既有技术列名，避免破坏 Mapper 和权限链路。
SET @crm_invoice_exists := (SELECT COUNT(*) FROM information_schema.TABLES
                            WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'crm_invoice');
SET @ddl := IF(@crm_invoice_exists > 0,
    'ALTER TABLE crm_invoice MODIFY COLUMN responsible VARCHAR(50) DEFAULT '''' COMMENT ''客户经理'', MODIFY COLUMN responsible_user_id BIGINT DEFAULT NULL COMMENT ''客户经理用户ID'', MODIFY COLUMN change_count INT DEFAULT NULL COMMENT ''本次变更次数''',
    'SELECT 1'); PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;
SET @ddl := IF(@crm_invoice_exists > 0,
    'UPDATE crm_invoice SET change_count = NULL WHERE change_count = 0',
    'SELECT 1'); PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @crm_payment_exists := (SELECT COUNT(*) FROM information_schema.TABLES
                            WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'crm_payment');
SET @ddl := IF(@crm_payment_exists > 0,
    'ALTER TABLE crm_payment MODIFY COLUMN responsible VARCHAR(50) DEFAULT '''' COMMENT ''客户经理'', MODIFY COLUMN responsible_user_id BIGINT DEFAULT NULL COMMENT ''客户经理用户ID'', MODIFY COLUMN change_count INT DEFAULT NULL COMMENT ''本次变更次数''',
    'SELECT 1'); PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;
SET @ddl := IF(@crm_payment_exists > 0,
    'UPDATE crm_payment SET change_count = NULL WHERE change_count = 0',
    'SELECT 1'); PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @ddl := IF(@crm_project_handover_exists > 0,
    'ALTER TABLE crm_project_handover MODIFY COLUMN service_manager VARCHAR(50) DEFAULT '''' COMMENT ''客户经理'', MODIFY COLUMN responsible_user_id BIGINT DEFAULT NULL COMMENT ''客户经理用户ID'', MODIFY COLUMN adjust_type VARCHAR(20) DEFAULT '''' COMMENT ''关注标识(本周新增/历史完成，导入原样保存)''',
    'SELECT 1'); PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @crm_mojiadi_exists := (SELECT COUNT(*) FROM information_schema.TABLES
                            WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'crm_mojiadi');
SET @ddl := IF(@crm_mojiadi_exists > 0,
    'ALTER TABLE crm_mojiadi MODIFY COLUMN focus_type VARCHAR(50) DEFAULT '''' COMMENT ''关注标识(导入原样保存，不自动刷新)'', MODIFY COLUMN service_manager VARCHAR(50) DEFAULT '''' COMMENT ''客户经理'', MODIFY COLUMN responsible_user_id BIGINT DEFAULT NULL COMMENT ''客户经理用户ID''',
    'SELECT 1'); PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- 结项转售后的旧值只迁移一次到新口径；摸家底关注标识不做任何转换。
SET @ddl := IF(@crm_project_handover_exists > 0,
    'UPDATE crm_project_handover SET adjust_type = CASE WHEN adjust_type IN (''本周修改'', ''本周调整'') THEN ''本周新增'' WHEN adjust_type = ''历史调整'' THEN ''历史完成'' ELSE adjust_type END WHERE adjust_type IN (''本周修改'', ''本周调整'', ''历史调整'')',
    'SELECT 1'); PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- crm_issue 留存字段改为持久化：仅首次补列时初始化存量数据，重复执行不得刷新。
SET @crm_issue_exists := (SELECT COUNT(*) FROM information_schema.TABLES
                          WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'crm_issue');
SET @had_retain_days := (SELECT COUNT(*) FROM information_schema.COLUMNS
                         WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'crm_issue' AND COLUMN_NAME = 'retain_days');
SET @had_retain_nature := (SELECT COUNT(*) FROM information_schema.COLUMNS
                           WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'crm_issue' AND COLUMN_NAME = 'retain_nature');
SET @ddl := IF(@crm_issue_exists > 0 AND @had_retain_days = 0,
    'ALTER TABLE crm_issue ADD COLUMN retain_days BIGINT DEFAULT NULL COMMENT ''问题留存时间（天）'' AFTER follow_responsibility',
    'SELECT ''crm_issue.retain_days already exists'' AS msg');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;
SET @ddl := IF(@crm_issue_exists > 0 AND @had_retain_nature = 0,
    'ALTER TABLE crm_issue ADD COLUMN retain_nature VARCHAR(100) DEFAULT NULL COMMENT ''问题留存性质'' AFTER retain_days',
    'SELECT ''crm_issue.retain_nature already exists'' AS msg');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;
SET @ddl := IF(@crm_issue_exists > 0 AND (@had_retain_days = 0 OR @had_retain_nature = 0),
    'UPDATE crm_issue SET retain_days = CASE WHEN submit_time IS NULL THEN NULL ELSE DATEDIFF(DATE(CONVERT_TZ(UTC_TIMESTAMP(), ''+00:00'', ''+08:00'')), DATE(submit_time)) END, retain_nature = CASE WHEN submit_time IS NULL THEN NULL WHEN DATEDIFF(DATE(CONVERT_TZ(UTC_TIMESTAMP(), ''+00:00'', ''+08:00'')), DATE(submit_time)) > 7 THEN ''历史问题'' ELSE ''新增问题'' END',
    'SELECT ''crm_issue retention backfill skipped'' AS msg');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- 线索跟进支持一个客户关系负责人字段对应多个系统用户；存量数据按负责人文本重新识别有效用户。
SET @crm_business_lead_exists := (SELECT COUNT(*) FROM information_schema.TABLES
                                  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'crm_business_lead');
SET @crm_business_lead_owner_ids_exists := (SELECT COUNT(*) FROM information_schema.COLUMNS
                                            WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'crm_business_lead'
                                              AND COLUMN_NAME = 'responsible_user_ids');
SET @ddl := IF(@crm_business_lead_exists > 0 AND @crm_business_lead_owner_ids_exists = 0,
    'ALTER TABLE crm_business_lead ADD COLUMN responsible_user_ids VARCHAR(1000) DEFAULT NULL COMMENT ''客户关系负责人用户ID集合(逗号分隔)'' AFTER responsible_user_id',
    'SELECT ''crm_business_lead.responsible_user_ids already exists'' AS msg');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;
SET @ddl := IF(@crm_business_lead_exists > 0,
    'UPDATE crm_business_lead bl SET responsible_user_ids = (SELECT GROUP_CONCAT(u.user_id ORDER BY u.user_id SEPARATOR '','') FROM (SELECT nick_name, MAX(user_id) AS user_id FROM sys_user WHERE status = ''0'' AND del_flag = ''0'' AND nick_name IS NOT NULL AND nick_name <> '''' GROUP BY nick_name) u WHERE FIND_IN_SET(u.nick_name COLLATE utf8mb4_general_ci, REGEXP_REPLACE(TRIM(CONVERT(bl.customer_relation_owner USING utf8mb4)), CONVERT(0x5B5B3A73706163653A5DEFBC8CE380813BEFBC9B2F7C5D2B USING utf8mb4), '','') COLLATE utf8mb4_general_ci) > 0)',
    'SELECT ''crm_business_lead owner backfill skipped'' AS msg');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;
SET @ddl := IF(@crm_business_lead_exists > 0,
    'UPDATE crm_business_lead SET responsible_user_id = CASE WHEN responsible_user_ids IS NULL OR responsible_user_ids = '''' THEN NULL ELSE CAST(SUBSTRING_INDEX(responsible_user_ids, '','', 1) AS UNSIGNED) END',
    'SELECT ''crm_business_lead primary owner backfill skipped'' AS msg');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;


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
  `can_sign`            VARCHAR(5)    DEFAULT '是' COMMENT '是否能正常签署',
  `special_anomaly_confirm` VARCHAR(20) DEFAULT '无需确认' COMMENT '特殊异常确认(无需确认/已确认)',
  `presale_signed`      VARCHAR(5)    DEFAULT '' COMMENT '是否签署预售(是/否)',
  `presale_expire_date` DATE          DEFAULT NULL COMMENT '预售到期时间',
  `amount_change_direction` VARCHAR(10) DEFAULT '' COMMENT '签署金额变更方向(增加/减少/相等)',
  `amount_change_reason` VARCHAR(500) DEFAULT '' COMMENT '签署金额变更原因',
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
  `responsible`            VARCHAR(50)   DEFAULT '' COMMENT '客户经理',
  `responsible_user_id`    BIGINT        DEFAULT NULL COMMENT '客户经理用户ID',
  `weekly_status`          VARCHAR(20)   DEFAULT '未更新' COMMENT '周报状态',
  `need_change`            VARCHAR(5)    DEFAULT '否' COMMENT '是否需要变更(是/否)',
  `generate_change`        VARCHAR(5)    DEFAULT '否' COMMENT '是否生成变更(是/否)',
  `expected_change_time`   DATE          DEFAULT NULL COMMENT '预计变更时间',
  `change_reason`          VARCHAR(2000) DEFAULT '' COMMENT '变更原因',
  `change_count`           INT           DEFAULT NULL COMMENT '本次变更次数',
  `cumulative_change_time` VARCHAR(50)   DEFAULT '' COMMENT '累积变更时间',
  `focus`                  VARCHAR(20)   DEFAULT NULL COMMENT '关注标识',
  `invoice_due_date`       DATE          DEFAULT NULL COMMENT '应开票时间',
  `actual_invoice_time`    DATE          DEFAULT NULL COMMENT '实开票时间(隐藏字段,源数据导入)',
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
  `customer_name`          VARCHAR(200)  DEFAULT '' COMMENT '客户名称(冗余,历史铺底用)',
  `contract_name`          VARCHAR(200)  DEFAULT '' COMMENT '合同名称(冗余)',
  `responsible`            VARCHAR(100)  DEFAULT '' COMMENT '客户经理(冗余)',
  `change_round`           VARCHAR(100)  DEFAULT '' COMMENT '变更笔次',
  `change_amount`          DECIMAL(15,2) DEFAULT 0 COMMENT '变更金额',
  `change_count`           INT           DEFAULT 0 COMMENT '变更次数',
  `first_invoice_time`     DATE          DEFAULT NULL COMMENT '第一次应开票时间',
  `current_time`           DATE          DEFAULT NULL COMMENT '当前系统时间',
  `changed_time`           DATE          DEFAULT NULL COMMENT '变更后时间',
  `cumulative_change_time` VARCHAR(100)  DEFAULT '' COMMENT '累计变更时间',
  `change_reason`          VARCHAR(2000) DEFAULT '' COMMENT '变更原因',
  `approval_time`          DATETIME      DEFAULT NULL COMMENT '审批时间',
  `approval_result`        VARCHAR(2000) DEFAULT '' COMMENT '审批结果',
  `status`                 VARCHAR(20)   DEFAULT '待提交' COMMENT '状态(待提交/待审批/已完结)',
  `create_time`            DATETIME      DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `update_time`            DATETIME      DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (`id`),
  KEY `idx_invoice_id` (`invoice_id`),
  UNIQUE KEY `uk_change` (`customer_name`, `change_round`, `change_count`)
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
  `responsible`            VARCHAR(50)   DEFAULT '' COMMENT '客户经理',
  `responsible_user_id`    BIGINT        DEFAULT NULL COMMENT '客户经理用户ID',
  `weekly_status`          VARCHAR(20)   DEFAULT '未更新' COMMENT '周报状态',
  `need_change`            VARCHAR(5)    DEFAULT '否' COMMENT '是否需要变更(是/否)',
  `generate_change`        VARCHAR(5)    DEFAULT '否' COMMENT '是否生成变更(是/否)',
  `expected_change_time`   DATE          DEFAULT NULL COMMENT '预计变更时间',
  `change_reason`          VARCHAR(2000) DEFAULT '' COMMENT '变更原因',
  `change_count`           INT           DEFAULT NULL COMMENT '本次变更次数',
  `cumulative_change_time` VARCHAR(50)   DEFAULT '' COMMENT '累积变更时间',
  `focus`                  VARCHAR(20)   DEFAULT NULL COMMENT '关注标识',
  `payment_due_date`       DATE          DEFAULT NULL COMMENT '应回款时间',
  `actual_payment_time`    DATE          DEFAULT NULL COMMENT '实回款时间(隐藏字段,源数据导入)',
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
  `customer_name`          VARCHAR(200)  DEFAULT '' COMMENT '客户名称(冗余,历史铺底用)',
  `contract_name`          VARCHAR(200)  DEFAULT '' COMMENT '合同名称(冗余)',
  `responsible`            VARCHAR(100)  DEFAULT '' COMMENT '客户经理(冗余)',
  `change_round`           VARCHAR(100)  DEFAULT '' COMMENT '变更笔次',
  `change_amount`          DECIMAL(15,2) DEFAULT 0 COMMENT '变更金额',
  `change_count`           INT           DEFAULT 0 COMMENT '变更次数',
  `first_payment_time`     DATE          DEFAULT NULL COMMENT '第一次应回款时间',
  `current_time`           DATE          DEFAULT NULL COMMENT '当前系统时间',
  `changed_time`           DATE          DEFAULT NULL COMMENT '变更后时间',
  `cumulative_change_time` VARCHAR(100)  DEFAULT '' COMMENT '累计变更时间',
  `change_reason`          VARCHAR(2000) DEFAULT '' COMMENT '变更原因',
  `approval_time`          DATETIME      DEFAULT NULL COMMENT '审批时间',
  `approval_result`        VARCHAR(2000) DEFAULT '' COMMENT '审批结果',
  `status`                 VARCHAR(20)   DEFAULT '待提交' COMMENT '状态(待提交/待审批/已完结)',
  `create_time`            DATETIME      DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `update_time`            DATETIME      DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (`id`),
  KEY `idx_payment_id` (`payment_id`),
  UNIQUE KEY `uk_change` (`customer_name`, `change_round`, `change_count`)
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
  `version`           VARCHAR(1000) NOT NULL DEFAULT '' COMMENT '版本列表(逗号分隔)',
  `ops_patch_version` VARCHAR(100) DEFAULT '' COMMENT '运维补丁版本号',
  `suggest_update_time` DATETIME   DEFAULT NULL COMMENT '建议更新时间',
  `customer_type_list` VARCHAR(1000) NOT NULL DEFAULT '' COMMENT '客户机构类型列表(逗号分隔)',
  `status`            VARCHAR(20)  NOT NULL DEFAULT '未下发' COMMENT '状态(未下发/已下发)',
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
  `suggest_update_time` DATETIME   DEFAULT NULL COMMENT '建议更新时间',
  `status`            VARCHAR(20)  NOT NULL DEFAULT '未下发' COMMENT '状态(未下发/已下发/废弃)',
  `confirm_time`      DATETIME     DEFAULT NULL COMMENT '下发时间',
  `discard_reason`    VARCHAR(500) DEFAULT '' COMMENT '废弃原因',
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
  `retain_nature`               VARCHAR(100)  DEFAULT NULL COMMENT '问题留存性质',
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
  KEY `idx_service_id` (`service_id`),
  UNIQUE KEY `uk_service_type_deadline` (`service_id`, `service_type`, `deadline_date`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='客户服务异常';

-- 17. 客户服务已完成（关注标识非周五保留用户值，每周五按完成日期刷新）
CREATE TABLE IF NOT EXISTS `crm_customer_service_done` (
  `id`                        BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
  `focus`                     VARCHAR(20)  DEFAULT '' COMMENT '关注标识(非周五保留用户值，每周五按完成日期刷新)',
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

-- 17.1 结项转售后（清单）
CREATE TABLE IF NOT EXISTS `crm_project_handover` (
  `id`                   BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
  `service_manager`      VARCHAR(50)  DEFAULT '' COMMENT '客户经理',
  `responsible_user_id`  BIGINT       DEFAULT NULL COMMENT '客户经理用户ID',
  `customer_name`        VARCHAR(200) NOT NULL DEFAULT '' COMMENT '客户名称',
  `project_no`           VARCHAR(100) DEFAULT '' COMMENT '项目编号',
  `project_name`         VARCHAR(200) DEFAULT '' COMMENT '项目名称',
  `project_manager`      VARCHAR(50)  DEFAULT '' COMMENT '项目经理',
  `flow_arrive_time`     DATETIME     DEFAULT NULL COMMENT '流程到达时间',
  `flow_handle_time`     DATETIME     DEFAULT NULL COMMENT '流程处理时间',
  `flow_status`          VARCHAR(20)  DEFAULT '' COMMENT '流程状态(已办结/已打回/待处理)',
  `has_legacy_issue`     VARCHAR(10)  DEFAULT '' COMMENT '是否有遗留问题(是/否)',
  `legacy_issue_solution` VARCHAR(1000) DEFAULT '' COMMENT '遗留问题处理方案',
  `adjust_type`          VARCHAR(20)  DEFAULT '' COMMENT '关注标识(本周新增/历史完成，导入原样保存)',
  `create_time`          DATETIME     DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `update_time`          DATETIME     DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (`id`),
  KEY `idx_customer_name` (`customer_name`),
  KEY `idx_project_no` (`project_no`),
  KEY `idx_customer_project` (`customer_name`, `project_name`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='结项转售后';

-- 17.2 结项转售后异常
CREATE TABLE IF NOT EXISTS `crm_project_handover_anomaly` (
  `id`                BIGINT      NOT NULL AUTO_INCREMENT COMMENT '主键',
  `handover_id`       BIGINT      NOT NULL COMMENT '关联结项转售后ID',
  `anomaly_situation` VARCHAR(50) DEFAULT '' COMMENT '异常情况/异常说明(已打回/超期未处理)',
  `progress`          TEXT        COMMENT '目前进度(下属填写)',
  `leader_note`       TEXT        COMMENT '领导批注',
  `status`            VARCHAR(20) DEFAULT '待提交' COMMENT '状态(待提交/已提交/已批注/已办结)',
  `create_time`       DATETIME    DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `update_time`       DATETIME    DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (`id`),
  KEY `idx_handover_id` (`handover_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='结项转售后异常';

-- 17.3 摸家底（清单）。两层表头「调整前/调整后」子字段以 before_/after_ 前缀拆分为独立列；
--      纯增量导入、无业务主键；关注标识按导入值原样保存，不自动刷新。
CREATE TABLE IF NOT EXISTS `crm_mojiadi` (
  `id`                        BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
  `focus_type`                VARCHAR(50)  DEFAULT '' COMMENT '关注标识(导入原样保存，不自动刷新)',
  `maintain_type`             VARCHAR(50)  DEFAULT '' COMMENT '摸家底维护类型(新增数据/历史数据修正/删除数据)',
  `adjust_content`            VARCHAR(50)  DEFAULT '' COMMENT '调整内容',
  `service_manager`           VARCHAR(50)  DEFAULT '' COMMENT '客户经理',
  `responsible_user_id`       BIGINT       DEFAULT NULL COMMENT '客户经理用户ID',
  `before_customer_name`      VARCHAR(200) DEFAULT '' COMMENT '调整前-客户名称',
  `before_product_name`       VARCHAR(200) DEFAULT '' COMMENT '调整前-产品名称',
  `before_major_version`      VARCHAR(50)  DEFAULT '' COMMENT '调整前-大版本(UPRR/UPS/NUPS/OA/其他)',
  `before_minor_version`      VARCHAR(100) DEFAULT '' COMMENT '调整前-小版本',
  `before_usage_status`       VARCHAR(20)  DEFAULT '' COMMENT '调整前-在用状态(在用/停用/未维护)',
  `before_confirm_date`       DATE         DEFAULT NULL COMMENT '调整前-确认日期',
  `before_our_confirmer`      VARCHAR(100) DEFAULT '' COMMENT '调整前-我方确认人',
  `before_customer_confirmer` VARCHAR(100) DEFAULT '' COMMENT '调整前-客户方确认人',
  `before_remark`             VARCHAR(500) DEFAULT '' COMMENT '调整前-备注说明',
  `after_customer_name`       VARCHAR(200) DEFAULT '' COMMENT '调整后-客户名称',
  `after_product_name`        VARCHAR(200) DEFAULT '' COMMENT '调整后-产品名称',
  `after_major_version`       VARCHAR(50)  DEFAULT '' COMMENT '调整后-大版本(UPRR/UPS/NUPS/OA/其他)',
  `after_minor_version`       VARCHAR(100) DEFAULT '' COMMENT '调整后-小版本',
  `after_usage_status`        VARCHAR(20)  DEFAULT '' COMMENT '调整后-在用状态(在用/停用/未维护)',
  `after_confirm_date`        DATE         DEFAULT NULL COMMENT '调整后-确认日期',
  `after_our_confirmer`       VARCHAR(100) DEFAULT '' COMMENT '调整后-我方确认人',
  `after_customer_confirmer`  VARCHAR(100) DEFAULT '' COMMENT '调整后-客户方确认人',
  `after_remark`              VARCHAR(500) DEFAULT '' COMMENT '调整后-备注说明',
  `maintain_start_time`       DATE         DEFAULT NULL COMMENT '维护开始时间',
  `maintain_end_time`         DATE         DEFAULT NULL COMMENT '维护结束时间',
  `create_time`               DATETIME     DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `update_time`               DATETIME     DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (`id`),
  KEY `idx_service_manager` (`service_manager`),
  KEY `idx_before_customer` (`before_customer_name`),
  KEY `idx_focus_type` (`focus_type`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='摸家底';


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
  `submitted`    TINYINT(1)   DEFAULT 0 COMMENT '是否已显式提交本周数据(0未/1已)',
  `submit_time`  DATETIME     DEFAULT NULL COMMENT '提交本周数据的时间',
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
  `summary_json` LONGTEXT     COMMENT '完整周报快照JSON',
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

-- 26.1 月度预测上传记录（按 上传者+预测月份 唯一，重传覆盖）
CREATE TABLE IF NOT EXISTS `crm_forecast_upload` (
  `id`             BIGINT       AUTO_INCREMENT PRIMARY KEY,
  `uploader_id`    BIGINT       NOT NULL COMMENT '上传者用户ID',
  `uploader_name`  VARCHAR(100) NOT NULL COMMENT '上传者姓名',
  `dept_id`        BIGINT       DEFAULT NULL COMMENT '部门ID',
  `batch_no`       VARCHAR(50)  NOT NULL COMMENT '批次号(UUID)',
  `file_name`      VARCHAR(200) DEFAULT '' COMMENT '原始文件名',
  `forecast_month` VARCHAR(7)   NOT NULL COMMENT '预测月份(yyyy-MM)',
  `status`         VARCHAR(20)  DEFAULT '已上传' COMMENT '状态',
  `create_time`    DATETIME     DEFAULT CURRENT_TIMESTAMP,
  `update_time`    DATETIME     DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  UNIQUE KEY `uk_uploader_month` (`uploader_id`, `forecast_month`),
  KEY `idx_month` (`forecast_month`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='月度预测上传记录';

-- 26.2 月度预测数据明细（一行一条，含可编辑完成情况 + 冗余匹配/聚合列）
CREATE TABLE IF NOT EXISTS `crm_forecast_data` (
  `id`              BIGINT        AUTO_INCREMENT PRIMARY KEY,
  `upload_id`       BIGINT        NOT NULL COMMENT '关联上传记录ID',
  `batch_no`        VARCHAR(50)   NOT NULL COMMENT '批次号',
  `forecast_month`  VARCHAR(7)    NOT NULL COMMENT '预测月份(yyyy-MM)',
  `sheet_type`      VARCHAR(30)   NOT NULL COMMENT '表类型(xinqian/kaipiao_stock/huikuan_stock)',
  `row_index`       INT           NOT NULL COMMENT '行号(从1开始)',
  `data_json`       JSON          NOT NULL COMMENT '行数据JSON',
  `complete_status` VARCHAR(30)   DEFAULT '预测本月完成' COMMENT '完成情况(预测本月完成/已完成/本月不可完成)',
  `business_key`    VARCHAR(500)  DEFAULT '' COMMENT '业务主键(导入去重/覆盖用)',
  `responsible`     VARCHAR(100)  DEFAULT '' COMMENT '责任人(冗余,供筛选)',
  `responsible_user_id` BIGINT     DEFAULT NULL COMMENT '责任人用户ID(冗余)',
  `responsible_dept_id` BIGINT     DEFAULT NULL COMMENT '责任人部门ID(冗余)',
  `customer_name`   VARCHAR(200)  DEFAULT '' COMMENT '客户名称(冗余,供匹配)',
  `product_module`  VARCHAR(200)  DEFAULT '' COMMENT '产品模块(冗余,供匹配)',
  `contract_no`     VARCHAR(100)  DEFAULT '' COMMENT '合同编号(冗余,供匹配)',
  `payment_round`   VARCHAR(100)  DEFAULT '' COMMENT '回款笔次(冗余,供匹配)',
  `category`        VARCHAR(50)   DEFAULT '' COMMENT '合同类型/款项类型(冗余,供聚合)',
  `amount`          DECIMAL(18,4) DEFAULT NULL COMMENT '口径金额(冗余,供聚合)',
  `income`          DECIMAL(18,4) DEFAULT NULL COMMENT '收入(冗余,供聚合)',
  `create_time`     DATETIME      DEFAULT CURRENT_TIMESTAMP,
  `update_time`     DATETIME      DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  KEY `idx_upload` (`upload_id`),
  KEY `idx_month_sheet` (`forecast_month`, `sheet_type`),
  KEY `idx_upload_sheet_business` (`upload_id`, `sheet_type`, `business_key`),
  KEY `idx_responsible_user` (`responsible_user_id`),
  KEY `idx_responsible_dept` (`responsible_dept_id`),
  KEY `idx_status` (`complete_status`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='月度预测数据明细';


-- ============================================================
-- 七、任务下发模块（模块A）
--   新签任务源(crm_dispatch_contract) + 通用任务实例(crm_dispatch_task)
--   + 到期弹窗"xx天后提醒"设置(crm_dispatch_alert_snooze)
-- ============================================================

-- 27. 新签任务源表（一行一模块；task_name 为分组键，非唯一；导入空白行向下填充继承上一行任务名称）
CREATE TABLE IF NOT EXISTS `crm_dispatch_contract` (
  `id`                  BIGINT        NOT NULL AUTO_INCREMENT COMMENT '主键',
  `task_name`           VARCHAR(200)  NOT NULL DEFAULT '' COMMENT '任务名称(分组键,用户可编辑)',
  `focus`               VARCHAR(20)   DEFAULT NULL COMMENT '关注标识',
  `responsible`         VARCHAR(50)   DEFAULT '' COMMENT '客户经理',
  `responsible_user_id` BIGINT        DEFAULT NULL COMMENT '负责人用户ID',
  `customer_name`       VARCHAR(200)  NOT NULL DEFAULT '' COMMENT '客户名称',
  `product_mode`        VARCHAR(200)  DEFAULT '' COMMENT '产品模块',
  `contract_no`         VARCHAR(100)  DEFAULT '' COMMENT '合同编号',
  `can_sign`            VARCHAR(5)    DEFAULT '是' COMMENT '是否能正常签署',
  `sign_date`           DATE          DEFAULT NULL COMMENT '预计签署时间',
  `estimated_amount`    DECIMAL(15,2) DEFAULT 0 COMMENT '预计维护金额',
  `actual_amount`       DECIMAL(15,2) DEFAULT 0 COMMENT '实际签署金额',
  `diff_amount`         DECIMAL(15,2) DEFAULT 0 COMMENT '差异金额',
  `maintain_start`      DATE          DEFAULT NULL COMMENT '维护开始时间(下发时点基准)',
  `maintain_end`        DATE          DEFAULT NULL COMMENT '维护结束时间',
  `task90d`             VARCHAR(5)    DEFAULT '否' COMMENT '90D任务是否完成',
  `task60d`             VARCHAR(5)    DEFAULT '否' COMMENT '60D任务是否完成',
  `task30d`             VARCHAR(5)    DEFAULT '否' COMMENT '30D任务是否完成',
  `task0d`              VARCHAR(5)    DEFAULT '否' COMMENT '0D任务是否完成',
  `current_status`      VARCHAR(2000) DEFAULT '' COMMENT '目前进度',
  `task_year`           INT           DEFAULT NULL COMMENT '任务年度',
  `create_time`         DATETIME      DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `update_time`         DATETIME      DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_dispatch_contract` (`task_name`, `product_mode`, `contract_no`),
  KEY `idx_task_name` (`task_name`),
  KEY `idx_customer_name` (`customer_name`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='新签任务源';

-- 28. 通用任务实例表（三类来源共用：新签/客户服务/补丁；驱动 我的任务/台账/下发计划）
CREATE TABLE IF NOT EXISTS `crm_dispatch_task` (
  `id`                  BIGINT        NOT NULL AUTO_INCREMENT COMMENT '主键',
  `source`              VARCHAR(20)   NOT NULL DEFAULT '' COMMENT '任务来源(新签/客户服务/补丁)',
  `ref_id`              BIGINT        DEFAULT NULL COMMENT '来源行ID(新签=源表id,客户服务=crm_customer_service.id)',
  `ref_key`             VARCHAR(200)  DEFAULT '' COMMENT '来源分组键(新签=task_name)',
  `task_name`           VARCHAR(200)  DEFAULT '' COMMENT '任务名称',
  `node`                VARCHAR(40)   DEFAULT '' COMMENT '任务节点(90D/60D/30D/0D 或 回访/巡检/问题追踪/服务报告+序号)',
  `customer_name`       VARCHAR(200)  DEFAULT '' COMMENT '客户名称',
  `product_mode`        VARCHAR(1000) DEFAULT '' COMMENT '产品模块/服务项(新签按任务名称分组拼接多模块,需足够长)',
  `responsible`         VARCHAR(50)   DEFAULT '' COMMENT '责任人',
  `responsible_user_id` BIGINT        DEFAULT NULL COMMENT '责任人用户ID',
  `task_desc`           VARCHAR(500)  DEFAULT '' COMMENT '标准化任务描述',
  `amount_or_freq`      VARCHAR(50)   DEFAULT '' COMMENT '金额/频率(展示用)',
  `dispatch_time`       DATE          DEFAULT NULL COMMENT '下发时间',
  `window_start`        DATE          DEFAULT NULL COMMENT '完成窗口开始',
  `window_end`          DATE          DEFAULT NULL COMMENT '完成窗口结束',
  `due_date`            DATE          DEFAULT NULL COMMENT '到期时间',
  `status`              VARCHAR(20)   NOT NULL DEFAULT '待下发' COMMENT '状态(待下发/待处理/已处理)',
  `process_time`        DATE          DEFAULT NULL COMMENT '处理时间',
  `process_desc`        VARCHAR(500)  DEFAULT '' COMMENT '处理描述',
  `submit_path`         VARCHAR(500)  DEFAULT '' COMMENT '提交物路径',
  `task_year`           INT           DEFAULT NULL COMMENT '任务年度',
  `create_time`         DATETIME      DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `update_time`         DATETIME      DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_dispatch_task` (`source`, `ref_key`, `node`),
  KEY `idx_responsible_user` (`responsible_user_id`),
  KEY `idx_source_status` (`source`, `status`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='通用任务实例';

-- 29. 到期弹窗"xx天后提醒"设置（按用户+来源记忆 snooze_until）
CREATE TABLE IF NOT EXISTS `crm_dispatch_alert_snooze` (
  `id`           BIGINT      NOT NULL AUTO_INCREMENT COMMENT '主键',
  `user_id`      BIGINT      NOT NULL COMMENT '用户ID',
  `source`       VARCHAR(20) NOT NULL DEFAULT '' COMMENT '任务来源(新签/客户服务/补丁)',
  `snooze_until` DATE        DEFAULT NULL COMMENT '在此日期之前不弹该来源的框',
  `create_time`  DATETIME    DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `update_time`  DATETIME    DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_user_source` (`user_id`, `source`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='任务到期弹窗提醒设置';


-- ============================================================
-- 八、商务推广模块
-- ============================================================

-- 30. 商务推广主数据
CREATE TABLE IF NOT EXISTS `crm_business_promotion` (
  `id`                       BIGINT        NOT NULL AUTO_INCREMENT COMMENT '主键',
  `publication_name`         VARCHAR(200)  NOT NULL DEFAULT '' COMMENT '发文名称',
  `service_manager`          VARCHAR(200)  NOT NULL DEFAULT '' COMMENT '客户经理',
  `responsible_user_id`      BIGINT        DEFAULT NULL COMMENT '客户经理用户ID',
  `customer_name`            VARCHAR(200)  NOT NULL DEFAULT '' COMMENT '客户名称',
  `product_name`             VARCHAR(200)  NOT NULL DEFAULT '' COMMENT '产品名称',
  `notification_date`        DATE          DEFAULT NULL COMMENT '通知时间',
  `follow_status`            VARCHAR(30)   DEFAULT NULL COMMENT '跟进状态',
  `is_business_customer`     VARCHAR(5)    DEFAULT NULL COMMENT '是否商务客户(是/否)',
  `quotation`                DECIMAL(18,2) DEFAULT NULL COMMENT '报价(元)',
  `deal_price`               DECIMAL(18,2) DEFAULT NULL COMMENT '成交价(元)',
  `is_presale_signed`        VARCHAR(5)    DEFAULT NULL COMMENT '是否签署预售(是/否)',
  `is_contract_signed`       VARCHAR(5)    DEFAULT NULL COMMENT '是否签署合同(是/否)',
  `progress`                 VARCHAR(2000) DEFAULT NULL COMMENT '进度',
  `create_by`                VARCHAR(64)   DEFAULT '' COMMENT '创建者',
  `create_time`              DATETIME      DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `update_by`                VARCHAR(64)   DEFAULT '' COMMENT '更新者',
  `update_time`              DATETIME      DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_business_promotion_key` (`publication_name`, `customer_name`, `product_name`),
  KEY `idx_business_promotion_manager` (`responsible_user_id`),
  KEY `idx_business_promotion_follow` (`follow_status`),
  KEY `idx_business_promotion_notice` (`notification_date`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='商务推广主数据';

-- 31. 商务推广发文任务
CREATE TABLE IF NOT EXISTS `crm_business_promotion_task` (
  `id`                 BIGINT        NOT NULL AUTO_INCREMENT COMMENT '主键',
  `publication_name`   VARCHAR(200)  NOT NULL DEFAULT '' COMMENT '发文名称',
  `product_module`     VARCHAR(200)  NOT NULL DEFAULT '' COMMENT '产品模块',
  `version_list`       VARCHAR(1000) NOT NULL DEFAULT '' COMMENT '版本列表(逗号分隔)',
  `customer_type_list` VARCHAR(1000) NOT NULL DEFAULT '' COMMENT '客户机构类型列表(逗号分隔)',
  `status`             VARCHAR(20)   NOT NULL DEFAULT '未下发' COMMENT '状态(未下发/已下发)',
  `create_by`          VARCHAR(64)   DEFAULT '' COMMENT '创建者',
  `create_time`        DATETIME      DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `update_by`          VARCHAR(64)   DEFAULT '' COMMENT '更新者',
  `update_time`        DATETIME      DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (`id`),
  KEY `idx_business_promotion_task_name` (`publication_name`),
  KEY `idx_business_promotion_task_status` (`status`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='商务推广发文任务';

-- 32. 商务推广客户级待办
CREATE TABLE IF NOT EXISTS `crm_business_promotion_task_detail` (
  `id`                  BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
  `task_id`             BIGINT       NOT NULL COMMENT '任务ID',
  `publication_name`    VARCHAR(200) NOT NULL DEFAULT '' COMMENT '发文名称',
  `service_manager`     VARCHAR(200) NOT NULL DEFAULT '' COMMENT '客户经理',
  `responsible_user_id` BIGINT       DEFAULT NULL COMMENT '客户经理用户ID',
  `customer_name`       VARCHAR(200) NOT NULL DEFAULT '' COMMENT '客户名称',
  `product_name`        VARCHAR(200) NOT NULL DEFAULT '' COMMENT '产品名称',
  `version`             VARCHAR(100) DEFAULT '' COMMENT '版本',
  `customer_type`       VARCHAR(100) DEFAULT '' COMMENT '客户机构类型',
  `status`              VARCHAR(20)  NOT NULL DEFAULT '未下发' COMMENT '状态(未下发/已下发/废弃)',
  `dispatch_time`       DATETIME     DEFAULT NULL COMMENT '实际下发时间',
  `discard_reason`      VARCHAR(500) DEFAULT '' COMMENT '废弃原因',
  `create_time`         DATETIME     DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `update_time`         DATETIME     DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_business_promotion_task_detail` (`task_id`, `responsible_user_id`, `customer_name`, `product_name`),
  KEY `idx_business_promotion_detail_manager` (`responsible_user_id`),
  KEY `idx_business_promotion_detail_status` (`task_id`, `status`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='商务推广任务待办';


-- ============================================================
-- 九、线索跟进模块
-- ============================================================

-- 33. 线索跟进主数据
CREATE TABLE IF NOT EXISTS `crm_business_lead` (
  `id`                          BIGINT        NOT NULL AUTO_INCREMENT COMMENT '主键',
  `customer_nature`             VARCHAR(50)   DEFAULT NULL COMMENT '客户性质',
  `promotion_product`           VARCHAR(100)  DEFAULT NULL COMMENT '推广产品',
  `expected_output_amount`      DECIMAL(18,2) DEFAULT NULL COMMENT '预计产出金额(万元)',
  `expected_completion_date`    DATE          DEFAULT NULL COMMENT '应完成时间',
  `cycle_days`                  INT           DEFAULT NULL COMMENT '时间周期(天)',
  `need_change`                 VARCHAR(5)    DEFAULT NULL COMMENT '是否需要变更(是/否)',
  `expected_change_date`        DATE          DEFAULT NULL COMMENT '预计变更时间',
  `change_count`                INT           DEFAULT NULL COMMENT '变更次数',
  `anomaly_reason`              VARCHAR(1000) DEFAULT NULL COMMENT '异常原因',
  `current_stage`               VARCHAR(50)   DEFAULT NULL COMMENT '当前节点',
  `stake_date`                  DATE          DEFAULT NULL COMMENT '打桩日期',
  `stake_status`                VARCHAR(1000) DEFAULT NULL COMMENT '打桩情况',
  `group_chat_returned`         VARCHAR(5)    DEFAULT NULL COMMENT '交流群是否回传',
  `return_date`                 DATE          DEFAULT NULL COMMENT '回传日期',
  `five_stake_execution`        VARCHAR(100)  DEFAULT NULL COMMENT '五个桩子执行情况',
  `five_stake_date`             DATE          DEFAULT NULL COMMENT '五个桩子打桩日期',
  `five_stake_review_date`      DATE          DEFAULT NULL COMMENT '五个桩子review日期',
  `status_category`             VARCHAR(50)   DEFAULT NULL COMMENT '状态分类',
  `follow_up_description`       TEXT          COMMENT '跟进情况说明',
  `lead_status`                 VARCHAR(100)  DEFAULT NULL COMMENT '线索状态',
  `lead_type`                   VARCHAR(100)  DEFAULT NULL COMMENT '线索类型',
  `lead_category`               VARCHAR(100)  DEFAULT NULL COMMENT '线索分类',
  `customer_name`               VARCHAR(200)  NOT NULL DEFAULT '' COMMENT '客户名称',
  `lead_region`                 VARCHAR(100)  DEFAULT NULL COMMENT '线索区域',
  `business_direction`          VARCHAR(100)  DEFAULT NULL COMMENT '业务方向',
  `business_line`               VARCHAR(100)  DEFAULT NULL COMMENT '业务条线',
  `lead_description`            TEXT          COMMENT '线索描述',
  `product_info`                TEXT          COMMENT '产品信息',
  `lead_name`                   VARCHAR(200)  DEFAULT NULL COMMENT '线索名称',
  `registration_date`           DATE          DEFAULT NULL COMMENT '登记日期',
  `our_participants`            VARCHAR(500)  DEFAULT NULL COMMENT '我方参与人',
  `external_participants`       VARCHAR(500)  DEFAULT NULL COMMENT '外方参与人',
  `external_participant_titles` VARCHAR(500)  DEFAULT NULL COMMENT '外方参与人职务',
  `external_contact`            VARCHAR(500)  DEFAULT NULL COMMENT '外方参与联系方式',
  `lead_confirmation_date`      DATE          DEFAULT NULL COMMENT '确认线索日期',
  `discovery_scenario`          VARCHAR(500)  DEFAULT NULL COMMENT '发现场景',
  `expected_project_director`   VARCHAR(200)  DEFAULT NULL COMMENT '预计项目总监',
  `feedback_info`               TEXT          COMMENT '反馈信息',
  `registrant`                  VARCHAR(200)  DEFAULT NULL COMMENT '登记人',
  `project_approval_date`       DATE          DEFAULT NULL COMMENT '立项日期',
  `business_owner`              VARCHAR(200)  DEFAULT NULL COMMENT '业务负责人',
  `customer_relation_owner`     VARCHAR(200)  NOT NULL DEFAULT '' COMMENT '客户关系负责人',
  `responsible_user_id`         BIGINT        DEFAULT NULL COMMENT '客户关系负责人用户ID',
  `responsible_user_ids`        VARCHAR(1000) DEFAULT NULL COMMENT '客户关系负责人用户ID集合(逗号分隔)',
  `bid_flag`                    VARCHAR(50)   DEFAULT NULL COMMENT '是否投标',
  `current_stake_number`        VARCHAR(100)  DEFAULT NULL COMMENT '当前桩子编号',
  `lead_number`                 VARCHAR(100)  NOT NULL COMMENT '线索编号',
  `freeze_deadline`             DATE          DEFAULT NULL COMMENT '冻结截止日期',
  `feedback_frequency`          VARCHAR(100)  DEFAULT NULL COMMENT '反馈频度',
  `follow_up_plan`              TEXT          COMMENT '后续计划说明',
  `create_by`                   VARCHAR(64)   DEFAULT '' COMMENT '创建者',
  `create_time`                 DATETIME      DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `update_by`                   VARCHAR(64)   DEFAULT '' COMMENT '更新者',
  `update_time`                 DATETIME      DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_business_lead_number` (`lead_number`),
  KEY `idx_business_lead_owner` (`responsible_user_id`),
  KEY `idx_business_lead_customer` (`customer_name`),
  KEY `idx_business_lead_status` (`status_category`),
  KEY `idx_business_lead_stage` (`current_stage`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='线索跟进主数据';
