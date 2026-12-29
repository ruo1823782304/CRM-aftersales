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

-- MARKET_RESEARCH_ANALYSIS_BEGIN
SET @table_exists := (SELECT COUNT(*) FROM information_schema.TABLES WHERE TABLE_SCHEMA=DATABASE() AND TABLE_NAME='crm_market_research_task');
SET @col_exists := (SELECT COUNT(*) FROM information_schema.COLUMNS WHERE TABLE_SCHEMA=DATABASE() AND TABLE_NAME='crm_market_research_task' AND COLUMN_NAME='analysis_json');
SET @ddl := IF(@table_exists > 0 AND @col_exists=0, 'ALTER TABLE crm_market_research_task ADD COLUMN analysis_json JSON DEFAULT NULL COMMENT ''任务看板配置；历史未配置保持NULL''', 'SELECT 1');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;
SET @table_exists := (SELECT COUNT(*) FROM information_schema.TABLES WHERE TABLE_SCHEMA=DATABASE() AND TABLE_NAME='crm_market_research_record');
SET @col_exists := (SELECT COUNT(*) FROM information_schema.COLUMNS WHERE TABLE_SCHEMA=DATABASE() AND TABLE_NAME='crm_market_research_record' AND COLUMN_NAME='completed');
SET @ddl := IF(@table_exists > 0 AND @col_exists=0, 'ALTER TABLE crm_market_research_record ADD COLUMN completed TINYINT(1) DEFAULT NULL COMMENT ''人工确认完成；NULL未确认，0未完成，1已完成''', 'SELECT 1');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;
-- MARKET_RESEARCH_ANALYSIS_END

-- MARKET_RESEARCH_DEPARTMENT_NAME_BEGIN
SET @table_exists := (SELECT COUNT(*) FROM information_schema.TABLES WHERE TABLE_SCHEMA=DATABASE() AND TABLE_NAME='crm_market_research_task');
SET @ddl := IF(@table_exists > 0, 'UPDATE crm_market_research_task SET dept_id=0 WHERE dept_id IS NULL', 'SELECT 1');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;
SET @index_exists := (SELECT COUNT(*) FROM information_schema.STATISTICS WHERE TABLE_SCHEMA=DATABASE() AND TABLE_NAME='crm_market_research_task' AND INDEX_NAME='uk_market_research_dept_name');
SET @ddl := IF(@table_exists > 0 AND @index_exists=0, 'ALTER TABLE crm_market_research_task MODIFY dept_id BIGINT NOT NULL DEFAULT 0, ADD UNIQUE KEY uk_market_research_dept_name(dept_id,name)', 'SELECT 1');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;
SET @index_exists := (SELECT COUNT(*) FROM information_schema.STATISTICS WHERE TABLE_SCHEMA=DATABASE() AND TABLE_NAME='crm_market_research_task' AND INDEX_NAME='uk_market_research_name');
SET @ddl := IF(@table_exists > 0 AND @index_exists>0, 'ALTER TABLE crm_market_research_task DROP INDEX uk_market_research_name', 'SELECT 1');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;
-- MARKET_RESEARCH_DEPARTMENT_NAME_END

-- MARKET_PROMOTION_LEAD_BEGIN
SET @table_exists := (SELECT COUNT(*) FROM information_schema.TABLES WHERE TABLE_SCHEMA=DATABASE() AND TABLE_NAME='crm_market_promotion');
SET @col_exists := (SELECT COUNT(*) FROM information_schema.COLUMNS WHERE TABLE_SCHEMA=DATABASE() AND TABLE_NAME='crm_market_promotion' AND COLUMN_NAME='lead_number');
SET @ddl := IF(@table_exists > 0 AND @col_exists=0, 'ALTER TABLE crm_market_promotion ADD COLUMN lead_number VARCHAR(100) DEFAULT NULL COMMENT ''是否产生线索（线索编号，可留空）'' AFTER communication_count', 'SELECT 1');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;
-- MARKET_PROMOTION_LEAD_END

-- LEAD_EXPECTED_SIGN_DATE_BEGIN
SET @table_exists := (SELECT COUNT(*) FROM information_schema.TABLES WHERE TABLE_SCHEMA=DATABASE() AND TABLE_NAME='crm_business_lead');
SET @col_exists := (SELECT COUNT(*) FROM information_schema.COLUMNS WHERE TABLE_SCHEMA=DATABASE() AND TABLE_NAME='crm_business_lead' AND COLUMN_NAME='expected_sign_date');
SET @ddl := IF(@table_exists > 0 AND @col_exists=0, 'ALTER TABLE crm_business_lead ADD COLUMN expected_sign_date DATETIME DEFAULT NULL COMMENT ''预计签署时间'' AFTER contract_no', 'SELECT 1');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;
SET @col_exists := (SELECT COUNT(*) FROM information_schema.COLUMNS WHERE TABLE_SCHEMA=DATABASE() AND TABLE_NAME='crm_business_lead' AND COLUMN_NAME='expected_bid_result_date');
SET @ddl := IF(@table_exists > 0 AND @col_exists=0, 'ALTER TABLE crm_business_lead ADD COLUMN expected_bid_result_date DATETIME DEFAULT NULL COMMENT ''预计投果时间'' AFTER expected_sign_date', 'SELECT 1');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;
-- LEAD_EXPECTED_SIGN_DATE_END

-- CONTRACT_ANNUAL_INVOICE_BEGIN
SET @table_exists := (SELECT COUNT(*) FROM information_schema.TABLES WHERE TABLE_SCHEMA=DATABASE() AND TABLE_NAME='crm_contract');
SET @col_exists := (SELECT COUNT(*) FROM information_schema.COLUMNS WHERE TABLE_SCHEMA=DATABASE() AND TABLE_NAME='crm_contract' AND COLUMN_NAME='annual_invoice_amount');
SET @ddl := IF(@table_exists > 0 AND @col_exists=0, 'ALTER TABLE crm_contract ADD COLUMN annual_invoice_amount DECIMAL(15,2) DEFAULT NULL COMMENT ''本年预计开票金额'' AFTER diff_amount', 'SELECT 1');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;
-- CONTRACT_ANNUAL_INVOICE_END

-- CUSTOMER_SHORT_NAME_BEGIN
SET @table_exists := (SELECT COUNT(*) FROM information_schema.TABLES WHERE TABLE_SCHEMA=DATABASE() AND TABLE_NAME='crm_customer');
SET @col_exists := (SELECT COUNT(*) FROM information_schema.COLUMNS WHERE TABLE_SCHEMA=DATABASE() AND TABLE_NAME='crm_customer' AND COLUMN_NAME='customer_short_name');
SET @ddl := IF(@table_exists > 0 AND @col_exists=0, 'ALTER TABLE crm_customer ADD COLUMN customer_short_name VARCHAR(200) DEFAULT NULL COMMENT ''客户简称'' AFTER customer_name', 'SELECT 1');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;
-- CUSTOMER_SHORT_NAME_END

-- 批次四：仅增加可空字段，不补造历史总结或快照。
SET @table_exists := (SELECT COUNT(*) FROM information_schema.TABLES WHERE TABLE_SCHEMA=DATABASE() AND TABLE_NAME='crm_business_lead');
SET @col_exists := (SELECT COUNT(*) FROM information_schema.COLUMNS WHERE TABLE_SCHEMA=DATABASE() AND TABLE_NAME='crm_business_lead' AND COLUMN_NAME='leader_summary_json');
SET @ddl := IF(@table_exists > 0 AND @col_exists=0, 'ALTER TABLE crm_business_lead ADD COLUMN leader_summary_json JSON DEFAULT NULL COMMENT ''各业务领导层级最近一次修改总结''', 'SELECT 1');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;
SET @table_exists := (SELECT COUNT(*) FROM information_schema.TABLES WHERE TABLE_SCHEMA=DATABASE() AND TABLE_NAME='crm_business_promotion');
SET @col_exists := (SELECT COUNT(*) FROM information_schema.COLUMNS WHERE TABLE_SCHEMA=DATABASE() AND TABLE_NAME='crm_business_promotion' AND COLUMN_NAME='contract_no');
SET @ddl := IF(@table_exists > 0 AND @col_exists=0, 'ALTER TABLE crm_business_promotion ADD COLUMN contract_no VARCHAR(100) DEFAULT NULL COMMENT ''合同编号''', 'SELECT 1');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;
SET @table_exists := (SELECT COUNT(*) FROM information_schema.TABLES WHERE TABLE_SCHEMA=DATABASE() AND TABLE_NAME='crm_weekly_update_log');
SET @col_exists := (SELECT COUNT(*) FROM information_schema.COLUMNS WHERE TABLE_SCHEMA=DATABASE() AND TABLE_NAME='crm_weekly_update_log' AND COLUMN_NAME='promotion_snapshot');
SET @ddl := IF(@table_exists > 0 AND @col_exists=0, 'ALTER TABLE crm_weekly_update_log ADD COLUMN promotion_snapshot JSON DEFAULT NULL COMMENT ''推广最近成功周报状态快照''', 'SELECT 1');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- SIGNING_CHANGE_COLUMNS_BEGIN
SET @col_exists := (SELECT COUNT(*) FROM information_schema.COLUMNS WHERE TABLE_SCHEMA=DATABASE() AND TABLE_NAME='crm_business_lead' AND COLUMN_NAME='generate_change');
SET @table_exists := (SELECT COUNT(*) FROM information_schema.TABLES WHERE TABLE_SCHEMA=DATABASE() AND TABLE_NAME='crm_business_lead');
SET @ddl := IF(@table_exists > 0 AND @col_exists=0, 'ALTER TABLE crm_business_lead ADD COLUMN generate_change VARCHAR(5) DEFAULT NULL COMMENT ''是否生成签合变更''', 'SELECT 1');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;
SET @col_exists := (SELECT COUNT(*) FROM information_schema.COLUMNS WHERE TABLE_SCHEMA=DATABASE() AND TABLE_NAME='crm_business_lead' AND COLUMN_NAME='signing_due_date');
SET @ddl := IF(@table_exists > 0 AND @col_exists=0, 'ALTER TABLE crm_business_lead ADD COLUMN signing_due_date DATE DEFAULT NULL COMMENT ''审批通过后的签合截止日期''', 'SELECT 1');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;
-- SIGNING_CHANGE_COLUMNS_END

SET @ai_session_archive_missing := (SELECT COUNT(*) FROM information_schema.TABLES t
  WHERE t.TABLE_SCHEMA=DATABASE() AND t.TABLE_NAME='ai_agent_session' AND NOT EXISTS (
    SELECT 1 FROM information_schema.COLUMNS c
    WHERE c.TABLE_SCHEMA=t.TABLE_SCHEMA AND c.TABLE_NAME=t.TABLE_NAME AND c.COLUMN_NAME='archived'));
SET @ddl := IF(@ai_session_archive_missing=1, 'ALTER TABLE ai_agent_session ADD COLUMN archived TINYINT(1) NOT NULL DEFAULT 0', 'SELECT 1');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @ai_check_template_exists := (SELECT COUNT(*) FROM information_schema.TABLES
  WHERE TABLE_SCHEMA=DATABASE() AND TABLE_NAME='ai_agent_check_template');
SET @col_exists := (SELECT COUNT(*) FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA=DATABASE() AND TABLE_NAME='ai_agent_check_template' AND COLUMN_NAME='description_override');
SET @ddl := IF(@ai_check_template_exists=1 AND @col_exists=0,
  'ALTER TABLE ai_agent_check_template ADD COLUMN description_override TEXT', 'SELECT 1');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @col_exists := (SELECT COUNT(*) FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA=DATABASE() AND TABLE_NAME='ai_agent_check_template' AND COLUMN_NAME='deleted_at');
SET @ddl := IF(@ai_check_template_exists=1 AND @col_exists=0,
  'ALTER TABLE ai_agent_check_template ADD COLUMN deleted_at DATETIME DEFAULT NULL', 'SELECT 1');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @ai_check_snapshot_missing := (SELECT COUNT(*) FROM information_schema.TABLES t
  WHERE t.TABLE_SCHEMA=DATABASE() AND t.TABLE_NAME='ai_agent_run' AND NOT EXISTS (
    SELECT 1 FROM information_schema.COLUMNS c
    WHERE c.TABLE_SCHEMA=t.TABLE_SCHEMA AND c.TABLE_NAME=t.TABLE_NAME AND c.COLUMN_NAME='audit_template_snapshot'));
SET @ddl := IF(@ai_check_snapshot_missing=1,
  'ALTER TABLE ai_agent_run ADD COLUMN audit_template_snapshot JSON DEFAULT NULL', 'SELECT 1');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @crm_business_promotion_exists := (SELECT COUNT(*) FROM information_schema.TABLES WHERE TABLE_SCHEMA=DATABASE() AND TABLE_NAME='crm_business_promotion');
SET @col_exists := (SELECT COUNT(*) FROM information_schema.COLUMNS WHERE TABLE_SCHEMA=DATABASE() AND TABLE_NAME='crm_business_promotion' AND COLUMN_NAME='expected_sign_date');
SET @ddl := IF(@crm_business_promotion_exists > 0 AND @col_exists=0, 'ALTER TABLE crm_business_promotion ADD COLUMN expected_sign_date DATETIME DEFAULT NULL COMMENT ''预计签署时间'' AFTER is_contract_signed', 'SELECT 1');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;
SET @col_exists := (SELECT COUNT(*) FROM information_schema.COLUMNS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'crm_business_promotion' AND COLUMN_NAME = 'promotion_type');
SET @ddl := IF(@crm_business_promotion_exists > 0 AND @col_exists = 0, 'ALTER TABLE crm_business_promotion ADD COLUMN promotion_type VARCHAR(20) DEFAULT NULL COMMENT ''推广类型''', 'SELECT 1');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @col_exists := (SELECT COUNT(*) FROM information_schema.COLUMNS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'crm_business_promotion' AND COLUMN_NAME = 'last_action_date');
SET @ddl := IF(@crm_business_promotion_exists > 0 AND @col_exists = 0, 'ALTER TABLE crm_business_promotion ADD COLUMN last_action_date DATE DEFAULT NULL COMMENT ''最近跟进日期''', 'SELECT 1');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;
SET @col_exists := (SELECT COUNT(*) FROM information_schema.COLUMNS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'crm_business_promotion' AND COLUMN_NAME = 'next_contact_date');
SET @ddl := IF(@crm_business_promotion_exists > 0 AND @col_exists = 0, 'ALTER TABLE crm_business_promotion ADD COLUMN next_contact_date DATE DEFAULT NULL COMMENT ''下次联络日期''', 'SELECT 1');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;
SET @col_exists := (SELECT COUNT(*) FROM information_schema.COLUMNS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'crm_business_promotion' AND COLUMN_NAME = 'next_contact_plan');
SET @ddl := IF(@crm_business_promotion_exists > 0 AND @col_exists = 0, 'ALTER TABLE crm_business_promotion ADD COLUMN next_contact_plan VARCHAR(1000) DEFAULT NULL COMMENT ''后续联络计划''', 'SELECT 1');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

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
SET @crm_forecast_upload_exists := (SELECT COUNT(*) FROM information_schema.TABLES
                                    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'crm_forecast_upload');
SET @crm_customer_service_done_exists := (SELECT COUNT(*) FROM information_schema.TABLES
                                          WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'crm_customer_service_done');
SET @crm_completed_data_exists := (SELECT COUNT(*) FROM information_schema.TABLES
                                   WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'crm_completed_data');
SET @crm_business_lead_exists := (SELECT COUNT(*) FROM information_schema.TABLES
                                  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'crm_business_lead');
-- 线索签署填报及已完成新签关联
SET @col_exists := (SELECT COUNT(*) FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'crm_business_lead' AND COLUMN_NAME = 'lead_status');
SET @ddl := IF(@crm_business_lead_exists > 0 AND @col_exists = 0,
    'ALTER TABLE crm_business_lead ADD COLUMN lead_status VARCHAR(20) DEFAULT NULL COMMENT ''线索状态''',
    'SELECT ''crm_business_lead.lead_status already present or table pending creation'' AS msg');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @col_exists := (SELECT COUNT(*) FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'crm_business_lead' AND COLUMN_NAME = 'output_amount');
SET @ddl := IF(@crm_business_lead_exists > 0 AND @col_exists = 0,
    'ALTER TABLE crm_business_lead ADD COLUMN output_amount DECIMAL(18,2) DEFAULT NULL COMMENT ''产出金额(万元)''',
    'SELECT ''crm_business_lead.output_amount already present or table pending creation'' AS msg');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @col_exists := (SELECT COUNT(*) FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'crm_business_lead' AND COLUMN_NAME = 'contract_signed');
SET @ddl := IF(@crm_business_lead_exists > 0 AND @col_exists = 0,
    'ALTER TABLE crm_business_lead ADD COLUMN contract_signed VARCHAR(5) DEFAULT NULL COMMENT ''是否签署合同''',
    'SELECT ''crm_business_lead.contract_signed already present or table pending creation'' AS msg');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @col_exists := (SELECT COUNT(*) FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'crm_business_lead' AND COLUMN_NAME = 'contract_no');
SET @ddl := IF(@crm_business_lead_exists > 0 AND @col_exists = 0,
    'ALTER TABLE crm_business_lead ADD COLUMN contract_no VARCHAR(100) DEFAULT NULL COMMENT ''合同编号''',
    'SELECT ''crm_business_lead.contract_no already present or table pending creation'' AS msg');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @col_exists := (SELECT COUNT(*) FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'crm_business_lead' AND COLUMN_NAME = 'contract_customer');
SET @ddl := IF(@crm_business_lead_exists > 0 AND @col_exists = 0,
    'ALTER TABLE crm_business_lead ADD COLUMN contract_customer VARCHAR(200) DEFAULT NULL COMMENT ''合同客户''',
    'SELECT ''crm_business_lead.contract_customer already present or table pending creation'' AS msg');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @col_exists := (SELECT COUNT(*) FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'crm_business_lead' AND COLUMN_NAME = 'contract_product');
SET @ddl := IF(@crm_business_lead_exists > 0 AND @col_exists = 0,
    'ALTER TABLE crm_business_lead ADD COLUMN contract_product VARCHAR(200) DEFAULT NULL COMMENT ''合同产品''',
    'SELECT ''crm_business_lead.contract_product already present or table pending creation'' AS msg');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @crm_bid_info_exists := (SELECT COUNT(*) FROM information_schema.TABLES
                             WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'crm_bid_info');

