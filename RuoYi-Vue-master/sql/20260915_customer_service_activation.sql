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
SET @ddl := IF(@source_exists > 0, 'ALTER TABLE crm_customer_service_done DROP COLUMN is_system_generated', 'SELECT 1');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- 新版启动会用已确认年度计划回填日期和补齐全年任务；之后再次检查此清单。
SELECT id, customer_name, service_type, plan_year, plan_sequence, focus
FROM crm_customer_service_done
WHERE focus IN ('预计下周完成', '预计本月完成', '预计本季完成')
 AND (dispatch_date IS NULL OR deadline_date IS NULL);
