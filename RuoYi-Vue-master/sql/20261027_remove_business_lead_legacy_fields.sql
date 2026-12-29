-- 仅清理 crm_business_lead 的22个废弃字段，保留 registration_date 和现行业务字段。
-- 部署已移除旧字段引用的新程序后，在目标业务库单独执行本文件；不要重放整个02脚本。
-- 在维护窗口暂停线索写入后执行，避免备份与删列之间出现新写入。
-- 删除前将原表备份到 bak_crm_business_lead_legacy_20261027，不修改其他业务表。
-- 不使用 mysql --force：任一备份语句失败必须停止，不能继续删列。
-- 可重复执行；备份表保留首次备份的同ID记录，不覆盖旧值。

SET @lead_original_group_concat_max_len := @@SESSION.group_concat_max_len;
SET SESSION group_concat_max_len = 8192;
SET @lead_legacy_columns := 'lead_status,lead_type,lead_category,lead_region,business_direction,business_line,lead_description,product_info,our_participants,external_participants,external_participant_titles,external_contact,discovery_scenario,expected_project_director,feedback_info,registrant,project_approval_date,bid_flag,current_stake_number,freeze_deadline,feedback_frequency,follow_up_plan';

SELECT GROUP_CONCAT(CONCAT('DROP COLUMN `', COLUMN_NAME, '`') ORDER BY ORDINAL_POSITION SEPARATOR ', ')
INTO @lead_drop_columns
FROM information_schema.COLUMNS
WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'crm_business_lead'
  AND FIND_IN_SET(COLUMN_NAME, @lead_legacy_columns) > 0;

SET @lead_ddl := IF(@lead_drop_columns IS NULL, 'SELECT 1',
    'CREATE TABLE IF NOT EXISTS bak_crm_business_lead_legacy_20261027 LIKE crm_business_lead');
PREPARE lead_stmt FROM @lead_ddl; EXECUTE lead_stmt; DEALLOCATE PREPARE lead_stmt;

-- 只使用两表实际共有的列，兼容曾中断或已有部分列被移除的迁移。
SELECT GROUP_CONCAT(CONCAT('`', source.COLUMN_NAME, '`') ORDER BY source.ORDINAL_POSITION SEPARATOR ',')
INTO @lead_backup_columns
FROM information_schema.COLUMNS source
JOIN information_schema.COLUMNS backup
  ON backup.TABLE_SCHEMA = source.TABLE_SCHEMA AND backup.COLUMN_NAME = source.COLUMN_NAME
 AND backup.TABLE_NAME = 'bak_crm_business_lead_legacy_20261027'
WHERE source.TABLE_SCHEMA = DATABASE() AND source.TABLE_NAME = 'crm_business_lead';

SET @lead_ddl := IF(@lead_drop_columns IS NULL, 'SELECT 1',
    CONCAT('INSERT IGNORE INTO bak_crm_business_lead_legacy_20261027 (', @lead_backup_columns,
        ') SELECT ', @lead_backup_columns, ' FROM crm_business_lead'));
PREPARE lead_stmt FROM @lead_ddl; EXECUTE lead_stmt; DEALLOCATE PREPARE lead_stmt;

-- INSERT IGNORE仅用于保留首次快照；唯一键冲突造成漏备份时必须中止删列。
SET @lead_ddl := IF(@lead_drop_columns IS NULL, 'SELECT 0 INTO @lead_missing_backup_rows',
    'SELECT COUNT(*) INTO @lead_missing_backup_rows FROM crm_business_lead source LEFT JOIN bak_crm_business_lead_legacy_20261027 backup ON backup.id=source.id WHERE backup.id IS NULL');
PREPARE lead_stmt FROM @lead_ddl; EXECUTE lead_stmt; DEALLOCATE PREPARE lead_stmt;

SET @lead_ddl := IF(@lead_missing_backup_rows > 0,
    'SELECT business_lead_backup_incomplete_abort',
    IF(@lead_drop_columns IS NULL, 'SELECT 1', CONCAT('ALTER TABLE crm_business_lead ', @lead_drop_columns)));
PREPARE lead_stmt FROM @lead_ddl; EXECUTE lead_stmt; DEALLOCATE PREPARE lead_stmt;

SELECT COUNT(*) AS remaining_legacy_columns
FROM information_schema.COLUMNS
WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'crm_business_lead'
  AND FIND_IN_SET(COLUMN_NAME, @lead_legacy_columns) > 0;

SET SESSION group_concat_max_len = @lead_original_group_concat_max_len;