-- 新签预测金额保留16位整数，并扩展小数精度。
SET @sign_forecast_amount_upgrade := (SELECT COUNT(*) FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'crm_sign_forecast'
      AND COLUMN_NAME IN ('signedAmount','estimatedAmount','firstInvoiceAmount','annualInvoiceAmount','annualPaymentAmount')
      AND COLUMN_TYPE = 'decimal(18,2)');
SET @ddl := IF(@sign_forecast_amount_upgrade > 0,
    'ALTER TABLE crm_sign_forecast
        MODIFY COLUMN signedAmount DECIMAL(46,30) DEFAULT NULL,
        MODIFY COLUMN estimatedAmount DECIMAL(46,30) DEFAULT NULL,
        MODIFY COLUMN firstInvoiceAmount DECIMAL(46,30) DEFAULT NULL,
        MODIFY COLUMN annualInvoiceAmount DECIMAL(46,30) DEFAULT NULL,
        MODIFY COLUMN annualPaymentAmount DECIMAL(46,30) DEFAULT NULL',
    'SELECT 1');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- 中标时间文案升级，兼容旧库数据。
SET @ddl := IF(@crm_bid_info_exists > 0,
    'UPDATE crm_bid_info SET bid_time_type = ''本周中标'' WHERE bid_time_type = ''本周新增''',
    'SELECT 1');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- 中标信息以线索编号作为业务主键。旧库若已有重复线索编号，先保留数据并输出提示，
-- 应清理重复值后再次执行本脚本；无重复值时自动补唯一索引。
SET @bid_info_duplicate_count := 0;
SET @ddl := IF(@crm_bid_info_exists > 0,
    'SELECT COUNT(*) INTO @bid_info_duplicate_count FROM (SELECT lead_number FROM crm_bid_info WHERE lead_number IS NOT NULL GROUP BY lead_number HAVING COUNT(*) > 1) duplicate_leads',
    'SELECT 0');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;
SET @idx_exists := (SELECT COUNT(*) FROM information_schema.STATISTICS
                    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'crm_bid_info' AND INDEX_NAME = 'uk_bid_info_lead_number');
SET @ddl := IF(@crm_bid_info_exists > 0 AND @idx_exists = 0 AND @bid_info_duplicate_count = 0,
    'ALTER TABLE crm_bid_info ADD UNIQUE INDEX uk_bid_info_lead_number (lead_number)',
    'SELECT ''crm_bid_info unique lead-number index already exists or duplicate lead numbers need cleanup'' AS msg');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- 中标信息下线不再使用的 5 个字段，兼容只剩部分旧列的数据库。
SET @bid_info_drop_columns := (SELECT GROUP_CONCAT(CONCAT('DROP COLUMN `', COLUMN_NAME, '`') ORDER BY ORDINAL_POSITION SEPARATOR ', ')
    FROM information_schema.COLUMNS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'crm_bid_info'
      AND COLUMN_NAME IN ('business_line','system_lead_category','lead_income_type','contract_gross_profit','performance_attribution'));
SET @ddl := IF(@bid_info_drop_columns IS NULL, 'SELECT 1', CONCAT('ALTER TABLE crm_bid_info ', @bid_info_drop_columns));
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- 线索跟进移除关注标识。
SET @col_exists := (SELECT COUNT(*) FROM information_schema.COLUMNS
                    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'crm_business_lead' AND COLUMN_NAME = 'focus_flag');
SET @ddl := IF(@col_exists > 0,
    'ALTER TABLE crm_business_lead DROP COLUMN focus_flag',
    'SELECT ''crm_business_lead.focus_flag already absent'' AS msg');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- 20261125 线索变更复用原审批表，旧记录默认签合变更。
SET @lead_change_exists := (SELECT COUNT(*) FROM information_schema.TABLES WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'crm_signing_change');
SET @col_exists := (SELECT COUNT(*) FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'crm_signing_change' AND COLUMN_NAME = 'change_type');
SET @ddl := IF(@lead_change_exists > 0 AND @col_exists = 0,
    'ALTER TABLE crm_signing_change ADD COLUMN change_type VARCHAR(100) NOT NULL DEFAULT ''签合变更'' COMMENT ''变更类型(投标变更/签合变更)''', 'SELECT 1');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- 20261125 线索变更类型（按当前阶段初始化派生字段，不补造五桩完成日期）。
SET @col_exists := (SELECT COUNT(*) FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'crm_business_lead' AND COLUMN_NAME = 'change_type');
SET @ddl := IF(@crm_business_lead_exists > 0 AND @col_exists = 0,
    'ALTER TABLE crm_business_lead ADD COLUMN change_type VARCHAR(100) DEFAULT NULL COMMENT ''变更类型(投标变更/签合变更)''', 'SELECT 1');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;
SET @ddl := IF(@crm_business_lead_exists > 0 AND @col_exists = 0,
    'UPDATE crm_business_lead SET change_type = CASE WHEN COALESCE(lead_status, '''') = ''放弃'' OR contract_signed = ''是'' THEN NULL WHEN lead_status = ''中标'' OR current_stage = ''投果-中标'' THEN ''签合变更'' WHEN current_stage = ''投标'' THEN ''投标变更'' END, cycle_days = CASE WHEN current_stage IN (''立项'',''交流'',''预算'') THEN 28 WHEN current_stage = ''报价'' THEN 56 WHEN current_stage = ''投标'' THEN 14 WHEN current_stage = ''投果-中标'' THEN 42 END, expected_completion_date = DATE_ADD(DATE(stake_date), INTERVAL cycle_days DAY), update_time = update_time', 'SELECT 1');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- 20261125 五桩日期迁移：仅新增列当次按旧执行项回填，不覆盖新值，也不在重放时复活已清空的日期。
SET @col_exists := (SELECT COUNT(*) FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'crm_business_lead' AND COLUMN_NAME = 'decision_maker_stake_date');
SET @ddl := IF(@crm_business_lead_exists > 0 AND @col_exists = 0,
    'ALTER TABLE crm_business_lead ADD COLUMN decision_maker_stake_date DATETIME DEFAULT NULL COMMENT ''搞清核心决策人打桩日期''', 'SELECT 1');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;
SET @ddl := IF(@crm_business_lead_exists > 0 AND @col_exists = 0,
    'UPDATE crm_business_lead SET decision_maker_stake_date = five_stake_date, update_time = update_time WHERE TRIM(five_stake_execution) = ''搞清核心决策人'' AND five_stake_date IS NOT NULL AND decision_maker_stake_date IS NULL', 'SELECT 1');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @col_exists := (SELECT COUNT(*) FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'crm_business_lead' AND COLUMN_NAME = 'competitor_stake_date');
SET @ddl := IF(@crm_business_lead_exists > 0 AND @col_exists = 0,
    'ALTER TABLE crm_business_lead ADD COLUMN competitor_stake_date DATETIME DEFAULT NULL COMMENT ''搞清最主要竞争对手打桩日期''', 'SELECT 1');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;
SET @ddl := IF(@crm_business_lead_exists > 0 AND @col_exists = 0,
    'UPDATE crm_business_lead SET competitor_stake_date = five_stake_date, update_time = update_time WHERE TRIM(five_stake_execution) = ''搞清最主要竞争对手'' AND five_stake_date IS NOT NULL AND competitor_stake_date IS NULL', 'SELECT 1');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @col_exists := (SELECT COUNT(*) FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'crm_business_lead' AND COLUMN_NAME = 'higher_price_plan_stake_date');
SET @ddl := IF(@crm_business_lead_exists > 0 AND @col_exists = 0,
    'ALTER TABLE crm_business_lead ADD COLUMN higher_price_plan_stake_date DATETIME DEFAULT NULL COMMENT ''谋定更高价格方案打桩日期''', 'SELECT 1');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;
SET @ddl := IF(@crm_business_lead_exists > 0 AND @col_exists = 0,
    'UPDATE crm_business_lead SET higher_price_plan_stake_date = five_stake_date, update_time = update_time WHERE TRIM(five_stake_execution) = ''谋定更高价格方案'' AND five_stake_date IS NOT NULL AND higher_price_plan_stake_date IS NULL', 'SELECT 1');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @col_exists := (SELECT COUNT(*) FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'crm_business_lead' AND COLUMN_NAME = 'winning_plan_stake_date');
SET @ddl := IF(@crm_business_lead_exists > 0 AND @col_exists = 0,
    'ALTER TABLE crm_business_lead ADD COLUMN winning_plan_stake_date DATETIME DEFAULT NULL COMMENT ''谋定中标方案打桩日期''', 'SELECT 1');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;
SET @ddl := IF(@crm_business_lead_exists > 0 AND @col_exists = 0,
    'UPDATE crm_business_lead SET winning_plan_stake_date = five_stake_date, update_time = update_time WHERE TRIM(five_stake_execution) = ''谋定中标方案'' AND five_stake_date IS NOT NULL AND winning_plan_stake_date IS NULL', 'SELECT 1');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @col_exists := (SELECT COUNT(*) FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'crm_business_lead' AND COLUMN_NAME = 'influence_decision_maker_stake_date');
SET @ddl := IF(@crm_business_lead_exists > 0 AND @col_exists = 0,
    'ALTER TABLE crm_business_lead ADD COLUMN influence_decision_maker_stake_date DATETIME DEFAULT NULL COMMENT ''拿谋定方案去影响核心决策人打桩日期''', 'SELECT 1');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;
SET @ddl := IF(@crm_business_lead_exists > 0 AND @col_exists = 0,
    'UPDATE crm_business_lead SET influence_decision_maker_stake_date = five_stake_date, update_time = update_time WHERE TRIM(five_stake_execution) = ''拿谋定方案去影响核心决策人'' AND five_stake_date IS NOT NULL AND influence_decision_maker_stake_date IS NULL', 'SELECT 1');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- 推广产品选项更名，并同步存量线索，避免旧值无法再次编辑。
SET @ddl := IF(@crm_business_lead_exists > 0,
    'UPDATE crm_business_lead SET promotion_product = ''新品推广-征信'' WHERE promotion_product = ''制度升级-征信''',
    'SELECT 1');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- 线索跟进新增三个周报提交必填判断字段；旧数据保留为空，待负责人补录后方可提交。
SET @col_exists := (SELECT COUNT(*) FROM information_schema.COLUMNS
                    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'crm_business_lead' AND COLUMN_NAME = 'customer_has_budget');
SET @ddl := IF(@crm_business_lead_exists > 0 AND @col_exists = 0,
    'ALTER TABLE crm_business_lead ADD COLUMN customer_has_budget VARCHAR(5) DEFAULT NULL COMMENT ''客户是否有预算(是/否)'' AFTER five_stake_review_date',
    'SELECT ''crm_business_lead.customer_has_budget already exists'' AS msg');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- 仅重命名“客户是否有意向厂商”为“我司是否是意向厂商”，保留原列数据。
SET @old_col_exists := (SELECT COUNT(*) FROM information_schema.COLUMNS
                        WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'crm_business_lead' AND COLUMN_NAME = 'customer_has_intended_vendor');
SET @new_col_exists := (SELECT COUNT(*) FROM information_schema.COLUMNS
                        WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'crm_business_lead' AND COLUMN_NAME = 'our_company_is_intended_vendor');
SET @ddl := IF(@crm_business_lead_exists > 0 AND @old_col_exists > 0 AND @new_col_exists = 0,
    'ALTER TABLE crm_business_lead CHANGE COLUMN customer_has_intended_vendor our_company_is_intended_vendor VARCHAR(5) DEFAULT NULL COMMENT ''我司是否是意向厂商(是/否)''',
    'SELECT ''crm_business_lead vendor field rename skipped'' AS msg');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @old_col_exists := (SELECT COUNT(*) FROM information_schema.COLUMNS
                        WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'crm_business_lead' AND COLUMN_NAME = 'customer_has_intended_vendor');
SET @new_col_exists := (SELECT COUNT(*) FROM information_schema.COLUMNS
                        WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'crm_business_lead' AND COLUMN_NAME = 'our_company_is_intended_vendor');
SET @ddl := IF(@crm_business_lead_exists > 0 AND @new_col_exists = 0,
    'ALTER TABLE crm_business_lead ADD COLUMN our_company_is_intended_vendor VARCHAR(5) DEFAULT NULL COMMENT ''我司是否是意向厂商(是/否)'' AFTER customer_has_budget',
    'SELECT ''crm_business_lead.our_company_is_intended_vendor already exists'' AS msg');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- 极端情况下新旧列同时存在：先合并旧值，再删除旧列，确保只保留新名称。
SET @old_col_exists := (SELECT COUNT(*) FROM information_schema.COLUMNS
                        WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'crm_business_lead' AND COLUMN_NAME = 'customer_has_intended_vendor');
SET @new_col_exists := (SELECT COUNT(*) FROM information_schema.COLUMNS
                        WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'crm_business_lead' AND COLUMN_NAME = 'our_company_is_intended_vendor');
SET @ddl := IF(@crm_business_lead_exists > 0 AND @old_col_exists > 0 AND @new_col_exists > 0,
    'UPDATE crm_business_lead SET our_company_is_intended_vendor = COALESCE(our_company_is_intended_vendor, customer_has_intended_vendor)',
    'SELECT ''crm_business_lead vendor field merge skipped'' AS msg');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;
SET @ddl := IF(@crm_business_lead_exists > 0 AND @old_col_exists > 0 AND @new_col_exists > 0,
    'ALTER TABLE crm_business_lead DROP COLUMN customer_has_intended_vendor',
    'SELECT ''crm_business_lead old vendor field already absent'' AS msg');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @col_exists := (SELECT COUNT(*) FROM information_schema.COLUMNS
                    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'crm_business_lead' AND COLUMN_NAME = 'project_has_handshake');
SET @ddl := IF(@crm_business_lead_exists > 0 AND @col_exists = 0,
    'ALTER TABLE crm_business_lead ADD COLUMN project_has_handshake VARCHAR(5) DEFAULT NULL COMMENT ''工程是否握手(是/否)'' AFTER our_company_is_intended_vendor',
    'SELECT ''crm_business_lead.project_has_handshake already exists'' AS msg');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- 统一历史打桩情况文案，避免旧值不在新下拉选项中而无法编辑。
SET @ddl := IF(@crm_business_lead_exists > 0,
    'UPDATE crm_business_lead SET stake_status = ''预算获取'' WHERE stake_status = ''预算获知''',
    'SELECT 1');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- 已完成共享快照按 user_id 做组长可见/可写过滤；兼容旧库补列并回填。
SET @col_exists := (SELECT COUNT(*) FROM information_schema.COLUMNS
                    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'crm_completed_data' AND COLUMN_NAME = 'responsible_user_id');
SET @ddl := IF(@crm_completed_data_exists > 0 AND @col_exists = 0,
    'ALTER TABLE crm_completed_data ADD COLUMN responsible_user_id BIGINT DEFAULT NULL COMMENT ''责任人用户ID(冗余)'' AFTER responsible',
    'SELECT ''crm_completed_data.responsible_user_id already exists'' AS msg');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @idx_exists := (SELECT COUNT(*) FROM information_schema.STATISTICS
                    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'crm_completed_data' AND INDEX_NAME = 'idx_completed_responsible_user');
SET @ddl := IF(@crm_completed_data_exists > 0 AND @idx_exists = 0,
    'ALTER TABLE crm_completed_data ADD INDEX idx_completed_responsible_user (responsible_user_id)',
    'SELECT ''crm_completed_data.idx_completed_responsible_user already exists'' AS msg');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @ddl := IF(@crm_completed_data_exists > 0,
    'UPDATE crm_completed_data d JOIN sys_user u ON u.nick_name = (d.responsible COLLATE utf8mb4_general_ci) AND u.status = ''0'' AND u.del_flag = ''0'' SET d.responsible_user_id = u.user_id WHERE d.responsible_user_id IS NULL AND d.responsible IS NOT NULL AND d.responsible <> ''''',
    'SELECT ''crm_completed_data does not exist yet'' AS msg');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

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

-- 旧版唯一键包含 responsible_user_id，NULL 责任人数据可重复存在；
-- 必须先删除旧索引再回填责任人，否则多行 NULL 回填为同一用户时会触发 1062。
-- 脚本后续会按共享快照业务键去重并重建最终唯一索引。
SET @idx_exists := (SELECT COUNT(*) FROM information_schema.STATISTICS
                    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'crm_forecast_data' AND INDEX_NAME = 'uk_forecast_business');
SET @ddl := IF(@crm_forecast_data_exists > 0 AND @idx_exists > 0,
    'ALTER TABLE crm_forecast_data DROP INDEX uk_forecast_business',
    'SELECT 1');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @ddl := IF(@crm_forecast_data_exists > 0,
    'UPDATE crm_forecast_data d JOIN sys_user u ON u.nick_name = (d.responsible COLLATE utf8mb4_general_ci) AND u.status = ''0'' AND u.del_flag = ''0'' SET d.responsible_user_id = u.user_id, d.responsible_dept_id = u.dept_id WHERE d.responsible_user_id IS NULL OR d.responsible_dept_id IS NULL',
    'SELECT 1');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @col_exists := (SELECT COUNT(*) FROM information_schema.COLUMNS
                    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'crm_patch' AND COLUMN_NAME = 'service_manager_user_id');
SET @ddl := IF(@crm_patch_exists > 0 AND @col_exists = 0,
    'ALTER TABLE crm_patch ADD COLUMN service_manager_user_id BIGINT DEFAULT NULL COMMENT ''服务经理用户ID''',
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

-- 补丁任务和明细允许 100 字符，信息表同步扩容，避免创建成功后下发失败。
-- 只扩不缩，并保留旧库的 NULL 属性；NOT NULL 仍由后面的业务主键校验处理。
SET @patch_version_length := (SELECT CHARACTER_MAXIMUM_LENGTH FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'crm_patch' AND COLUMN_NAME = 'patch_version');
SET @patch_version_nullable := (SELECT IS_NULLABLE FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'crm_patch' AND COLUMN_NAME = 'patch_version');
SET @ddl := IF(@patch_version_length < 100,
    CONCAT('ALTER TABLE crm_patch MODIFY COLUMN patch_version VARCHAR(100) ',
        IF(@patch_version_nullable = 'YES', 'NULL', 'NOT NULL'), ' DEFAULT '''' COMMENT ''补丁版本号'''),
    'SELECT 1'); PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- crm_patch_task_detail 补齐现行 mapper 所需、但旧表结构缺失的列
-- （旧库该表建于补丁下发明细加列之前，缺 version/suggest_update_time，
--   导致 selectDetailsByServiceManager 与 selectUnifiedMyTasks 的 UNION 报 Unknown column）
SET @col_exists := (SELECT COUNT(*) FROM information_schema.COLUMNS
                    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'crm_patch_task_detail' AND COLUMN_NAME = 'version');
SET @ddl := IF(@crm_patch_task_detail_exists > 0 AND @col_exists = 0,
    'ALTER TABLE crm_patch_task_detail ADD COLUMN version VARCHAR(20) DEFAULT '''' COMMENT ''版本'' AFTER product_module',
    'SELECT 1'); PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @col_exists := (SELECT COUNT(*) FROM information_schema.COLUMNS
                    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'crm_patch_task_detail' AND COLUMN_NAME = 'suggest_update_time');
SET @ddl := IF(@crm_patch_task_detail_exists > 0 AND @col_exists = 0,
    'ALTER TABLE crm_patch_task_detail ADD COLUMN suggest_update_time DATETIME DEFAULT NULL COMMENT ''建议更新时间'' AFTER patch_version',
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
SET @col_exists := (SELECT COUNT(*) FROM information_schema.COLUMNS
                    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'crm_invoice' AND COLUMN_NAME = 'actual_invoice_time');
SET @ddl := IF(@crm_invoice_exists > 0 AND @col_exists > 0,
    'ALTER TABLE crm_invoice DROP COLUMN actual_invoice_time',
    'SELECT 1'); PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;
SET @idx_exists := (SELECT COUNT(*) FROM information_schema.STATISTICS
                    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'crm_invoice' AND INDEX_NAME = 'uk_invoice_customer_round');
SET @ddl := IF(@crm_invoice_exists > 0,
    'SELECT COUNT(*) INTO @duplicate_business_keys FROM (SELECT customer_name, payment_round FROM crm_invoice GROUP BY customer_name, payment_round HAVING COUNT(*) > 1) invoice_duplicates',
    'SET @duplicate_business_keys := 0');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;
SET @ddl := IF(@crm_invoice_exists > 0 AND @idx_exists = 0 AND @duplicate_business_keys = 0,
    'ALTER TABLE crm_invoice ADD UNIQUE INDEX uk_invoice_customer_round (customer_name, payment_round)',
    'SELECT ''crm_invoice unique business index already exists or duplicate business keys need cleanup'' AS msg');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @crm_payment_exists := (SELECT COUNT(*) FROM information_schema.TABLES
                            WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'crm_payment');
SET @ddl := IF(@crm_payment_exists > 0,
    'ALTER TABLE crm_payment MODIFY COLUMN responsible VARCHAR(50) DEFAULT '''' COMMENT ''客户经理'', MODIFY COLUMN responsible_user_id BIGINT DEFAULT NULL COMMENT ''客户经理用户ID'', MODIFY COLUMN change_count INT DEFAULT NULL COMMENT ''本次变更次数''',
    'SELECT 1'); PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;
SET @ddl := IF(@crm_payment_exists > 0,
    'UPDATE crm_payment SET change_count = NULL WHERE change_count = 0',
    'SELECT 1'); PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;
SET @col_exists := (SELECT COUNT(*) FROM information_schema.COLUMNS
                    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'crm_payment' AND COLUMN_NAME = 'actual_payment_time');
SET @ddl := IF(@crm_payment_exists > 0 AND @col_exists > 0,
    'ALTER TABLE crm_payment DROP COLUMN actual_payment_time',
    'SELECT 1'); PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;
SET @idx_exists := (SELECT COUNT(*) FROM information_schema.STATISTICS
                    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'crm_payment' AND INDEX_NAME = 'uk_payment_customer_round');
SET @ddl := IF(@crm_payment_exists > 0,
    'SELECT COUNT(*) INTO @duplicate_business_keys FROM (SELECT customer_name, payment_round FROM crm_payment GROUP BY customer_name, payment_round HAVING COUNT(*) > 1) payment_duplicates',
    'SET @duplicate_business_keys := 0');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;
SET @ddl := IF(@crm_payment_exists > 0 AND @idx_exists = 0 AND @duplicate_business_keys = 0,
    'ALTER TABLE crm_payment ADD UNIQUE INDEX uk_payment_customer_round (customer_name, payment_round)',
    'SELECT ''crm_payment unique business index already exists or duplicate business keys need cleanup'' AS msg');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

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

-- 旧库的分配人解决方案长度不足，追平建表定义，保留原有内容。
SET @ddl := IF(EXISTS (SELECT 1 FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'crm_issue'
      AND COLUMN_NAME = 'assigner_solution' AND DATA_TYPE = 'varchar'),
    'ALTER TABLE crm_issue MODIFY COLUMN assigner_solution TEXT COMMENT ''分配人解决方案''',
    'SELECT ''crm_issue.assigner_solution already widened or table absent'' AS msg');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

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


-- 2026-08 客服看板优化：开票预计时间、变更审批审计、客户服务计划、问题星标。
SET @crm_invoice_change_exists := (SELECT COUNT(*) FROM information_schema.TABLES
                                    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'crm_invoice_change');
SET @crm_payment_change_exists := (SELECT COUNT(*) FROM information_schema.TABLES
                                    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'crm_payment_change');
SET @crm_customer_service_exists := (SELECT COUNT(*) FROM information_schema.TABLES
                                      WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'crm_customer_service');

SET @col_exists := (SELECT COUNT(*) FROM information_schema.COLUMNS
                    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'crm_invoice' AND COLUMN_NAME = 'expected_invoice_time');
SET @ddl := IF(@crm_invoice_exists > 0 AND @col_exists = 0,
    'ALTER TABLE crm_invoice ADD COLUMN expected_invoice_time DATE DEFAULT NULL COMMENT ''预计开票时间'' AFTER focus',
    'SELECT 1'); PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @crm_payment_exists := (SELECT COUNT(*) FROM information_schema.TABLES
                            WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'crm_payment');
SET @col_exists := (SELECT COUNT(*) FROM information_schema.COLUMNS
                    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'crm_payment' AND COLUMN_NAME = 'expected_payment_time');
SET @ddl := IF(@crm_payment_exists > 0 AND @col_exists = 0,
    'ALTER TABLE crm_payment ADD COLUMN expected_payment_time DATE DEFAULT NULL COMMENT ''预计回款时间'' AFTER focus',
    'SELECT 1'); PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @col_exists := (SELECT COUNT(*) FROM information_schema.COLUMNS
                    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'crm_issue' AND COLUMN_NAME = 'is_starred');
SET @ddl := IF(@crm_issue_exists > 0 AND @col_exists = 0,
    'ALTER TABLE crm_issue ADD COLUMN is_starred TINYINT(1) NOT NULL DEFAULT 0 COMMENT ''是否星标'' AFTER submit_status',
    'SELECT 1'); PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @col_exists := (SELECT COUNT(*) FROM information_schema.COLUMNS
                    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'crm_issue' AND COLUMN_NAME = 'registrant');
SET @ddl := IF(@crm_issue_exists > 0 AND @col_exists = 0,
    'ALTER TABLE crm_issue ADD COLUMN registrant VARCHAR(200) DEFAULT NULL COMMENT ''登记人'' AFTER estimated_hours',
    'SELECT 1'); PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;
SET @col_exists := (SELECT COUNT(*) FROM information_schema.COLUMNS
                    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'crm_issue' AND COLUMN_NAME = 'registrant_user_id');
SET @ddl := IF(@crm_issue_exists > 0 AND @col_exists = 0,
    'ALTER TABLE crm_issue ADD COLUMN registrant_user_id BIGINT DEFAULT NULL COMMENT ''登记人用户ID'' AFTER registrant',
    'SELECT 1'); PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;
SET @ddl := IF(@crm_issue_exists > 0,
    'UPDATE crm_issue i JOIN sys_user u ON u.nick_name = (i.registrant COLLATE utf8mb4_general_ci) AND u.del_flag = ''0'' SET i.registrant_user_id = u.user_id WHERE i.registrant_user_id IS NULL AND i.registrant IS NOT NULL AND i.registrant <> ''''',
    'SELECT 1'); PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- 第一次应开票/回款时间由源单据变更次数自动回填；客户名称一并参与匹配，避免相同笔次串客户。
SET @ddl := IF(@crm_invoice_exists > 0 AND @crm_invoice_change_exists > 0,
    'UPDATE crm_invoice i LEFT JOIN (SELECT customer_name, change_round, MAX(first_invoice_time) AS first_time FROM crm_invoice_change WHERE change_count = 1 AND status = ''已完结'' AND (approval_conclusion IS NULL OR approval_conclusion = '''' OR approval_conclusion = ''通过'') GROUP BY customer_name, change_round) c ON c.customer_name = i.customer_name AND c.change_round = i.payment_round SET i.first_invoice_time = CASE WHEN i.change_count IS NULL OR i.change_count IN (0, 1) THEN i.invoice_due_date ELSE c.first_time END',
    'SELECT 1'); PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;
SET @ddl := IF(@crm_payment_exists > 0 AND @crm_payment_change_exists > 0,
    'UPDATE crm_payment p LEFT JOIN (SELECT customer_name, change_round, MAX(first_payment_time) AS first_time FROM crm_payment_change WHERE change_count = 1 AND status = ''已完结'' AND (approval_conclusion IS NULL OR approval_conclusion = '''' OR approval_conclusion = ''通过'') GROUP BY customer_name, change_round) c ON c.customer_name = p.customer_name AND c.change_round = p.payment_round SET p.first_payment_time = CASE WHEN p.change_count IS NULL OR p.change_count IN (0, 1) THEN p.payment_due_date ELSE c.first_time END',
    'SELECT 1'); PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- 开票/回款变更审批留痕字段逐列补齐，兼容已处于部分升级状态的数据库。
SET @col_exists := (SELECT COUNT(*) FROM information_schema.COLUMNS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'crm_invoice_change' AND COLUMN_NAME = 'approver_user_id');
SET @ddl := IF(@crm_invoice_change_exists > 0 AND @col_exists = 0, 'ALTER TABLE crm_invoice_change ADD COLUMN approver_user_id BIGINT DEFAULT NULL COMMENT ''审批人用户ID'' AFTER approval_result', 'SELECT 1');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;
SET @col_exists := (SELECT COUNT(*) FROM information_schema.COLUMNS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'crm_invoice_change' AND COLUMN_NAME = 'approver_name');
SET @ddl := IF(@crm_invoice_change_exists > 0 AND @col_exists = 0, 'ALTER TABLE crm_invoice_change ADD COLUMN approver_name VARCHAR(100) DEFAULT '''' COMMENT ''审批人'' AFTER approver_user_id', 'SELECT 1');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;
SET @col_exists := (SELECT COUNT(*) FROM information_schema.COLUMNS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'crm_invoice_change' AND COLUMN_NAME = 'approval_method');
SET @ddl := IF(@crm_invoice_change_exists > 0 AND @col_exists = 0, 'ALTER TABLE crm_invoice_change ADD COLUMN approval_method VARCHAR(50) DEFAULT '''' COMMENT ''审批方式'' AFTER approver_name', 'SELECT 1');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;
SET @col_exists := (SELECT COUNT(*) FROM information_schema.COLUMNS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'crm_invoice_change' AND COLUMN_NAME = 'approval_operator_user_id');
SET @ddl := IF(@crm_invoice_change_exists > 0 AND @col_exists = 0, 'ALTER TABLE crm_invoice_change ADD COLUMN approval_operator_user_id BIGINT DEFAULT NULL COMMENT ''审批操作人用户ID'' AFTER approval_method', 'SELECT 1');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;
SET @col_exists := (SELECT COUNT(*) FROM information_schema.COLUMNS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'crm_invoice_change' AND COLUMN_NAME = 'approval_operator_name');
SET @ddl := IF(@crm_invoice_change_exists > 0 AND @col_exists = 0, 'ALTER TABLE crm_invoice_change ADD COLUMN approval_operator_name VARCHAR(100) DEFAULT '''' COMMENT ''审批操作人'' AFTER approval_operator_user_id', 'SELECT 1');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;
SET @col_exists := (SELECT COUNT(*) FROM information_schema.COLUMNS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'crm_invoice_change' AND COLUMN_NAME = 'approval_conclusion');
SET @ddl := IF(@crm_invoice_change_exists > 0 AND @col_exists = 0, 'ALTER TABLE crm_invoice_change ADD COLUMN approval_conclusion VARCHAR(100) DEFAULT '''' COMMENT ''审批结论'' AFTER approval_operator_name', 'SELECT 1');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @col_exists := (SELECT COUNT(*) FROM information_schema.COLUMNS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'crm_payment_change' AND COLUMN_NAME = 'approver_user_id');
SET @ddl := IF(@crm_payment_change_exists > 0 AND @col_exists = 0, 'ALTER TABLE crm_payment_change ADD COLUMN approver_user_id BIGINT DEFAULT NULL COMMENT ''审批人用户ID'' AFTER approval_result', 'SELECT 1');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;
SET @col_exists := (SELECT COUNT(*) FROM information_schema.COLUMNS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'crm_payment_change' AND COLUMN_NAME = 'approver_name');
SET @ddl := IF(@crm_payment_change_exists > 0 AND @col_exists = 0, 'ALTER TABLE crm_payment_change ADD COLUMN approver_name VARCHAR(100) DEFAULT '''' COMMENT ''审批人'' AFTER approver_user_id', 'SELECT 1');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;
SET @col_exists := (SELECT COUNT(*) FROM information_schema.COLUMNS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'crm_payment_change' AND COLUMN_NAME = 'approval_method');
SET @ddl := IF(@crm_payment_change_exists > 0 AND @col_exists = 0, 'ALTER TABLE crm_payment_change ADD COLUMN approval_method VARCHAR(50) DEFAULT '''' COMMENT ''审批方式'' AFTER approver_name', 'SELECT 1');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;
SET @col_exists := (SELECT COUNT(*) FROM information_schema.COLUMNS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'crm_payment_change' AND COLUMN_NAME = 'approval_operator_user_id');
SET @ddl := IF(@crm_payment_change_exists > 0 AND @col_exists = 0, 'ALTER TABLE crm_payment_change ADD COLUMN approval_operator_user_id BIGINT DEFAULT NULL COMMENT ''审批操作人用户ID'' AFTER approval_method', 'SELECT 1');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;
SET @col_exists := (SELECT COUNT(*) FROM information_schema.COLUMNS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'crm_payment_change' AND COLUMN_NAME = 'approval_operator_name');
SET @ddl := IF(@crm_payment_change_exists > 0 AND @col_exists = 0, 'ALTER TABLE crm_payment_change ADD COLUMN approval_operator_name VARCHAR(100) DEFAULT '''' COMMENT ''审批操作人'' AFTER approval_operator_user_id', 'SELECT 1');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;
SET @col_exists := (SELECT COUNT(*) FROM information_schema.COLUMNS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'crm_payment_change' AND COLUMN_NAME = 'approval_conclusion');
SET @ddl := IF(@crm_payment_change_exists > 0 AND @col_exists = 0, 'ALTER TABLE crm_payment_change ADD COLUMN approval_conclusion VARCHAR(100) DEFAULT '''' COMMENT ''审批结论'' AFTER approval_operator_name', 'SELECT 1');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- 审批不通过不计入正式变更次数；NULL 允许同一笔次多次驳回后重新申请。
SET @ddl := IF(@crm_invoice_change_exists > 0,
    'UPDATE crm_invoice_change SET change_count = NULL WHERE approval_conclusion = ''不通过'' AND change_count IS NOT NULL',
    'SELECT 1'); PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;
SET @ddl := IF(@crm_payment_change_exists > 0,
    'UPDATE crm_payment_change SET change_count = NULL WHERE approval_conclusion = ''不通过'' AND change_count IS NOT NULL',
    'SELECT 1'); PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- 客户服务计划字段：历史完成记录保持可空，新生成任务写入完整计划身份。
SET @col_exists := (SELECT COUNT(*) FROM information_schema.COLUMNS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'crm_customer_service' AND COLUMN_NAME = 'task_confirmed');
SET @ddl := IF(@crm_customer_service_exists > 0 AND @col_exists = 0, 'ALTER TABLE crm_customer_service ADD COLUMN task_confirmed TINYINT(1) NOT NULL DEFAULT 0 COMMENT ''年度任务是否正式确认'' AFTER service_year', 'SELECT 1');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;
SET @col_exists := (SELECT COUNT(*) FROM information_schema.COLUMNS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'crm_customer_service' AND COLUMN_NAME = 'task_confirmed_time');
SET @ddl := IF(@crm_customer_service_exists > 0 AND @col_exists = 0, 'ALTER TABLE crm_customer_service ADD COLUMN task_confirmed_time DATETIME DEFAULT NULL COMMENT ''年度任务正式确认时间'' AFTER task_confirmed', 'SELECT 1');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;
SET @col_exists := (SELECT COUNT(*) FROM information_schema.COLUMNS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'crm_customer_service' AND COLUMN_NAME = 'task_confirmed_by');
SET @ddl := IF(@crm_customer_service_exists > 0 AND @col_exists = 0, 'ALTER TABLE crm_customer_service ADD COLUMN task_confirmed_by BIGINT DEFAULT NULL COMMENT ''年度任务正式确认人ID'' AFTER task_confirmed_time', 'SELECT 1');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;
SET @col_exists := (SELECT COUNT(*) FROM information_schema.COLUMNS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'crm_customer_service' AND COLUMN_NAME = 'task_confirmed_name');
SET @ddl := IF(@crm_customer_service_exists > 0 AND @col_exists = 0, 'ALTER TABLE crm_customer_service ADD COLUMN task_confirmed_name VARCHAR(100) DEFAULT '''' COMMENT ''年度任务正式确认人'' AFTER task_confirmed_by', 'SELECT 1');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @col_exists := (SELECT COUNT(*) FROM information_schema.COLUMNS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'crm_customer_service_done' AND COLUMN_NAME = 'service_requirement_id');
SET @ddl := IF(@crm_customer_service_done_exists > 0 AND @col_exists = 0, 'ALTER TABLE crm_customer_service_done ADD COLUMN service_requirement_id BIGINT DEFAULT NULL COMMENT ''客户服务要求ID'' AFTER remaining_issues', 'SELECT 1');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;
SET @col_exists := (SELECT COUNT(*) FROM information_schema.COLUMNS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'crm_customer_service_done' AND COLUMN_NAME = 'plan_year');
SET @ddl := IF(@crm_customer_service_done_exists > 0 AND @col_exists = 0, 'ALTER TABLE crm_customer_service_done ADD COLUMN plan_year INT DEFAULT NULL COMMENT ''计划年度'' AFTER service_requirement_id', 'SELECT 1');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;
SET @col_exists := (SELECT COUNT(*) FROM information_schema.COLUMNS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'crm_customer_service_done' AND COLUMN_NAME = 'plan_month');
SET @ddl := IF(@crm_customer_service_done_exists > 0 AND @col_exists = 0, 'ALTER TABLE crm_customer_service_done ADD COLUMN plan_month INT DEFAULT NULL COMMENT ''计划月份'' AFTER plan_year', 'SELECT 1');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;
SET @col_exists := (SELECT COUNT(*) FROM information_schema.COLUMNS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'crm_customer_service_done' AND COLUMN_NAME = 'visit_date');
-- 回访日期与完成时间重复，移除旧列；完成时间及其他业务数据保持原值。
SET @ddl := IF(@col_exists > 0, 'ALTER TABLE crm_customer_service_done DROP COLUMN visit_date', 'SELECT 1');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;
SET @col_exists := (SELECT COUNT(*) FROM information_schema.COLUMNS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'crm_customer_service_done' AND COLUMN_NAME = 'visit_contact_person');
SET @ddl := IF(@crm_customer_service_done_exists > 0 AND @col_exists = 0, 'ALTER TABLE crm_customer_service_done ADD COLUMN visit_contact_person VARCHAR(200) DEFAULT NULL COMMENT ''接触人员''', 'SELECT 1');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;
SET @col_exists := (SELECT COUNT(*) FROM information_schema.COLUMNS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'crm_customer_service_done' AND COLUMN_NAME = 'visit_contact_level');
SET @ddl := IF(@crm_customer_service_done_exists > 0 AND @col_exists = 0, 'ALTER TABLE crm_customer_service_done ADD COLUMN visit_contact_level VARCHAR(100) DEFAULT NULL COMMENT ''级别''', 'SELECT 1');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;
SET @col_exists := (SELECT COUNT(*) FROM information_schema.COLUMNS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'crm_customer_service_done' AND COLUMN_NAME = 'visit_contact_department');
SET @ddl := IF(@crm_customer_service_done_exists > 0 AND @col_exists = 0, 'ALTER TABLE crm_customer_service_done ADD COLUMN visit_contact_department VARCHAR(200) DEFAULT NULL COMMENT ''部门''', 'SELECT 1');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;
SET @col_exists := (SELECT COUNT(*) FROM information_schema.COLUMNS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'crm_customer_service_done' AND COLUMN_NAME = 'visit_contact_method');
SET @ddl := IF(@crm_customer_service_done_exists > 0 AND @col_exists = 0, 'ALTER TABLE crm_customer_service_done ADD COLUMN visit_contact_method VARCHAR(100) DEFAULT NULL COMMENT ''接触形式''', 'SELECT 1');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;
SET @col_exists := (SELECT COUNT(*) FROM information_schema.COLUMNS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'crm_customer_service_done' AND COLUMN_NAME = 'visit_email_content');
SET @ddl := IF(@crm_customer_service_done_exists > 0 AND @col_exists = 0, 'ALTER TABLE crm_customer_service_done ADD COLUMN visit_email_content TEXT DEFAULT NULL COMMENT ''回访邮件内容''', 'SELECT 1');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;


-- CUSTOMER_SERVICE_EXPECTED_TIME_BEGIN: 已有库幂等补齐完整预计日期，历史月份保留。
SET @col_exists := (SELECT COUNT(*) FROM information_schema.COLUMNS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'crm_customer_service_done' AND COLUMN_NAME = 'expected_completion_time');
SET @ddl := IF(@crm_customer_service_done_exists > 0 AND @col_exists = 0, 'ALTER TABLE crm_customer_service_done ADD COLUMN expected_completion_time DATETIME DEFAULT NULL COMMENT ''预计完成时间'' AFTER plan_month', 'SELECT 1');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;
-- CUSTOMER_SERVICE_EXPECTED_TIME_END

-- 客户服务每日成功提交快照；空数组表示已提交但无记录，缺行表示无快照。
CREATE TABLE IF NOT EXISTS crm_customer_service_submission (
  user_id BIGINT NOT NULL,
  submission_date DATE NOT NULL,
  submit_time DATETIME NOT NULL,
  snapshot_json JSON NOT NULL,
  PRIMARY KEY (user_id, submission_date)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='客户服务成功提交计划快照';
SET @col_exists := (SELECT COUNT(*) FROM information_schema.COLUMNS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'crm_customer_service_done' AND COLUMN_NAME = 'expected_completion_month');
SET @ddl := IF(@crm_customer_service_done_exists > 0 AND @col_exists = 0, 'ALTER TABLE crm_customer_service_done ADD COLUMN expected_completion_month INT DEFAULT NULL COMMENT ''预计完成月份'' AFTER plan_month', 'SELECT 1');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @col_exists := (SELECT COUNT(*) FROM information_schema.COLUMNS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'crm_customer_service_done' AND COLUMN_NAME = 'plan_sequence');
SET @ddl := IF(@crm_customer_service_done_exists > 0 AND @col_exists = 0, 'ALTER TABLE crm_customer_service_done ADD COLUMN plan_sequence INT DEFAULT NULL COMMENT ''服务次数'' AFTER plan_month', 'SELECT 1');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;
SET @col_exists := (SELECT COUNT(*) FROM information_schema.COLUMNS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'crm_customer_service_done' AND COLUMN_NAME = 'dispatch_date');
SET @ddl := IF(@crm_customer_service_done_exists > 0 AND @col_exists = 0, 'ALTER TABLE crm_customer_service_done ADD COLUMN dispatch_date DATE DEFAULT NULL COMMENT ''任务下发日期'' AFTER plan_sequence', 'SELECT 1');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;
SET @col_exists := (SELECT COUNT(*) FROM information_schema.COLUMNS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'crm_customer_service_done' AND COLUMN_NAME = 'deadline_date');
SET @ddl := IF(@crm_customer_service_done_exists > 0 AND @col_exists = 0, 'ALTER TABLE crm_customer_service_done ADD COLUMN deadline_date DATE DEFAULT NULL COMMENT ''任务截止日期'' AFTER dispatch_date', 'SELECT 1');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;
SET @col_exists := (SELECT COUNT(*) FROM information_schema.COLUMNS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'crm_customer_service_done' AND COLUMN_NAME = 'task_status');
SET @ddl := IF(@crm_customer_service_done_exists > 0 AND @col_exists = 0, 'ALTER TABLE crm_customer_service_done ADD COLUMN task_status VARCHAR(20) DEFAULT '''' COMMENT ''任务状态'' AFTER deadline_date', 'SELECT 1');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;
SET @col_exists := (SELECT COUNT(*) FROM information_schema.COLUMNS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'crm_customer_service_done' AND COLUMN_NAME = 'activated_at');
SET @ddl := IF(@crm_customer_service_done_exists > 0 AND @col_exists = 0, 'ALTER TABLE crm_customer_service_done ADD COLUMN activated_at DATETIME NULL COMMENT ''内部激活时间'' AFTER task_status', 'SELECT 1');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;
SET @col_exists := (SELECT COUNT(*) FROM information_schema.COLUMNS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'crm_customer_service_done' AND COLUMN_NAME = 'system_task_key');
SET @ddl := IF(@crm_customer_service_done_exists > 0 AND @col_exists = 0, 'ALTER TABLE crm_customer_service_done ADD COLUMN system_task_key VARCHAR(200) DEFAULT NULL COMMENT ''系统任务唯一键'' AFTER activated_at', 'SELECT 1');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- 查询与状态扫描索引（按索引名幂等补齐）。
SET @idx_exists := (SELECT COUNT(*) FROM information_schema.STATISTICS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'crm_customer_service' AND INDEX_NAME = 'idx_service_confirmed_year');
SET @ddl := IF(@crm_customer_service_exists > 0 AND @idx_exists = 0, 'ALTER TABLE crm_customer_service ADD INDEX idx_service_confirmed_year (task_confirmed, service_year)', 'SELECT 1');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;
SET @idx_exists := (SELECT COUNT(*) FROM information_schema.STATISTICS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'crm_contract' AND INDEX_NAME = 'idx_contract_sign_focus');
SET @ddl := IF(@crm_contract_exists > 0 AND @idx_exists = 0, 'ALTER TABLE crm_contract ADD INDEX idx_contract_sign_focus (sign_date, focus)', 'SELECT 1');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;
-- 新签信息业务主键：客户名称 + 产品模块 + 维护开始时间。
-- 存量重复数据不自动删除；检测到重复时跳过建索引并提示，须先由业务确认保留哪条。
SET @contract_business_duplicate_count := 0;
SET @ddl := IF(@crm_contract_exists > 0,
    'SELECT COUNT(*) INTO @contract_business_duplicate_count FROM (SELECT 1 FROM crm_contract WHERE maintain_start IS NOT NULL GROUP BY customer_name, product_mode, maintain_start HAVING COUNT(*) > 1) duplicate_contracts',
    'SET @contract_business_duplicate_count := 0');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;
SET @idx_exists := (SELECT COUNT(*) FROM information_schema.STATISTICS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'crm_contract' AND INDEX_NAME = 'uk_contract_business');
SET @ddl := IF(@crm_contract_exists > 0 AND @idx_exists = 0 AND @contract_business_duplicate_count = 0,
    'ALTER TABLE crm_contract ADD UNIQUE INDEX uk_contract_business (customer_name, product_mode, maintain_start)',
    'SELECT ''crm_contract unique business index already exists or duplicate business keys need cleanup'' AS msg');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;
SET @idx_exists := (SELECT COUNT(*) FROM information_schema.STATISTICS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'crm_invoice' AND INDEX_NAME = 'idx_invoice_expected_time');
SET @ddl := IF(@crm_invoice_exists > 0 AND @idx_exists = 0, 'ALTER TABLE crm_invoice ADD INDEX idx_invoice_expected_time (expected_invoice_time)', 'SELECT 1');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;
SET @idx_exists := (SELECT COUNT(*) FROM information_schema.STATISTICS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'crm_invoice' AND INDEX_NAME = 'idx_invoice_responsible');
SET @ddl := IF(@crm_invoice_exists > 0 AND @idx_exists = 0, 'ALTER TABLE crm_invoice ADD INDEX idx_invoice_responsible (responsible_user_id)', 'SELECT 1');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;
SET @idx_exists := (SELECT COUNT(*) FROM information_schema.STATISTICS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'crm_invoice_change' AND INDEX_NAME = 'idx_invoice_change_status');
SET @ddl := IF(@crm_invoice_change_exists > 0 AND @idx_exists = 0, 'ALTER TABLE crm_invoice_change ADD INDEX idx_invoice_change_status (status, invoice_id)', 'SELECT 1');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;
SET @idx_exists := (SELECT COUNT(*) FROM information_schema.STATISTICS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'crm_payment_change' AND INDEX_NAME = 'idx_payment_change_status');
SET @ddl := IF(@crm_payment_change_exists > 0 AND @idx_exists = 0, 'ALTER TABLE crm_payment_change ADD INDEX idx_payment_change_status (status, payment_id)', 'SELECT 1');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;
SET @idx_exists := (SELECT COUNT(*) FROM information_schema.STATISTICS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'crm_patch' AND INDEX_NAME = 'idx_patch_version');
SET @ddl := IF(@crm_patch_exists > 0 AND @idx_exists = 0, 'ALTER TABLE crm_patch ADD INDEX idx_patch_version (patch_version)', 'SELECT 1');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;
-- 补丁信息以“客户名称 + 补丁版本编号”为业务主键。空主键或重复数据不自动清理，
-- 修复数据后重跑脚本即可补齐 NOT NULL 和唯一索引。
SET @patch_business_invalid_count := 0;
SET @ddl := IF(@crm_patch_exists > 0,
    'SELECT COUNT(*) INTO @patch_business_invalid_count FROM crm_patch WHERE customer_name IS NULL OR TRIM(customer_name) = '''' OR patch_version IS NULL OR TRIM(patch_version) = ''''',
    'SELECT 0');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;
SET @patch_business_duplicate_count := 0;
SET @ddl := IF(@crm_patch_exists > 0,
    'SELECT COUNT(*) INTO @patch_business_duplicate_count FROM (SELECT customer_name, patch_version FROM crm_patch GROUP BY customer_name, patch_version HAVING COUNT(*) > 1) duplicate_patches',
    'SELECT 0');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;
SET @patch_version_nullable := (SELECT COUNT(*) FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'crm_patch' AND COLUMN_NAME = 'patch_version' AND IS_NULLABLE = 'YES');
SET @ddl := IF(@crm_patch_exists > 0 AND @patch_version_nullable > 0 AND @patch_business_invalid_count = 0,
    CONCAT('ALTER TABLE crm_patch MODIFY COLUMN patch_version VARCHAR(', GREATEST(100, @patch_version_length),
        ') NOT NULL DEFAULT '''' COMMENT ''补丁版本号'''),
    'SELECT ''crm_patch.patch_version already NOT NULL or blank business keys need cleanup'' AS msg');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;
SET @idx_exists := (SELECT COUNT(*) FROM information_schema.STATISTICS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'crm_patch' AND INDEX_NAME = 'uk_patch_customer_version');
SET @ddl := IF(@crm_patch_exists > 0 AND @idx_exists = 0 AND @patch_business_invalid_count = 0 AND @patch_business_duplicate_count = 0,
    'ALTER TABLE crm_patch ADD UNIQUE INDEX uk_patch_customer_version (customer_name, patch_version)',
    'SELECT ''crm_patch unique business index already exists or invalid/duplicate business keys need cleanup'' AS msg');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;
SET @idx_exists := (SELECT COUNT(*) FROM information_schema.STATISTICS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'crm_patch' AND INDEX_NAME = 'idx_patch_suggest_time');
SET @ddl := IF(@crm_patch_exists > 0 AND @idx_exists = 0, 'ALTER TABLE crm_patch ADD INDEX idx_patch_suggest_time (suggest_update_time)', 'SELECT 1');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;
SET @col_exists := (SELECT COUNT(*) FROM information_schema.COLUMNS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'crm_patch' AND COLUMN_NAME = 'no_push_confirmed');
SET @ddl := IF(@crm_patch_exists > 0 AND @col_exists = 0, 'ALTER TABLE crm_patch ADD COLUMN no_push_confirmed TINYINT(1) NOT NULL DEFAULT 0 COMMENT ''确认不推送''', 'SELECT 1');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;
SET @col_exists := (SELECT COUNT(*) FROM information_schema.COLUMNS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'crm_patch' AND COLUMN_NAME = 'no_push_reason');
SET @ddl := IF(@crm_patch_exists > 0 AND @col_exists = 0, 'ALTER TABLE crm_patch ADD COLUMN no_push_reason VARCHAR(500) DEFAULT NULL COMMENT ''不推送原因''', 'SELECT 1');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- 仅迁移已有的推送结果，待推送记录及新下发记录初始状态为空。
SET @col_exists := (SELECT COUNT(*) FROM information_schema.COLUMNS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'crm_patch' AND COLUMN_NAME = 'push_status');
SET @ddl := IF(@crm_patch_exists > 0 AND @col_exists = 0,
    'ALTER TABLE crm_patch ADD COLUMN push_status VARCHAR(20) DEFAULT ''__legacy__'' COMMENT ''推送状态'' AFTER patch_push_time', 'SELECT 1');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;
SET @legacy_default := (SELECT COLUMN_DEFAULT FROM information_schema.COLUMNS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'crm_patch' AND COLUMN_NAME = 'push_status');
SET @ddl := IF(@legacy_default = '__legacy__',
    'UPDATE crm_patch SET push_status = CASE WHEN patch_push_time IS NOT NULL THEN ''已推送'' WHEN no_push_confirmed = 1 THEN ''确认不推送'' ELSE NULL END, update_time = update_time WHERE push_status = ''__legacy__''',
    'SELECT 1');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;
SET @ddl := IF(@legacy_default = '__legacy__', 'ALTER TABLE crm_patch ALTER COLUMN push_status SET DEFAULT NULL', 'SELECT 1');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @idx_exists := (SELECT COUNT(*) FROM information_schema.STATISTICS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'crm_patch' AND INDEX_NAME = 'idx_patch_push_time');
SET @ddl := IF(@crm_patch_exists > 0 AND @idx_exists = 0, 'ALTER TABLE crm_patch ADD INDEX idx_patch_push_time (patch_push_time)', 'SELECT 1');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;
SET @idx_exists := (SELECT COUNT(*) FROM information_schema.STATISTICS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'crm_patch' AND INDEX_NAME = 'idx_patch_updated');
SET @ddl := IF(@crm_patch_exists > 0 AND @idx_exists = 0, 'ALTER TABLE crm_patch ADD INDEX idx_patch_updated (updated)', 'SELECT 1');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;
SET @idx_exists := (SELECT COUNT(*) FROM information_schema.STATISTICS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'crm_issue' AND INDEX_NAME = 'idx_issue_starred');
SET @ddl := IF(@crm_issue_exists > 0 AND @idx_exists = 0, 'ALTER TABLE crm_issue ADD INDEX idx_issue_starred (is_starred)', 'SELECT 1');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;
SET @idx_exists := (SELECT COUNT(*) FROM information_schema.STATISTICS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'crm_issue' AND INDEX_NAME = 'idx_issue_owner_status');
SET @ddl := IF(@crm_issue_exists > 0 AND @idx_exists = 0, 'ALTER TABLE crm_issue ADD INDEX idx_issue_owner_status (primary_responsible_user_id, issue_status)', 'SELECT 1');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;
SET @idx_exists := (SELECT COUNT(*) FROM information_schema.STATISTICS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'crm_issue' AND INDEX_NAME = 'idx_issue_registrant_user');
SET @ddl := IF(@crm_issue_exists > 0 AND @idx_exists = 0, 'ALTER TABLE crm_issue ADD INDEX idx_issue_registrant_user (registrant_user_id)', 'SELECT 1');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;
SET @idx_exists := (SELECT COUNT(*) FROM information_schema.STATISTICS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'crm_customer_service_done' AND INDEX_NAME = 'idx_service_done_plan');
SET @ddl := IF(@crm_customer_service_done_exists > 0 AND @idx_exists = 0, 'ALTER TABLE crm_customer_service_done ADD INDEX idx_service_done_plan (plan_year, plan_month, task_status)', 'SELECT 1');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;
SET @idx_exists := (SELECT COUNT(*) FROM information_schema.STATISTICS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'crm_customer_service_done' AND INDEX_NAME = 'idx_service_done_requirement');
SET @ddl := IF(@crm_customer_service_done_exists > 0 AND @idx_exists = 0, 'ALTER TABLE crm_customer_service_done ADD INDEX idx_service_done_requirement (service_requirement_id, deadline_date)', 'SELECT 1');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;
SET @idx_exists := (SELECT COUNT(*) FROM information_schema.STATISTICS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'crm_customer_service_done' AND INDEX_NAME = 'idx_service_done_owner');
SET @ddl := IF(@crm_customer_service_done_exists > 0 AND @idx_exists = 0, 'ALTER TABLE crm_customer_service_done ADD INDEX idx_service_done_owner (responsible_user_id, plan_year, plan_month, task_status)', 'SELECT 1');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- 存量任务补齐下发日；保留用户关注标识。
SET @ddl := IF(@crm_customer_service_done_exists > 0,
    'UPDATE crm_customer_service_done SET dispatch_date = STR_TO_DATE(CONCAT(plan_year, ''-'', LPAD(plan_month, 2, ''0''), ''-01''), ''%Y-%m-%d'') WHERE dispatch_date IS NULL AND plan_year IS NOT NULL AND plan_month BETWEEN 1 AND 12',
    'SELECT 1');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- 新签异常明细同步使用新字段显示名称。
SET @crm_contract_anomaly_exists := (SELECT COUNT(*) FROM information_schema.TABLES
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'crm_contract_anomaly');
SET @ddl := IF(@crm_contract_anomaly_exists > 0,
    'UPDATE crm_contract_anomaly SET anomaly_detail = ''预计/实际签署金额低于预测维护金额'' WHERE anomaly_detail = ''预计/实际签署金额低于预测金额''',
    'SELECT 1');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- generate_change 以开票/回款源数据当前值为准，不再根据历史变更反向改写。
-- 源数据改为不生成或被删除时只清理待提交草稿；待审批/已完结记录独立保留。

-- 旧库若存在历史重复数据，不自动删除；输出提示并跳过唯一索引，避免破坏数据。
SET @service_plan_dup_count := 0;
SET @ddl := IF(@crm_customer_service_done_exists > 0,
    'SELECT COUNT(*) INTO @service_plan_dup_count FROM (SELECT 1 FROM crm_customer_service_done WHERE service_requirement_id IS NOT NULL AND plan_year IS NOT NULL AND plan_sequence IS NOT NULL GROUP BY service_requirement_id, service_type, plan_year, plan_sequence HAVING COUNT(*) > 1) d',
    'SET @service_plan_dup_count := 0');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;
SET @idx_exists := (SELECT COUNT(*) FROM information_schema.STATISTICS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'crm_customer_service_done' AND INDEX_NAME = 'uk_service_done_plan');
SET @ddl := IF(@crm_customer_service_done_exists > 0 AND @idx_exists = 0 AND @service_plan_dup_count = 0,
    'ALTER TABLE crm_customer_service_done ADD UNIQUE INDEX uk_service_done_plan (service_requirement_id, service_type, plan_year, plan_sequence)',
    'SELECT ''crm_customer_service_done unique index skipped/already exists'' AS msg');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @service_task_key_dup_count := 0;
SET @ddl := IF(@crm_customer_service_done_exists > 0,
    'SELECT COUNT(*) INTO @service_task_key_dup_count FROM (SELECT 1 FROM crm_customer_service_done WHERE system_task_key IS NOT NULL AND system_task_key <> '''' GROUP BY system_task_key HAVING COUNT(*) > 1) d',
    'SET @service_task_key_dup_count := 0');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;
SET @idx_exists := (SELECT COUNT(*) FROM information_schema.STATISTICS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'crm_customer_service_done' AND INDEX_NAME = 'uk_service_done_task_key');
SET @ddl := IF(@crm_customer_service_done_exists > 0 AND @idx_exists = 0 AND @service_task_key_dup_count = 0,
    'ALTER TABLE crm_customer_service_done ADD UNIQUE INDEX uk_service_done_task_key (system_task_key)',
    'SELECT ''crm_customer_service_done task key index skipped/already exists'' AS msg');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- 客户服务情况业务唯一键：客户名称 + 服务类型 + 计划年份 + 服务次数。
-- 历史缺失计划字段保持原值；重复数据不自动删除，输出冲突数量供核对。
SET @service_business_dup_count := 0;
SET @ddl := IF(@crm_customer_service_done_exists > 0,
    'SELECT COUNT(*) INTO @service_business_dup_count FROM (SELECT 1 FROM crm_customer_service_done WHERE customer_name IS NOT NULL AND service_type IS NOT NULL AND plan_year IS NOT NULL AND plan_sequence IS NOT NULL GROUP BY customer_name, service_type, plan_year, plan_sequence HAVING COUNT(*) > 1) d',
    'SELECT 1');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;
SET @idx_exists := (SELECT COUNT(*) FROM information_schema.STATISTICS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'crm_customer_service_done' AND INDEX_NAME = 'uk_service_done_business');
SET @ddl := IF(@crm_customer_service_done_exists > 0 AND @idx_exists = 0 AND @service_business_dup_count = 0,
    'ALTER TABLE crm_customer_service_done ADD UNIQUE INDEX uk_service_done_business (customer_name, service_type, plan_year, plan_sequence)',
    'SELECT @service_business_dup_count AS service_business_duplicate_groups');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;
SET @col_needs_update := (SELECT COUNT(*) FROM information_schema.COLUMNS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'crm_customer_service_done' AND COLUMN_NAME = 'plan_sequence' AND COLUMN_COMMENT <> '服务次数');
SET @ddl := IF(@col_needs_update > 0,
    'ALTER TABLE crm_customer_service_done MODIFY COLUMN plan_sequence INT DEFAULT NULL COMMENT ''服务次数''',
    'SELECT 1');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- 预测上传记录迁移为“每月一个共享快照”，旧多上传记录统一挂到每月最新记录。
SET @ddl := IF(@crm_forecast_upload_exists > 0 AND @crm_forecast_data_exists > 0,
    'UPDATE crm_forecast_data d JOIN crm_forecast_upload old_u ON old_u.id = d.upload_id JOIN (SELECT forecast_month, MAX(id) AS keep_id FROM crm_forecast_upload GROUP BY forecast_month) keep_u ON keep_u.forecast_month = old_u.forecast_month SET d.upload_id = keep_u.keep_id WHERE d.upload_id <> keep_u.keep_id',
    'SELECT 1');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;
SET @ddl := IF(@crm_forecast_upload_exists > 0,
    'DELETE old_u FROM crm_forecast_upload old_u JOIN crm_forecast_upload newer_u ON newer_u.forecast_month = old_u.forecast_month AND newer_u.id > old_u.id',
    'SELECT 1');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;
SET @ddl := IF(@crm_forecast_upload_exists > 0,
    'UPDATE crm_forecast_upload SET status = ''共享快照''',
    'SELECT 1');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;
SET @idx_exists := (SELECT COUNT(*) FROM information_schema.STATISTICS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'crm_forecast_upload' AND INDEX_NAME = 'uk_uploader_month');
SET @ddl := IF(@crm_forecast_upload_exists > 0 AND @idx_exists > 0,
    'ALTER TABLE crm_forecast_upload DROP INDEX uk_uploader_month',
    'SELECT 1');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;
SET @idx_exists := (SELECT COUNT(*) FROM information_schema.STATISTICS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'crm_forecast_upload' AND INDEX_NAME = 'uk_forecast_upload_month');
SET @ddl := IF(@crm_forecast_upload_exists > 0 AND @idx_exists = 0,
    'ALTER TABLE crm_forecast_upload ADD UNIQUE INDEX uk_forecast_upload_month (forecast_month)',
    'SELECT 1');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- 月度预测完成情况只以 complete_status 为准；清理旧 JSON 副本，保留已有手动状态。
SET @ddl := IF(@crm_forecast_data_exists > 0,
    'UPDATE crm_forecast_data SET complete_status = COALESCE(NULLIF(TRIM(complete_status), ''''), ''预测本月完成''), data_json = IF(JSON_VALID(data_json), JSON_REMOVE(data_json, ''$."完成情况"'', ''$."完成情况(系统)"'', ''$."关注标识"''), data_json), update_time = update_time WHERE COALESCE(TRIM(complete_status), '''') = '''' OR IF(JSON_VALID(data_json), JSON_CONTAINS_PATH(data_json, ''one'', ''$."完成情况"'', ''$."完成情况(系统)"'', ''$."关注标识"''), 0)',
    'SELECT 1');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- 预测共享快照主键：新签=客户名称+产品模块+合同类型+预测维护金额；开票/回款=客户名称+回款笔次。
SET @ddl := IF(@crm_forecast_data_exists > 0,
    'UPDATE crm_forecast_data SET business_key = CASE WHEN sheet_type = ''xinqian'' THEN CONCAT(TRIM(COALESCE(customer_name, '''')), ''||'', TRIM(COALESCE(product_module, '''')), ''||'', TRIM(COALESCE(category, '''')), ''||'', TRIM(TRAILING ''.'' FROM TRIM(TRAILING ''0'' FROM CAST(CAST(COALESCE(NULLIF(REPLACE(REPLACE(JSON_UNQUOTE(JSON_EXTRACT(data_json, ''$."预测维护金额"'')), '','', ''''), ''，'', ''''), ''''), NULLIF(REPLACE(REPLACE(JSON_UNQUOTE(JSON_EXTRACT(data_json, ''$."预计维护金额"'')), '','', ''''), ''，'', ''''), ''''), ''0'') AS DECIMAL(65,10)) AS CHAR)))) ELSE CONCAT(TRIM(COALESCE(customer_name, '''')), ''||'', TRIM(COALESCE(payment_round, ''''))) END',
    'SELECT 1');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;
SET @ddl := IF(@crm_forecast_data_exists > 0,
    'DELETE older FROM crm_forecast_data older JOIN crm_forecast_data newer ON newer.forecast_month = older.forecast_month AND newer.sheet_type = older.sheet_type AND newer.business_key = older.business_key AND newer.id > older.id',
    'SELECT 1');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;
SET @ddl := IF(@crm_forecast_data_exists > 0,
    'ALTER TABLE crm_forecast_data ADD UNIQUE INDEX uk_forecast_business (forecast_month, sheet_type, business_key)',
    'SELECT 1');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;


-- ============================================================
-- 一、客户与合同模块
-- ============================================================

-- 1. 客户管理（含 product_module 唯一键 + 客户经理/级别/地区/版本/补丁等）
CREATE TABLE IF NOT EXISTS `crm_customer` (
  `id`               BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
  `customer_manager` VARCHAR(50)  DEFAULT '' COMMENT '客户经理',
  `customer_name`    VARCHAR(100) NOT NULL DEFAULT '' COMMENT '客户名称',
  `customer_short_name` VARCHAR(200) DEFAULT NULL COMMENT '客户简称',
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
  `annual_invoice_amount` DECIMAL(15,2) DEFAULT NULL COMMENT '本年预计开票金额',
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
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_contract_business` (`customer_name`, `product_mode`, `maintain_start`),
  KEY `idx_contract_sign_focus` (`sign_date`, `focus`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='合同管理';

-- 合同预计签署时间每周四 09:00 清理执行日志（report_week 唯一，保证每周至多成功抢占一次）
CREATE TABLE IF NOT EXISTS `crm_contract_week_rollover_log` (
  `id`             BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
  `week_key`       VARCHAR(20)  NOT NULL COMMENT '周报周标识',
  `execute_time`   DATETIME     NOT NULL COMMENT '执行时间',
  `affected_count` INT          DEFAULT 0 COMMENT '清空行数',
  `result`         VARCHAR(20)  DEFAULT '执行中' COMMENT '执行结果(执行中/成功/失败)',
  `message`        VARCHAR(1000) DEFAULT NULL COMMENT '执行信息/失败原因',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_contract_rollover_week` (`week_key`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='合同预计签署时间周四清理日志';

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
  `expected_invoice_time`  DATE          DEFAULT NULL COMMENT '预计开票时间',
  `invoice_due_date`       DATE          DEFAULT NULL COMMENT '应开票时间',
  `contract_no`            VARCHAR(100)  DEFAULT '' COMMENT '合同编号',
  `contract_name`          VARCHAR(200)  DEFAULT '' COMMENT '合同名称',
  `contract_amount`        DECIMAL(15,2) DEFAULT 0 COMMENT '合同金额',
  `payment_condition`      VARCHAR(200)  DEFAULT '' COMMENT '支付条件',
  `first_invoice_time`     DATE          DEFAULT NULL COMMENT '第一次应开票时间',
  `remark`                 VARCHAR(500)  DEFAULT '' COMMENT '备注',
  `create_time`            DATETIME      DEFAULT CURRENT_TIMESTAMP,
  `update_time`            DATETIME      DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_invoice_customer_round` (`customer_name`, `payment_round`),
  KEY `idx_invoice_expected_time` (`expected_invoice_time`),
  KEY `idx_invoice_responsible` (`responsible_user_id`)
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
  `approver_user_id`       BIGINT        DEFAULT NULL COMMENT '审批人用户ID',
  `approver_name`          VARCHAR(100)  DEFAULT '' COMMENT '审批人',
  `approval_method`        VARCHAR(50)   DEFAULT '' COMMENT '审批方式',
  `approval_operator_user_id` BIGINT     DEFAULT NULL COMMENT '审批操作人用户ID',
  `approval_operator_name` VARCHAR(100)  DEFAULT '' COMMENT '审批操作人',
  `approval_conclusion`    VARCHAR(100)  DEFAULT '' COMMENT '审批结论',
  `status`                 VARCHAR(20)   DEFAULT '待提交' COMMENT '状态(待提交/待审批/已完结)',
  `create_time`            DATETIME      DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `update_time`            DATETIME      DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (`id`),
  KEY `idx_invoice_id` (`invoice_id`),
  KEY `idx_invoice_change_status` (`status`, `invoice_id`),
  UNIQUE KEY `uk_change` (`customer_name`, `change_round`, `change_count`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='开票变更';

-- 7. 回款管理（含变更字段、预计/应回款时间、合同信息、开票时间、responsible_user_id）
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
  `expected_payment_time`  DATE          DEFAULT NULL COMMENT '预计回款时间',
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
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_payment_customer_round` (`customer_name`, `payment_round`),
  KEY `idx_payment_expected_time` (`expected_payment_time`)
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
  `approver_user_id`       BIGINT        DEFAULT NULL COMMENT '审批人用户ID',
  `approver_name`          VARCHAR(100)  DEFAULT '' COMMENT '审批人',
  `approval_method`        VARCHAR(50)   DEFAULT '' COMMENT '审批方式',
  `approval_operator_user_id` BIGINT     DEFAULT NULL COMMENT '审批操作人用户ID',
  `approval_operator_name` VARCHAR(100)  DEFAULT '' COMMENT '审批操作人',
  `approval_conclusion`    VARCHAR(100)  DEFAULT '' COMMENT '审批结论',
  `status`                 VARCHAR(20)   DEFAULT '待提交' COMMENT '状态(待提交/待审批/已完结)',
  `create_time`            DATETIME      DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `update_time`            DATETIME      DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (`id`),
  KEY `idx_payment_id` (`payment_id`),
  KEY `idx_payment_change_status` (`status`, `payment_id`),
  UNIQUE KEY `uk_change` (`customer_name`, `change_round`, `change_count`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='回款变更';

-- 变更记录存量治理：只清理同一笔次的重复待提交草稿。
-- 待审批/已完结记录不作为删除对象；有待审批时删草稿，否则草稿保留最新一条。
DELETE loser FROM `crm_invoice_change` loser
INNER JOIN `crm_invoice_change` winner
  ON winner.status IN ('待提交', '待审批')
 AND loser.status = '待提交'
 AND (winner.invoice_id = loser.invoice_id
      OR (winner.change_round != '' AND winner.change_round = loser.change_round))
 AND ((winner.status = '待审批' AND loser.status = '待提交')
      OR (winner.status = loser.status AND winner.id > loser.id));

DELETE loser FROM `crm_payment_change` loser
INNER JOIN `crm_payment_change` winner
  ON winner.status IN ('待提交', '待审批')
 AND loser.status = '待提交'
 AND (winner.payment_id = loser.payment_id
      OR (winner.change_round != '' AND winner.change_round = loser.change_round))
 AND ((winner.status = '待审批' AND loser.status = '待提交')
      OR (winner.status = loser.status AND winner.id > loser.id));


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
  `patch_version`            VARCHAR(100) NOT NULL DEFAULT '' COMMENT '补丁版本号',
  `patch_notify_time`        DATETIME     DEFAULT NULL COMMENT '补丁通知时间',
  `patch_push_time`          DATETIME     DEFAULT NULL COMMENT '补丁推送时间',
  `push_status`              VARCHAR(20)  DEFAULT NULL COMMENT '推送状态',
  `no_push_confirmed`        TINYINT(1)   NOT NULL DEFAULT 0 COMMENT '确认不推送',
  `no_push_reason`           VARCHAR(500) DEFAULT NULL COMMENT '不推送原因',
  `receiver`                 VARCHAR(50)  DEFAULT '' COMMENT '接收人',
  `receiver_confirmed`       VARCHAR(5)   DEFAULT '否' COMMENT '接收人是否确认',
  `suggest_update_time`      DATETIME     DEFAULT NULL COMMENT '建议更新时间',
  `customer_update_time`     DATETIME     DEFAULT NULL COMMENT '客户实际更新时间',
  `updated`                  VARCHAR(5)   DEFAULT '否' COMMENT '是否已更新',
  `remark`                   VARCHAR(1000) DEFAULT '' COMMENT '备注',
  `create_time`              DATETIME     DEFAULT CURRENT_TIMESTAMP,
  `update_time`              DATETIME     DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_patch_customer_version` (`customer_name`, `patch_version`),
  KEY `idx_patch_version` (`patch_version`),
  KEY `idx_patch_suggest_time` (`suggest_update_time`),
  KEY `idx_patch_push_time` (`patch_push_time`),
  KEY `idx_patch_updated` (`updated`)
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
  `registrant`                  VARCHAR(200)  DEFAULT NULL COMMENT '登记人',
  `registrant_user_id`          BIGINT        DEFAULT NULL COMMENT '登记人用户ID',
  `leader_note`                 TEXT          COMMENT '领导批注',
  `submit_status`               VARCHAR(20)   DEFAULT '' COMMENT '提交状态',
  `is_starred`                  TINYINT(1)    NOT NULL DEFAULT 0 COMMENT '是否星标',
  `create_time`                 DATETIME      DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `update_time`                 DATETIME      DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (`id`),
  KEY `idx_customer_name` (`customer_name`),
  KEY `idx_issue_no` (`issue_no`),
  KEY `idx_issue_starred` (`is_starred`),
  KEY `idx_issue_owner_status` (`primary_responsible_user_id`, `issue_status`),
  KEY `idx_issue_registrant_user` (`registrant_user_id`)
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
  `task_confirmed`            TINYINT(1)   NOT NULL DEFAULT 0 COMMENT '年度任务是否正式确认',
  `task_confirmed_time`       DATETIME     DEFAULT NULL COMMENT '年度任务正式确认时间',
  `task_confirmed_by`         BIGINT       DEFAULT NULL COMMENT '年度任务正式确认人ID',
  `task_confirmed_name`       VARCHAR(100) DEFAULT '' COMMENT '年度任务正式确认人',
  `remark`                    VARCHAR(500) DEFAULT '' COMMENT '备注',
  `create_time`               DATETIME     DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `update_time`               DATETIME     DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (`id`),
  KEY `idx_customer_name` (`customer_name`),
  KEY `idx_service_owner_year` (`responsible_user_id`, `service_year`),
  KEY `idx_service_confirmed_year` (`task_confirmed`, `service_year`)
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
  `service_requirement_id`    BIGINT       DEFAULT NULL COMMENT '客户服务要求ID',
  `plan_year`                 INT          DEFAULT NULL COMMENT '计划年度',
  `plan_month`                INT          DEFAULT NULL COMMENT '计划月份',
  `expected_completion_time` DATETIME DEFAULT NULL COMMENT '预计完成时间',
  `expected_completion_month` INT          DEFAULT NULL COMMENT '预计完成月份',
  `visit_contact_person` VARCHAR(200) DEFAULT NULL COMMENT '接触人员',
  `visit_contact_level` VARCHAR(100) DEFAULT NULL COMMENT '级别',
  `visit_contact_department` VARCHAR(200) DEFAULT NULL COMMENT '部门',
  `visit_contact_method` VARCHAR(100) DEFAULT NULL COMMENT '接触形式',
  `visit_email_content` TEXT DEFAULT NULL COMMENT '回访邮件内容',
  `plan_sequence`             INT          DEFAULT NULL COMMENT '服务次数',
  `dispatch_date`             DATE         DEFAULT NULL COMMENT '任务下发日期',
  `deadline_date`             DATE         DEFAULT NULL COMMENT '任务截止日期',
  `task_status`               VARCHAR(20)  DEFAULT '' COMMENT '任务状态',
  `activated_at`              DATETIME     DEFAULT NULL COMMENT '内部激活时间',
  `system_task_key`           VARCHAR(200) DEFAULT NULL COMMENT '系统任务唯一键',
  `create_time`               DATETIME     DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `update_time`               DATETIME     DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (`id`),
  KEY `idx_customer_name` (`customer_name`),
  KEY `idx_service_done_plan` (`plan_year`, `plan_month`, `task_status`),
  KEY `idx_service_done_requirement` (`service_requirement_id`, `deadline_date`),
  KEY `idx_service_done_owner` (`responsible_user_id`, `plan_year`, `plan_month`, `task_status`),
  UNIQUE KEY `uk_service_done_plan` (`service_requirement_id`, `service_type`, `plan_year`, `plan_sequence`),
  UNIQUE KEY `uk_service_done_business` (`customer_name`, `service_type`, `plan_year`, `plan_sequence`),
  UNIQUE KEY `uk_service_done_task_key` (`system_task_key`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='客户服务已完成';

CREATE TABLE IF NOT EXISTS `crm_customer_service_frequency_log` (
  `id`                     BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
  `service_requirement_id` BIGINT       NOT NULL COMMENT '客户服务要求ID',
  `service_type`           VARCHAR(50)  NOT NULL COMMENT '服务类型',
  `old_frequency`          INT          DEFAULT 0 COMMENT '原频率',
  `new_frequency`          INT          DEFAULT 0 COMMENT '新频率',
  `operator_user_id`       BIGINT       DEFAULT NULL COMMENT '操作人用户ID',
  `operator_name`          VARCHAR(100) DEFAULT '' COMMENT '操作人',
  `operate_time`           DATETIME     NOT NULL COMMENT '操作时间',
  PRIMARY KEY (`id`),
  KEY `idx_service_frequency_requirement` (`service_requirement_id`, `operate_time`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='客户服务频率变更审计';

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
  `promotion_snapshot` JSON DEFAULT NULL COMMENT '推广最近成功周报状态快照',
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
  `status`        VARCHAR(20)  DEFAULT NULL COMMENT '状态(共享快照/历史导入-年份)',
  `create_time`   DATETIME     DEFAULT CURRENT_TIMESTAMP,
  `update_time`   DATETIME     DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  KEY `idx_uploader` (`uploader_id`),
  KEY `idx_batch` (`batch_no`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='已完成数据上传记录';

-- 已完成导入提示独立留存，避免部门/团队导入覆盖全员的上一次上传来源。
CREATE TABLE IF NOT EXISTS `crm_completed_import_log` (
  `id` BIGINT AUTO_INCREMENT PRIMARY KEY,
  `upload_id` BIGINT NOT NULL COMMENT '共享快照ID',
  `uploader_id` BIGINT NOT NULL COMMENT '上传者用户ID',
  `uploader_name` VARCHAR(200) NOT NULL COMMENT '上传者登录账号',
  `scope_dept_id` BIGINT DEFAULT NULL COMMENT '提示覆盖部门及下属，NULL为全员',
  `file_name` VARCHAR(200) DEFAULT '' COMMENT '原始文件名',
  `create_time` DATETIME(3) NOT NULL COMMENT '实际上传时间',
  KEY `idx_completed_import_upload_time` (`upload_id`,`create_time`,`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='已完成数据导入来源记录';

-- 25. 已完成数据明细
CREATE TABLE IF NOT EXISTS `crm_completed_data` (
  `id`          BIGINT       AUTO_INCREMENT PRIMARY KEY,
  `upload_id`   BIGINT       NOT NULL COMMENT '关联上传记录ID',
  `batch_no`    VARCHAR(50)  NOT NULL COMMENT '批次号',
  `sheet_type`  VARCHAR(30)  NOT NULL COMMENT '表类型',
  `row_index`   INT          NOT NULL COMMENT '行号(从1开始)',
  `data_json`   JSON         NOT NULL COMMENT '行数据JSON',
  `responsible` VARCHAR(100) DEFAULT '' COMMENT '客服专员(冗余,供筛选)',
  `responsible_user_id` BIGINT DEFAULT NULL COMMENT '责任人用户ID(冗余)',
  `create_time` DATETIME     DEFAULT CURRENT_TIMESTAMP,
  KEY `idx_upload_id` (`upload_id`),
  KEY `idx_batch_sheet` (`batch_no`, `sheet_type`),
  KEY `idx_responsible` (`responsible`),
  KEY `idx_completed_responsible_user` (`responsible_user_id`)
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

-- 26.1 月度预测上传记录（每个预测月份一个共享快照）
CREATE TABLE IF NOT EXISTS `crm_forecast_upload` (
  `id`             BIGINT       AUTO_INCREMENT PRIMARY KEY,
  `uploader_id`    BIGINT       NOT NULL COMMENT '上传者用户ID',
  `uploader_name`  VARCHAR(100) NOT NULL COMMENT '上传者姓名',
  `dept_id`        BIGINT       DEFAULT NULL COMMENT '部门ID',
  `batch_no`       VARCHAR(50)  NOT NULL COMMENT '批次号(UUID)',
  `file_name`      VARCHAR(200) DEFAULT '' COMMENT '原始文件名',
  `forecast_month` VARCHAR(7)   NOT NULL COMMENT '预测月份(yyyy-MM)',
  `status`         VARCHAR(20)  DEFAULT '共享快照' COMMENT '状态',
  `create_time`    DATETIME     DEFAULT CURRENT_TIMESTAMP,
  `update_time`    DATETIME     DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  UNIQUE KEY `uk_forecast_upload_month` (`forecast_month`),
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
  KEY `idx_status` (`complete_status`),
  UNIQUE KEY `uk_forecast_business` (`forecast_month`, `sheet_type`, `business_key`)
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
  `estimated_amount`    DECIMAL(15,2) DEFAULT 0 COMMENT '预测维护金额',
  `actual_amount`       DECIMAL(15,2) DEFAULT 0 COMMENT '预计/实际签署金额',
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
  `promotion_type`           VARCHAR(20)  DEFAULT NULL COMMENT '推广类型',
  `last_action_date`        DATE          DEFAULT NULL COMMENT '最近跟进日期',
  `next_contact_date`       DATE          DEFAULT NULL COMMENT '下次联络日期',
  `next_contact_plan`       VARCHAR(1000) DEFAULT NULL COMMENT '后续联络计划',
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
  `expected_sign_date`       DATETIME      DEFAULT NULL COMMENT '预计签署时间',
  `contract_no` VARCHAR(100) DEFAULT NULL COMMENT '合同编号',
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
-- 旧库删除22个废弃列：单独执行 RuoYi-Vue-master/sql/20261027_remove_business_lead_legacy_fields.sql（先备份）。
CREATE TABLE IF NOT EXISTS `crm_business_lead` (
  `id`                          BIGINT        NOT NULL AUTO_INCREMENT COMMENT '主键',
  `customer_nature`             VARCHAR(50)   DEFAULT NULL COMMENT '客户性质',
  `promotion_product`           VARCHAR(100)  DEFAULT NULL COMMENT '推广产品',
  -- 停用兼容列：保留历史值，应用、导入导出与统计均不再读写。
  `expected_output_amount`      DECIMAL(18,2) DEFAULT NULL COMMENT '预计产出金额(万元)',
  `lead_status` VARCHAR(20) DEFAULT NULL COMMENT '线索状态',
  `output_amount` DECIMAL(18,2) DEFAULT NULL COMMENT '产出金额(万元)',
  `contract_signed` VARCHAR(5) DEFAULT NULL COMMENT '是否签署合同',
  `contract_no` VARCHAR(100) DEFAULT NULL COMMENT '合同编号',
  `expected_sign_date` DATETIME DEFAULT NULL COMMENT '预计签署时间',
  `expected_bid_result_date` DATETIME DEFAULT NULL COMMENT '预计投果时间',
  `contract_customer` VARCHAR(200) DEFAULT NULL COMMENT '合同客户',
  `contract_product` VARCHAR(200) DEFAULT NULL COMMENT '合同产品',
  `expected_completion_date`    DATE          DEFAULT NULL COMMENT '应完成时间',
  `cycle_days`                  INT           DEFAULT NULL COMMENT '时间周期(天)',
  `change_type` VARCHAR(100) DEFAULT NULL COMMENT '变更类型(投标变更/签合变更)',
  `need_change`                 VARCHAR(5)    DEFAULT NULL COMMENT '是否需要变更(是/否)',
  `generate_change`             VARCHAR(5)    DEFAULT NULL COMMENT '是否生成签合变更',
  `signing_due_date`            DATE          DEFAULT NULL COMMENT '审批通过后的签合截止日期',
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
  `decision_maker_stake_date` DATETIME DEFAULT NULL COMMENT '搞清核心决策人打桩日期',
  `competitor_stake_date` DATETIME DEFAULT NULL COMMENT '搞清最主要竞争对手打桩日期',
  `higher_price_plan_stake_date` DATETIME DEFAULT NULL COMMENT '谋定更高价格方案打桩日期',
  `winning_plan_stake_date` DATETIME DEFAULT NULL COMMENT '谋定中标方案打桩日期',
  `influence_decision_maker_stake_date` DATETIME DEFAULT NULL COMMENT '拿谋定方案去影响核心决策人打桩日期',
  `customer_has_budget`         VARCHAR(5)    DEFAULT NULL COMMENT '客户是否有预算(是/否)',
  `our_company_is_intended_vendor` VARCHAR(5) DEFAULT NULL COMMENT '我司是否是意向厂商(是/否)',
  `project_has_handshake`       VARCHAR(5)    DEFAULT NULL COMMENT '工程是否握手(是/否)',
  `status_category`             VARCHAR(50)   DEFAULT NULL COMMENT '状态分类',
  `follow_up_description`       TEXT          COMMENT '跟进情况说明',
  `customer_name`               VARCHAR(200)  NOT NULL DEFAULT '' COMMENT '客户名称',
  `lead_name`                   VARCHAR(200)  DEFAULT NULL COMMENT '线索名称',
  `registration_date`           DATE          DEFAULT NULL COMMENT '登记日期',
  `lead_confirmation_date`      DATE          DEFAULT NULL COMMENT '确认线索日期',
  `business_owner`              VARCHAR(200)  DEFAULT NULL COMMENT '业务负责人',
  `customer_relation_owner`     VARCHAR(200)  NOT NULL DEFAULT '' COMMENT '客户关系负责人',
  `responsible_user_id`         BIGINT        DEFAULT NULL COMMENT '客户关系负责人用户ID',
  `responsible_user_ids`        VARCHAR(1000) DEFAULT NULL COMMENT '客户关系负责人用户ID集合(逗号分隔)',
  `lead_number`                 VARCHAR(100)  NOT NULL COMMENT '线索编号',
  `leader_summary_json` JSON DEFAULT NULL COMMENT '各业务领导层级最近一次修改总结',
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


-- ============================================================
-- 十、中标信息模块
-- ============================================================

-- 34. 中标信息主数据（含年度历史中标扩展字段）
CREATE TABLE IF NOT EXISTS `crm_lead_sign_rollover_log` (
  `week_key` VARCHAR(20) NOT NULL,
  PRIMARY KEY (`week_key`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='线索签署状态周四清空执行记录';

CREATE TABLE IF NOT EXISTS `crm_bid_info` (
  `id`                       BIGINT        NOT NULL AUTO_INCREMENT COMMENT '主键',
  `bid_time_type`            VARCHAR(20)   NOT NULL COMMENT '中标时间(历史中标/本周中标)',
  `bid_date`                 DATE          NOT NULL COMMENT '中标日期',
  `customer_name`            VARCHAR(200)  NOT NULL DEFAULT '' COMMENT '客户名称',
  `lead_number`              VARCHAR(100)  NOT NULL COMMENT '线索编号(业务主键)',
  `lead_name`                VARCHAR(200)  DEFAULT NULL COMMENT '线索名称',
  `customer_relation_owner`  VARCHAR(200)  NOT NULL DEFAULT '' COMMENT '客户关系责任人',
  `responsible_user_id`      BIGINT        DEFAULT NULL COMMENT '责任人用户ID',
  `bid_amount`               DECIMAL(18,2) NOT NULL DEFAULT 0 COMMENT '中标金额(元)',
  `contract_signed`          VARCHAR(5)    DEFAULT NULL COMMENT '合同是否已签署(是/否)',
  `contract_no`              VARCHAR(100)  DEFAULT NULL COMMENT '合同编号',
  `contract_sign_date`       DATE          DEFAULT NULL COMMENT '合同签署日期',
  `import_year`              INT           DEFAULT NULL COMMENT '历史导入年份',
  `create_by`                VARCHAR(64)   DEFAULT '' COMMENT '创建者',
  `create_time`              DATETIME      DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `update_by`                VARCHAR(64)   DEFAULT '' COMMENT '更新者',
  `update_time`              DATETIME      DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (`id`),
  KEY `idx_bid_info_date` (`bid_date`),
  KEY `idx_bid_info_customer` (`customer_name`),
  UNIQUE KEY `uk_bid_info_lead_number` (`lead_number`),
  KEY `idx_bid_info_owner` (`responsible_user_id`),
  KEY `idx_bid_info_import_year` (`import_year`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='中标信息主数据';


-- ============================================================
-- 十一、线索动作预测模块
-- ============================================================

-- 35. 线索动作预测（线索名称为业务主键）
CREATE TABLE IF NOT EXISTS `crm_project_forecast` (
  `id`                       BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
  `complete_status`          VARCHAR(20)  NOT NULL DEFAULT '待完成' COMMENT '完成情况(待完成/已完成/不可完成/逾期)',
  `clue_name`                VARCHAR(200) NOT NULL COMMENT '线索名称(业务主键)',
  `customer_name`            VARCHAR(200) NOT NULL COMMENT '客户名称',
  `forecast_action`          VARCHAR(1000) DEFAULT NULL COMMENT '本月预测动作',
  `planned_action_date`      DATE         DEFAULT NULL COMMENT '预计行动日期',
  `action_method`            VARCHAR(20)  DEFAULT NULL COMMENT '行动方式(远程-微信/远程-电话/现场)',
  `customer_contact`         VARCHAR(200) DEFAULT NULL COMMENT '客户方联系人',
  `actual_complete_date`     DATE         DEFAULT NULL COMMENT '实际完成日期',
  `customer_manager`         VARCHAR(200) NOT NULL COMMENT '客户经理',
  `customer_manager_user_id` BIGINT       NOT NULL COMMENT '客户经理用户ID',
  `customer_manager_dept_id` BIGINT       DEFAULT NULL COMMENT '客户经理部门ID',
  `create_by`                VARCHAR(64)  DEFAULT '' COMMENT '创建者',
  `create_time`              DATETIME     DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `update_by`                VARCHAR(64)  DEFAULT '' COMMENT '更新者',
  `update_time`              DATETIME     DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_project_forecast_clue_name` (`clue_name`),
  KEY `idx_project_forecast_manager` (`customer_manager_user_id`),
  KEY `idx_project_forecast_status` (`complete_status`),
  KEY `idx_project_forecast_customer` (`customer_name`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='线索动作预测';

-- 客户服务状态升级：兼容旧库，必须在创建表后执行。
-- 停止旧版应用后执行，再启动新版。可重复执行；冲突明细必须先处理，不能使用 mysql --force。
SET @activation_exists := (SELECT COUNT(*) FROM information_schema.COLUMNS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'crm_customer_service_done' AND COLUMN_NAME = 'activated_at');
SET @ddl := IF(@activation_exists = 0, 'ALTER TABLE crm_customer_service_done ADD COLUMN activated_at DATETIME NULL COMMENT ''内部激活时间'' AFTER task_status', 'SELECT 1');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;
SET @source_exists := (SELECT COUNT(*) FROM information_schema.COLUMNS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'crm_customer_service_done' AND COLUMN_NAME = 'is_system_generated');
-- 在移除旧字段前标记已有业务记录；纯计划空任务稍后按下发日激活。
SET @ddl := IF(@source_exists > 0,
 'UPDATE crm_customer_service_done SET activated_at = COALESCE(activated_at, create_time, NOW()) WHERE is_system_generated = 0 OR focus IN (''本周新增'', ''历史完成'') OR completion_time IS NOT NULL OR NULLIF(completion_method, '''') IS NOT NULL OR NULLIF(contact, '''') IS NOT NULL OR visit_email_feedback_time IS NOT NULL OR NULLIF(remaining_issues, '''') IS NOT NULL', 'SELECT 1');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- 只有一条业务记录、其余均为尚未激活空计划时才能自动合并。
DROP TEMPORARY TABLE IF EXISTS service_merge_groups;
CREATE TEMPORARY TABLE service_merge_groups AS
SELECT customer_name, service_type, plan_year, plan_sequence,
       MAX(CASE WHEN activated_at IS NOT NULL THEN id END) AS survivor_id
FROM crm_customer_service_done
WHERE plan_year IS NOT NULL AND plan_sequence IS NOT NULL
GROUP BY customer_name, service_type, plan_year, plan_sequence
HAVING COUNT(*) > 1 AND SUM(activated_at IS NOT NULL) = 1
   AND SUM(activated_at IS NULL AND system_task_key IS NULL) = 0;
DROP TEMPORARY TABLE IF EXISTS service_merge_planning;
CREATE TEMPORARY TABLE service_merge_planning AS
SELECT g.survivor_id, MIN(d.id) AS task_id,
       MAX(d.service_requirement_id) AS requirement_id, MAX(d.plan_month) AS plan_month,
       MAX(d.dispatch_date) AS dispatch_date, MAX(d.deadline_date) AS deadline_date,
       MAX(d.system_task_key) AS task_key
FROM service_merge_groups g JOIN crm_customer_service_done d
 ON d.customer_name = g.customer_name AND d.service_type = g.service_type
 AND d.plan_year = g.plan_year AND d.plan_sequence = g.plan_sequence
WHERE d.id <> g.survivor_id
GROUP BY g.survivor_id
HAVING COUNT(DISTINCT d.system_task_key) = 1;
START TRANSACTION;
DELETE d FROM crm_customer_service_done d JOIN service_merge_groups g
 ON d.customer_name = g.customer_name AND d.service_type = g.service_type
 AND d.plan_year = g.plan_year AND d.plan_sequence = g.plan_sequence
JOIN service_merge_planning p ON p.survivor_id = g.survivor_id
WHERE d.id <> g.survivor_id AND d.activated_at IS NULL;
UPDATE crm_customer_service_done d JOIN service_merge_planning p ON d.id = p.survivor_id
SET d.service_requirement_id = p.requirement_id, d.plan_month = p.plan_month,
    d.dispatch_date = p.dispatch_date, d.deadline_date = p.deadline_date, d.system_task_key = p.task_key;
COMMIT;
DROP TEMPORARY TABLE service_merge_planning;
DROP TEMPORARY TABLE service_merge_groups;

-- 多条业务记录冲突只报告；唯一索引创建失败会阻止继续迁移，原数据完整保留。
SELECT customer_name, service_type, plan_year, plan_sequence, GROUP_CONCAT(id ORDER BY id) AS conflicting_ids
FROM crm_customer_service_done
GROUP BY customer_name, service_type, plan_year, plan_sequence HAVING COUNT(*) > 1;
SET @index_exists := (SELECT COUNT(*) FROM information_schema.STATISTICS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'crm_customer_service_done' AND INDEX_NAME = 'uk_service_done_business');
SET @ddl := IF(@index_exists = 0, 'ALTER TABLE crm_customer_service_done ADD UNIQUE INDEX uk_service_done_business (customer_name, service_type, plan_year, plan_sequence)', 'SELECT 1');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

UPDATE crm_customer_service_done
SET activated_at = COALESCE(activated_at, dispatch_date, create_time, NOW())
WHERE focus IN ('本周新增', '历史完成') OR dispatch_date IS NULL
   OR dispatch_date <= DATE(UTC_TIMESTAMP() + INTERVAL 8 HOUR);
UPDATE crm_customer_service_done
SET task_status = CASE WHEN focus IN ('本周新增', '历史完成') THEN '已完成'
 WHEN activated_at IS NULL AND dispatch_date > DATE(UTC_TIMESTAMP() + INTERVAL 8 HOUR) THEN '未激活'
 WHEN deadline_date < DATE(UTC_TIMESTAMP() + INTERVAL 8 HOUR) THEN '已超期' ELSE '待完成' END;
-- 已完成记录的预计月份仅初始化空值，保留已填写的月份和更新时间。
UPDATE crm_customer_service_done
SET expected_completion_month = MONTH(completion_time), update_time = update_time
WHERE expected_completion_month IS NULL AND focus IN ('本周新增', '历史完成')
  AND MONTH(completion_time) BETWEEN 1 AND 12;
SET @ddl := IF(@source_exists > 0, 'ALTER TABLE crm_customer_service_done DROP COLUMN is_system_generated', 'SELECT 1');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- 新版启动会用已确认年度计划回填日期和补齐全年任务；之后再次检查此清单。
SELECT id, customer_name, service_type, plan_year, plan_sequence, focus
FROM crm_customer_service_done
WHERE focus IN ('预计下周完成', '预计本月完成', '预计本季完成')
 AND (dispatch_date IS NULL OR deadline_date IS NULL);

-- === FIELD_MAINTENANCE_SCHEMA_BEGIN ===
-- 字段维护独立新增片段：上线只执行此片段，不重放上面的既有业务补丁。
-- 不更新业务表，不初始化任何 enabled=1 的规则，不清洗或重算历史数据。
CREATE TABLE IF NOT EXISTS `crm_field_rule` (
  `rule_key`    VARCHAR(200) NOT NULL COMMENT '服务端目录键；__revision__为并发协调行',
  `rule_json`   JSON DEFAULT NULL COMMENT '仅admin确认实际修改后写入',
  `version`     BIGINT NOT NULL DEFAULT 0,
  `enabled`     TINYINT NOT NULL DEFAULT 0,
  `update_by`   VARCHAR(100) NOT NULL DEFAULT '',
  `update_time` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`rule_key`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='字段维护有效规则，默认不启用';

-- 中标信息已下线字段的历史规则和自定义表头不再加载。
DELETE FROM crm_field_rule WHERE rule_key IN ('crm_bid_info:business_line', 'crm_bid_info:system_lead_category',
    'crm_bid_info:lead_income_type', 'crm_bid_info:contract_gross_profit', 'crm_bid_info:performance_attribution');
UPDATE crm_field_rule SET rule_json = JSON_REMOVE(rule_json, '$.businessLine', '$.systemLeadCategory',
    '$.leadIncomeType', '$.contractGrossProfit', '$.performanceAttribution')
WHERE rule_key = '__headers__:bidInfo' AND JSON_CONTAINS_PATH(rule_json, 'one', '$.businessLine',
    '$.systemLeadCategory', '$.leadIncomeType', '$.contractGrossProfit', '$.performanceAttribution');

INSERT IGNORE INTO `crm_field_rule` (`rule_key`,`version`,`enabled`)
VALUES ('__revision__',0,0);

-- 按实际业务表协调写入；保存规则不锁定无关模块。全部为禁用的技术记录。
INSERT IGNORE INTO `crm_field_rule` (`rule_key`,`version`,`enabled`) VALUES
('__table__:crm_bid_info',0,0),
('__table__:crm_business_lead',0,0),
('__table__:crm_business_promotion',0,0),
('__table__:crm_completed_data',0,0),
('__table__:crm_contract',0,0),
('__table__:crm_contract_anomaly',0,0),
('__table__:crm_customer_service',0,0),
('__table__:crm_customer_service_anomaly',0,0),
('__table__:crm_customer_service_done',0,0),
('__table__:crm_forecast_data',0,0),
('__table__:crm_invoice',0,0),
('__table__:crm_invoice_anomaly',0,0),
('__table__:crm_invoice_change',0,0),
('__table__:crm_issue',0,0),
('__table__:crm_mojiadi',0,0),
('__table__:crm_patch',0,0),
('__table__:crm_patch_anomaly',0,0),
('__table__:crm_payment',0,0),
('__table__:crm_payment_anomaly',0,0),
('__table__:crm_payment_change',0,0),
('__table__:crm_project_forecast',0,0),
('__table__:crm_project_handover',0,0),
('__table__:crm_project_handover_anomaly',0,0),
('__table__:crm_signing_change',0,0);

-- FIELD_RULE_PLACEHOLDERS_BEGIN
-- 仅禁用占位，不是有效规则；固定键已有记录可避免首次启用时锁定不存在键的范围。
INSERT IGNORE INTO `crm_field_rule` (`rule_key`,`version`,`enabled`) VALUES
('crm_bid_info:bid_amount',0,0),
('crm_business_lead:customer_has_budget',0,0),
('crm_business_lead:customer_nature',0,0),
('crm_business_lead:follow_up_description',0,0),
('crm_business_lead:group_chat_returned',0,0),
('crm_business_lead:our_company_is_intended_vendor',0,0),
('crm_business_lead:project_has_handshake',0,0),
('crm_business_lead:promotion_product',0,0),
('crm_business_lead:expected_sign_date',0,0),
('crm_business_lead:expected_bid_result_date',0,0),
('crm_business_lead:return_date',0,0),
('crm_business_lead:stake_date',0,0),
('crm_business_lead:change_type',0,0),
('crm_business_lead:decision_maker_stake_date',0,0),
('crm_business_lead:competitor_stake_date',0,0),
('crm_business_lead:higher_price_plan_stake_date',0,0),
('crm_business_lead:winning_plan_stake_date',0,0),
('crm_business_lead:influence_decision_maker_stake_date',0,0),
('crm_business_lead:status_category',0,0),
('crm_business_promotion:deal_price',0,0),
('crm_business_promotion:expected_sign_date',0,0),
('crm_business_promotion:notification_date',0,0),
('crm_business_promotion:progress',0,0),
('crm_business_promotion:quotation',0,0),
('crm_contract:actual_amount',0,0),
('crm_contract:annual_invoice_amount',0,0),
('crm_contract:amount_change_reason',0,0),
('crm_contract:current_status',0,0),
('crm_contract:estimated_amount',0,0),
('crm_contract:maintain_end',0,0),
('crm_contract:sign_date',0,0),
('crm_customer_service:remark',0,0),
('crm_customer_service_done:completion_method',0,0),
('crm_customer_service_done:completion_time',0,0),
('crm_customer_service_done:contact',0,0),
('crm_customer_service_done:remaining_issues',0,0),
('crm_invoice:amount',0,0),
('crm_invoice:change_reason',0,0),
('crm_invoice:contract_amount',0,0),
('crm_invoice:expected_change_time',0,0),
('crm_invoice:expected_invoice_time',0,0),
('crm_invoice:invoice_due_date',0,0),
('crm_invoice:payment_condition',0,0),
('crm_issue:assigner_solution',0,0),
('crm_issue:cause',0,0),
('crm_issue:close_time',0,0),
('crm_issue:current_progress',0,0),
('crm_issue:description',0,0),
('crm_issue:estimated_hours',0,0),
('crm_issue:follow_up_plan',0,0),
('crm_issue:issue_type',0,0),
('crm_issue:resolve_time',0,0),
('crm_issue:submitter',0,0),
('crm_issue:title',0,0),
('crm_mojiadi:after_confirm_date',0,0),
('crm_mojiadi:after_customer_confirmer',0,0),
('crm_mojiadi:after_our_confirmer',0,0),
('crm_mojiadi:after_remark',0,0),
('crm_mojiadi:after_usage_status',0,0),
('crm_mojiadi:before_confirm_date',0,0),
('crm_mojiadi:before_customer_confirmer',0,0),
('crm_mojiadi:before_our_confirmer',0,0),
('crm_mojiadi:before_remark',0,0),
('crm_mojiadi:before_usage_status',0,0),
('crm_mojiadi:maintain_end_time',0,0),
('crm_mojiadi:maintain_start_time',0,0),
('crm_patch:customer_update_time',0,0),
('crm_patch:patch_notify_time',0,0),
('crm_patch:patch_push_time',0,0),
('crm_patch:receiver',0,0),
('crm_patch:remark',0,0),
('crm_patch:suggest_update_time',0,0),
('crm_payment:amount',0,0),
('crm_payment:change_reason',0,0),
('crm_payment:contract_amount',0,0),
('crm_payment:expected_change_time',0,0),
('crm_payment:expected_payment_time',0,0),
('crm_payment:payment_condition',0,0),
('crm_payment:payment_due_date',0,0),
('crm_project_forecast:action_method',0,0),
('crm_project_forecast:customer_contact',0,0),
('crm_project_forecast:forecast_action',0,0),
('crm_project_forecast:planned_action_date',0,0),
('crm_project_handover:flow_arrive_time',0,0),
('crm_project_handover:flow_handle_time',0,0),
('crm_project_handover:legacy_issue_solution',0,0),
('crm_project_handover:project_manager',0,0),
('crm_project_handover:project_name',0,0);
-- FIELD_RULE_PLACEHOLDERS_END

-- === FIELD_MAINTENANCE_SCHEMA_END ===


-- 新签预测：与客户档案无关联，客户名称+产品名称唯一。
CREATE TABLE IF NOT EXISTS crm_sign_forecast (
  id BIGINT NOT NULL AUTO_INCREMENT,
  owner_id BIGINT NOT NULL,
  `customerName` VARCHAR(200) NOT NULL,
  `serviceManager` VARCHAR(200) DEFAULT NULL,
  `productName` VARCHAR(200) NOT NULL,
  `originalUsage` VARCHAR(1000) DEFAULT NULL,
  `originalRemark` VARCHAR(1000) DEFAULT NULL,
  `usageStatus` VARCHAR(1000) DEFAULT NULL,
  `signedLastYear` VARCHAR(1000) DEFAULT NULL,
  `signedAmount` DECIMAL(46,30) DEFAULT NULL,
  `historyStart` DATE DEFAULT NULL,
  `historyEnd` DATE DEFAULT NULL,
  `forecastStatus` VARCHAR(1000) DEFAULT NULL,
  `maintainType` VARCHAR(1000) DEFAULT NULL,
  `estimatedAmount` DECIMAL(46,30) DEFAULT NULL,
  `maintainStart` DATE DEFAULT NULL,
  `maintainEnd` DATE DEFAULT NULL,
  `signMonth` VARCHAR(1000) DEFAULT NULL,
  `invoiceMonth` VARCHAR(1000) DEFAULT NULL,
  `firstInvoiceAmount` DECIMAL(46,30) DEFAULT NULL,
  `annualInvoiceAmount` DECIMAL(46,30) DEFAULT NULL,
  `annualPaymentAmount` DECIMAL(46,30) DEFAULT NULL,
  `differenceReason` VARCHAR(1000) DEFAULT NULL,
  `remark` VARCHAR(1000) DEFAULT NULL,
  create_by VARCHAR(64),
  update_by VARCHAR(64),
  create_time DATETIME DEFAULT CURRENT_TIMESTAMP,
  update_time DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  UNIQUE KEY uk_sign_forecast_customer_product (customerName, productName),
  KEY idx_sign_forecast_owner (owner_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS crm_sign_forecast_settings (
  id BIGINT NOT NULL PRIMARY KEY,
  fields_json LONGTEXT NOT NULL,
  version BIGINT NOT NULL DEFAULT 1
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- 客户管理共享表头及下拉设置，只创建配置占位，不修改业务表。
INSERT IGNORE INTO crm_field_rule(rule_key,version,enabled) VALUES ('__table__:crm_customer',0,0),('crm_customer:customer_level',0,0),('crm_customer:is_paid_module',0,0);

-- === CRM AI AGENT SCHEMA BEGIN ===
-- 确定性数据校验：活动键全系统按主业务表互斥，结束置NULL保留全部历史。
CREATE TABLE IF NOT EXISTS ai_agent_data_check (
  id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
  owner_id BIGINT NOT NULL,
  scope_key VARCHAR(64) NOT NULL,
  source_code VARCHAR(64) NOT NULL,
  active_key VARCHAR(64) DEFAULT NULL,
  check_year INT NOT NULL,
  check_month INT NOT NULL DEFAULT 0,
  as_of DATE NOT NULL,
  rule_version VARCHAR(40) NOT NULL,
  status VARCHAR(16) NOT NULL DEFAULT 'queued',
  rule_total INT NOT NULL DEFAULT 0,
  rule_done INT NOT NULL DEFAULT 0,
  checked_count BIGINT NOT NULL DEFAULT 0,
  finding_count BIGINT NOT NULL DEFAULT 0,
  result_json LONGTEXT DEFAULT NULL,
  error VARCHAR(1000) DEFAULT NULL,
  lease_token VARCHAR(40) DEFAULT NULL,
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  started_at DATETIME DEFAULT NULL,
  heartbeat_at DATETIME DEFAULT NULL,
  finished_at DATETIME DEFAULT NULL,
  UNIQUE KEY uk_data_check_active (active_key),
  KEY idx_data_check_owner (owner_id,id),
  KEY idx_data_check_status (status,heartbeat_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='不调用模型的只读业务校验及历史结果';

-- AI 配置与会话使用独立表名前缀，避免进入 crm_ 通用查询目录。
CREATE TABLE IF NOT EXISTS ai_agent_data_index (
  table_name VARCHAR(64) NOT NULL PRIMARY KEY,
  label VARCHAR(100) NOT NULL,
  aliases VARCHAR(350) NOT NULL DEFAULT '',
  purpose VARCHAR(500) NOT NULL,
  page_path VARCHAR(150) DEFAULT NULL
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS ai_agent_model (
  id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
  name VARCHAR(100) NOT NULL,
  protocol VARCHAR(24) NOT NULL,
  base_url VARCHAR(400) NOT NULL,
  model_id VARCHAR(160) NOT NULL,
  encrypted_key VARCHAR(3000) NOT NULL,
  data_policy VARCHAR(20) NOT NULL DEFAULT 'none',
  enabled TINYINT(1) NOT NULL DEFAULT 0,
  deleted_at DATETIME DEFAULT NULL,
  updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS ai_agent_session (
  id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
  owner_id BIGINT NOT NULL,
  title VARCHAR(160) NOT NULL,
  archived TINYINT(1) NOT NULL DEFAULT 0,
  full_scope TINYINT(1) NOT NULL DEFAULT 0,
  scope_key CHAR(64) NOT NULL,
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  KEY idx_ai_session_owner (owner_id, updated_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS ai_agent_attachment (
  id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
  session_id BIGINT NOT NULL,
  name VARCHAR(255) NOT NULL,
  storage_key CHAR(36) NOT NULL,
  file_size BIGINT NOT NULL,
  expires_at DATETIME NOT NULL,
  purged TINYINT(1) NOT NULL DEFAULT 0,
  KEY idx_ai_attachment_session (session_id, id),
  KEY idx_ai_attachment_expiry (purged, expires_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS ai_agent_template (
  id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
  owner_id BIGINT NOT NULL,
  name VARCHAR(160) NOT NULL,
  document MEDIUMBLOB NOT NULL,
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  KEY idx_ai_template_owner (owner_id, id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS ai_agent_check_template (
  id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
  owner_id BIGINT DEFAULT NULL,
  rule_code VARCHAR(40) DEFAULT NULL,
  name VARCHAR(160) NOT NULL,
  instructions TEXT NOT NULL,
  description_override TEXT,
  deleted_at DATETIME DEFAULT NULL,
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  UNIQUE KEY uk_ai_check_rule (rule_code),
  KEY idx_ai_check_owner (owner_id,id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS ai_agent_skill (
  id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
  name VARCHAR(160) NOT NULL,
  source VARCHAR(500) NOT NULL,
  revision VARCHAR(64) CHARACTER SET ascii NOT NULL,
  instructions MEDIUMTEXT NOT NULL,
  review_status VARCHAR(12) NOT NULL DEFAULT 'pending',
  enabled TINYINT(1) NOT NULL DEFAULT 0,
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  UNIQUE KEY uk_ai_skill_source_revision (source, revision)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS ai_agent_schedule (
  id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
  owner_id BIGINT NOT NULL,
  name VARCHAR(160) NOT NULL,
  model_id BIGINT NOT NULL,
  template_id BIGINT NOT NULL,
  full_scope TINYINT(1) NOT NULL DEFAULT 0,
  day_of_week TINYINT NOT NULL,
  run_at TIME NOT NULL,
  prompt TEXT NOT NULL,
  enabled TINYINT(1) NOT NULL DEFAULT 1,
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  KEY idx_ai_schedule_owner (owner_id, id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS ai_agent_run (
  id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
  session_id BIGINT NOT NULL,
  model_id BIGINT NOT NULL,
  template_id BIGINT DEFAULT NULL,
  audit_template_id BIGINT DEFAULT NULL,
  audit_template_snapshot JSON DEFAULT NULL,
  previous_run_id BIGINT DEFAULT NULL,
  schedule_id BIGINT DEFAULT NULL,
  cycle_date DATE DEFAULT NULL,
  status VARCHAR(20) NOT NULL DEFAULT 'queued',
  stage VARCHAR(16) DEFAULT NULL,
  prompt TEXT NOT NULL,
  attachment_ids VARCHAR(400) NOT NULL DEFAULT '[]',
  skill_ids VARCHAR(400) NOT NULL DEFAULT '[]',
  model_label VARCHAR(160) DEFAULT NULL,
  data_policy VARCHAR(20) NOT NULL,
  answer MEDIUMTEXT,
  evidence MEDIUMTEXT,
  audit_data MEDIUMTEXT,
  error VARCHAR(400) DEFAULT NULL,
  lease_token CHAR(36) DEFAULT NULL,
  started_at DATETIME DEFAULT NULL,
  heartbeat_at DATETIME DEFAULT NULL,
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  finished_at DATETIME DEFAULT NULL,
  UNIQUE KEY uk_ai_schedule_cycle (schedule_id, cycle_date),
  KEY idx_ai_run_session (session_id, id),
  KEY idx_ai_run_status (status, id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- 已删除的周度会话只保留周期标记，避免调度器重新生成该期会话。
CREATE TABLE IF NOT EXISTS ai_agent_deleted_schedule_cycle (
  schedule_id BIGINT NOT NULL,
  cycle_date DATE NOT NULL,
  PRIMARY KEY (schedule_id, cycle_date)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- 已有 Agent 数据库补齐删除标识和独立审核状态。
SET @ai_model_deleted_exists := (SELECT COUNT(*) FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA=DATABASE() AND TABLE_NAME='ai_agent_model' AND COLUMN_NAME='deleted_at');
SET @ddl := IF(@ai_model_deleted_exists=0, 'ALTER TABLE ai_agent_model ADD COLUMN deleted_at DATETIME DEFAULT NULL', 'SELECT 1');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @ai_skill_review_exists := (SELECT COUNT(*) FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA=DATABASE() AND TABLE_NAME='ai_agent_skill' AND COLUMN_NAME='review_status');
SET @ddl := IF(@ai_skill_review_exists=0, 'ALTER TABLE ai_agent_skill ADD COLUMN review_status VARCHAR(12) NOT NULL DEFAULT ''pending''', 'SELECT 1');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;
UPDATE ai_agent_skill SET review_status='approved' WHERE @ai_skill_review_exists=0 AND enabled=1;

SET @ai_run_stage_exists := (SELECT COUNT(*) FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA=DATABASE() AND TABLE_NAME='ai_agent_run' AND COLUMN_NAME='stage');
SET @ddl := IF(@ai_run_stage_exists=0, 'ALTER TABLE ai_agent_run ADD COLUMN stage VARCHAR(16) DEFAULT NULL', 'SELECT 1');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @ai_run_audit_data_exists := (SELECT COUNT(*) FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA=DATABASE() AND TABLE_NAME='ai_agent_run' AND COLUMN_NAME='audit_data');
SET @ddl := IF(@ai_run_audit_data_exists=0, 'ALTER TABLE ai_agent_run ADD COLUMN audit_data MEDIUMTEXT', 'SELECT 1');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @ai_run_heartbeat_exists := (SELECT COUNT(*) FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA=DATABASE() AND TABLE_NAME='ai_agent_run' AND COLUMN_NAME='heartbeat_at');
SET @ddl := IF(@ai_run_heartbeat_exists=0, 'ALTER TABLE ai_agent_run ADD COLUMN heartbeat_at DATETIME DEFAULT NULL', 'SELECT 1');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @ai_run_audit_template_exists := (SELECT COUNT(*) FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA=DATABASE() AND TABLE_NAME='ai_agent_run' AND COLUMN_NAME='audit_template_id');
SET @ddl := IF(@ai_run_audit_template_exists=0, 'ALTER TABLE ai_agent_run ADD COLUMN audit_template_id BIGINT DEFAULT NULL', 'SELECT 1');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;
-- === CRM AI AGENT SCHEMA END ===

-- SIGNING_CHANGE_TABLE_BEGIN
CREATE TABLE IF NOT EXISTS crm_signing_change (
  change_type VARCHAR(100) NOT NULL DEFAULT '签合变更' COMMENT '变更类型(投标变更/签合变更)',
  id BIGINT NOT NULL AUTO_INCREMENT,
  lead_id BIGINT DEFAULT NULL,
  lead_number VARCHAR(100) NOT NULL,
  customer_name VARCHAR(200) DEFAULT NULL,
  lead_name VARCHAR(200) DEFAULT NULL,
  responsible VARCHAR(200) DEFAULT NULL,
  responsible_user_id BIGINT DEFAULT NULL,
  change_amount DECIMAL(18,2) DEFAULT NULL COMMENT '变更金额（万元）',
  change_count INT DEFAULT NULL,
  first_signing_time DATE DEFAULT NULL,
  `current_time` DATE DEFAULT NULL,
  changed_time DATE DEFAULT NULL,
  cumulative_change_time VARCHAR(100) DEFAULT NULL,
  change_reason VARCHAR(2000) DEFAULT NULL,
  approval_time DATETIME DEFAULT NULL,
  approval_result TEXT,
  approver_user_id BIGINT DEFAULT NULL,
  approver_name VARCHAR(200) DEFAULT NULL,
  approval_method VARCHAR(100) DEFAULT NULL,
  approval_operator_user_id BIGINT DEFAULT NULL,
  approval_operator_name VARCHAR(200) DEFAULT NULL,
  approval_conclusion VARCHAR(20) DEFAULT NULL,
  status VARCHAR(20) NOT NULL DEFAULT '待提交',
  open_lead_number VARCHAR(100) GENERATED ALWAYS AS (CASE WHEN status IN ('待提交','待审批') THEN lead_number ELSE NULL END) STORED,
  create_time DATETIME DEFAULT CURRENT_TIMESTAMP,
  update_time DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  UNIQUE KEY uk_signing_change_open (open_lead_number),
  UNIQUE KEY uk_signing_change_count (lead_number, change_count),
  KEY idx_signing_change_lead (lead_id),
  KEY idx_signing_change_owner (responsible_user_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='签合变更';
-- SIGNING_CHANGE_TABLE_END
-- === 部门汇报完整成品留档（批次七；业务数据不随迁移初始化） ===
CREATE TABLE IF NOT EXISTS crm_department_report_archive (
  dept_id BIGINT NOT NULL COMMENT '业务部门',
  archive_date DATE NOT NULL COMMENT '上海时区留档日期',
  generated_at DATETIME(3) NOT NULL COMMENT '本次材料生成时间',
  archived_at DATETIME(3) NOT NULL COMMENT '最新成功留档时间',
  operator_id BIGINT NOT NULL,
  operator_name VARCHAR(200) NOT NULL,
  html LONGTEXT NOT NULL COMMENT '包含全部下钻明细的独立HTML成品',
  PRIMARY KEY (dept_id, archive_date)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='部门共享日汇报档案';

-- SHORT_GOAL_SCHEMA_BEGIN
-- 每人每周独立快照；下周计划仍保留在原周快照中，结转不覆盖历史。
CREATE TABLE IF NOT EXISTS crm_short_goal_week (
  owner_id BIGINT NOT NULL COMMENT '目标所属用户',
  week_start DATE NOT NULL COMMENT '周期周一，Asia/Shanghai',
  current_goals JSON NOT NULL COMMENT '本周目标：正文/起止日期/完成/延期',
  next_goals JSON NOT NULL COMMENT '下周目标：正文/起止日期/是否可提交',
  revision BIGINT NOT NULL DEFAULT 0 COMMENT '保存乐观锁版本',
  create_time DATETIME NOT NULL,
  update_time DATETIME NOT NULL,
  PRIMARY KEY (owner_id, week_start)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='个人短目标周快照';
-- SHORT_GOAL_SCHEMA_END

-- 客服看板：全员线索业务动作历史，从本功能上线后采集，不倒推历史。
-- LEAD_SUMMARY_READ_BEGIN
CREATE TABLE IF NOT EXISTS `crm_business_lead_summary_read` (
  `lead_id` BIGINT NOT NULL COMMENT '线索ID',
  `user_id` BIGINT NOT NULL COMMENT '阅读用户ID',
  `summary_version` CHAR(64) NOT NULL COMMENT '当前用户可见修改总结的SHA-256版本',
  `read_time` DATETIME NOT NULL COMMENT '阅读时间',
  PRIMARY KEY (`lead_id`, `user_id`),
  KEY `idx_lead_summary_read_user` (`user_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='线索修改总结用户已读状态（随业务库备份迁移）';
-- LEAD_SUMMARY_READ_END

CREATE TABLE IF NOT EXISTS crm_business_lead_activity (
  id BIGINT NOT NULL AUTO_INCREMENT,
  lead_id BIGINT NOT NULL COMMENT '原线索ID，读取时继承该线索数据权限',
  actor VARCHAR(100) NOT NULL COMMENT '操作账号',
  changes_json JSON NOT NULL COMMENT '业务字段前后值',
  occurred_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (id), KEY idx_lead_activity_time (lead_id, occurred_at), KEY idx_activity_time (occurred_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='线索业务动作历史';

-- MARKET_PROMOTION_BEGIN
-- 市场推广独立记录，不改动制度升级数据。
CREATE TABLE IF NOT EXISTS crm_market_promotion (
  id BIGINT NOT NULL AUTO_INCREMENT,
  promotion_product VARCHAR(200) NOT NULL COMMENT '推广产品',
  institution_name VARCHAR(200) NOT NULL COMMENT '机构名称',
  institution_nature VARCHAR(100) DEFAULT NULL COMMENT '机构性质',
  service_manager VARCHAR(200) DEFAULT NULL COMMENT '客户经理',
  contact_department VARCHAR(200) DEFAULT NULL COMMENT '对接部门',
  department_head VARCHAR(200) DEFAULT NULL COMMENT '部门负责人',
  head_phone VARCHAR(100) DEFAULT NULL COMMENT '负责人手机',
  contact_person VARCHAR(200) DEFAULT NULL COMMENT '联系人',
  contact_phone VARCHAR(100) DEFAULT NULL COMMENT '联系人手机',
  has_contact VARCHAR(20) DEFAULT NULL COMMENT '是否加上联系方式',
  follow_dates TEXT DEFAULT NULL COMMENT '跟进时间',
  follow_progress VARCHAR(2000) DEFAULT NULL COMMENT '跟进进度',
  has_system VARCHAR(20) DEFAULT NULL COMMENT '是否有系统',
  system_vendor VARCHAR(200) DEFAULT NULL COMMENT '系统厂商',
  customer_intention VARCHAR(100) DEFAULT NULL COMMENT '客户意向',
  pain_points VARCHAR(2000) DEFAULT NULL COMMENT '目前痛点',
  next_plan VARCHAR(2000) DEFAULT NULL COMMENT '后续计划（如何接触，如何跟进）',
  communication_count INT DEFAULT NULL COMMENT '沟通次数',
  lead_number VARCHAR(100) DEFAULT NULL COMMENT '是否产生线索（线索编号，可留空）',
  responsible_user_id BIGINT DEFAULT NULL COMMENT '客户经理用户ID',
  create_by VARCHAR(64) DEFAULT '',
  create_time DATETIME DEFAULT NULL,
  update_by VARCHAR(64) DEFAULT '',
  update_time DATETIME DEFAULT NULL,
  PRIMARY KEY (id),
  UNIQUE KEY uk_market_product_institution (promotion_product, institution_name),
  KEY idx_market_manager (responsible_user_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='市场推广';
-- MARKET_PROMOTION_END

INSERT IGNORE INTO crm_field_rule(rule_key,version,enabled) VALUES ('__table__:crm_market_promotion',0,0);
INSERT IGNORE INTO crm_field_rule(rule_key,version,enabled) VALUES ('crm_market_promotion:lead_number',0,0);

INSERT IGNORE INTO crm_field_rule(rule_key,version,enabled) VALUES ('crm_customer_service_done:expected_completion_time',0,0);

-- 市场调研推广：规则下发后固定，三项业务键及确认凭据由数据库保护。
CREATE TABLE IF NOT EXISTS crm_market_research_task (
  id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
  name VARCHAR(200) COLLATE utf8mb4_bin NOT NULL,
  rules_json JSON NOT NULL,
  analysis_json JSON DEFAULT NULL COMMENT '任务看板配置；历史未配置保持NULL',
  status VARCHAR(20) NOT NULL DEFAULT '进行中',
  dept_id BIGINT NOT NULL DEFAULT 0,
  request_key VARCHAR(100) NOT NULL,
  create_by VARCHAR(64) DEFAULT NULL,
  create_time DATETIME DEFAULT NULL,
  UNIQUE KEY uk_market_research_dept_name(dept_id,name),
  UNIQUE KEY uk_market_research_request(request_key)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
CREATE TABLE IF NOT EXISTS crm_market_research_record (
  id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
  task_id BIGINT NOT NULL,
  responsible_user_id BIGINT NOT NULL,
  service_manager VARCHAR(200) NOT NULL,
  institution_name VARCHAR(200) COLLATE utf8mb4_bin NOT NULL,
  values_json JSON NOT NULL,
  completed TINYINT(1) DEFAULT NULL COMMENT '人工确认完成；NULL未确认，0未完成，1已完成',
  dispatched_at DATETIME DEFAULT NULL COMMENT '有依据的实际下发或新增纳入时间；历史未知保持NULL',
  create_by VARCHAR(64) DEFAULT NULL,
  create_time DATETIME DEFAULT NULL,
  update_by VARCHAR(64) DEFAULT NULL,
  update_time DATETIME DEFAULT NULL,
  batch_key VARCHAR(100) DEFAULT NULL,
  UNIQUE KEY uk_market_research_business(task_id,responsible_user_id,institution_name),
  KEY idx_market_research_owner(responsible_user_id),
  KEY idx_market_research_batch(batch_key),
  CONSTRAINT fk_market_research_task FOREIGN KEY(task_id) REFERENCES crm_market_research_task(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
