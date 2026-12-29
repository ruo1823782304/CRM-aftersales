-- Restore CRM role permissions according to CRM role/org PRD.
-- Scope:
--   1. staff: business add/edit/import/submit allowed; no delete/note/conclude/task-summary/settings.
--   2. team_lead and above: task-summary, subordinate summary, note/conclude/delete.
--   3. sysadmin/admin keep full system settings.
--   4. director/manager/team_lead can view user/role management, but cannot add/delete/edit/import/assign.

SET NAMES utf8mb4;

START TRANSACTION;

-- CRM_SIDEBAR_THEME_BEGIN
-- 缺省使用原版；重复迁移保留 admin 已选择的全系统配色。
INSERT INTO sys_config (config_name, config_key, config_value, config_type, create_by, create_time)
SELECT '全系统侧栏配色', 'crm.sidebar.theme', 'original', 'Y', 'admin', NOW()
WHERE NOT EXISTS (SELECT 1 FROM sys_config WHERE config_key = 'crm.sidebar.theme')
ON DUPLICATE KEY UPDATE config_key = sys_config.config_key;
-- CRM_SIDEBAR_THEME_END

-- STAFF_ROLE_LABEL_BEGIN
-- 与用户角色快照一致：仅将 staff 的旧显示名同步为“员工”。
UPDATE sys_role SET role_name = '员工' WHERE role_key = 'staff' AND role_name = '下属';
-- STAFF_ROLE_LABEL_END

-- ============================================================
-- CRM business menus (full snapshot, idempotent)
-- Range: menu_id 3000-3875
-- 167 menus covering: dashboard, todo, task summary, task dispatch,
-- contract, invoice, payment, issue, patch, visit, inspection,
-- other service, customer service, customer service done, settings.
-- ============================================================

-- 移除已废弃的"办结"按钮权限菜单：异常/变更流程已取消办结，改由修改源数据自动消除（实时过滤）
DELETE FROM sys_role_menu WHERE menu_id IN (3325, 3425, 3525, 3625, 3745, 3925, 3874);
DELETE FROM sys_menu WHERE menu_id IN (3325, 3425, 3525, 3625, 3745, 3925, 3874);

INSERT INTO sys_menu (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
VALUES (3000,'首页看板',0,1,'dashboard',NULL,NULL,'',1,0,'C','0','0','','dashboard','','2026-04-09 09:48:47','',NULL,'') ON DUPLICATE KEY UPDATE menu_name=VALUES(menu_name), parent_id=VALUES(parent_id), order_num=VALUES(order_num), path=VALUES(path), component=VALUES(component), query=VALUES(query), route_name=VALUES(route_name), is_frame=VALUES(is_frame), is_cache=VALUES(is_cache), menu_type=VALUES(menu_type), visible=VALUES(visible), status=VALUES(status), perms=VALUES(perms), icon=VALUES(icon), update_by="system", update_time=NOW();
INSERT INTO sys_menu (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
VALUES (3001,'我的待办',0,2,'todo',NULL,NULL,'',1,0,'C','0','0','','list','','2026-04-09 09:48:47','',NULL,'') ON DUPLICATE KEY UPDATE menu_name=VALUES(menu_name), parent_id=VALUES(parent_id), order_num=VALUES(order_num), path=VALUES(path), component=VALUES(component), query=VALUES(query), route_name=VALUES(route_name), is_frame=VALUES(is_frame), is_cache=VALUES(is_cache), menu_type=VALUES(menu_type), visible=VALUES(visible), status=VALUES(status), perms=VALUES(perms), icon=VALUES(icon), update_by="system", update_time=NOW();
INSERT INTO sys_menu (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
VALUES (3100,'数据分析',0,3,'task-summary',NULL,NULL,'',1,0,'M','0','0','','chart','','2026-04-09 09:48:47','',NULL,'') ON DUPLICATE KEY UPDATE menu_name=VALUES(menu_name), parent_id=VALUES(parent_id), order_num=VALUES(order_num), path=VALUES(path), component=VALUES(component), query=VALUES(query), route_name=VALUES(route_name), is_frame=VALUES(is_frame), is_cache=VALUES(is_cache), menu_type=VALUES(menu_type), visible=VALUES(visible), status=VALUES(status), perms=VALUES(perms), icon=VALUES(icon), update_by="system", update_time=NOW();
INSERT INTO sys_menu (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
VALUES (3101,'周报汇总',3100,1,'weekly',NULL,NULL,'',1,0,'C','0','0','system:taskSummary:weekly','','','2026-04-09 09:51:58','',NULL,'') ON DUPLICATE KEY UPDATE menu_name=VALUES(menu_name), parent_id=VALUES(parent_id), order_num=VALUES(order_num), path=VALUES(path), component=VALUES(component), query=VALUES(query), route_name=VALUES(route_name), is_frame=VALUES(is_frame), is_cache=VALUES(is_cache), menu_type=VALUES(menu_type), visible=VALUES(visible), status=VALUES(status), perms=VALUES(perms), icon=VALUES(icon), update_by="system", update_time=NOW();
INSERT INTO sys_menu (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
VALUES (3102,'已完成填报',5420,1,'completed',NULL,NULL,'',1,0,'C','0','0','system:taskSummary:completed','','','2026-04-09 09:51:58','',NULL,'') ON DUPLICATE KEY UPDATE menu_name=VALUES(menu_name), parent_id=VALUES(parent_id), order_num=VALUES(order_num), path=VALUES(path), component=VALUES(component), query=VALUES(query), route_name=VALUES(route_name), is_frame=VALUES(is_frame), is_cache=VALUES(is_cache), menu_type=VALUES(menu_type), visible=VALUES(visible), status=VALUES(status), perms=VALUES(perms), icon=VALUES(icon), update_by="system", update_time=NOW();
INSERT INTO sys_menu (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
VALUES (3104,'已完成分析',3100,4,'completed-analysis',NULL,NULL,'',1,0,'C','0','0','system:taskSummary:completedAnalysis','','system','2026-04-15 20:03:29','system','2026-04-15 20:04:52','CRM completed analysis') ON DUPLICATE KEY UPDATE menu_name=VALUES(menu_name), parent_id=VALUES(parent_id), order_num=VALUES(order_num), path=VALUES(path), component=VALUES(component), query=VALUES(query), route_name=VALUES(route_name), is_frame=VALUES(is_frame), is_cache=VALUES(is_cache), menu_type=VALUES(menu_type), visible=VALUES(visible), status=VALUES(status), perms=VALUES(perms), icon=VALUES(icon), update_by="system", update_time=NOW();
INSERT INTO sys_menu (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
VALUES (3105,'周报查看',3101,1,'',NULL,NULL,'',1,0,'F','0','0','system:weekly:list','','system','2026-04-15 20:03:29','system','2026-04-15 20:04:52','CRM weekly report list') ON DUPLICATE KEY UPDATE menu_name=VALUES(menu_name), parent_id=VALUES(parent_id), order_num=VALUES(order_num), path=VALUES(path), component=VALUES(component), query=VALUES(query), route_name=VALUES(route_name), is_frame=VALUES(is_frame), is_cache=VALUES(is_cache), menu_type=VALUES(menu_type), visible=VALUES(visible), status=VALUES(status), perms=VALUES(perms), icon=VALUES(icon), update_by="system", update_time=NOW();
DELETE FROM sys_role_menu WHERE menu_id = 3106;
DELETE FROM sys_menu WHERE menu_id = 3106;
INSERT INTO sys_menu (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
VALUES (3107,'已完成查看',3102,1,'',NULL,NULL,'',1,0,'F','0','0','system:completed:list','','system','2026-04-15 20:03:29','system','2026-04-15 20:04:52','CRM completed list') ON DUPLICATE KEY UPDATE menu_name=VALUES(menu_name), parent_id=VALUES(parent_id), order_num=VALUES(order_num), path=VALUES(path), component=VALUES(component), query=VALUES(query), route_name=VALUES(route_name), is_frame=VALUES(is_frame), is_cache=VALUES(is_cache), menu_type=VALUES(menu_type), visible=VALUES(visible), status=VALUES(status), perms=VALUES(perms), icon=VALUES(icon), update_by="system", update_time=NOW();
INSERT INTO sys_menu (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
VALUES (3108,'已完成上传',3102,2,'',NULL,NULL,'',1,0,'F','0','0','system:completed:import','','system','2026-04-15 20:03:29','system','2026-04-15 20:04:52','CRM completed import') ON DUPLICATE KEY UPDATE menu_name=VALUES(menu_name), parent_id=VALUES(parent_id), order_num=VALUES(order_num), path=VALUES(path), component=VALUES(component), query=VALUES(query), route_name=VALUES(route_name), is_frame=VALUES(is_frame), is_cache=VALUES(is_cache), menu_type=VALUES(menu_type), visible=VALUES(visible), status=VALUES(status), perms=VALUES(perms), icon=VALUES(icon), update_by="system", update_time=NOW();
INSERT INTO sys_menu (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
VALUES (3109,'已完成汇总',3102,3,'',NULL,NULL,'',1,0,'F','0','0','system:completed:consolidate','','system','2026-04-15 20:03:29','system','2026-04-15 20:04:52','CRM completed consolidate') ON DUPLICATE KEY UPDATE menu_name=VALUES(menu_name), parent_id=VALUES(parent_id), order_num=VALUES(order_num), path=VALUES(path), component=VALUES(component), query=VALUES(query), route_name=VALUES(route_name), is_frame=VALUES(is_frame), is_cache=VALUES(is_cache), menu_type=VALUES(menu_type), visible=VALUES(visible), status=VALUES(status), perms=VALUES(perms), icon=VALUES(icon), update_by="system", update_time=NOW();
INSERT INTO sys_menu (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
VALUES (3110,'已完成导出',3102,4,'',NULL,NULL,'',1,0,'F','0','0','system:completed:export','','system','2026-04-15 20:03:29','system','2026-04-15 20:04:52','CRM completed export') ON DUPLICATE KEY UPDATE menu_name=VALUES(menu_name), parent_id=VALUES(parent_id), order_num=VALUES(order_num), path=VALUES(path), component=VALUES(component), query=VALUES(query), route_name=VALUES(route_name), is_frame=VALUES(is_frame), is_cache=VALUES(is_cache), menu_type=VALUES(menu_type), visible=VALUES(visible), status=VALUES(status), perms=VALUES(perms), icon=VALUES(icon), update_by="system", update_time=NOW();
-- 预测分析（月度预测）：菜单 + 功能权限（任务汇总 3100 下，紧跟已完成分析 3104）
INSERT INTO sys_menu (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
VALUES (3120,'预测分析',3100,5,'forecast-analysis',NULL,NULL,'',1,0,'C','0','0','system:taskSummary:forecastAnalysis','','system','2026-06-23 10:00:00','system','2026-06-23 10:00:00','CRM forecast analysis') ON DUPLICATE KEY UPDATE menu_name=VALUES(menu_name), parent_id=VALUES(parent_id), order_num=VALUES(order_num), path=VALUES(path), component=VALUES(component), query=VALUES(query), route_name=VALUES(route_name), is_frame=VALUES(is_frame), is_cache=VALUES(is_cache), menu_type=VALUES(menu_type), visible=VALUES(visible), status=VALUES(status), perms=VALUES(perms), icon=VALUES(icon), update_by="system", update_time=NOW();
INSERT INTO sys_menu (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
VALUES (3121,'预测查看',3120,1,'',NULL,NULL,'',1,0,'F','0','0','system:forecast:list','','system','2026-06-23 10:00:00','system','2026-06-23 10:00:00','CRM forecast list') ON DUPLICATE KEY UPDATE menu_name=VALUES(menu_name), parent_id=VALUES(parent_id), order_num=VALUES(order_num), path=VALUES(path), component=VALUES(component), query=VALUES(query), route_name=VALUES(route_name), is_frame=VALUES(is_frame), is_cache=VALUES(is_cache), menu_type=VALUES(menu_type), visible=VALUES(visible), status=VALUES(status), perms=VALUES(perms), icon=VALUES(icon), update_by="system", update_time=NOW();
INSERT INTO sys_menu (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
VALUES (3122,'预测导入',3120,2,'',NULL,NULL,'',1,0,'F','0','0','system:forecast:import','','system','2026-06-23 10:00:00','system','2026-06-23 10:00:00','CRM forecast import') ON DUPLICATE KEY UPDATE menu_name=VALUES(menu_name), parent_id=VALUES(parent_id), order_num=VALUES(order_num), path=VALUES(path), component=VALUES(component), query=VALUES(query), route_name=VALUES(route_name), is_frame=VALUES(is_frame), is_cache=VALUES(is_cache), menu_type=VALUES(menu_type), visible=VALUES(visible), status=VALUES(status), perms=VALUES(perms), icon=VALUES(icon), update_by="system", update_time=NOW();
INSERT INTO sys_menu (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
VALUES (3123,'预测导出',3120,3,'',NULL,NULL,'',1,0,'F','0','0','system:forecast:export','','system','2026-06-23 10:00:00','system','2026-06-23 10:00:00','CRM forecast export') ON DUPLICATE KEY UPDATE menu_name=VALUES(menu_name), parent_id=VALUES(parent_id), order_num=VALUES(order_num), path=VALUES(path), component=VALUES(component), query=VALUES(query), route_name=VALUES(route_name), is_frame=VALUES(is_frame), is_cache=VALUES(is_cache), menu_type=VALUES(menu_type), visible=VALUES(visible), status=VALUES(status), perms=VALUES(perms), icon=VALUES(icon), update_by="system", update_time=NOW();
-- 线索动作预测：商务推广 3980 下，位于商务推广信息、线索跟进、中标信息之后
INSERT INTO sys_menu (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
VALUES (3130,'线索动作预测',3980,4,'project-forecast',NULL,NULL,'',1,0,'C','0','0','system:taskSummary:projectForecast','','system','2026-08-20 10:00:00','system','2026-08-28 10:00:00','CRM clue action forecast') ON DUPLICATE KEY UPDATE menu_name=VALUES(menu_name), parent_id=VALUES(parent_id), order_num=VALUES(order_num), path=VALUES(path), component=VALUES(component), query=VALUES(query), route_name=VALUES(route_name), is_frame=VALUES(is_frame), is_cache=VALUES(is_cache), menu_type=VALUES(menu_type), visible=VALUES(visible), status=VALUES(status), perms=VALUES(perms), icon=VALUES(icon), update_by="system", update_time=NOW();
INSERT INTO sys_menu (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
VALUES (3131,'线索动作预测查看',3130,1,'',NULL,NULL,'',1,0,'F','0','0','system:projectForecast:list','','system','2026-08-20 10:00:00','system','2026-08-20 10:00:00','CRM clue action forecast list') ON DUPLICATE KEY UPDATE menu_name=VALUES(menu_name), parent_id=VALUES(parent_id), order_num=VALUES(order_num), path=VALUES(path), component=VALUES(component), query=VALUES(query), route_name=VALUES(route_name), is_frame=VALUES(is_frame), is_cache=VALUES(is_cache), menu_type=VALUES(menu_type), visible=VALUES(visible), status=VALUES(status), perms=VALUES(perms), icon=VALUES(icon), update_by="system", update_time=NOW();
INSERT INTO sys_menu (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
VALUES (3132,'线索动作预测上传',3130,2,'',NULL,NULL,'',1,0,'F','0','0','system:projectForecast:import','','system','2026-08-20 10:00:00','system','2026-08-20 10:00:00','CRM clue action forecast import') ON DUPLICATE KEY UPDATE menu_name=VALUES(menu_name), parent_id=VALUES(parent_id), order_num=VALUES(order_num), path=VALUES(path), component=VALUES(component), query=VALUES(query), route_name=VALUES(route_name), is_frame=VALUES(is_frame), is_cache=VALUES(is_cache), menu_type=VALUES(menu_type), visible=VALUES(visible), status=VALUES(status), perms=VALUES(perms), icon=VALUES(icon), update_by="system", update_time=NOW();
INSERT INTO sys_menu (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
VALUES (3133,'线索动作预测编辑',3130,3,'',NULL,NULL,'',1,0,'F','0','0','system:projectForecast:edit','','system','2026-08-20 10:00:00','system','2026-08-20 10:00:00','CRM clue action forecast edit') ON DUPLICATE KEY UPDATE menu_name=VALUES(menu_name), parent_id=VALUES(parent_id), order_num=VALUES(order_num), path=VALUES(path), component=VALUES(component), query=VALUES(query), route_name=VALUES(route_name), is_frame=VALUES(is_frame), is_cache=VALUES(is_cache), menu_type=VALUES(menu_type), visible=VALUES(visible), status=VALUES(status), perms=VALUES(perms), icon=VALUES(icon), update_by="system", update_time=NOW();
INSERT INTO sys_menu (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
VALUES (3134,'线索动作预测删除',3130,4,'',NULL,NULL,'',1,0,'F','0','0','system:projectForecast:remove','','system','2026-08-20 10:00:00','system','2026-08-20 10:00:00','CRM clue action forecast remove') ON DUPLICATE KEY UPDATE menu_name=VALUES(menu_name), parent_id=VALUES(parent_id), order_num=VALUES(order_num), path=VALUES(path), component=VALUES(component), query=VALUES(query), route_name=VALUES(route_name), is_frame=VALUES(is_frame), is_cache=VALUES(is_cache), menu_type=VALUES(menu_type), visible=VALUES(visible), status=VALUES(status), perms=VALUES(perms), icon=VALUES(icon), update_by="system", update_time=NOW();
INSERT INTO sys_menu (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
VALUES (3200,'任务下发',0,4,'task-dispatch',NULL,NULL,'',1,0,'M','0','0','','send','','2026-04-09 09:48:47','',NULL,'') ON DUPLICATE KEY UPDATE menu_name=VALUES(menu_name), parent_id=VALUES(parent_id), order_num=VALUES(order_num), path=VALUES(path), component=VALUES(component), query=VALUES(query), route_name=VALUES(route_name), is_frame=VALUES(is_frame), is_cache=VALUES(is_cache), menu_type=VALUES(menu_type), visible=VALUES(visible), status=VALUES(status), perms=VALUES(perms), icon=VALUES(icon), update_by="system", update_time=NOW();
INSERT INTO sys_menu (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
VALUES (3201,'任务列表',3200,1,'list',NULL,NULL,'',1,0,'C','0','0','system:taskDispatch:list','','','2026-04-09 09:51:58','',NULL,'') ON DUPLICATE KEY UPDATE menu_name=VALUES(menu_name), parent_id=VALUES(parent_id), order_num=VALUES(order_num), path=VALUES(path), component=VALUES(component), query=VALUES(query), route_name=VALUES(route_name), is_frame=VALUES(is_frame), is_cache=VALUES(is_cache), menu_type=VALUES(menu_type), visible=VALUES(visible), status=VALUES(status), perms=VALUES(perms), icon=VALUES(icon), update_by="system", update_time=NOW();
INSERT INTO sys_menu (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
VALUES (3202,'补丁推送任务',3200,2,'patch-task',NULL,NULL,'',1,0,'C','0','0','system:taskDispatch:patchTask','','','2026-04-09 09:51:58','',NULL,'') ON DUPLICATE KEY UPDATE menu_name=VALUES(menu_name), parent_id=VALUES(parent_id), order_num=VALUES(order_num), path=VALUES(path), component=VALUES(component), query=VALUES(query), route_name=VALUES(route_name), is_frame=VALUES(is_frame), is_cache=VALUES(is_cache), menu_type=VALUES(menu_type), visible=VALUES(visible), status=VALUES(status), perms=VALUES(perms), icon=VALUES(icon), update_by="system", update_time=NOW();
INSERT INTO sys_menu (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
VALUES (3211,'查看',3201,1,'',NULL,NULL,'',1,0,'F','0','0','system:taskDispatch:query','','','2026-04-09 09:51:58','',NULL,'') ON DUPLICATE KEY UPDATE menu_name=VALUES(menu_name), parent_id=VALUES(parent_id), order_num=VALUES(order_num), path=VALUES(path), component=VALUES(component), query=VALUES(query), route_name=VALUES(route_name), is_frame=VALUES(is_frame), is_cache=VALUES(is_cache), menu_type=VALUES(menu_type), visible=VALUES(visible), status=VALUES(status), perms=VALUES(perms), icon=VALUES(icon), update_by="system", update_time=NOW();
INSERT INTO sys_menu (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
VALUES (3212,'下发',3201,2,'',NULL,NULL,'',1,0,'F','0','0','system:taskDispatch:dispatch','','','2026-04-09 09:51:58','',NULL,'') ON DUPLICATE KEY UPDATE menu_name=VALUES(menu_name), parent_id=VALUES(parent_id), order_num=VALUES(order_num), path=VALUES(path), component=VALUES(component), query=VALUES(query), route_name=VALUES(route_name), is_frame=VALUES(is_frame), is_cache=VALUES(is_cache), menu_type=VALUES(menu_type), visible=VALUES(visible), status=VALUES(status), perms=VALUES(perms), icon=VALUES(icon), update_by="system", update_time=NOW();
INSERT INTO sys_menu (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
VALUES (3213,'查看',3202,1,'',NULL,NULL,'',1,0,'F','0','0','system:taskDispatch:patchQuery','','','2026-04-09 09:51:58','',NULL,'') ON DUPLICATE KEY UPDATE menu_name=VALUES(menu_name), parent_id=VALUES(parent_id), order_num=VALUES(order_num), path=VALUES(path), component=VALUES(component), query=VALUES(query), route_name=VALUES(route_name), is_frame=VALUES(is_frame), is_cache=VALUES(is_cache), menu_type=VALUES(menu_type), visible=VALUES(visible), status=VALUES(status), perms=VALUES(perms), icon=VALUES(icon), update_by="system", update_time=NOW();
INSERT INTO sys_menu (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
VALUES (3214,'下发',3202,2,'',NULL,NULL,'',1,0,'F','0','0','system:taskDispatch:patchDispatch','','','2026-04-09 09:51:58','',NULL,'') ON DUPLICATE KEY UPDATE menu_name=VALUES(menu_name), parent_id=VALUES(parent_id), order_num=VALUES(order_num), path=VALUES(path), component=VALUES(component), query=VALUES(query), route_name=VALUES(route_name), is_frame=VALUES(is_frame), is_cache=VALUES(is_cache), menu_type=VALUES(menu_type), visible=VALUES(visible), status=VALUES(status), perms=VALUES(perms), icon=VALUES(icon), update_by="system", update_time=NOW();
INSERT INTO sys_menu (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
VALUES (3300,'合同新签',0,5,'contract',NULL,NULL,'',1,0,'M','0','0','','documentation','','2026-04-09 09:48:47','',NULL,'') ON DUPLICATE KEY UPDATE menu_name=VALUES(menu_name), parent_id=VALUES(parent_id), order_num=VALUES(order_num), path=VALUES(path), component=VALUES(component), query=VALUES(query), route_name=VALUES(route_name), is_frame=VALUES(is_frame), is_cache=VALUES(is_cache), menu_type=VALUES(menu_type), visible=VALUES(visible), status=VALUES(status), perms=VALUES(perms), icon=VALUES(icon), update_by="system", update_time=NOW();
INSERT INTO sys_menu (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
VALUES (3301,'新签信息',3300,1,'list',NULL,NULL,'',1,0,'C','0','0','system:contract:list','','','2026-04-09 09:55:49','',NULL,'') ON DUPLICATE KEY UPDATE menu_name=VALUES(menu_name), parent_id=VALUES(parent_id), order_num=VALUES(order_num), path=VALUES(path), component=VALUES(component), query=VALUES(query), route_name=VALUES(route_name), is_frame=VALUES(is_frame), is_cache=VALUES(is_cache), menu_type=VALUES(menu_type), visible=VALUES(visible), status=VALUES(status), perms=VALUES(perms), icon=VALUES(icon), update_by="system", update_time=NOW();
INSERT INTO sys_menu (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
VALUES (3302,'新签异常',3300,2,'anomaly',NULL,NULL,'',1,0,'C','0','0','system:contractAnomaly:list','','','2026-04-09 09:55:49','',NULL,'') ON DUPLICATE KEY UPDATE menu_name=VALUES(menu_name), parent_id=VALUES(parent_id), order_num=VALUES(order_num), path=VALUES(path), component=VALUES(component), query=VALUES(query), route_name=VALUES(route_name), is_frame=VALUES(is_frame), is_cache=VALUES(is_cache), menu_type=VALUES(menu_type), visible=VALUES(visible), status=VALUES(status), perms=VALUES(perms), icon=VALUES(icon), update_by="system", update_time=NOW();
INSERT INTO sys_menu (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
VALUES (3311,'查看',3301,1,'',NULL,NULL,'',1,0,'F','0','0','system:contract:query','','','2026-04-09 09:55:49','',NULL,'') ON DUPLICATE KEY UPDATE menu_name=VALUES(menu_name), parent_id=VALUES(parent_id), order_num=VALUES(order_num), path=VALUES(path), component=VALUES(component), query=VALUES(query), route_name=VALUES(route_name), is_frame=VALUES(is_frame), is_cache=VALUES(is_cache), menu_type=VALUES(menu_type), visible=VALUES(visible), status=VALUES(status), perms=VALUES(perms), icon=VALUES(icon), update_by="system", update_time=NOW();
INSERT INTO sys_menu (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
VALUES (3312,'新增',3301,2,'',NULL,NULL,'',1,0,'F','0','0','system:contract:add','','','2026-04-09 09:55:49','',NULL,'') ON DUPLICATE KEY UPDATE menu_name=VALUES(menu_name), parent_id=VALUES(parent_id), order_num=VALUES(order_num), path=VALUES(path), component=VALUES(component), query=VALUES(query), route_name=VALUES(route_name), is_frame=VALUES(is_frame), is_cache=VALUES(is_cache), menu_type=VALUES(menu_type), visible=VALUES(visible), status=VALUES(status), perms=VALUES(perms), icon=VALUES(icon), update_by="system", update_time=NOW();
INSERT INTO sys_menu (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
VALUES (3313,'修改',3301,3,'',NULL,NULL,'',1,0,'F','0','0','system:contract:edit','','','2026-04-09 09:55:49','',NULL,'') ON DUPLICATE KEY UPDATE menu_name=VALUES(menu_name), parent_id=VALUES(parent_id), order_num=VALUES(order_num), path=VALUES(path), component=VALUES(component), query=VALUES(query), route_name=VALUES(route_name), is_frame=VALUES(is_frame), is_cache=VALUES(is_cache), menu_type=VALUES(menu_type), visible=VALUES(visible), status=VALUES(status), perms=VALUES(perms), icon=VALUES(icon), update_by="system", update_time=NOW();
INSERT INTO sys_menu (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
VALUES (3314,'删除',3301,4,'',NULL,NULL,'',1,0,'F','0','0','system:contract:remove','','','2026-04-09 09:55:49','',NULL,'') ON DUPLICATE KEY UPDATE menu_name=VALUES(menu_name), parent_id=VALUES(parent_id), order_num=VALUES(order_num), path=VALUES(path), component=VALUES(component), query=VALUES(query), route_name=VALUES(route_name), is_frame=VALUES(is_frame), is_cache=VALUES(is_cache), menu_type=VALUES(menu_type), visible=VALUES(visible), status=VALUES(status), perms=VALUES(perms), icon=VALUES(icon), update_by="system", update_time=NOW();
INSERT INTO sys_menu (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
VALUES (3315,'导入',3301,5,'',NULL,NULL,'',1,0,'F','0','0','system:contract:import','','','2026-04-09 09:55:49','',NULL,'') ON DUPLICATE KEY UPDATE menu_name=VALUES(menu_name), parent_id=VALUES(parent_id), order_num=VALUES(order_num), path=VALUES(path), component=VALUES(component), query=VALUES(query), route_name=VALUES(route_name), is_frame=VALUES(is_frame), is_cache=VALUES(is_cache), menu_type=VALUES(menu_type), visible=VALUES(visible), status=VALUES(status), perms=VALUES(perms), icon=VALUES(icon), update_by="system", update_time=NOW();
INSERT INTO sys_menu (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
VALUES (3316,'导出',3301,6,'',NULL,NULL,'',1,0,'F','0','0','system:contract:export','','','2026-04-09 09:55:49','',NULL,'') ON DUPLICATE KEY UPDATE menu_name=VALUES(menu_name), parent_id=VALUES(parent_id), order_num=VALUES(order_num), path=VALUES(path), component=VALUES(component), query=VALUES(query), route_name=VALUES(route_name), is_frame=VALUES(is_frame), is_cache=VALUES(is_cache), menu_type=VALUES(menu_type), visible=VALUES(visible), status=VALUES(status), perms=VALUES(perms), icon=VALUES(icon), update_by="system", update_time=NOW();
INSERT INTO sys_menu (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
VALUES (3321,'查看',3302,1,'',NULL,NULL,'',1,0,'F','0','0','system:contractAnomaly:query','','','2026-04-09 09:55:49','',NULL,'') ON DUPLICATE KEY UPDATE menu_name=VALUES(menu_name), parent_id=VALUES(parent_id), order_num=VALUES(order_num), path=VALUES(path), component=VALUES(component), query=VALUES(query), route_name=VALUES(route_name), is_frame=VALUES(is_frame), is_cache=VALUES(is_cache), menu_type=VALUES(menu_type), visible=VALUES(visible), status=VALUES(status), perms=VALUES(perms), icon=VALUES(icon), update_by="system", update_time=NOW();
INSERT INTO sys_menu (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
VALUES (3322,'生成',3302,2,'',NULL,NULL,'',1,0,'F','0','0','system:contractAnomaly:generate','','','2026-04-09 09:55:49','',NULL,'') ON DUPLICATE KEY UPDATE menu_name=VALUES(menu_name), parent_id=VALUES(parent_id), order_num=VALUES(order_num), path=VALUES(path), component=VALUES(component), query=VALUES(query), route_name=VALUES(route_name), is_frame=VALUES(is_frame), is_cache=VALUES(is_cache), menu_type=VALUES(menu_type), visible=VALUES(visible), status=VALUES(status), perms=VALUES(perms), icon=VALUES(icon), update_by="system", update_time=NOW();
INSERT INTO sys_menu (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
VALUES (3323,'提交进展',3302,3,'',NULL,NULL,'',1,0,'F','0','0','system:contractAnomaly:progress','','','2026-04-09 09:55:49','',NULL,'') ON DUPLICATE KEY UPDATE menu_name=VALUES(menu_name), parent_id=VALUES(parent_id), order_num=VALUES(order_num), path=VALUES(path), component=VALUES(component), query=VALUES(query), route_name=VALUES(route_name), is_frame=VALUES(is_frame), is_cache=VALUES(is_cache), menu_type=VALUES(menu_type), visible=VALUES(visible), status=VALUES(status), perms=VALUES(perms), icon=VALUES(icon), update_by="system", update_time=NOW();
INSERT INTO sys_menu (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
VALUES (3324,'领导批注',3302,4,'',NULL,NULL,'',1,0,'F','0','0','system:contractAnomaly:note','','','2026-04-09 09:55:49','',NULL,'') ON DUPLICATE KEY UPDATE menu_name=VALUES(menu_name), parent_id=VALUES(parent_id), order_num=VALUES(order_num), path=VALUES(path), component=VALUES(component), query=VALUES(query), route_name=VALUES(route_name), is_frame=VALUES(is_frame), is_cache=VALUES(is_cache), menu_type=VALUES(menu_type), visible=VALUES(visible), status=VALUES(status), perms=VALUES(perms), icon=VALUES(icon), update_by="system", update_time=NOW();
INSERT INTO sys_menu (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
VALUES (3326,'任务下发',3302,6,'',NULL,NULL,'',1,0,'F','0','0','system:contractAnomaly:dispatch','','','2026-04-09 09:55:49','',NULL,'') ON DUPLICATE KEY UPDATE menu_name=VALUES(menu_name), parent_id=VALUES(parent_id), order_num=VALUES(order_num), path=VALUES(path), component=VALUES(component), query=VALUES(query), route_name=VALUES(route_name), is_frame=VALUES(is_frame), is_cache=VALUES(is_cache), menu_type=VALUES(menu_type), visible=VALUES(visible), status=VALUES(status), perms=VALUES(perms), icon=VALUES(icon), update_by="system", update_time=NOW();
INSERT INTO sys_menu (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
VALUES (3400,'开票管理',0,6,'invoice',NULL,NULL,'',1,0,'M','0','0','','bill','','2026-04-09 09:48:47','',NULL,'') ON DUPLICATE KEY UPDATE menu_name=VALUES(menu_name), parent_id=VALUES(parent_id), order_num=VALUES(order_num), path=VALUES(path), component=VALUES(component), query=VALUES(query), route_name=VALUES(route_name), is_frame=VALUES(is_frame), is_cache=VALUES(is_cache), menu_type=VALUES(menu_type), visible=VALUES(visible), status=VALUES(status), perms=VALUES(perms), icon=VALUES(icon), update_by="system", update_time=NOW();
INSERT INTO sys_menu (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
VALUES (3401,'开票信息',3400,1,'list',NULL,NULL,'',1,0,'C','0','0','system:invoice:list','','','2026-04-09 09:55:49','',NULL,'') ON DUPLICATE KEY UPDATE menu_name=VALUES(menu_name), parent_id=VALUES(parent_id), order_num=VALUES(order_num), path=VALUES(path), component=VALUES(component), query=VALUES(query), route_name=VALUES(route_name), is_frame=VALUES(is_frame), is_cache=VALUES(is_cache), menu_type=VALUES(menu_type), visible=VALUES(visible), status=VALUES(status), perms=VALUES(perms), icon=VALUES(icon), update_by="system", update_time=NOW();
INSERT INTO sys_menu (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
VALUES (3402,'开票异常',3400,2,'anomaly',NULL,NULL,'',1,0,'C','0','0','system:invoiceAnomaly:list','','','2026-04-09 09:55:49','',NULL,'') ON DUPLICATE KEY UPDATE menu_name=VALUES(menu_name), parent_id=VALUES(parent_id), order_num=VALUES(order_num), path=VALUES(path), component=VALUES(component), query=VALUES(query), route_name=VALUES(route_name), is_frame=VALUES(is_frame), is_cache=VALUES(is_cache), menu_type=VALUES(menu_type), visible=VALUES(visible), status=VALUES(status), perms=VALUES(perms), icon=VALUES(icon), update_by="system", update_time=NOW();
INSERT INTO sys_menu (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
VALUES (3403,'开票变更',3400,3,'change',NULL,NULL,'',1,0,'C','0','0','system:invoiceChange:list','#','admin','2026-04-14 11:59:54','',NULL,'') ON DUPLICATE KEY UPDATE menu_name=VALUES(menu_name), parent_id=VALUES(parent_id), order_num=VALUES(order_num), path=VALUES(path), component=VALUES(component), query=VALUES(query), route_name=VALUES(route_name), is_frame=VALUES(is_frame), is_cache=VALUES(is_cache), menu_type=VALUES(menu_type), visible=VALUES(visible), status=VALUES(status), perms=VALUES(perms), icon=VALUES(icon), update_by="system", update_time=NOW();
INSERT INTO sys_menu (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
VALUES (3411,'查看',3401,1,'',NULL,NULL,'',1,0,'F','0','0','system:invoice:query','','','2026-04-09 09:55:49','',NULL,'') ON DUPLICATE KEY UPDATE menu_name=VALUES(menu_name), parent_id=VALUES(parent_id), order_num=VALUES(order_num), path=VALUES(path), component=VALUES(component), query=VALUES(query), route_name=VALUES(route_name), is_frame=VALUES(is_frame), is_cache=VALUES(is_cache), menu_type=VALUES(menu_type), visible=VALUES(visible), status=VALUES(status), perms=VALUES(perms), icon=VALUES(icon), update_by="system", update_time=NOW();
INSERT INTO sys_menu (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
VALUES (3412,'新增',3401,2,'',NULL,NULL,'',1,0,'F','0','0','system:invoice:add','','','2026-04-09 09:55:49','',NULL,'') ON DUPLICATE KEY UPDATE menu_name=VALUES(menu_name), parent_id=VALUES(parent_id), order_num=VALUES(order_num), path=VALUES(path), component=VALUES(component), query=VALUES(query), route_name=VALUES(route_name), is_frame=VALUES(is_frame), is_cache=VALUES(is_cache), menu_type=VALUES(menu_type), visible=VALUES(visible), status=VALUES(status), perms=VALUES(perms), icon=VALUES(icon), update_by="system", update_time=NOW();
INSERT INTO sys_menu (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
VALUES (3413,'修改',3401,3,'',NULL,NULL,'',1,0,'F','0','0','system:invoice:edit','','','2026-04-09 09:55:49','',NULL,'') ON DUPLICATE KEY UPDATE menu_name=VALUES(menu_name), parent_id=VALUES(parent_id), order_num=VALUES(order_num), path=VALUES(path), component=VALUES(component), query=VALUES(query), route_name=VALUES(route_name), is_frame=VALUES(is_frame), is_cache=VALUES(is_cache), menu_type=VALUES(menu_type), visible=VALUES(visible), status=VALUES(status), perms=VALUES(perms), icon=VALUES(icon), update_by="system", update_time=NOW();
INSERT INTO sys_menu (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
VALUES (3414,'删除',3401,4,'',NULL,NULL,'',1,0,'F','0','0','system:invoice:remove','','','2026-04-09 09:55:49','',NULL,'') ON DUPLICATE KEY UPDATE menu_name=VALUES(menu_name), parent_id=VALUES(parent_id), order_num=VALUES(order_num), path=VALUES(path), component=VALUES(component), query=VALUES(query), route_name=VALUES(route_name), is_frame=VALUES(is_frame), is_cache=VALUES(is_cache), menu_type=VALUES(menu_type), visible=VALUES(visible), status=VALUES(status), perms=VALUES(perms), icon=VALUES(icon), update_by="system", update_time=NOW();
INSERT INTO sys_menu (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
VALUES (3415,'导入',3401,5,'',NULL,NULL,'',1,0,'F','0','0','system:invoice:import','','','2026-04-09 09:55:49','',NULL,'') ON DUPLICATE KEY UPDATE menu_name=VALUES(menu_name), parent_id=VALUES(parent_id), order_num=VALUES(order_num), path=VALUES(path), component=VALUES(component), query=VALUES(query), route_name=VALUES(route_name), is_frame=VALUES(is_frame), is_cache=VALUES(is_cache), menu_type=VALUES(menu_type), visible=VALUES(visible), status=VALUES(status), perms=VALUES(perms), icon=VALUES(icon), update_by="system", update_time=NOW();
INSERT INTO sys_menu (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
VALUES (3416,'导出',3401,6,'',NULL,NULL,'',1,0,'F','0','0','system:invoice:export','','','2026-04-09 09:55:49','',NULL,'') ON DUPLICATE KEY UPDATE menu_name=VALUES(menu_name), parent_id=VALUES(parent_id), order_num=VALUES(order_num), path=VALUES(path), component=VALUES(component), query=VALUES(query), route_name=VALUES(route_name), is_frame=VALUES(is_frame), is_cache=VALUES(is_cache), menu_type=VALUES(menu_type), visible=VALUES(visible), status=VALUES(status), perms=VALUES(perms), icon=VALUES(icon), update_by="system", update_time=NOW();
INSERT INTO sys_menu (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
VALUES (3421,'查看',3402,1,'',NULL,NULL,'',1,0,'F','0','0','system:invoiceAnomaly:query','','','2026-04-09 09:55:49','',NULL,'') ON DUPLICATE KEY UPDATE menu_name=VALUES(menu_name), parent_id=VALUES(parent_id), order_num=VALUES(order_num), path=VALUES(path), component=VALUES(component), query=VALUES(query), route_name=VALUES(route_name), is_frame=VALUES(is_frame), is_cache=VALUES(is_cache), menu_type=VALUES(menu_type), visible=VALUES(visible), status=VALUES(status), perms=VALUES(perms), icon=VALUES(icon), update_by="system", update_time=NOW();
INSERT INTO sys_menu (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
VALUES (3422,'生成',3402,2,'',NULL,NULL,'',1,0,'F','0','0','system:invoiceAnomaly:generate','','','2026-04-09 09:55:49','',NULL,'') ON DUPLICATE KEY UPDATE menu_name=VALUES(menu_name), parent_id=VALUES(parent_id), order_num=VALUES(order_num), path=VALUES(path), component=VALUES(component), query=VALUES(query), route_name=VALUES(route_name), is_frame=VALUES(is_frame), is_cache=VALUES(is_cache), menu_type=VALUES(menu_type), visible=VALUES(visible), status=VALUES(status), perms=VALUES(perms), icon=VALUES(icon), update_by="system", update_time=NOW();
INSERT INTO sys_menu (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
VALUES (3423,'提交进展',3402,3,'',NULL,NULL,'',1,0,'F','0','0','system:invoiceAnomaly:progress','','','2026-04-09 09:55:49','',NULL,'') ON DUPLICATE KEY UPDATE menu_name=VALUES(menu_name), parent_id=VALUES(parent_id), order_num=VALUES(order_num), path=VALUES(path), component=VALUES(component), query=VALUES(query), route_name=VALUES(route_name), is_frame=VALUES(is_frame), is_cache=VALUES(is_cache), menu_type=VALUES(menu_type), visible=VALUES(visible), status=VALUES(status), perms=VALUES(perms), icon=VALUES(icon), update_by="system", update_time=NOW();
INSERT INTO sys_menu (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
VALUES (3424,'领导批注',3402,4,'',NULL,NULL,'',1,0,'F','0','0','system:invoiceAnomaly:note','','','2026-04-09 09:55:49','',NULL,'') ON DUPLICATE KEY UPDATE menu_name=VALUES(menu_name), parent_id=VALUES(parent_id), order_num=VALUES(order_num), path=VALUES(path), component=VALUES(component), query=VALUES(query), route_name=VALUES(route_name), is_frame=VALUES(is_frame), is_cache=VALUES(is_cache), menu_type=VALUES(menu_type), visible=VALUES(visible), status=VALUES(status), perms=VALUES(perms), icon=VALUES(icon), update_by="system", update_time=NOW();
INSERT INTO sys_menu (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
VALUES (3431,'查看',3403,1,'',NULL,NULL,'',1,0,'F','0','0','system:invoiceChange:query','#','admin','2026-04-14 11:59:54','',NULL,'') ON DUPLICATE KEY UPDATE menu_name=VALUES(menu_name), parent_id=VALUES(parent_id), order_num=VALUES(order_num), path=VALUES(path), component=VALUES(component), query=VALUES(query), route_name=VALUES(route_name), is_frame=VALUES(is_frame), is_cache=VALUES(is_cache), menu_type=VALUES(menu_type), visible=VALUES(visible), status=VALUES(status), perms=VALUES(perms), icon=VALUES(icon), update_by="system", update_time=NOW();
INSERT INTO sys_menu (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
VALUES (3432,'提交',3403,2,'',NULL,NULL,'',1,0,'F','0','0','system:invoiceChange:submit','#','admin','2026-04-14 11:59:54','',NULL,'') ON DUPLICATE KEY UPDATE menu_name=VALUES(menu_name), parent_id=VALUES(parent_id), order_num=VALUES(order_num), path=VALUES(path), component=VALUES(component), query=VALUES(query), route_name=VALUES(route_name), is_frame=VALUES(is_frame), is_cache=VALUES(is_cache), menu_type=VALUES(menu_type), visible=VALUES(visible), status=VALUES(status), perms=VALUES(perms), icon=VALUES(icon), update_by="system", update_time=NOW();
INSERT INTO sys_menu (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
VALUES (3433,'审批',3403,3,'',NULL,NULL,'',1,0,'F','0','0','system:invoiceChange:approve','#','admin','2026-04-14 11:59:54','',NULL,'') ON DUPLICATE KEY UPDATE menu_name=VALUES(menu_name), parent_id=VALUES(parent_id), order_num=VALUES(order_num), path=VALUES(path), component=VALUES(component), query=VALUES(query), route_name=VALUES(route_name), is_frame=VALUES(is_frame), is_cache=VALUES(is_cache), menu_type=VALUES(menu_type), visible=VALUES(visible), status=VALUES(status), perms=VALUES(perms), icon=VALUES(icon), update_by="system", update_time=NOW();
INSERT INTO sys_menu (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
VALUES (3434,'导入',3403,4,'',NULL,NULL,'',1,0,'F','0','0','system:invoiceChange:import','#','admin','2026-06-21 00:00:00','',NULL,'') ON DUPLICATE KEY UPDATE menu_name=VALUES(menu_name), parent_id=VALUES(parent_id), order_num=VALUES(order_num), path=VALUES(path), component=VALUES(component), query=VALUES(query), route_name=VALUES(route_name), is_frame=VALUES(is_frame), is_cache=VALUES(is_cache), menu_type=VALUES(menu_type), visible=VALUES(visible), status=VALUES(status), perms=VALUES(perms), icon=VALUES(icon), update_by="system", update_time=NOW();
INSERT INTO sys_menu (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
VALUES (3500,'回款管理',0,7,'payment',NULL,NULL,'',1,0,'M','0','0','','money','','2026-04-09 09:48:47','',NULL,'') ON DUPLICATE KEY UPDATE menu_name=VALUES(menu_name), parent_id=VALUES(parent_id), order_num=VALUES(order_num), path=VALUES(path), component=VALUES(component), query=VALUES(query), route_name=VALUES(route_name), is_frame=VALUES(is_frame), is_cache=VALUES(is_cache), menu_type=VALUES(menu_type), visible=VALUES(visible), status=VALUES(status), perms=VALUES(perms), icon=VALUES(icon), update_by="system", update_time=NOW();
INSERT INTO sys_menu (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
VALUES (3501,'回款信息',3500,1,'list',NULL,NULL,'',1,0,'C','0','0','system:payment:list','','','2026-04-09 09:55:49','',NULL,'') ON DUPLICATE KEY UPDATE menu_name=VALUES(menu_name), parent_id=VALUES(parent_id), order_num=VALUES(order_num), path=VALUES(path), component=VALUES(component), query=VALUES(query), route_name=VALUES(route_name), is_frame=VALUES(is_frame), is_cache=VALUES(is_cache), menu_type=VALUES(menu_type), visible=VALUES(visible), status=VALUES(status), perms=VALUES(perms), icon=VALUES(icon), update_by="system", update_time=NOW();
INSERT INTO sys_menu (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
VALUES (3502,'回款异常',3500,2,'anomaly',NULL,NULL,'',1,0,'C','0','0','system:paymentAnomaly:list','','','2026-04-09 09:55:49','',NULL,'') ON DUPLICATE KEY UPDATE menu_name=VALUES(menu_name), parent_id=VALUES(parent_id), order_num=VALUES(order_num), path=VALUES(path), component=VALUES(component), query=VALUES(query), route_name=VALUES(route_name), is_frame=VALUES(is_frame), is_cache=VALUES(is_cache), menu_type=VALUES(menu_type), visible=VALUES(visible), status=VALUES(status), perms=VALUES(perms), icon=VALUES(icon), update_by="system", update_time=NOW();
INSERT INTO sys_menu (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
VALUES (3503,'回款变更',3500,3,'change',NULL,NULL,'',1,0,'C','0','0','system:paymentChange:list','#','admin','2026-04-14 11:59:54','',NULL,'') ON DUPLICATE KEY UPDATE menu_name=VALUES(menu_name), parent_id=VALUES(parent_id), order_num=VALUES(order_num), path=VALUES(path), component=VALUES(component), query=VALUES(query), route_name=VALUES(route_name), is_frame=VALUES(is_frame), is_cache=VALUES(is_cache), menu_type=VALUES(menu_type), visible=VALUES(visible), status=VALUES(status), perms=VALUES(perms), icon=VALUES(icon), update_by="system", update_time=NOW();
INSERT INTO sys_menu (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
VALUES (3511,'查看',3501,1,'',NULL,NULL,'',1,0,'F','0','0','system:payment:query','','','2026-04-09 09:55:49','',NULL,'') ON DUPLICATE KEY UPDATE menu_name=VALUES(menu_name), parent_id=VALUES(parent_id), order_num=VALUES(order_num), path=VALUES(path), component=VALUES(component), query=VALUES(query), route_name=VALUES(route_name), is_frame=VALUES(is_frame), is_cache=VALUES(is_cache), menu_type=VALUES(menu_type), visible=VALUES(visible), status=VALUES(status), perms=VALUES(perms), icon=VALUES(icon), update_by="system", update_time=NOW();
INSERT INTO sys_menu (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
VALUES (3512,'新增',3501,2,'',NULL,NULL,'',1,0,'F','0','0','system:payment:add','','','2026-04-09 09:55:49','',NULL,'') ON DUPLICATE KEY UPDATE menu_name=VALUES(menu_name), parent_id=VALUES(parent_id), order_num=VALUES(order_num), path=VALUES(path), component=VALUES(component), query=VALUES(query), route_name=VALUES(route_name), is_frame=VALUES(is_frame), is_cache=VALUES(is_cache), menu_type=VALUES(menu_type), visible=VALUES(visible), status=VALUES(status), perms=VALUES(perms), icon=VALUES(icon), update_by="system", update_time=NOW();
INSERT INTO sys_menu (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
VALUES (3513,'修改',3501,3,'',NULL,NULL,'',1,0,'F','0','0','system:payment:edit','','','2026-04-09 09:55:49','',NULL,'') ON DUPLICATE KEY UPDATE menu_name=VALUES(menu_name), parent_id=VALUES(parent_id), order_num=VALUES(order_num), path=VALUES(path), component=VALUES(component), query=VALUES(query), route_name=VALUES(route_name), is_frame=VALUES(is_frame), is_cache=VALUES(is_cache), menu_type=VALUES(menu_type), visible=VALUES(visible), status=VALUES(status), perms=VALUES(perms), icon=VALUES(icon), update_by="system", update_time=NOW();
INSERT INTO sys_menu (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
VALUES (3514,'删除',3501,4,'',NULL,NULL,'',1,0,'F','0','0','system:payment:remove','','','2026-04-09 09:55:49','',NULL,'') ON DUPLICATE KEY UPDATE menu_name=VALUES(menu_name), parent_id=VALUES(parent_id), order_num=VALUES(order_num), path=VALUES(path), component=VALUES(component), query=VALUES(query), route_name=VALUES(route_name), is_frame=VALUES(is_frame), is_cache=VALUES(is_cache), menu_type=VALUES(menu_type), visible=VALUES(visible), status=VALUES(status), perms=VALUES(perms), icon=VALUES(icon), update_by="system", update_time=NOW();
INSERT INTO sys_menu (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
VALUES (3515,'导入',3501,5,'',NULL,NULL,'',1,0,'F','0','0','system:payment:import','','','2026-04-09 09:55:49','',NULL,'') ON DUPLICATE KEY UPDATE menu_name=VALUES(menu_name), parent_id=VALUES(parent_id), order_num=VALUES(order_num), path=VALUES(path), component=VALUES(component), query=VALUES(query), route_name=VALUES(route_name), is_frame=VALUES(is_frame), is_cache=VALUES(is_cache), menu_type=VALUES(menu_type), visible=VALUES(visible), status=VALUES(status), perms=VALUES(perms), icon=VALUES(icon), update_by="system", update_time=NOW();
INSERT INTO sys_menu (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
VALUES (3516,'导出',3501,6,'',NULL,NULL,'',1,0,'F','0','0','system:payment:export','','','2026-04-09 09:55:49','',NULL,'') ON DUPLICATE KEY UPDATE menu_name=VALUES(menu_name), parent_id=VALUES(parent_id), order_num=VALUES(order_num), path=VALUES(path), component=VALUES(component), query=VALUES(query), route_name=VALUES(route_name), is_frame=VALUES(is_frame), is_cache=VALUES(is_cache), menu_type=VALUES(menu_type), visible=VALUES(visible), status=VALUES(status), perms=VALUES(perms), icon=VALUES(icon), update_by="system", update_time=NOW();
INSERT INTO sys_menu (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
VALUES (3521,'查看',3502,1,'',NULL,NULL,'',1,0,'F','0','0','system:paymentAnomaly:query','','','2026-04-09 09:55:49','',NULL,'') ON DUPLICATE KEY UPDATE menu_name=VALUES(menu_name), parent_id=VALUES(parent_id), order_num=VALUES(order_num), path=VALUES(path), component=VALUES(component), query=VALUES(query), route_name=VALUES(route_name), is_frame=VALUES(is_frame), is_cache=VALUES(is_cache), menu_type=VALUES(menu_type), visible=VALUES(visible), status=VALUES(status), perms=VALUES(perms), icon=VALUES(icon), update_by="system", update_time=NOW();
INSERT INTO sys_menu (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
VALUES (3522,'生成',3502,2,'',NULL,NULL,'',1,0,'F','0','0','system:paymentAnomaly:generate','','','2026-04-09 09:55:49','',NULL,'') ON DUPLICATE KEY UPDATE menu_name=VALUES(menu_name), parent_id=VALUES(parent_id), order_num=VALUES(order_num), path=VALUES(path), component=VALUES(component), query=VALUES(query), route_name=VALUES(route_name), is_frame=VALUES(is_frame), is_cache=VALUES(is_cache), menu_type=VALUES(menu_type), visible=VALUES(visible), status=VALUES(status), perms=VALUES(perms), icon=VALUES(icon), update_by="system", update_time=NOW();
INSERT INTO sys_menu (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
VALUES (3523,'提交进展',3502,3,'',NULL,NULL,'',1,0,'F','0','0','system:paymentAnomaly:progress','','','2026-04-09 09:55:49','',NULL,'') ON DUPLICATE KEY UPDATE menu_name=VALUES(menu_name), parent_id=VALUES(parent_id), order_num=VALUES(order_num), path=VALUES(path), component=VALUES(component), query=VALUES(query), route_name=VALUES(route_name), is_frame=VALUES(is_frame), is_cache=VALUES(is_cache), menu_type=VALUES(menu_type), visible=VALUES(visible), status=VALUES(status), perms=VALUES(perms), icon=VALUES(icon), update_by="system", update_time=NOW();
INSERT INTO sys_menu (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
VALUES (3524,'领导批注',3502,4,'',NULL,NULL,'',1,0,'F','0','0','system:paymentAnomaly:note','','','2026-04-09 09:55:49','',NULL,'') ON DUPLICATE KEY UPDATE menu_name=VALUES(menu_name), parent_id=VALUES(parent_id), order_num=VALUES(order_num), path=VALUES(path), component=VALUES(component), query=VALUES(query), route_name=VALUES(route_name), is_frame=VALUES(is_frame), is_cache=VALUES(is_cache), menu_type=VALUES(menu_type), visible=VALUES(visible), status=VALUES(status), perms=VALUES(perms), icon=VALUES(icon), update_by="system", update_time=NOW();
INSERT INTO sys_menu (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
VALUES (3531,'查看',3503,1,'',NULL,NULL,'',1,0,'F','0','0','system:paymentChange:query','#','admin','2026-04-14 11:59:54','',NULL,'') ON DUPLICATE KEY UPDATE menu_name=VALUES(menu_name), parent_id=VALUES(parent_id), order_num=VALUES(order_num), path=VALUES(path), component=VALUES(component), query=VALUES(query), route_name=VALUES(route_name), is_frame=VALUES(is_frame), is_cache=VALUES(is_cache), menu_type=VALUES(menu_type), visible=VALUES(visible), status=VALUES(status), perms=VALUES(perms), icon=VALUES(icon), update_by="system", update_time=NOW();
INSERT INTO sys_menu (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
VALUES (3532,'提交',3503,2,'',NULL,NULL,'',1,0,'F','0','0','system:paymentChange:submit','#','admin','2026-04-14 11:59:54','',NULL,'') ON DUPLICATE KEY UPDATE menu_name=VALUES(menu_name), parent_id=VALUES(parent_id), order_num=VALUES(order_num), path=VALUES(path), component=VALUES(component), query=VALUES(query), route_name=VALUES(route_name), is_frame=VALUES(is_frame), is_cache=VALUES(is_cache), menu_type=VALUES(menu_type), visible=VALUES(visible), status=VALUES(status), perms=VALUES(perms), icon=VALUES(icon), update_by="system", update_time=NOW();
INSERT INTO sys_menu (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
VALUES (3533,'审批',3503,3,'',NULL,NULL,'',1,0,'F','0','0','system:paymentChange:approve','#','admin','2026-04-14 11:59:54','',NULL,'') ON DUPLICATE KEY UPDATE menu_name=VALUES(menu_name), parent_id=VALUES(parent_id), order_num=VALUES(order_num), path=VALUES(path), component=VALUES(component), query=VALUES(query), route_name=VALUES(route_name), is_frame=VALUES(is_frame), is_cache=VALUES(is_cache), menu_type=VALUES(menu_type), visible=VALUES(visible), status=VALUES(status), perms=VALUES(perms), icon=VALUES(icon), update_by="system", update_time=NOW();
INSERT INTO sys_menu (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
VALUES (3534,'导入',3503,4,'',NULL,NULL,'',1,0,'F','0','0','system:paymentChange:import','#','admin','2026-06-21 00:00:00','',NULL,'') ON DUPLICATE KEY UPDATE menu_name=VALUES(menu_name), parent_id=VALUES(parent_id), order_num=VALUES(order_num), path=VALUES(path), component=VALUES(component), query=VALUES(query), route_name=VALUES(route_name), is_frame=VALUES(is_frame), is_cache=VALUES(is_cache), menu_type=VALUES(menu_type), visible=VALUES(visible), status=VALUES(status), perms=VALUES(perms), icon=VALUES(icon), update_by="system", update_time=NOW();
INSERT INTO sys_menu (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
VALUES (3600,'补丁推送',0,8,'patch',NULL,NULL,'',1,0,'M','0','0','','build','','2026-04-09 09:48:47','',NULL,'') ON DUPLICATE KEY UPDATE menu_name=VALUES(menu_name), parent_id=VALUES(parent_id), order_num=VALUES(order_num), path=VALUES(path), component=VALUES(component), query=VALUES(query), route_name=VALUES(route_name), is_frame=VALUES(is_frame), is_cache=VALUES(is_cache), menu_type=VALUES(menu_type), visible=VALUES(visible), status=VALUES(status), perms=VALUES(perms), icon=VALUES(icon), update_by="system", update_time=NOW();
INSERT INTO sys_menu (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
VALUES (3601,'补丁信息',3600,1,'list',NULL,NULL,'',1,0,'C','0','0','system:patch:list','','','2026-04-09 09:56:22','',NULL,'') ON DUPLICATE KEY UPDATE menu_name=VALUES(menu_name), parent_id=VALUES(parent_id), order_num=VALUES(order_num), path=VALUES(path), component=VALUES(component), query=VALUES(query), route_name=VALUES(route_name), is_frame=VALUES(is_frame), is_cache=VALUES(is_cache), menu_type=VALUES(menu_type), visible=VALUES(visible), status=VALUES(status), perms=VALUES(perms), icon=VALUES(icon), update_by="system", update_time=NOW();
INSERT INTO sys_menu (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
VALUES (3602,'补丁异常',3600,2,'anomaly',NULL,NULL,'',1,0,'C','0','0','system:patchAnomaly:list','','','2026-04-09 09:56:22','',NULL,'') ON DUPLICATE KEY UPDATE menu_name=VALUES(menu_name), parent_id=VALUES(parent_id), order_num=VALUES(order_num), path=VALUES(path), component=VALUES(component), query=VALUES(query), route_name=VALUES(route_name), is_frame=VALUES(is_frame), is_cache=VALUES(is_cache), menu_type=VALUES(menu_type), visible=VALUES(visible), status=VALUES(status), perms=VALUES(perms), icon=VALUES(icon), update_by="system", update_time=NOW();
INSERT INTO sys_menu (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
VALUES (3611,'查看',3601,1,'',NULL,NULL,'',1,0,'F','0','0','system:patch:query','','','2026-04-09 09:56:22','',NULL,'') ON DUPLICATE KEY UPDATE menu_name=VALUES(menu_name), parent_id=VALUES(parent_id), order_num=VALUES(order_num), path=VALUES(path), component=VALUES(component), query=VALUES(query), route_name=VALUES(route_name), is_frame=VALUES(is_frame), is_cache=VALUES(is_cache), menu_type=VALUES(menu_type), visible=VALUES(visible), status=VALUES(status), perms=VALUES(perms), icon=VALUES(icon), update_by="system", update_time=NOW();
INSERT INTO sys_menu (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
VALUES (3612,'新增',3601,2,'',NULL,NULL,'',1,0,'F','0','0','system:patch:add','','','2026-04-09 09:56:22','',NULL,'') ON DUPLICATE KEY UPDATE menu_name=VALUES(menu_name), parent_id=VALUES(parent_id), order_num=VALUES(order_num), path=VALUES(path), component=VALUES(component), query=VALUES(query), route_name=VALUES(route_name), is_frame=VALUES(is_frame), is_cache=VALUES(is_cache), menu_type=VALUES(menu_type), visible=VALUES(visible), status=VALUES(status), perms=VALUES(perms), icon=VALUES(icon), update_by="system", update_time=NOW();
INSERT INTO sys_menu (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
VALUES (3613,'修改',3601,3,'',NULL,NULL,'',1,0,'F','0','0','system:patch:edit','','','2026-04-09 09:56:22','',NULL,'') ON DUPLICATE KEY UPDATE menu_name=VALUES(menu_name), parent_id=VALUES(parent_id), order_num=VALUES(order_num), path=VALUES(path), component=VALUES(component), query=VALUES(query), route_name=VALUES(route_name), is_frame=VALUES(is_frame), is_cache=VALUES(is_cache), menu_type=VALUES(menu_type), visible=VALUES(visible), status=VALUES(status), perms=VALUES(perms), icon=VALUES(icon), update_by="system", update_time=NOW();
INSERT INTO sys_menu (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
VALUES (3614,'删除',3601,4,'',NULL,NULL,'',1,0,'F','0','0','system:patch:remove','','','2026-04-09 09:56:22','',NULL,'') ON DUPLICATE KEY UPDATE menu_name=VALUES(menu_name), parent_id=VALUES(parent_id), order_num=VALUES(order_num), path=VALUES(path), component=VALUES(component), query=VALUES(query), route_name=VALUES(route_name), is_frame=VALUES(is_frame), is_cache=VALUES(is_cache), menu_type=VALUES(menu_type), visible=VALUES(visible), status=VALUES(status), perms=VALUES(perms), icon=VALUES(icon), update_by="system", update_time=NOW();
INSERT INTO sys_menu (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
VALUES (3615,'导入',3601,5,'',NULL,NULL,'',1,0,'F','0','0','system:patch:import','','','2026-04-09 09:56:22','',NULL,'') ON DUPLICATE KEY UPDATE menu_name=VALUES(menu_name), parent_id=VALUES(parent_id), order_num=VALUES(order_num), path=VALUES(path), component=VALUES(component), query=VALUES(query), route_name=VALUES(route_name), is_frame=VALUES(is_frame), is_cache=VALUES(is_cache), menu_type=VALUES(menu_type), visible=VALUES(visible), status=VALUES(status), perms=VALUES(perms), icon=VALUES(icon), update_by="system", update_time=NOW();
INSERT INTO sys_menu (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
VALUES (3616,'导出',3601,6,'',NULL,NULL,'',1,0,'F','0','0','system:patch:export','','','2026-04-09 09:56:22','',NULL,'') ON DUPLICATE KEY UPDATE menu_name=VALUES(menu_name), parent_id=VALUES(parent_id), order_num=VALUES(order_num), path=VALUES(path), component=VALUES(component), query=VALUES(query), route_name=VALUES(route_name), is_frame=VALUES(is_frame), is_cache=VALUES(is_cache), menu_type=VALUES(menu_type), visible=VALUES(visible), status=VALUES(status), perms=VALUES(perms), icon=VALUES(icon), update_by="system", update_time=NOW();
INSERT INTO sys_menu (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
VALUES (3621,'查看',3602,1,'',NULL,NULL,'',1,0,'F','0','0','system:patchAnomaly:query','','','2026-04-09 09:56:22','',NULL,'') ON DUPLICATE KEY UPDATE menu_name=VALUES(menu_name), parent_id=VALUES(parent_id), order_num=VALUES(order_num), path=VALUES(path), component=VALUES(component), query=VALUES(query), route_name=VALUES(route_name), is_frame=VALUES(is_frame), is_cache=VALUES(is_cache), menu_type=VALUES(menu_type), visible=VALUES(visible), status=VALUES(status), perms=VALUES(perms), icon=VALUES(icon), update_by="system", update_time=NOW();
INSERT INTO sys_menu (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
VALUES (3622,'生成',3602,2,'',NULL,NULL,'',1,0,'F','0','0','system:patchAnomaly:generate','','','2026-04-09 09:56:22','',NULL,'') ON DUPLICATE KEY UPDATE menu_name=VALUES(menu_name), parent_id=VALUES(parent_id), order_num=VALUES(order_num), path=VALUES(path), component=VALUES(component), query=VALUES(query), route_name=VALUES(route_name), is_frame=VALUES(is_frame), is_cache=VALUES(is_cache), menu_type=VALUES(menu_type), visible=VALUES(visible), status=VALUES(status), perms=VALUES(perms), icon=VALUES(icon), update_by="system", update_time=NOW();
INSERT INTO sys_menu (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
VALUES (3623,'提交进展',3602,3,'',NULL,NULL,'',1,0,'F','0','0','system:patchAnomaly:progress','','','2026-04-09 09:56:22','',NULL,'') ON DUPLICATE KEY UPDATE menu_name=VALUES(menu_name), parent_id=VALUES(parent_id), order_num=VALUES(order_num), path=VALUES(path), component=VALUES(component), query=VALUES(query), route_name=VALUES(route_name), is_frame=VALUES(is_frame), is_cache=VALUES(is_cache), menu_type=VALUES(menu_type), visible=VALUES(visible), status=VALUES(status), perms=VALUES(perms), icon=VALUES(icon), update_by="system", update_time=NOW();
INSERT INTO sys_menu (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
VALUES (3624,'领导批注',3602,4,'',NULL,NULL,'',1,0,'F','0','0','system:patchAnomaly:note','','','2026-04-09 09:56:22','',NULL,'') ON DUPLICATE KEY UPDATE menu_name=VALUES(menu_name), parent_id=VALUES(parent_id), order_num=VALUES(order_num), path=VALUES(path), component=VALUES(component), query=VALUES(query), route_name=VALUES(route_name), is_frame=VALUES(is_frame), is_cache=VALUES(is_cache), menu_type=VALUES(menu_type), visible=VALUES(visible), status=VALUES(status), perms=VALUES(perms), icon=VALUES(icon), update_by="system", update_time=NOW();
INSERT INTO sys_menu (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
VALUES (3700,'客户关怀',0,9,'care',NULL,NULL,'',1,0,'M','0','0','','peoples','','2026-04-09 09:48:47','',NULL,'') ON DUPLICATE KEY UPDATE menu_name=VALUES(menu_name), parent_id=VALUES(parent_id), order_num=VALUES(order_num), path=VALUES(path), component=VALUES(component), query=VALUES(query), route_name=VALUES(route_name), is_frame=VALUES(is_frame), is_cache=VALUES(is_cache), menu_type=VALUES(menu_type), visible=VALUES(visible), status=VALUES(status), perms=VALUES(perms), icon=VALUES(icon), update_by="system", update_time=NOW();
INSERT INTO sys_menu (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
VALUES (3701,'客户回访',3700,1,'visit',NULL,NULL,'',1,0,'C','0','0','system:visit:list','','','2026-04-09 09:56:22','',NULL,'') ON DUPLICATE KEY UPDATE menu_name=VALUES(menu_name), parent_id=VALUES(parent_id), order_num=VALUES(order_num), path=VALUES(path), component=VALUES(component), query=VALUES(query), route_name=VALUES(route_name), is_frame=VALUES(is_frame), is_cache=VALUES(is_cache), menu_type=VALUES(menu_type), visible=VALUES(visible), status=VALUES(status), perms=VALUES(perms), icon=VALUES(icon), update_by="system", update_time=NOW();
INSERT INTO sys_menu (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
VALUES (3702,'走访巡检',3700,2,'inspection',NULL,NULL,'',1,0,'C','0','0','system:inspection:list','','','2026-04-09 09:56:22','',NULL,'') ON DUPLICATE KEY UPDATE menu_name=VALUES(menu_name), parent_id=VALUES(parent_id), order_num=VALUES(order_num), path=VALUES(path), component=VALUES(component), query=VALUES(query), route_name=VALUES(route_name), is_frame=VALUES(is_frame), is_cache=VALUES(is_cache), menu_type=VALUES(menu_type), visible=VALUES(visible), status=VALUES(status), perms=VALUES(perms), icon=VALUES(icon), update_by="system", update_time=NOW();
INSERT INTO sys_menu (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
VALUES (3703,'其他服务',3700,3,'service',NULL,NULL,'',1,0,'C','0','0','system:service:list','','','2026-04-09 09:56:22','',NULL,'') ON DUPLICATE KEY UPDATE menu_name=VALUES(menu_name), parent_id=VALUES(parent_id), order_num=VALUES(order_num), path=VALUES(path), component=VALUES(component), query=VALUES(query), route_name=VALUES(route_name), is_frame=VALUES(is_frame), is_cache=VALUES(is_cache), menu_type=VALUES(menu_type), visible=VALUES(visible), status=VALUES(status), perms=VALUES(perms), icon=VALUES(icon), update_by="system", update_time=NOW();
INSERT INTO sys_menu (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
VALUES (3704,'客户关怀异常',3700,4,'anomaly',NULL,NULL,'',1,0,'C','0','0','system:customerServiceAnomaly:list','','','2026-04-09 09:56:22','',NULL,'') ON DUPLICATE KEY UPDATE menu_name=VALUES(menu_name), parent_id=VALUES(parent_id), order_num=VALUES(order_num), path=VALUES(path), component=VALUES(component), query=VALUES(query), route_name=VALUES(route_name), is_frame=VALUES(is_frame), is_cache=VALUES(is_cache), menu_type=VALUES(menu_type), visible=VALUES(visible), status=VALUES(status), perms=VALUES(perms), icon=VALUES(icon), update_by="system", update_time=NOW();
INSERT INTO sys_menu (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
VALUES (3705,'客户服务总览',3700,5,'service',NULL,NULL,'',1,0,'C','0','0','system:customerService:list','#','admin','2026-04-14 12:03:29','',NULL,'') ON DUPLICATE KEY UPDATE menu_name=VALUES(menu_name), parent_id=VALUES(parent_id), order_num=VALUES(order_num), path=VALUES(path), component=VALUES(component), query=VALUES(query), route_name=VALUES(route_name), is_frame=VALUES(is_frame), is_cache=VALUES(is_cache), menu_type=VALUES(menu_type), visible=VALUES(visible), status=VALUES(status), perms=VALUES(perms), icon=VALUES(icon), update_by="system", update_time=NOW();
INSERT INTO sys_menu (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
VALUES (3706,'客户服务情况',3700,6,'done',NULL,NULL,'',1,0,'C','0','0','system:customerServiceDone:list','#','admin','2026-04-14 12:03:29','',NULL,'') ON DUPLICATE KEY UPDATE menu_name=VALUES(menu_name), parent_id=VALUES(parent_id), order_num=VALUES(order_num), path=VALUES(path), component=VALUES(component), query=VALUES(query), route_name=VALUES(route_name), is_frame=VALUES(is_frame), is_cache=VALUES(is_cache), menu_type=VALUES(menu_type), visible=VALUES(visible), status=VALUES(status), perms=VALUES(perms), icon=VALUES(icon), update_by="system", update_time=NOW();
INSERT INTO sys_menu (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
VALUES (3711,'查看',3701,1,'',NULL,NULL,'',1,0,'F','0','0','system:visit:query','','','2026-04-09 09:56:22','',NULL,'') ON DUPLICATE KEY UPDATE menu_name=VALUES(menu_name), parent_id=VALUES(parent_id), order_num=VALUES(order_num), path=VALUES(path), component=VALUES(component), query=VALUES(query), route_name=VALUES(route_name), is_frame=VALUES(is_frame), is_cache=VALUES(is_cache), menu_type=VALUES(menu_type), visible=VALUES(visible), status=VALUES(status), perms=VALUES(perms), icon=VALUES(icon), update_by="system", update_time=NOW();
INSERT INTO sys_menu (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
VALUES (3712,'新增',3701,2,'',NULL,NULL,'',1,0,'F','0','0','system:visit:add','','','2026-04-09 09:56:22','',NULL,'') ON DUPLICATE KEY UPDATE menu_name=VALUES(menu_name), parent_id=VALUES(parent_id), order_num=VALUES(order_num), path=VALUES(path), component=VALUES(component), query=VALUES(query), route_name=VALUES(route_name), is_frame=VALUES(is_frame), is_cache=VALUES(is_cache), menu_type=VALUES(menu_type), visible=VALUES(visible), status=VALUES(status), perms=VALUES(perms), icon=VALUES(icon), update_by="system", update_time=NOW();
INSERT INTO sys_menu (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
VALUES (3713,'修改',3701,3,'',NULL,NULL,'',1,0,'F','0','0','system:visit:edit','','','2026-04-09 09:56:22','',NULL,'') ON DUPLICATE KEY UPDATE menu_name=VALUES(menu_name), parent_id=VALUES(parent_id), order_num=VALUES(order_num), path=VALUES(path), component=VALUES(component), query=VALUES(query), route_name=VALUES(route_name), is_frame=VALUES(is_frame), is_cache=VALUES(is_cache), menu_type=VALUES(menu_type), visible=VALUES(visible), status=VALUES(status), perms=VALUES(perms), icon=VALUES(icon), update_by="system", update_time=NOW();
INSERT INTO sys_menu (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
VALUES (3714,'删除',3701,4,'',NULL,NULL,'',1,0,'F','0','0','system:visit:remove','','','2026-04-09 09:56:22','',NULL,'') ON DUPLICATE KEY UPDATE menu_name=VALUES(menu_name), parent_id=VALUES(parent_id), order_num=VALUES(order_num), path=VALUES(path), component=VALUES(component), query=VALUES(query), route_name=VALUES(route_name), is_frame=VALUES(is_frame), is_cache=VALUES(is_cache), menu_type=VALUES(menu_type), visible=VALUES(visible), status=VALUES(status), perms=VALUES(perms), icon=VALUES(icon), update_by="system", update_time=NOW();
INSERT INTO sys_menu (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
VALUES (3715,'导入',3701,5,'',NULL,NULL,'',1,0,'F','0','0','system:visit:import','','','2026-04-09 09:56:22','',NULL,'') ON DUPLICATE KEY UPDATE menu_name=VALUES(menu_name), parent_id=VALUES(parent_id), order_num=VALUES(order_num), path=VALUES(path), component=VALUES(component), query=VALUES(query), route_name=VALUES(route_name), is_frame=VALUES(is_frame), is_cache=VALUES(is_cache), menu_type=VALUES(menu_type), visible=VALUES(visible), status=VALUES(status), perms=VALUES(perms), icon=VALUES(icon), update_by="system", update_time=NOW();
INSERT INTO sys_menu (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
VALUES (3716,'导出',3701,6,'',NULL,NULL,'',1,0,'F','0','0','system:visit:export','','','2026-04-09 09:56:22','',NULL,'') ON DUPLICATE KEY UPDATE menu_name=VALUES(menu_name), parent_id=VALUES(parent_id), order_num=VALUES(order_num), path=VALUES(path), component=VALUES(component), query=VALUES(query), route_name=VALUES(route_name), is_frame=VALUES(is_frame), is_cache=VALUES(is_cache), menu_type=VALUES(menu_type), visible=VALUES(visible), status=VALUES(status), perms=VALUES(perms), icon=VALUES(icon), update_by="system", update_time=NOW();
INSERT INTO sys_menu (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
VALUES (3721,'查看',3702,1,'',NULL,NULL,'',1,0,'F','0','0','system:inspection:query','','','2026-04-09 09:56:22','',NULL,'') ON DUPLICATE KEY UPDATE menu_name=VALUES(menu_name), parent_id=VALUES(parent_id), order_num=VALUES(order_num), path=VALUES(path), component=VALUES(component), query=VALUES(query), route_name=VALUES(route_name), is_frame=VALUES(is_frame), is_cache=VALUES(is_cache), menu_type=VALUES(menu_type), visible=VALUES(visible), status=VALUES(status), perms=VALUES(perms), icon=VALUES(icon), update_by="system", update_time=NOW();
INSERT INTO sys_menu (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
VALUES (3722,'新增',3702,2,'',NULL,NULL,'',1,0,'F','0','0','system:inspection:add','','','2026-04-09 09:56:22','',NULL,'') ON DUPLICATE KEY UPDATE menu_name=VALUES(menu_name), parent_id=VALUES(parent_id), order_num=VALUES(order_num), path=VALUES(path), component=VALUES(component), query=VALUES(query), route_name=VALUES(route_name), is_frame=VALUES(is_frame), is_cache=VALUES(is_cache), menu_type=VALUES(menu_type), visible=VALUES(visible), status=VALUES(status), perms=VALUES(perms), icon=VALUES(icon), update_by="system", update_time=NOW();
INSERT INTO sys_menu (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
VALUES (3723,'修改',3702,3,'',NULL,NULL,'',1,0,'F','0','0','system:inspection:edit','','','2026-04-09 09:56:22','',NULL,'') ON DUPLICATE KEY UPDATE menu_name=VALUES(menu_name), parent_id=VALUES(parent_id), order_num=VALUES(order_num), path=VALUES(path), component=VALUES(component), query=VALUES(query), route_name=VALUES(route_name), is_frame=VALUES(is_frame), is_cache=VALUES(is_cache), menu_type=VALUES(menu_type), visible=VALUES(visible), status=VALUES(status), perms=VALUES(perms), icon=VALUES(icon), update_by="system", update_time=NOW();
INSERT INTO sys_menu (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
VALUES (3724,'删除',3702,4,'',NULL,NULL,'',1,0,'F','0','0','system:inspection:remove','','','2026-04-09 09:56:22','',NULL,'') ON DUPLICATE KEY UPDATE menu_name=VALUES(menu_name), parent_id=VALUES(parent_id), order_num=VALUES(order_num), path=VALUES(path), component=VALUES(component), query=VALUES(query), route_name=VALUES(route_name), is_frame=VALUES(is_frame), is_cache=VALUES(is_cache), menu_type=VALUES(menu_type), visible=VALUES(visible), status=VALUES(status), perms=VALUES(perms), icon=VALUES(icon), update_by="system", update_time=NOW();
INSERT INTO sys_menu (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
VALUES (3725,'导入',3702,5,'',NULL,NULL,'',1,0,'F','0','0','system:inspection:import','','','2026-04-09 09:56:22','',NULL,'') ON DUPLICATE KEY UPDATE menu_name=VALUES(menu_name), parent_id=VALUES(parent_id), order_num=VALUES(order_num), path=VALUES(path), component=VALUES(component), query=VALUES(query), route_name=VALUES(route_name), is_frame=VALUES(is_frame), is_cache=VALUES(is_cache), menu_type=VALUES(menu_type), visible=VALUES(visible), status=VALUES(status), perms=VALUES(perms), icon=VALUES(icon), update_by="system", update_time=NOW();
INSERT INTO sys_menu (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
VALUES (3726,'导出',3702,6,'',NULL,NULL,'',1,0,'F','0','0','system:inspection:export','','','2026-04-09 09:56:22','',NULL,'') ON DUPLICATE KEY UPDATE menu_name=VALUES(menu_name), parent_id=VALUES(parent_id), order_num=VALUES(order_num), path=VALUES(path), component=VALUES(component), query=VALUES(query), route_name=VALUES(route_name), is_frame=VALUES(is_frame), is_cache=VALUES(is_cache), menu_type=VALUES(menu_type), visible=VALUES(visible), status=VALUES(status), perms=VALUES(perms), icon=VALUES(icon), update_by="system", update_time=NOW();
INSERT INTO sys_menu (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
VALUES (3731,'查看',3703,1,'',NULL,NULL,'',1,0,'F','0','0','system:service:query','','','2026-04-09 09:56:22','',NULL,'') ON DUPLICATE KEY UPDATE menu_name=VALUES(menu_name), parent_id=VALUES(parent_id), order_num=VALUES(order_num), path=VALUES(path), component=VALUES(component), query=VALUES(query), route_name=VALUES(route_name), is_frame=VALUES(is_frame), is_cache=VALUES(is_cache), menu_type=VALUES(menu_type), visible=VALUES(visible), status=VALUES(status), perms=VALUES(perms), icon=VALUES(icon), update_by="system", update_time=NOW();
INSERT INTO sys_menu (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
VALUES (3732,'新增',3703,2,'',NULL,NULL,'',1,0,'F','0','0','system:service:add','','','2026-04-09 09:56:22','',NULL,'') ON DUPLICATE KEY UPDATE menu_name=VALUES(menu_name), parent_id=VALUES(parent_id), order_num=VALUES(order_num), path=VALUES(path), component=VALUES(component), query=VALUES(query), route_name=VALUES(route_name), is_frame=VALUES(is_frame), is_cache=VALUES(is_cache), menu_type=VALUES(menu_type), visible=VALUES(visible), status=VALUES(status), perms=VALUES(perms), icon=VALUES(icon), update_by="system", update_time=NOW();
INSERT INTO sys_menu (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
VALUES (3733,'修改',3703,3,'',NULL,NULL,'',1,0,'F','0','0','system:service:edit','','','2026-04-09 09:56:22','',NULL,'') ON DUPLICATE KEY UPDATE menu_name=VALUES(menu_name), parent_id=VALUES(parent_id), order_num=VALUES(order_num), path=VALUES(path), component=VALUES(component), query=VALUES(query), route_name=VALUES(route_name), is_frame=VALUES(is_frame), is_cache=VALUES(is_cache), menu_type=VALUES(menu_type), visible=VALUES(visible), status=VALUES(status), perms=VALUES(perms), icon=VALUES(icon), update_by="system", update_time=NOW();
INSERT INTO sys_menu (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
VALUES (3734,'删除',3703,4,'',NULL,NULL,'',1,0,'F','0','0','system:service:remove','','','2026-04-09 09:56:22','',NULL,'') ON DUPLICATE KEY UPDATE menu_name=VALUES(menu_name), parent_id=VALUES(parent_id), order_num=VALUES(order_num), path=VALUES(path), component=VALUES(component), query=VALUES(query), route_name=VALUES(route_name), is_frame=VALUES(is_frame), is_cache=VALUES(is_cache), menu_type=VALUES(menu_type), visible=VALUES(visible), status=VALUES(status), perms=VALUES(perms), icon=VALUES(icon), update_by="system", update_time=NOW();
INSERT INTO sys_menu (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
VALUES (3735,'导入',3703,5,'',NULL,NULL,'',1,0,'F','0','0','system:service:import','','','2026-04-09 09:56:22','',NULL,'') ON DUPLICATE KEY UPDATE menu_name=VALUES(menu_name), parent_id=VALUES(parent_id), order_num=VALUES(order_num), path=VALUES(path), component=VALUES(component), query=VALUES(query), route_name=VALUES(route_name), is_frame=VALUES(is_frame), is_cache=VALUES(is_cache), menu_type=VALUES(menu_type), visible=VALUES(visible), status=VALUES(status), perms=VALUES(perms), icon=VALUES(icon), update_by="system", update_time=NOW();
INSERT INTO sys_menu (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
VALUES (3736,'导出',3703,6,'',NULL,NULL,'',1,0,'F','0','0','system:service:export','','','2026-04-09 09:56:22','',NULL,'') ON DUPLICATE KEY UPDATE menu_name=VALUES(menu_name), parent_id=VALUES(parent_id), order_num=VALUES(order_num), path=VALUES(path), component=VALUES(component), query=VALUES(query), route_name=VALUES(route_name), is_frame=VALUES(is_frame), is_cache=VALUES(is_cache), menu_type=VALUES(menu_type), visible=VALUES(visible), status=VALUES(status), perms=VALUES(perms), icon=VALUES(icon), update_by="system", update_time=NOW();
INSERT INTO sys_menu (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
VALUES (3741,'查看',3704,1,'',NULL,NULL,'',1,0,'F','0','0','system:customerServiceAnomaly:query','','','2026-04-09 09:56:22','',NULL,'') ON DUPLICATE KEY UPDATE menu_name=VALUES(menu_name), parent_id=VALUES(parent_id), order_num=VALUES(order_num), path=VALUES(path), component=VALUES(component), query=VALUES(query), route_name=VALUES(route_name), is_frame=VALUES(is_frame), is_cache=VALUES(is_cache), menu_type=VALUES(menu_type), visible=VALUES(visible), status=VALUES(status), perms=VALUES(perms), icon=VALUES(icon), update_by="system", update_time=NOW();
INSERT INTO sys_menu (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
VALUES (3742,'生成',3704,2,'',NULL,NULL,'',1,0,'F','0','0','system:customerServiceAnomaly:generate','','','2026-04-09 09:56:22','',NULL,'') ON DUPLICATE KEY UPDATE menu_name=VALUES(menu_name), parent_id=VALUES(parent_id), order_num=VALUES(order_num), path=VALUES(path), component=VALUES(component), query=VALUES(query), route_name=VALUES(route_name), is_frame=VALUES(is_frame), is_cache=VALUES(is_cache), menu_type=VALUES(menu_type), visible=VALUES(visible), status=VALUES(status), perms=VALUES(perms), icon=VALUES(icon), update_by="system", update_time=NOW();
INSERT INTO sys_menu (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
VALUES (3743,'提交进展',3704,3,'',NULL,NULL,'',1,0,'F','0','0','system:customerServiceAnomaly:progress','','','2026-04-09 09:56:22','',NULL,'') ON DUPLICATE KEY UPDATE menu_name=VALUES(menu_name), parent_id=VALUES(parent_id), order_num=VALUES(order_num), path=VALUES(path), component=VALUES(component), query=VALUES(query), route_name=VALUES(route_name), is_frame=VALUES(is_frame), is_cache=VALUES(is_cache), menu_type=VALUES(menu_type), visible=VALUES(visible), status=VALUES(status), perms=VALUES(perms), icon=VALUES(icon), update_by="system", update_time=NOW();
INSERT INTO sys_menu (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
VALUES (3744,'领导批注',3704,4,'',NULL,NULL,'',1,0,'F','0','0','system:customerServiceAnomaly:note','','','2026-04-09 09:56:22','',NULL,'') ON DUPLICATE KEY UPDATE menu_name=VALUES(menu_name), parent_id=VALUES(parent_id), order_num=VALUES(order_num), path=VALUES(path), component=VALUES(component), query=VALUES(query), route_name=VALUES(route_name), is_frame=VALUES(is_frame), is_cache=VALUES(is_cache), menu_type=VALUES(menu_type), visible=VALUES(visible), status=VALUES(status), perms=VALUES(perms), icon=VALUES(icon), update_by="system", update_time=NOW();
INSERT INTO sys_menu (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
VALUES (3751,'查看',3705,1,'',NULL,NULL,'',1,0,'F','0','0','system:customerService:query','#','admin','2026-04-14 12:03:29','',NULL,'') ON DUPLICATE KEY UPDATE menu_name=VALUES(menu_name), parent_id=VALUES(parent_id), order_num=VALUES(order_num), path=VALUES(path), component=VALUES(component), query=VALUES(query), route_name=VALUES(route_name), is_frame=VALUES(is_frame), is_cache=VALUES(is_cache), menu_type=VALUES(menu_type), visible=VALUES(visible), status=VALUES(status), perms=VALUES(perms), icon=VALUES(icon), update_by="system", update_time=NOW();
INSERT INTO sys_menu (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
VALUES (3752,'新增',3705,2,'',NULL,NULL,'',1,0,'F','0','0','system:customerService:add','#','admin','2026-04-14 12:03:29','',NULL,'') ON DUPLICATE KEY UPDATE menu_name=VALUES(menu_name), parent_id=VALUES(parent_id), order_num=VALUES(order_num), path=VALUES(path), component=VALUES(component), query=VALUES(query), route_name=VALUES(route_name), is_frame=VALUES(is_frame), is_cache=VALUES(is_cache), menu_type=VALUES(menu_type), visible=VALUES(visible), status=VALUES(status), perms=VALUES(perms), icon=VALUES(icon), update_by="system", update_time=NOW();
INSERT INTO sys_menu (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
VALUES (3753,'修改',3705,3,'',NULL,NULL,'',1,0,'F','0','0','system:customerService:edit','#','admin','2026-04-14 12:03:29','',NULL,'') ON DUPLICATE KEY UPDATE menu_name=VALUES(menu_name), parent_id=VALUES(parent_id), order_num=VALUES(order_num), path=VALUES(path), component=VALUES(component), query=VALUES(query), route_name=VALUES(route_name), is_frame=VALUES(is_frame), is_cache=VALUES(is_cache), menu_type=VALUES(menu_type), visible=VALUES(visible), status=VALUES(status), perms=VALUES(perms), icon=VALUES(icon), update_by="system", update_time=NOW();
INSERT INTO sys_menu (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
VALUES (3754,'删除',3705,4,'',NULL,NULL,'',1,0,'F','0','0','system:customerService:remove','#','admin','2026-04-14 12:03:29','',NULL,'') ON DUPLICATE KEY UPDATE menu_name=VALUES(menu_name), parent_id=VALUES(parent_id), order_num=VALUES(order_num), path=VALUES(path), component=VALUES(component), query=VALUES(query), route_name=VALUES(route_name), is_frame=VALUES(is_frame), is_cache=VALUES(is_cache), menu_type=VALUES(menu_type), visible=VALUES(visible), status=VALUES(status), perms=VALUES(perms), icon=VALUES(icon), update_by="system", update_time=NOW();
INSERT INTO sys_menu (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
VALUES (3755,'导出',3705,5,'',NULL,NULL,'',1,0,'F','0','0','system:customerService:export','#','admin','2026-04-14 12:03:29','',NULL,'') ON DUPLICATE KEY UPDATE menu_name=VALUES(menu_name), parent_id=VALUES(parent_id), order_num=VALUES(order_num), path=VALUES(path), component=VALUES(component), query=VALUES(query), route_name=VALUES(route_name), is_frame=VALUES(is_frame), is_cache=VALUES(is_cache), menu_type=VALUES(menu_type), visible=VALUES(visible), status=VALUES(status), perms=VALUES(perms), icon=VALUES(icon), update_by="system", update_time=NOW();
INSERT INTO sys_menu (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
VALUES (3756,'导入',3705,6,'',NULL,NULL,'',1,0,'F','0','0','system:customerService:import','','system','2026-04-15 20:04:52','',NULL,'CRM customer service import') ON DUPLICATE KEY UPDATE menu_name=VALUES(menu_name), parent_id=VALUES(parent_id), order_num=VALUES(order_num), path=VALUES(path), component=VALUES(component), query=VALUES(query), route_name=VALUES(route_name), is_frame=VALUES(is_frame), is_cache=VALUES(is_cache), menu_type=VALUES(menu_type), visible=VALUES(visible), status=VALUES(status), perms=VALUES(perms), icon=VALUES(icon), update_by="system", update_time=NOW();
INSERT INTO sys_menu (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
VALUES (3761,'查看',3706,1,'',NULL,NULL,'',1,0,'F','0','0','system:customerServiceDone:query','#','admin','2026-04-14 12:03:29','',NULL,'') ON DUPLICATE KEY UPDATE menu_name=VALUES(menu_name), parent_id=VALUES(parent_id), order_num=VALUES(order_num), path=VALUES(path), component=VALUES(component), query=VALUES(query), route_name=VALUES(route_name), is_frame=VALUES(is_frame), is_cache=VALUES(is_cache), menu_type=VALUES(menu_type), visible=VALUES(visible), status=VALUES(status), perms=VALUES(perms), icon=VALUES(icon), update_by="system", update_time=NOW();
INSERT INTO sys_menu (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
VALUES (3762,'新增',3706,2,'',NULL,NULL,'',1,0,'F','0','0','system:customerServiceDone:add','#','admin','2026-04-14 12:03:29','',NULL,'') ON DUPLICATE KEY UPDATE menu_name=VALUES(menu_name), parent_id=VALUES(parent_id), order_num=VALUES(order_num), path=VALUES(path), component=VALUES(component), query=VALUES(query), route_name=VALUES(route_name), is_frame=VALUES(is_frame), is_cache=VALUES(is_cache), menu_type=VALUES(menu_type), visible=VALUES(visible), status=VALUES(status), perms=VALUES(perms), icon=VALUES(icon), update_by="system", update_time=NOW();
INSERT INTO sys_menu (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
VALUES (3763,'删除',3706,3,'',NULL,NULL,'',1,0,'F','0','0','system:customerServiceDone:remove','#','admin','2026-04-14 12:03:29','',NULL,'') ON DUPLICATE KEY UPDATE menu_name=VALUES(menu_name), parent_id=VALUES(parent_id), order_num=VALUES(order_num), path=VALUES(path), component=VALUES(component), query=VALUES(query), route_name=VALUES(route_name), is_frame=VALUES(is_frame), is_cache=VALUES(is_cache), menu_type=VALUES(menu_type), visible=VALUES(visible), status=VALUES(status), perms=VALUES(perms), icon=VALUES(icon), update_by="system", update_time=NOW();
INSERT INTO sys_menu (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
VALUES (3764,'导出',3706,4,'',NULL,NULL,'',1,0,'F','0','0','system:customerServiceDone:export','#','admin','2026-04-14 12:03:29','',NULL,'') ON DUPLICATE KEY UPDATE menu_name=VALUES(menu_name), parent_id=VALUES(parent_id), order_num=VALUES(order_num), path=VALUES(path), component=VALUES(component), query=VALUES(query), route_name=VALUES(route_name), is_frame=VALUES(is_frame), is_cache=VALUES(is_cache), menu_type=VALUES(menu_type), visible=VALUES(visible), status=VALUES(status), perms=VALUES(perms), icon=VALUES(icon), update_by="system", update_time=NOW();
INSERT INTO sys_menu (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
VALUES (3765,'导入',3706,5,'',NULL,NULL,'',1,0,'F','0','0','system:customerServiceDone:import','','system','2026-04-15 20:04:52','',NULL,'CRM customer service done import') ON DUPLICATE KEY UPDATE menu_name=VALUES(menu_name), parent_id=VALUES(parent_id), order_num=VALUES(order_num), path=VALUES(path), component=VALUES(component), query=VALUES(query), route_name=VALUES(route_name), is_frame=VALUES(is_frame), is_cache=VALUES(is_cache), menu_type=VALUES(menu_type), visible=VALUES(visible), status=VALUES(status), perms=VALUES(perms), icon=VALUES(icon), update_by="system", update_time=NOW();
INSERT INTO sys_menu (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
VALUES (3766,'修改',3706,6,'',NULL,NULL,'',1,0,'F','0','0','system:customerServiceDone:edit','#','admin','2026-07-10 17:00:00','',NULL,'') ON DUPLICATE KEY UPDATE menu_name=VALUES(menu_name), parent_id=VALUES(parent_id), order_num=VALUES(order_num), path=VALUES(path), component=VALUES(component), query=VALUES(query), route_name=VALUES(route_name), is_frame=VALUES(is_frame), is_cache=VALUES(is_cache), menu_type=VALUES(menu_type), visible=VALUES(visible), status=VALUES(status), perms=VALUES(perms), icon=VALUES(icon), update_by="system", update_time=NOW();
-- ===== 结项转售后（顶级模块，与客户关怀同级）=====
-- 清理旧的（曾误挂在客户关怀 3700 组下的）结项转售后菜单
DELETE FROM sys_role_menu WHERE menu_id IN (3707,3708,3771,3772,3773,3774,3775,3776,3781,3782,3783,3784,3785,3786);
DELETE FROM sys_menu WHERE menu_id IN (3707,3708,3771,3772,3773,3774,3775,3776,3781,3782,3783,3784,3785,3786);
-- 顶级模块：结项转售后（3900），下挂 结项转售后信息(3901) / 结项转售后异常(3902)
INSERT INTO sys_menu (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
VALUES (3900,'结项转售后',0,10,'handover',NULL,NULL,'',1,0,'M','0','0','','clipboard','system','2026-06-03 00:00:00','',NULL,'') ON DUPLICATE KEY UPDATE menu_name=VALUES(menu_name), parent_id=VALUES(parent_id), order_num=VALUES(order_num), path=VALUES(path), component=VALUES(component), query=VALUES(query), route_name=VALUES(route_name), is_frame=VALUES(is_frame), is_cache=VALUES(is_cache), menu_type=VALUES(menu_type), visible=VALUES(visible), status=VALUES(status), perms=VALUES(perms), icon=VALUES(icon), update_by="system", update_time=NOW();
INSERT INTO sys_menu (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
VALUES (3901,'结项转售后信息',3900,1,'list',NULL,NULL,'',1,0,'C','0','0','system:projectHandover:list','','system','2026-06-03 00:00:00','',NULL,'') ON DUPLICATE KEY UPDATE menu_name=VALUES(menu_name), parent_id=VALUES(parent_id), order_num=VALUES(order_num), path=VALUES(path), component=VALUES(component), query=VALUES(query), route_name=VALUES(route_name), is_frame=VALUES(is_frame), is_cache=VALUES(is_cache), menu_type=VALUES(menu_type), visible=VALUES(visible), status=VALUES(status), perms=VALUES(perms), icon=VALUES(icon), update_by="system", update_time=NOW();
INSERT INTO sys_menu (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
VALUES (3911,'查看',3901,1,'',NULL,NULL,'',1,0,'F','0','0','system:projectHandover:query','','system','2026-06-03 00:00:00','',NULL,'') ON DUPLICATE KEY UPDATE menu_name=VALUES(menu_name), parent_id=VALUES(parent_id), order_num=VALUES(order_num), path=VALUES(path), component=VALUES(component), query=VALUES(query), route_name=VALUES(route_name), is_frame=VALUES(is_frame), is_cache=VALUES(is_cache), menu_type=VALUES(menu_type), visible=VALUES(visible), status=VALUES(status), perms=VALUES(perms), icon=VALUES(icon), update_by="system", update_time=NOW();
INSERT INTO sys_menu (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
VALUES (3912,'新增',3901,2,'',NULL,NULL,'',1,0,'F','0','0','system:projectHandover:add','','system','2026-06-03 00:00:00','',NULL,'') ON DUPLICATE KEY UPDATE menu_name=VALUES(menu_name), parent_id=VALUES(parent_id), order_num=VALUES(order_num), path=VALUES(path), component=VALUES(component), query=VALUES(query), route_name=VALUES(route_name), is_frame=VALUES(is_frame), is_cache=VALUES(is_cache), menu_type=VALUES(menu_type), visible=VALUES(visible), status=VALUES(status), perms=VALUES(perms), icon=VALUES(icon), update_by="system", update_time=NOW();
INSERT INTO sys_menu (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
VALUES (3913,'修改',3901,3,'',NULL,NULL,'',1,0,'F','0','0','system:projectHandover:edit','','system','2026-06-03 00:00:00','',NULL,'') ON DUPLICATE KEY UPDATE menu_name=VALUES(menu_name), parent_id=VALUES(parent_id), order_num=VALUES(order_num), path=VALUES(path), component=VALUES(component), query=VALUES(query), route_name=VALUES(route_name), is_frame=VALUES(is_frame), is_cache=VALUES(is_cache), menu_type=VALUES(menu_type), visible=VALUES(visible), status=VALUES(status), perms=VALUES(perms), icon=VALUES(icon), update_by="system", update_time=NOW();
INSERT INTO sys_menu (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
VALUES (3914,'删除',3901,4,'',NULL,NULL,'',1,0,'F','0','0','system:projectHandover:remove','','system','2026-06-03 00:00:00','',NULL,'') ON DUPLICATE KEY UPDATE menu_name=VALUES(menu_name), parent_id=VALUES(parent_id), order_num=VALUES(order_num), path=VALUES(path), component=VALUES(component), query=VALUES(query), route_name=VALUES(route_name), is_frame=VALUES(is_frame), is_cache=VALUES(is_cache), menu_type=VALUES(menu_type), visible=VALUES(visible), status=VALUES(status), perms=VALUES(perms), icon=VALUES(icon), update_by="system", update_time=NOW();
INSERT INTO sys_menu (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
VALUES (3915,'导入',3901,5,'',NULL,NULL,'',1,0,'F','0','0','system:projectHandover:import','','system','2026-06-03 00:00:00','',NULL,'') ON DUPLICATE KEY UPDATE menu_name=VALUES(menu_name), parent_id=VALUES(parent_id), order_num=VALUES(order_num), path=VALUES(path), component=VALUES(component), query=VALUES(query), route_name=VALUES(route_name), is_frame=VALUES(is_frame), is_cache=VALUES(is_cache), menu_type=VALUES(menu_type), visible=VALUES(visible), status=VALUES(status), perms=VALUES(perms), icon=VALUES(icon), update_by="system", update_time=NOW();
INSERT INTO sys_menu (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
VALUES (3916,'导出',3901,6,'',NULL,NULL,'',1,0,'F','0','0','system:projectHandover:export','','system','2026-06-03 00:00:00','',NULL,'') ON DUPLICATE KEY UPDATE menu_name=VALUES(menu_name), parent_id=VALUES(parent_id), order_num=VALUES(order_num), path=VALUES(path), component=VALUES(component), query=VALUES(query), route_name=VALUES(route_name), is_frame=VALUES(is_frame), is_cache=VALUES(is_cache), menu_type=VALUES(menu_type), visible=VALUES(visible), status=VALUES(status), perms=VALUES(perms), icon=VALUES(icon), update_by="system", update_time=NOW();
INSERT INTO sys_menu (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
VALUES (3902,'结项转售后异常',3900,2,'anomaly',NULL,NULL,'',1,0,'C','0','0','system:projectHandoverAnomaly:list','','system','2026-06-03 00:00:00','',NULL,'') ON DUPLICATE KEY UPDATE menu_name=VALUES(menu_name), parent_id=VALUES(parent_id), order_num=VALUES(order_num), path=VALUES(path), component=VALUES(component), query=VALUES(query), route_name=VALUES(route_name), is_frame=VALUES(is_frame), is_cache=VALUES(is_cache), menu_type=VALUES(menu_type), visible=VALUES(visible), status=VALUES(status), perms=VALUES(perms), icon=VALUES(icon), update_by="system", update_time=NOW();
INSERT INTO sys_menu (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
VALUES (3921,'查看',3902,1,'',NULL,NULL,'',1,0,'F','0','0','system:projectHandoverAnomaly:query','','system','2026-06-03 00:00:00','',NULL,'') ON DUPLICATE KEY UPDATE menu_name=VALUES(menu_name), parent_id=VALUES(parent_id), order_num=VALUES(order_num), path=VALUES(path), component=VALUES(component), query=VALUES(query), route_name=VALUES(route_name), is_frame=VALUES(is_frame), is_cache=VALUES(is_cache), menu_type=VALUES(menu_type), visible=VALUES(visible), status=VALUES(status), perms=VALUES(perms), icon=VALUES(icon), update_by="system", update_time=NOW();
INSERT INTO sys_menu (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
VALUES (3922,'生成',3902,2,'',NULL,NULL,'',1,0,'F','0','0','system:projectHandoverAnomaly:generate','','system','2026-06-03 00:00:00','',NULL,'') ON DUPLICATE KEY UPDATE menu_name=VALUES(menu_name), parent_id=VALUES(parent_id), order_num=VALUES(order_num), path=VALUES(path), component=VALUES(component), query=VALUES(query), route_name=VALUES(route_name), is_frame=VALUES(is_frame), is_cache=VALUES(is_cache), menu_type=VALUES(menu_type), visible=VALUES(visible), status=VALUES(status), perms=VALUES(perms), icon=VALUES(icon), update_by="system", update_time=NOW();
INSERT INTO sys_menu (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
VALUES (3923,'提交进展',3902,3,'',NULL,NULL,'',1,0,'F','0','0','system:projectHandoverAnomaly:progress','','system','2026-06-03 00:00:00','',NULL,'') ON DUPLICATE KEY UPDATE menu_name=VALUES(menu_name), parent_id=VALUES(parent_id), order_num=VALUES(order_num), path=VALUES(path), component=VALUES(component), query=VALUES(query), route_name=VALUES(route_name), is_frame=VALUES(is_frame), is_cache=VALUES(is_cache), menu_type=VALUES(menu_type), visible=VALUES(visible), status=VALUES(status), perms=VALUES(perms), icon=VALUES(icon), update_by="system", update_time=NOW();
INSERT INTO sys_menu (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
VALUES (3924,'领导批注',3902,4,'',NULL,NULL,'',1,0,'F','0','0','system:projectHandoverAnomaly:note','','system','2026-06-03 00:00:00','',NULL,'') ON DUPLICATE KEY UPDATE menu_name=VALUES(menu_name), parent_id=VALUES(parent_id), order_num=VALUES(order_num), path=VALUES(path), component=VALUES(component), query=VALUES(query), route_name=VALUES(route_name), is_frame=VALUES(is_frame), is_cache=VALUES(is_cache), menu_type=VALUES(menu_type), visible=VALUES(visible), status=VALUES(status), perms=VALUES(perms), icon=VALUES(icon), update_by="system", update_time=NOW();
INSERT INTO sys_menu (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
VALUES (3926,'任务下发',3902,6,'',NULL,NULL,'',1,0,'F','0','0','system:projectHandoverAnomaly:dispatch','','system','2026-06-03 00:00:00','',NULL,'') ON DUPLICATE KEY UPDATE menu_name=VALUES(menu_name), parent_id=VALUES(parent_id), order_num=VALUES(order_num), path=VALUES(path), component=VALUES(component), query=VALUES(query), route_name=VALUES(route_name), is_frame=VALUES(is_frame), is_cache=VALUES(is_cache), menu_type=VALUES(menu_type), visible=VALUES(visible), status=VALUES(status), perms=VALUES(perms), icon=VALUES(icon), update_by="system", update_time=NOW();
-- ===== 摸家底（顶级模块，与结项转售后同级；仅一个子模块 摸家底信息）=====
INSERT INTO sys_menu (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
VALUES (3950,'摸家底',0,11,'mojiadi',NULL,NULL,'',1,0,'M','0','0','','druid','system','2026-06-22 00:00:00','',NULL,'') ON DUPLICATE KEY UPDATE menu_name=VALUES(menu_name), parent_id=VALUES(parent_id), order_num=VALUES(order_num), path=VALUES(path), component=VALUES(component), query=VALUES(query), route_name=VALUES(route_name), is_frame=VALUES(is_frame), is_cache=VALUES(is_cache), menu_type=VALUES(menu_type), visible=VALUES(visible), status=VALUES(status), perms=VALUES(perms), icon=VALUES(icon), update_by="system", update_time=NOW();
INSERT INTO sys_menu (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
VALUES (3951,'摸家底信息',3950,1,'list',NULL,NULL,'',1,0,'C','0','0','system:mojiadi:list','','system','2026-06-22 00:00:00','',NULL,'') ON DUPLICATE KEY UPDATE menu_name=VALUES(menu_name), parent_id=VALUES(parent_id), order_num=VALUES(order_num), path=VALUES(path), component=VALUES(component), query=VALUES(query), route_name=VALUES(route_name), is_frame=VALUES(is_frame), is_cache=VALUES(is_cache), menu_type=VALUES(menu_type), visible=VALUES(visible), status=VALUES(status), perms=VALUES(perms), icon=VALUES(icon), update_by="system", update_time=NOW();
INSERT INTO sys_menu (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
VALUES (3961,'查看',3951,1,'',NULL,NULL,'',1,0,'F','0','0','system:mojiadi:query','','system','2026-06-22 00:00:00','',NULL,'') ON DUPLICATE KEY UPDATE menu_name=VALUES(menu_name), parent_id=VALUES(parent_id), order_num=VALUES(order_num), path=VALUES(path), component=VALUES(component), query=VALUES(query), route_name=VALUES(route_name), is_frame=VALUES(is_frame), is_cache=VALUES(is_cache), menu_type=VALUES(menu_type), visible=VALUES(visible), status=VALUES(status), perms=VALUES(perms), icon=VALUES(icon), update_by="system", update_time=NOW();
INSERT INTO sys_menu (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
VALUES (3962,'新增',3951,2,'',NULL,NULL,'',1,0,'F','0','0','system:mojiadi:add','','system','2026-06-22 00:00:00','',NULL,'') ON DUPLICATE KEY UPDATE menu_name=VALUES(menu_name), parent_id=VALUES(parent_id), order_num=VALUES(order_num), path=VALUES(path), component=VALUES(component), query=VALUES(query), route_name=VALUES(route_name), is_frame=VALUES(is_frame), is_cache=VALUES(is_cache), menu_type=VALUES(menu_type), visible=VALUES(visible), status=VALUES(status), perms=VALUES(perms), icon=VALUES(icon), update_by="system", update_time=NOW();
INSERT INTO sys_menu (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
VALUES (3963,'修改',3951,3,'',NULL,NULL,'',1,0,'F','0','0','system:mojiadi:edit','','system','2026-06-22 00:00:00','',NULL,'') ON DUPLICATE KEY UPDATE menu_name=VALUES(menu_name), parent_id=VALUES(parent_id), order_num=VALUES(order_num), path=VALUES(path), component=VALUES(component), query=VALUES(query), route_name=VALUES(route_name), is_frame=VALUES(is_frame), is_cache=VALUES(is_cache), menu_type=VALUES(menu_type), visible=VALUES(visible), status=VALUES(status), perms=VALUES(perms), icon=VALUES(icon), update_by="system", update_time=NOW();
INSERT INTO sys_menu (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
VALUES (3964,'删除',3951,4,'',NULL,NULL,'',1,0,'F','0','0','system:mojiadi:remove','','system','2026-06-22 00:00:00','',NULL,'') ON DUPLICATE KEY UPDATE menu_name=VALUES(menu_name), parent_id=VALUES(parent_id), order_num=VALUES(order_num), path=VALUES(path), component=VALUES(component), query=VALUES(query), route_name=VALUES(route_name), is_frame=VALUES(is_frame), is_cache=VALUES(is_cache), menu_type=VALUES(menu_type), visible=VALUES(visible), status=VALUES(status), perms=VALUES(perms), icon=VALUES(icon), update_by="system", update_time=NOW();
INSERT INTO sys_menu (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
VALUES (3965,'导入',3951,5,'',NULL,NULL,'',1,0,'F','0','0','system:mojiadi:import','','system','2026-06-22 00:00:00','',NULL,'') ON DUPLICATE KEY UPDATE menu_name=VALUES(menu_name), parent_id=VALUES(parent_id), order_num=VALUES(order_num), path=VALUES(path), component=VALUES(component), query=VALUES(query), route_name=VALUES(route_name), is_frame=VALUES(is_frame), is_cache=VALUES(is_cache), menu_type=VALUES(menu_type), visible=VALUES(visible), status=VALUES(status), perms=VALUES(perms), icon=VALUES(icon), update_by="system", update_time=NOW();
INSERT INTO sys_menu (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
VALUES (3966,'导出',3951,6,'',NULL,NULL,'',1,0,'F','0','0','system:mojiadi:export','','system','2026-06-22 00:00:00','',NULL,'') ON DUPLICATE KEY UPDATE menu_name=VALUES(menu_name), parent_id=VALUES(parent_id), order_num=VALUES(order_num), path=VALUES(path), component=VALUES(component), query=VALUES(query), route_name=VALUES(route_name), is_frame=VALUES(is_frame), is_cache=VALUES(is_cache), menu_type=VALUES(menu_type), visible=VALUES(visible), status=VALUES(status), perms=VALUES(perms), icon=VALUES(icon), update_by="system", update_time=NOW();
INSERT INTO sys_menu (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
VALUES (3800,'系统设置',0,10,'settings',NULL,NULL,'',1,0,'M','0','0','','system','','2026-04-09 09:48:47','',NULL,'') ON DUPLICATE KEY UPDATE menu_name=VALUES(menu_name), parent_id=VALUES(parent_id), order_num=VALUES(order_num), path=VALUES(path), component=VALUES(component), query=VALUES(query), route_name=VALUES(route_name), is_frame=VALUES(is_frame), is_cache=VALUES(is_cache), menu_type=VALUES(menu_type), visible=VALUES(visible), status=VALUES(status), perms=VALUES(perms), icon=VALUES(icon), update_by="system", update_time=NOW();
INSERT INTO sys_menu (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
VALUES (3801,'用户管理',3800,1,'users',NULL,NULL,'',1,0,'C','0','0','system:user:list','user','','2026-04-09 09:58:39','',NULL,'') ON DUPLICATE KEY UPDATE menu_name=VALUES(menu_name), parent_id=VALUES(parent_id), order_num=VALUES(order_num), path=VALUES(path), component=VALUES(component), query=VALUES(query), route_name=VALUES(route_name), is_frame=VALUES(is_frame), is_cache=VALUES(is_cache), menu_type=VALUES(menu_type), visible=VALUES(visible), status=VALUES(status), perms=VALUES(perms), icon=VALUES(icon), update_by="system", update_time=NOW();
INSERT INTO sys_menu (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
VALUES (3804,'日志查询',3800,2,'logs',NULL,NULL,'',1,0,'C','0','0','system:operationLog:list','log','','2026-06-24 00:00:00','',NULL,'CRM operation log query') ON DUPLICATE KEY UPDATE menu_name=VALUES(menu_name), parent_id=VALUES(parent_id), order_num=VALUES(order_num), path=VALUES(path), component=VALUES(component), query=VALUES(query), route_name=VALUES(route_name), is_frame=VALUES(is_frame), is_cache=VALUES(is_cache), menu_type=VALUES(menu_type), visible=VALUES(visible), status=VALUES(status), perms=VALUES(perms), icon=VALUES(icon), update_by="system", update_time=NOW();
INSERT INTO sys_menu (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
VALUES (3802,'角色管理',3800,3,'roles',NULL,NULL,'',1,0,'C','0','0','system:role:list','peoples','','2026-04-09 09:58:39','',NULL,'') ON DUPLICATE KEY UPDATE menu_name=VALUES(menu_name), parent_id=VALUES(parent_id), order_num=VALUES(order_num), path=VALUES(path), component=VALUES(component), query=VALUES(query), route_name=VALUES(route_name), is_frame=VALUES(is_frame), is_cache=VALUES(is_cache), menu_type=VALUES(menu_type), visible=VALUES(visible), status=VALUES(status), perms=VALUES(perms), icon=VALUES(icon), update_by="system", update_time=NOW();
INSERT INTO sys_menu (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
VALUES (3803,'客户管理',5420,4,'customers',NULL,NULL,'',1,0,'C','0','0','system:customer:list','tree','','2026-04-09 09:58:39','',NULL,'') ON DUPLICATE KEY UPDATE menu_name=VALUES(menu_name), parent_id=VALUES(parent_id), order_num=VALUES(order_num), path=VALUES(path), component=VALUES(component), query=VALUES(query), route_name=VALUES(route_name), is_frame=VALUES(is_frame), is_cache=VALUES(is_cache), menu_type=VALUES(menu_type), visible=VALUES(visible), status=VALUES(status), perms=VALUES(perms), icon=VALUES(icon), update_by="system", update_time=NOW();
INSERT INTO sys_menu (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
VALUES (3811,'查询',3801,1,'',NULL,NULL,'',1,0,'F','0','0','system:user:query','','','2026-04-09 09:58:39','',NULL,'') ON DUPLICATE KEY UPDATE menu_name=VALUES(menu_name), parent_id=VALUES(parent_id), order_num=VALUES(order_num), path=VALUES(path), component=VALUES(component), query=VALUES(query), route_name=VALUES(route_name), is_frame=VALUES(is_frame), is_cache=VALUES(is_cache), menu_type=VALUES(menu_type), visible=VALUES(visible), status=VALUES(status), perms=VALUES(perms), icon=VALUES(icon), update_by="system", update_time=NOW();
INSERT INTO sys_menu (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
VALUES (3812,'新增',3801,2,'',NULL,NULL,'',1,0,'F','0','0','system:user:add','','','2026-04-09 09:58:39','',NULL,'') ON DUPLICATE KEY UPDATE menu_name=VALUES(menu_name), parent_id=VALUES(parent_id), order_num=VALUES(order_num), path=VALUES(path), component=VALUES(component), query=VALUES(query), route_name=VALUES(route_name), is_frame=VALUES(is_frame), is_cache=VALUES(is_cache), menu_type=VALUES(menu_type), visible=VALUES(visible), status=VALUES(status), perms=VALUES(perms), icon=VALUES(icon), update_by="system", update_time=NOW();
INSERT INTO sys_menu (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
VALUES (3813,'修改',3801,3,'',NULL,NULL,'',1,0,'F','0','0','system:user:edit','','','2026-04-09 09:58:39','',NULL,'') ON DUPLICATE KEY UPDATE menu_name=VALUES(menu_name), parent_id=VALUES(parent_id), order_num=VALUES(order_num), path=VALUES(path), component=VALUES(component), query=VALUES(query), route_name=VALUES(route_name), is_frame=VALUES(is_frame), is_cache=VALUES(is_cache), menu_type=VALUES(menu_type), visible=VALUES(visible), status=VALUES(status), perms=VALUES(perms), icon=VALUES(icon), update_by="system", update_time=NOW();
INSERT INTO sys_menu (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
VALUES (3814,'删除',3801,4,'',NULL,NULL,'',1,0,'F','0','0','system:user:remove','','','2026-04-09 09:58:39','',NULL,'') ON DUPLICATE KEY UPDATE menu_name=VALUES(menu_name), parent_id=VALUES(parent_id), order_num=VALUES(order_num), path=VALUES(path), component=VALUES(component), query=VALUES(query), route_name=VALUES(route_name), is_frame=VALUES(is_frame), is_cache=VALUES(is_cache), menu_type=VALUES(menu_type), visible=VALUES(visible), status=VALUES(status), perms=VALUES(perms), icon=VALUES(icon), update_by="system", update_time=NOW();
INSERT INTO sys_menu (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
VALUES (3815,'导入',3801,5,'',NULL,NULL,'',1,0,'F','0','0','system:user:import','','','2026-04-09 09:58:39','',NULL,'') ON DUPLICATE KEY UPDATE menu_name=VALUES(menu_name), parent_id=VALUES(parent_id), order_num=VALUES(order_num), path=VALUES(path), component=VALUES(component), query=VALUES(query), route_name=VALUES(route_name), is_frame=VALUES(is_frame), is_cache=VALUES(is_cache), menu_type=VALUES(menu_type), visible=VALUES(visible), status=VALUES(status), perms=VALUES(perms), icon=VALUES(icon), update_by="system", update_time=NOW();
INSERT INTO sys_menu (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
VALUES (3816,'导出',3801,6,'',NULL,NULL,'',1,0,'F','0','0','system:user:export','','','2026-04-09 09:58:39','',NULL,'') ON DUPLICATE KEY UPDATE menu_name=VALUES(menu_name), parent_id=VALUES(parent_id), order_num=VALUES(order_num), path=VALUES(path), component=VALUES(component), query=VALUES(query), route_name=VALUES(route_name), is_frame=VALUES(is_frame), is_cache=VALUES(is_cache), menu_type=VALUES(menu_type), visible=VALUES(visible), status=VALUES(status), perms=VALUES(perms), icon=VALUES(icon), update_by="system", update_time=NOW();
INSERT INTO sys_menu (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
VALUES (3817,'权限分配',3801,7,'',NULL,NULL,'',1,0,'F','0','0','system:user:authMenu','','','2026-04-09 09:58:39','',NULL,'') ON DUPLICATE KEY UPDATE menu_name=VALUES(menu_name), parent_id=VALUES(parent_id), order_num=VALUES(order_num), path=VALUES(path), component=VALUES(component), query=VALUES(query), route_name=VALUES(route_name), is_frame=VALUES(is_frame), is_cache=VALUES(is_cache), menu_type=VALUES(menu_type), visible=VALUES(visible), status=VALUES(status), perms=VALUES(perms), icon=VALUES(icon), update_by="system", update_time=NOW();
INSERT INTO sys_menu (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
VALUES (3818,'数据分配',3801,8,'',NULL,NULL,'',1,0,'F','0','0','system:user:authData','','','2026-04-09 09:58:39','',NULL,'') ON DUPLICATE KEY UPDATE menu_name=VALUES(menu_name), parent_id=VALUES(parent_id), order_num=VALUES(order_num), path=VALUES(path), component=VALUES(component), query=VALUES(query), route_name=VALUES(route_name), is_frame=VALUES(is_frame), is_cache=VALUES(is_cache), menu_type=VALUES(menu_type), visible=VALUES(visible), status=VALUES(status), perms=VALUES(perms), icon=VALUES(icon), update_by="system", update_time=NOW();
INSERT INTO sys_menu (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
VALUES (3821,'查询',3802,1,'',NULL,NULL,'',1,0,'F','0','0','system:role:query','','','2026-04-09 09:58:39','',NULL,'') ON DUPLICATE KEY UPDATE menu_name=VALUES(menu_name), parent_id=VALUES(parent_id), order_num=VALUES(order_num), path=VALUES(path), component=VALUES(component), query=VALUES(query), route_name=VALUES(route_name), is_frame=VALUES(is_frame), is_cache=VALUES(is_cache), menu_type=VALUES(menu_type), visible=VALUES(visible), status=VALUES(status), perms=VALUES(perms), icon=VALUES(icon), update_by="system", update_time=NOW();
INSERT INTO sys_menu (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
VALUES (3822,'新增',3802,2,'',NULL,NULL,'',1,0,'F','0','0','system:role:add','','','2026-04-09 09:58:39','',NULL,'') ON DUPLICATE KEY UPDATE menu_name=VALUES(menu_name), parent_id=VALUES(parent_id), order_num=VALUES(order_num), path=VALUES(path), component=VALUES(component), query=VALUES(query), route_name=VALUES(route_name), is_frame=VALUES(is_frame), is_cache=VALUES(is_cache), menu_type=VALUES(menu_type), visible=VALUES(visible), status=VALUES(status), perms=VALUES(perms), icon=VALUES(icon), update_by="system", update_time=NOW();
INSERT INTO sys_menu (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
VALUES (3823,'修改',3802,3,'',NULL,NULL,'',1,0,'F','0','0','system:role:edit','','','2026-04-09 09:58:39','',NULL,'') ON DUPLICATE KEY UPDATE menu_name=VALUES(menu_name), parent_id=VALUES(parent_id), order_num=VALUES(order_num), path=VALUES(path), component=VALUES(component), query=VALUES(query), route_name=VALUES(route_name), is_frame=VALUES(is_frame), is_cache=VALUES(is_cache), menu_type=VALUES(menu_type), visible=VALUES(visible), status=VALUES(status), perms=VALUES(perms), icon=VALUES(icon), update_by="system", update_time=NOW();
INSERT INTO sys_menu (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
VALUES (3824,'删除',3802,4,'',NULL,NULL,'',1,0,'F','0','0','system:role:remove','','','2026-04-09 09:58:39','',NULL,'') ON DUPLICATE KEY UPDATE menu_name=VALUES(menu_name), parent_id=VALUES(parent_id), order_num=VALUES(order_num), path=VALUES(path), component=VALUES(component), query=VALUES(query), route_name=VALUES(route_name), is_frame=VALUES(is_frame), is_cache=VALUES(is_cache), menu_type=VALUES(menu_type), visible=VALUES(visible), status=VALUES(status), perms=VALUES(perms), icon=VALUES(icon), update_by="system", update_time=NOW();
INSERT INTO sys_menu (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
VALUES (3831,'查询',3803,1,'',NULL,NULL,'',1,0,'F','0','0','system:customer:query','','','2026-04-09 09:58:39','',NULL,'') ON DUPLICATE KEY UPDATE menu_name=VALUES(menu_name), parent_id=VALUES(parent_id), order_num=VALUES(order_num), path=VALUES(path), component=VALUES(component), query=VALUES(query), route_name=VALUES(route_name), is_frame=VALUES(is_frame), is_cache=VALUES(is_cache), menu_type=VALUES(menu_type), visible=VALUES(visible), status=VALUES(status), perms=VALUES(perms), icon=VALUES(icon), update_by="system", update_time=NOW();
INSERT INTO sys_menu (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
VALUES (3832,'新增',3803,2,'',NULL,NULL,'',1,0,'F','0','0','system:customer:add','','','2026-04-09 09:58:39','',NULL,'') ON DUPLICATE KEY UPDATE menu_name=VALUES(menu_name), parent_id=VALUES(parent_id), order_num=VALUES(order_num), path=VALUES(path), component=VALUES(component), query=VALUES(query), route_name=VALUES(route_name), is_frame=VALUES(is_frame), is_cache=VALUES(is_cache), menu_type=VALUES(menu_type), visible=VALUES(visible), status=VALUES(status), perms=VALUES(perms), icon=VALUES(icon), update_by="system", update_time=NOW();
INSERT INTO sys_menu (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
VALUES (3833,'修改',3803,3,'',NULL,NULL,'',1,0,'F','0','0','system:customer:edit','','','2026-04-09 09:58:39','',NULL,'') ON DUPLICATE KEY UPDATE menu_name=VALUES(menu_name), parent_id=VALUES(parent_id), order_num=VALUES(order_num), path=VALUES(path), component=VALUES(component), query=VALUES(query), route_name=VALUES(route_name), is_frame=VALUES(is_frame), is_cache=VALUES(is_cache), menu_type=VALUES(menu_type), visible=VALUES(visible), status=VALUES(status), perms=VALUES(perms), icon=VALUES(icon), update_by="system", update_time=NOW();
INSERT INTO sys_menu (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
VALUES (3834,'删除',3803,4,'',NULL,NULL,'',1,0,'F','0','0','system:customer:remove','','','2026-04-09 09:58:39','',NULL,'') ON DUPLICATE KEY UPDATE menu_name=VALUES(menu_name), parent_id=VALUES(parent_id), order_num=VALUES(order_num), path=VALUES(path), component=VALUES(component), query=VALUES(query), route_name=VALUES(route_name), is_frame=VALUES(is_frame), is_cache=VALUES(is_cache), menu_type=VALUES(menu_type), visible=VALUES(visible), status=VALUES(status), perms=VALUES(perms), icon=VALUES(icon), update_by="system", update_time=NOW();
INSERT INTO sys_menu (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
VALUES (3835,'导入',3803,5,'',NULL,NULL,'',1,0,'F','0','0','system:customer:import','','','2026-04-09 09:58:39','',NULL,'') ON DUPLICATE KEY UPDATE menu_name=VALUES(menu_name), parent_id=VALUES(parent_id), order_num=VALUES(order_num), path=VALUES(path), component=VALUES(component), query=VALUES(query), route_name=VALUES(route_name), is_frame=VALUES(is_frame), is_cache=VALUES(is_cache), menu_type=VALUES(menu_type), visible=VALUES(visible), status=VALUES(status), perms=VALUES(perms), icon=VALUES(icon), update_by="system", update_time=NOW();
INSERT INTO sys_menu (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
VALUES (3836,'导出',3803,6,'',NULL,NULL,'',1,0,'F','0','0','system:customer:export','','','2026-04-09 09:58:39','',NULL,'') ON DUPLICATE KEY UPDATE menu_name=VALUES(menu_name), parent_id=VALUES(parent_id), order_num=VALUES(order_num), path=VALUES(path), component=VALUES(component), query=VALUES(query), route_name=VALUES(route_name), is_frame=VALUES(is_frame), is_cache=VALUES(is_cache), menu_type=VALUES(menu_type), visible=VALUES(visible), status=VALUES(status), perms=VALUES(perms), icon=VALUES(icon), update_by="system", update_time=NOW();
INSERT INTO sys_menu (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
VALUES (3837,'补丁任务',3600,3,'task',NULL,NULL,'',1,0,'C','0','0','system:patchTask:list','#','admin','2026-04-09 16:01:10','',NULL,'补丁任务菜单') ON DUPLICATE KEY UPDATE menu_name=VALUES(menu_name), parent_id=VALUES(parent_id), order_num=VALUES(order_num), path=VALUES(path), component=VALUES(component), query=VALUES(query), route_name=VALUES(route_name), is_frame=VALUES(is_frame), is_cache=VALUES(is_cache), menu_type=VALUES(menu_type), visible=VALUES(visible), status=VALUES(status), perms=VALUES(perms), icon=VALUES(icon), update_by="system", update_time=NOW();
INSERT INTO sys_menu (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
VALUES (3838,'补丁任务查询',3837,1,'',NULL,NULL,'',1,0,'F','0','0','system:patchTask:list','#','admin','2026-04-09 16:01:10','',NULL,'') ON DUPLICATE KEY UPDATE menu_name=VALUES(menu_name), parent_id=VALUES(parent_id), order_num=VALUES(order_num), path=VALUES(path), component=VALUES(component), query=VALUES(query), route_name=VALUES(route_name), is_frame=VALUES(is_frame), is_cache=VALUES(is_cache), menu_type=VALUES(menu_type), visible=VALUES(visible), status=VALUES(status), perms=VALUES(perms), icon=VALUES(icon), update_by="system", update_time=NOW();
INSERT INTO sys_menu (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
VALUES (3839,'补丁任务新增',3837,2,'',NULL,NULL,'',1,0,'F','0','0','system:patchTask:add','#','admin','2026-04-09 16:01:10','',NULL,'') ON DUPLICATE KEY UPDATE menu_name=VALUES(menu_name), parent_id=VALUES(parent_id), order_num=VALUES(order_num), path=VALUES(path), component=VALUES(component), query=VALUES(query), route_name=VALUES(route_name), is_frame=VALUES(is_frame), is_cache=VALUES(is_cache), menu_type=VALUES(menu_type), visible=VALUES(visible), status=VALUES(status), perms=VALUES(perms), icon=VALUES(icon), update_by="system", update_time=NOW();
INSERT INTO sys_menu (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
VALUES (3840,'补丁任务修改',3837,3,'',NULL,NULL,'',1,0,'F','0','0','system:patchTask:edit','#','admin','2026-04-09 16:01:10','',NULL,'') ON DUPLICATE KEY UPDATE menu_name=VALUES(menu_name), parent_id=VALUES(parent_id), order_num=VALUES(order_num), path=VALUES(path), component=VALUES(component), query=VALUES(query), route_name=VALUES(route_name), is_frame=VALUES(is_frame), is_cache=VALUES(is_cache), menu_type=VALUES(menu_type), visible=VALUES(visible), status=VALUES(status), perms=VALUES(perms), icon=VALUES(icon), update_by="system", update_time=NOW();
INSERT INTO sys_menu (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
VALUES (3841,'补丁任务删除',3837,4,'',NULL,NULL,'',1,0,'F','0','0','system:patchTask:remove','#','admin','2026-04-09 16:01:10','',NULL,'') ON DUPLICATE KEY UPDATE menu_name=VALUES(menu_name), parent_id=VALUES(parent_id), order_num=VALUES(order_num), path=VALUES(path), component=VALUES(component), query=VALUES(query), route_name=VALUES(route_name), is_frame=VALUES(is_frame), is_cache=VALUES(is_cache), menu_type=VALUES(menu_type), visible=VALUES(visible), status=VALUES(status), perms=VALUES(perms), icon=VALUES(icon), update_by="system", update_time=NOW();
INSERT INTO sys_menu (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
VALUES (3850,'售后问题',0,6,'issue',NULL,NULL,'',1,0,'M','0','0','','tool','admin','2026-04-14 11:59:54','',NULL,'') ON DUPLICATE KEY UPDATE menu_name=VALUES(menu_name), parent_id=VALUES(parent_id), order_num=VALUES(order_num), path=VALUES(path), component=VALUES(component), query=VALUES(query), route_name=VALUES(route_name), is_frame=VALUES(is_frame), is_cache=VALUES(is_cache), menu_type=VALUES(menu_type), visible=VALUES(visible), status=VALUES(status), perms=VALUES(perms), icon=VALUES(icon), update_by="system", update_time=NOW();
INSERT INTO sys_menu (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
VALUES (3851,'问题清单',3850,1,'list',NULL,NULL,'',1,0,'C','0','0','system:issue:list','#','admin','2026-04-14 11:59:54','',NULL,'') ON DUPLICATE KEY UPDATE menu_name=VALUES(menu_name), parent_id=VALUES(parent_id), order_num=VALUES(order_num), path=VALUES(path), component=VALUES(component), query=VALUES(query), route_name=VALUES(route_name), is_frame=VALUES(is_frame), is_cache=VALUES(is_cache), menu_type=VALUES(menu_type), visible=VALUES(visible), status=VALUES(status), perms=VALUES(perms), icon=VALUES(icon), update_by="system", update_time=NOW();
INSERT INTO sys_menu (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
VALUES (3852,'问题异常',3850,2,'anomaly',NULL,NULL,'',1,0,'C','0','0','system:issueAnomaly:list','#','admin','2026-04-14 11:59:54','',NULL,'') ON DUPLICATE KEY UPDATE menu_name=VALUES(menu_name), parent_id=VALUES(parent_id), order_num=VALUES(order_num), path=VALUES(path), component=VALUES(component), query=VALUES(query), route_name=VALUES(route_name), is_frame=VALUES(is_frame), is_cache=VALUES(is_cache), menu_type=VALUES(menu_type), visible=VALUES(visible), status=VALUES(status), perms=VALUES(perms), icon=VALUES(icon), update_by="system", update_time=NOW();
INSERT INTO sys_menu (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
VALUES (3861,'查看',3851,1,'',NULL,NULL,'',1,0,'F','0','0','system:issue:query','#','admin','2026-04-14 11:59:54','',NULL,'') ON DUPLICATE KEY UPDATE menu_name=VALUES(menu_name), parent_id=VALUES(parent_id), order_num=VALUES(order_num), path=VALUES(path), component=VALUES(component), query=VALUES(query), route_name=VALUES(route_name), is_frame=VALUES(is_frame), is_cache=VALUES(is_cache), menu_type=VALUES(menu_type), visible=VALUES(visible), status=VALUES(status), perms=VALUES(perms), icon=VALUES(icon), update_by="system", update_time=NOW();
INSERT INTO sys_menu (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
VALUES (3862,'新增',3851,2,'',NULL,NULL,'',1,0,'F','0','0','system:issue:add','#','admin','2026-04-14 11:59:54','',NULL,'') ON DUPLICATE KEY UPDATE menu_name=VALUES(menu_name), parent_id=VALUES(parent_id), order_num=VALUES(order_num), path=VALUES(path), component=VALUES(component), query=VALUES(query), route_name=VALUES(route_name), is_frame=VALUES(is_frame), is_cache=VALUES(is_cache), menu_type=VALUES(menu_type), visible=VALUES(visible), status=VALUES(status), perms=VALUES(perms), icon=VALUES(icon), update_by="system", update_time=NOW();
INSERT INTO sys_menu (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
VALUES (3863,'修改',3851,3,'',NULL,NULL,'',1,0,'F','0','0','system:issue:edit','#','admin','2026-04-14 11:59:54','',NULL,'') ON DUPLICATE KEY UPDATE menu_name=VALUES(menu_name), parent_id=VALUES(parent_id), order_num=VALUES(order_num), path=VALUES(path), component=VALUES(component), query=VALUES(query), route_name=VALUES(route_name), is_frame=VALUES(is_frame), is_cache=VALUES(is_cache), menu_type=VALUES(menu_type), visible=VALUES(visible), status=VALUES(status), perms=VALUES(perms), icon=VALUES(icon), update_by="system", update_time=NOW();
INSERT INTO sys_menu (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
VALUES (3864,'删除',3851,4,'',NULL,NULL,'',1,0,'F','0','0','system:issue:remove','#','admin','2026-04-14 11:59:54','',NULL,'') ON DUPLICATE KEY UPDATE menu_name=VALUES(menu_name), parent_id=VALUES(parent_id), order_num=VALUES(order_num), path=VALUES(path), component=VALUES(component), query=VALUES(query), route_name=VALUES(route_name), is_frame=VALUES(is_frame), is_cache=VALUES(is_cache), menu_type=VALUES(menu_type), visible=VALUES(visible), status=VALUES(status), perms=VALUES(perms), icon=VALUES(icon), update_by="system", update_time=NOW();
INSERT INTO sys_menu (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
VALUES (3865,'导入',3851,5,'',NULL,NULL,'',1,0,'F','0','0','system:issue:import','#','admin','2026-04-14 11:59:54','',NULL,'') ON DUPLICATE KEY UPDATE menu_name=VALUES(menu_name), parent_id=VALUES(parent_id), order_num=VALUES(order_num), path=VALUES(path), component=VALUES(component), query=VALUES(query), route_name=VALUES(route_name), is_frame=VALUES(is_frame), is_cache=VALUES(is_cache), menu_type=VALUES(menu_type), visible=VALUES(visible), status=VALUES(status), perms=VALUES(perms), icon=VALUES(icon), update_by="system", update_time=NOW();
INSERT INTO sys_menu (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
VALUES (3866,'导出',3851,6,'',NULL,NULL,'',1,0,'F','0','0','system:issue:export','#','admin','2026-04-14 11:59:54','',NULL,'') ON DUPLICATE KEY UPDATE menu_name=VALUES(menu_name), parent_id=VALUES(parent_id), order_num=VALUES(order_num), path=VALUES(path), component=VALUES(component), query=VALUES(query), route_name=VALUES(route_name), is_frame=VALUES(is_frame), is_cache=VALUES(is_cache), menu_type=VALUES(menu_type), visible=VALUES(visible), status=VALUES(status), perms=VALUES(perms), icon=VALUES(icon), update_by="system", update_time=NOW();
INSERT INTO sys_menu (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
VALUES (3871,'查看',3852,1,'',NULL,NULL,'',1,0,'F','0','0','system:issueAnomaly:query','#','admin','2026-04-14 11:59:54','',NULL,'') ON DUPLICATE KEY UPDATE menu_name=VALUES(menu_name), parent_id=VALUES(parent_id), order_num=VALUES(order_num), path=VALUES(path), component=VALUES(component), query=VALUES(query), route_name=VALUES(route_name), is_frame=VALUES(is_frame), is_cache=VALUES(is_cache), menu_type=VALUES(menu_type), visible=VALUES(visible), status=VALUES(status), perms=VALUES(perms), icon=VALUES(icon), update_by="system", update_time=NOW();
INSERT INTO sys_menu (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
VALUES (3872,'提交进展',3852,2,'',NULL,NULL,'',1,0,'F','0','0','system:issueAnomaly:progress','#','admin','2026-04-14 11:59:54','',NULL,'') ON DUPLICATE KEY UPDATE menu_name=VALUES(menu_name), parent_id=VALUES(parent_id), order_num=VALUES(order_num), path=VALUES(path), component=VALUES(component), query=VALUES(query), route_name=VALUES(route_name), is_frame=VALUES(is_frame), is_cache=VALUES(is_cache), menu_type=VALUES(menu_type), visible=VALUES(visible), status=VALUES(status), perms=VALUES(perms), icon=VALUES(icon), update_by="system", update_time=NOW();
INSERT INTO sys_menu (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
VALUES (3873,'领导批注',3852,3,'',NULL,NULL,'',1,0,'F','0','0','system:issueAnomaly:note','#','admin','2026-04-14 11:59:54','',NULL,'') ON DUPLICATE KEY UPDATE menu_name=VALUES(menu_name), parent_id=VALUES(parent_id), order_num=VALUES(order_num), path=VALUES(path), component=VALUES(component), query=VALUES(query), route_name=VALUES(route_name), is_frame=VALUES(is_frame), is_cache=VALUES(is_cache), menu_type=VALUES(menu_type), visible=VALUES(visible), status=VALUES(status), perms=VALUES(perms), icon=VALUES(icon), update_by="system", update_time=NOW();
INSERT INTO sys_menu (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
VALUES (3875,'看板数据',3000,1,'','',NULL,'',1,0,'F','0','0','system:dashboard:list','#','',NULL,'',NULL,'') ON DUPLICATE KEY UPDATE menu_name=VALUES(menu_name), parent_id=VALUES(parent_id), order_num=VALUES(order_num), path=VALUES(path), component=VALUES(component), query=VALUES(query), route_name=VALUES(route_name), is_frame=VALUES(is_frame), is_cache=VALUES(is_cache), menu_type=VALUES(menu_type), visible=VALUES(visible), status=VALUES(status), perms=VALUES(perms), icon=VALUES(icon), update_by="system", update_time=NOW();

-- System administrator role gets every configured menu/action permission.
INSERT IGNORE INTO sys_role_menu (role_id, menu_id)
SELECT r.role_id, m.menu_id
FROM sys_role r
CROSS JOIN sys_menu m
WHERE r.role_key = 'sysadmin'
  AND r.del_flag = '0';

-- 预测分析授权：与已完成分析(3104)一致，授予 director(10)/manager(11)/team_lead(12)
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`)
SELECT r.role_id, m.menu_id
FROM (SELECT 10 AS role_id UNION ALL SELECT 11 UNION ALL SELECT 12) r
CROSS JOIN (SELECT 3120 AS menu_id UNION ALL SELECT 3121 UNION ALL SELECT 3122 UNION ALL SELECT 3123) m;

-- 线索动作预测向全部有效业务角色开放查询、上传和编辑；后端按实名全量/本人范围再次校验。
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`)
SELECT r.role_id, m.menu_id FROM sys_role r
JOIN sys_menu m ON m.menu_id IN (3980,3130,3131,3132,3133)
WHERE r.del_flag='0';

-- 线索动作预测删除仅授予组长及以上，服务端再次校验角色和数据范围。
DELETE rm FROM sys_role_menu rm
JOIN sys_role r ON r.role_id = rm.role_id
WHERE rm.menu_id = 3134
  AND (r.role_key NOT IN ('admin','sysadmin','director','manager','team_lead') OR r.del_flag <> '0' OR r.status <> '0');
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`)
SELECT role_id, 3134 FROM sys_role
WHERE role_key IN ('admin','sysadmin','director','manager','team_lead') AND del_flag = '0' AND status = '0';

-- 普通员工只开放本人预测查看/状态及客户产品编辑、导出；不授予导入/删除/汇总配置。
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`)
SELECT 13, m.menu_id
FROM (SELECT 3100 AS menu_id UNION ALL SELECT 3120 UNION ALL SELECT 3121 UNION ALL SELECT 3123) m;

-- ============================================================
-- Non-admin role permissions (full snapshot, idempotent)
-- director(10) / manager(11) / team_lead(12) / staff(13)
-- 550 grants total - source of truth from dev DB
-- ============================================================
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (10,3000);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (10,3100);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (10,3101);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (10,3102);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (10,3104);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (10,3105);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (10,3107);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (10,3108);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (10,3109);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (10,3110);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (10,3200);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (10,3201);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (10,3202);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (10,3211);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (10,3212);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (10,3213);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (10,3214);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (10,3300);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (10,3301);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (10,3302);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (10,3311);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (10,3312);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (10,3313);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (10,3314);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (10,3315);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (10,3316);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (10,3321);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (10,3322);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (10,3323);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (10,3324);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (10,3326);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (10,3400);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (10,3401);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (10,3402);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (10,3403);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (10,3411);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (10,3412);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (10,3413);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (10,3414);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (10,3415);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (10,3416);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (10,3421);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (10,3422);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (10,3423);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (10,3424);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (10,3431);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (10,3432);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (10,3433);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (10,3500);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (10,3501);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (10,3502);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (10,3503);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (10,3511);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (10,3512);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (10,3513);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (10,3514);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (10,3515);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (10,3516);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (10,3521);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (10,3522);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (10,3523);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (10,3524);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (10,3531);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (10,3532);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (10,3533);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (10,3600);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (10,3601);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (10,3602);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (10,3611);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (10,3612);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (10,3613);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (10,3614);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (10,3615);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (10,3616);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (10,3621);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (10,3622);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (10,3623);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (10,3624);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (10,3700);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (10,3701);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (10,3702);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (10,3703);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (10,3704);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (10,3705);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (10,3706);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (10,3711);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (10,3712);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (10,3713);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (10,3714);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (10,3715);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (10,3716);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (10,3721);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (10,3722);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (10,3723);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (10,3724);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (10,3725);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (10,3726);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (10,3731);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (10,3732);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (10,3733);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (10,3734);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (10,3735);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (10,3736);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (10,3741);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (10,3742);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (10,3743);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (10,3744);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (10,3751);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (10,3752);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (10,3753);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (10,3754);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (10,3755);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (10,3756);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (10,3761);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (10,3762);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (10,3763);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (10,3764);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (10,3765);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (10,3766);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (10,3900);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (10,3901);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (10,3902);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (10,3911);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (10,3912);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (10,3913);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (10,3914);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (10,3915);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (10,3916);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (10,3950);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (10,3951);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (10,3961);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (10,3962);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (10,3963);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (10,3964);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (10,3965);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (10,3966);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (10,3921);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (10,3922);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (10,3923);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (10,3924);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (10,3926);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (10,3800);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (10,3801);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (10,3802);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (10,3811);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (10,3816);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (10,3821);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (10,3837);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (10,3838);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (10,3839);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (10,3840);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (10,3841);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (10,3850);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (10,3851);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (10,3852);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (10,3861);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (10,3862);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (10,3863);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (10,3864);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (10,3865);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (10,3866);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (10,3871);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (10,3872);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (10,3873);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (11,3000);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (11,3100);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (11,3101);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (11,3102);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (11,3104);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (11,3105);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (11,3107);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (11,3108);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (11,3109);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (11,3110);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (11,3200);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (11,3201);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (11,3202);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (11,3211);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (11,3212);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (11,3213);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (11,3214);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (11,3300);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (11,3301);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (11,3302);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (11,3311);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (11,3312);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (11,3313);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (11,3314);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (11,3315);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (11,3316);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (11,3321);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (11,3322);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (11,3323);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (11,3324);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (11,3326);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (11,3400);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (11,3401);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (11,3402);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (11,3403);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (11,3411);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (11,3412);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (11,3413);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (11,3414);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (11,3415);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (11,3416);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (11,3421);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (11,3422);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (11,3423);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (11,3424);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (11,3431);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (11,3432);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (11,3433);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (11,3500);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (11,3501);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (11,3502);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (11,3503);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (11,3511);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (11,3512);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (11,3513);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (11,3514);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (11,3515);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (11,3516);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (11,3521);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (11,3522);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (11,3523);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (11,3524);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (11,3531);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (11,3532);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (11,3533);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (11,3600);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (11,3601);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (11,3602);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (11,3611);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (11,3612);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (11,3613);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (11,3614);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (11,3615);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (11,3616);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (11,3621);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (11,3622);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (11,3623);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (11,3624);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (11,3700);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (11,3701);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (11,3702);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (11,3703);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (11,3704);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (11,3705);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (11,3706);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (11,3711);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (11,3712);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (11,3713);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (11,3714);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (11,3715);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (11,3716);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (11,3721);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (11,3722);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (11,3723);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (11,3724);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (11,3725);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (11,3726);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (11,3731);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (11,3732);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (11,3733);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (11,3734);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (11,3735);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (11,3736);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (11,3741);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (11,3742);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (11,3743);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (11,3744);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (11,3751);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (11,3752);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (11,3753);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (11,3754);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (11,3755);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (11,3756);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (11,3761);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (11,3762);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (11,3763);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (11,3764);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (11,3765);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (11,3766);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (11,3900);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (11,3901);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (11,3902);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (11,3911);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (11,3912);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (11,3913);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (11,3914);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (11,3915);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (11,3916);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (11,3950);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (11,3951);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (11,3961);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (11,3962);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (11,3963);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (11,3964);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (11,3965);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (11,3966);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (11,3921);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (11,3922);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (11,3923);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (11,3924);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (11,3926);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (11,3800);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (11,3801);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (11,3802);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (11,3811);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (11,3816);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (11,3821);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (11,3837);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (11,3838);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (11,3839);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (11,3840);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (11,3841);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (11,3850);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (11,3851);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (11,3852);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (11,3861);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (11,3862);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (11,3863);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (11,3864);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (11,3865);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (11,3866);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (11,3871);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (11,3872);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (11,3873);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (11,3875);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (12,3000);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (12,3100);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (12,3101);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (12,3102);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (12,3104);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (12,3105);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (12,3107);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (12,3108);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (12,3109);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (12,3110);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (12,3200);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (12,3201);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (12,3202);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (12,3211);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (12,3212);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (12,3213);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (12,3214);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (12,3300);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (12,3301);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (12,3302);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (12,3311);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (12,3312);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (12,3313);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (12,3314);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (12,3315);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (12,3316);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (12,3321);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (12,3322);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (12,3323);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (12,3324);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (12,3326);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (12,3400);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (12,3401);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (12,3402);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (12,3403);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (12,3411);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (12,3412);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (12,3413);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (12,3414);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (12,3415);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (12,3416);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (12,3421);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (12,3422);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (12,3423);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (12,3424);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (12,3431);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (12,3432);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (12,3433);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (12,3500);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (12,3501);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (12,3502);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (12,3503);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (12,3511);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (12,3512);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (12,3513);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (12,3514);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (12,3515);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (12,3516);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (12,3521);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (12,3522);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (12,3523);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (12,3524);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (12,3531);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (12,3532);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (12,3533);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (12,3600);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (12,3601);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (12,3602);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (12,3611);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (12,3612);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (12,3613);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (12,3614);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (12,3615);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (12,3616);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (12,3621);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (12,3622);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (12,3623);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (12,3624);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (12,3700);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (12,3701);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (12,3702);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (12,3703);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (12,3704);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (12,3705);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (12,3706);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (12,3711);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (12,3712);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (12,3713);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (12,3714);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (12,3715);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (12,3716);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (12,3721);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (12,3722);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (12,3723);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (12,3724);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (12,3725);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (12,3726);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (12,3731);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (12,3732);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (12,3733);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (12,3734);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (12,3735);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (12,3736);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (12,3741);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (12,3742);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (12,3743);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (12,3744);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (12,3751);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (12,3752);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (12,3753);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (12,3754);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (12,3755);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (12,3756);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (12,3761);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (12,3762);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (12,3763);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (12,3764);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (12,3765);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (12,3766);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (12,3900);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (12,3901);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (12,3902);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (12,3911);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (12,3912);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (12,3913);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (12,3914);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (12,3915);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (12,3916);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (12,3950);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (12,3951);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (12,3961);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (12,3962);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (12,3963);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (12,3964);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (12,3965);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (12,3966);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (12,3921);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (12,3922);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (12,3923);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (12,3924);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (12,3926);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (12,3800);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (12,3801);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (12,3802);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (12,3811);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (12,3816);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (12,3821);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (12,3837);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (12,3838);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (12,3839);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (12,3840);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (12,3841);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (12,3850);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (12,3851);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (12,3852);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (12,3861);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (12,3862);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (12,3863);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (12,3864);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (12,3865);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (12,3866);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (12,3871);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (12,3872);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (12,3873);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (12,3875);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (13,3000);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (13,3300);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (13,3301);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (13,3302);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (13,3311);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (13,3312);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (13,3313);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (13,3315);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (13,3316);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (13,3321);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (13,3322);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (13,3323);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (13,3400);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (13,3401);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (13,3402);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (13,3403);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (13,3411);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (13,3412);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (13,3413);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (13,3415);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (13,3416);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (13,3421);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (13,3422);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (13,3423);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (13,3431);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (13,3432);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (13,3500);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (13,3501);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (13,3502);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (13,3503);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (13,3511);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (13,3512);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (13,3513);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (13,3515);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (13,3516);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (13,3521);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (13,3522);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (13,3523);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (13,3531);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (13,3532);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (13,3600);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (13,3601);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (13,3602);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (13,3611);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (13,3612);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (13,3613);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (13,3615);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (13,3616);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (13,3621);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (13,3622);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (13,3623);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (13,3700);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (13,3701);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (13,3702);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (13,3703);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (13,3704);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (13,3705);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (13,3706);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (13,3711);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (13,3712);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (13,3713);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (13,3715);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (13,3716);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (13,3721);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (13,3722);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (13,3723);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (13,3725);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (13,3726);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (13,3731);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (13,3732);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (13,3733);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (13,3735);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (13,3736);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (13,3741);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (13,3742);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (13,3743);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (13,3751);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (13,3752);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (13,3753);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (13,3755);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (13,3756);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (13,3761);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (13,3762);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (13,3764);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (13,3765);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (13,3766);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (13,3900);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (13,3901);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (13,3902);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (13,3911);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (13,3912);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (13,3913);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (13,3914);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (13,3915);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (13,3916);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (13,3950);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (13,3951);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (13,3961);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (13,3962);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (13,3963);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (13,3964);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (13,3965);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (13,3966);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (13,3921);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (13,3922);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (13,3923);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (13,3924);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (13,3926);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (13,3837);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (13,3838);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (13,3839);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (13,3840);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (13,3850);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (13,3851);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (13,3852);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (13,3861);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (13,3862);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (13,3863);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (13,3865);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (13,3866);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (13,3871);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (13,3872);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (13,3875);

-- Normalize: ensure all leader roles have dashboard (system:dashboard:list)
INSERT IGNORE INTO sys_role_menu (role_id, menu_id)
SELECT r.role_id, m.menu_id
FROM sys_role r
JOIN sys_menu m ON m.perms = 'system:dashboard:list'
WHERE r.role_key IN ('director', 'manager', 'team_lead', 'staff')
  AND r.del_flag = '0';

-- 模块D：变更导入按钮(3434/3534)授予所有已拥有对应变更菜单(3403/3503)的角色
INSERT IGNORE INTO sys_role_menu (role_id, menu_id)
SELECT role_id, 3434 FROM sys_role_menu WHERE menu_id = 3403;
INSERT IGNORE INTO sys_role_menu (role_id, menu_id)
SELECT role_id, 3534 FROM sys_role_menu WHERE menu_id = 3503;

-- ============================================================
-- 模块A：任务下发（顶层菜单 3970 + 权限按钮 3971-3976）
-- ============================================================
INSERT INTO sys_menu (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
VALUES (3970,'任务下发',0,4,'task-dispatch',NULL,NULL,'',1,0,'C','0','0','system:dispatch:list','thunderbolt','','2026-06-23 09:00:00','',NULL,'') ON DUPLICATE KEY UPDATE menu_name=VALUES(menu_name), parent_id=VALUES(parent_id), order_num=VALUES(order_num), path=VALUES(path), menu_type=VALUES(menu_type), perms=VALUES(perms), icon=VALUES(icon), update_by="system", update_time=NOW();
INSERT INTO sys_menu (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
VALUES (3971,'任务查看',3970,1,'',NULL,NULL,'',1,0,'F','0','0','system:dispatch:list','','','2026-06-23 09:00:00','',NULL,'') ON DUPLICATE KEY UPDATE menu_name=VALUES(menu_name), parent_id=VALUES(parent_id), menu_type=VALUES(menu_type), perms=VALUES(perms), update_by="system", update_time=NOW();
INSERT INTO sys_menu (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
VALUES (3972,'任务处理',3970,2,'',NULL,NULL,'',1,0,'F','0','0','system:dispatch:edit','','','2026-06-23 09:00:00','',NULL,'') ON DUPLICATE KEY UPDATE menu_name=VALUES(menu_name), parent_id=VALUES(parent_id), menu_type=VALUES(menu_type), perms=VALUES(perms), update_by="system", update_time=NOW();
INSERT INTO sys_menu (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
VALUES (3973,'任务导出',3970,3,'',NULL,NULL,'',1,0,'F','0','0','system:dispatch:export','','','2026-06-23 09:00:00','',NULL,'') ON DUPLICATE KEY UPDATE menu_name=VALUES(menu_name), parent_id=VALUES(parent_id), menu_type=VALUES(menu_type), perms=VALUES(perms), update_by="system", update_time=NOW();
INSERT INTO sys_menu (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
VALUES (3974,'任务导入',3970,4,'',NULL,NULL,'',1,0,'F','0','0','system:dispatch:import','','','2026-06-23 09:00:00','',NULL,'') ON DUPLICATE KEY UPDATE menu_name=VALUES(menu_name), parent_id=VALUES(parent_id), menu_type=VALUES(menu_type), perms=VALUES(perms), update_by="system", update_time=NOW();
INSERT INTO sys_menu (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
VALUES (3975,'生成下发',3970,5,'',NULL,NULL,'',1,0,'F','0','0','system:dispatch:add','','','2026-06-23 09:00:00','',NULL,'') ON DUPLICATE KEY UPDATE menu_name=VALUES(menu_name), parent_id=VALUES(parent_id), menu_type=VALUES(menu_type), perms=VALUES(perms), update_by="system", update_time=NOW();
INSERT INTO sys_menu (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
VALUES (3976,'任务删除',3970,6,'',NULL,NULL,'',1,0,'F','0','0','system:dispatch:remove','','','2026-06-23 09:00:00','',NULL,'') ON DUPLICATE KEY UPDATE menu_name=VALUES(menu_name), parent_id=VALUES(parent_id), menu_type=VALUES(menu_type), perms=VALUES(perms), update_by="system", update_time=NOW();

-- 授权：所有非超管角色获得 任务下发菜单 + 查看/处理/导出（人人可见我的任务/台账）
INSERT IGNORE INTO sys_role_menu (role_id, menu_id)
SELECT r.role_id, m.menu_id
FROM sys_role r
JOIN sys_menu m ON m.menu_id IN (3970, 3971, 3972, 3973)
WHERE r.del_flag = '0' AND r.role_id != 1;
-- 授权：领导角色额外获得 导入/生成下发/删除（导入分析、下发计划仅领导）
INSERT IGNORE INTO sys_role_menu (role_id, menu_id)
SELECT r.role_id, m.menu_id
FROM sys_role r
JOIN sys_menu m ON m.menu_id IN (3974, 3975, 3976)
WHERE r.del_flag = '0' AND r.role_key IN ('director', 'manager', 'team_lead');

-- ============================================================
-- 增补-1：删除旧「任务下发」3200 菜单组（system:taskDispatch:* 无现行控制器权限），
-- 避免与新版 3970「任务下发」重复；3837 族（system:patchTask:*）保留。
-- ============================================================
DELETE FROM sys_role_menu WHERE menu_id IN (3200, 3201, 3202, 3211, 3212, 3213, 3214);
DELETE FROM sys_menu WHERE menu_id IN (3200, 3201, 3202, 3211, 3212, 3213, 3214);

-- ============================================================
-- 商务推广：顶级菜单、主数据权限、admin任务下发权限
-- ============================================================
INSERT INTO sys_menu (`menu_id`,`menu_name`,`parent_id`,`order_num`,`path`,`component`,`query`,`route_name`,`is_frame`,`is_cache`,`menu_type`,`visible`,`status`,`perms`,`icon`,`create_by`,`create_time`,`update_by`,`update_time`,`remark`)
VALUES (3980,'商务推广',0,12,'business-promotion',NULL,NULL,'',1,0,'M','0','0','','rise','system',NOW(),'system',NOW(),'商务推广顶级模块')
ON DUPLICATE KEY UPDATE menu_name=VALUES(menu_name),parent_id=VALUES(parent_id),order_num=VALUES(order_num),path=VALUES(path),menu_type=VALUES(menu_type),visible=VALUES(visible),status=VALUES(status),icon=VALUES(icon),update_by='system',update_time=NOW();
INSERT INTO sys_menu (`menu_id`,`menu_name`,`parent_id`,`order_num`,`path`,`component`,`query`,`route_name`,`is_frame`,`is_cache`,`menu_type`,`visible`,`status`,`perms`,`icon`,`create_by`,`create_time`,`update_by`,`update_time`,`remark`)
VALUES (3981,'商务推广信息',3980,1,'list',NULL,NULL,'',1,0,'C','0','0','system:businessPromotion:list','','system',NOW(),'system',NOW(),'商务推广信息页')
ON DUPLICATE KEY UPDATE menu_name=VALUES(menu_name),parent_id=VALUES(parent_id),order_num=VALUES(order_num),path=VALUES(path),menu_type=VALUES(menu_type),perms=VALUES(perms),update_by='system',update_time=NOW();
INSERT INTO sys_menu (`menu_id`,`menu_name`,`parent_id`,`order_num`,`path`,`component`,`query`,`route_name`,`is_frame`,`is_cache`,`menu_type`,`visible`,`status`,`perms`,`icon`,`create_by`,`create_time`,`update_by`,`update_time`,`remark`) VALUES
(3982,'商务推广查询',3981,1,'',NULL,NULL,'',1,0,'F','0','0','system:businessPromotion:query','','system',NOW(),'system',NOW(),''),
(3983,'商务推广新增',3981,2,'',NULL,NULL,'',1,0,'F','0','0','system:businessPromotion:add','','system',NOW(),'system',NOW(),''),
(3984,'商务推广修改',3981,3,'',NULL,NULL,'',1,0,'F','0','0','system:businessPromotion:edit','','system',NOW(),'system',NOW(),''),
(3985,'商务推广导入',3981,4,'',NULL,NULL,'',1,0,'F','0','0','system:businessPromotion:import','','system',NOW(),'system',NOW(),''),
(3986,'商务推广导出',3981,5,'',NULL,NULL,'',1,0,'F','0','0','system:businessPromotion:export','','system',NOW(),'system',NOW(),''),
(3987,'商务推广列表',3981,6,'',NULL,NULL,'',1,0,'F','0','0','system:businessPromotion:list','','system',NOW(),'system',NOW(),''),
(3988,'商务推广删除',3981,7,'',NULL,NULL,'',1,0,'F','0','0','system:businessPromotion:remove','','system',NOW(),'system',NOW(),'仅admin')
ON DUPLICATE KEY UPDATE menu_name=VALUES(menu_name),parent_id=VALUES(parent_id),order_num=VALUES(order_num),menu_type=VALUES(menu_type),perms=VALUES(perms),update_by='system',update_time=NOW();

-- 任务下发页内的商务推广页签不单独形成侧边菜单，仅配置接口权限。
INSERT INTO sys_menu (`menu_id`,`menu_name`,`parent_id`,`order_num`,`path`,`component`,`query`,`route_name`,`is_frame`,`is_cache`,`menu_type`,`visible`,`status`,`perms`,`icon`,`create_by`,`create_time`,`update_by`,`update_time`,`remark`) VALUES
(3991,'商务推广任务查看',3970,21,'',NULL,NULL,'',1,0,'F','1','0','system:businessPromotionTask:list','','system',NOW(),'system',NOW(),'仅admin'),
(3992,'商务推广任务新增',3970,22,'',NULL,NULL,'',1,0,'F','1','0','system:businessPromotionTask:add','','system',NOW(),'system',NOW(),'仅admin'),
(3993,'商务推广任务处理',3970,23,'',NULL,NULL,'',1,0,'F','1','0','system:businessPromotionTask:edit','','system',NOW(),'system',NOW(),'仅admin'),
(3994,'商务推广待办删除',3970,24,'',NULL,NULL,'',1,0,'F','1','0','system:businessPromotionTask:remove','','system',NOW(),'system',NOW(),'仅admin')
ON DUPLICATE KEY UPDATE menu_name=VALUES(menu_name),parent_id=VALUES(parent_id),order_num=VALUES(order_num),menu_type=VALUES(menu_type),visible=VALUES(visible),status=VALUES(status),perms=VALUES(perms),update_by='system',update_time=NOW();

-- 全体有效业务角色：查询、新增、修改、导入、导出、周报提交；不授予删除。
INSERT IGNORE INTO sys_role_menu (role_id, menu_id)
SELECT r.role_id, m.menu_id FROM sys_role r
JOIN sys_menu m ON m.menu_id IN (3980,3981,3982,3983,3984,3985,3986,3987)
WHERE r.del_flag='0';

-- admin/sysadmin：主数据删除和商务推广任务全权限。
INSERT IGNORE INTO sys_role_menu (role_id, menu_id)
SELECT r.role_id, m.menu_id FROM sys_role r
JOIN sys_menu m ON m.menu_id IN (3988,3991,3992,3993,3994)
WHERE r.del_flag='0' AND r.role_key IN ('admin','sysadmin');

-- 移除已替代的字段维护入口与授权。
DELETE FROM sys_role_menu WHERE menu_id IN (4900,4901,4902);
DELETE FROM sys_menu WHERE menu_id IN (4900,4901,4902);

-- ============================================================
-- 线索跟进：商务推广下二级菜单及功能权限
-- ============================================================
INSERT INTO sys_menu (`menu_id`,`menu_name`,`parent_id`,`order_num`,`path`,`component`,`query`,`route_name`,`is_frame`,`is_cache`,`menu_type`,`visible`,`status`,`perms`,`icon`,`create_by`,`create_time`,`update_by`,`update_time`,`remark`)
VALUES (4000,'线索跟进',3980,2,'lead-follow-up',NULL,NULL,'',1,0,'C','0','0','system:businessLead:list','','system',NOW(),'system',NOW(),'商务推广下线索跟进模块')
ON DUPLICATE KEY UPDATE menu_name=VALUES(menu_name),parent_id=VALUES(parent_id),order_num=VALUES(order_num),path=VALUES(path),menu_type=VALUES(menu_type),visible=VALUES(visible),status=VALUES(status),perms=VALUES(perms),update_by='system',update_time=NOW(),remark=VALUES(remark);

INSERT INTO sys_menu (`menu_id`,`menu_name`,`parent_id`,`order_num`,`path`,`component`,`query`,`route_name`,`is_frame`,`is_cache`,`menu_type`,`visible`,`status`,`perms`,`icon`,`create_by`,`create_time`,`update_by`,`update_time`,`remark`) VALUES
(4001,'线索跟进查询',4000,1,'',NULL,NULL,'',1,0,'F','0','0','system:businessLead:query','','system',NOW(),'system',NOW(),''),
(4002,'线索跟进修改',4000,2,'',NULL,NULL,'',1,0,'F','0','0','system:businessLead:edit','','system',NOW(),'system',NOW(),''),
(4003,'线索跟进导入',4000,3,'',NULL,NULL,'',1,0,'F','0','0','system:businessLead:import','','system',NOW(),'system',NOW(),''),
(4004,'线索跟进导出',4000,4,'',NULL,NULL,'',1,0,'F','0','0','system:businessLead:export','','system',NOW(),'system',NOW(),''),
(4005,'线索跟进删除',4000,5,'',NULL,NULL,'',1,0,'F','0','0','system:businessLead:remove','','system',NOW(),'system',NOW(),'组长及以上')
ON DUPLICATE KEY UPDATE menu_name=VALUES(menu_name),parent_id=VALUES(parent_id),order_num=VALUES(order_num),menu_type=VALUES(menu_type),visible=VALUES(visible),status=VALUES(status),perms=VALUES(perms),update_by='system',update_time=NOW(),remark=VALUES(remark);

-- 全体有效业务角色：菜单、查询、修改、导入、导出；不授予删除。
INSERT IGNORE INTO sys_role_menu (role_id, menu_id)
SELECT r.role_id, m.menu_id FROM sys_role r
JOIN sys_menu m ON m.menu_id IN (3980,4000,4001,4002,4003,4004)
WHERE r.del_flag='0';

-- 组长及以上和管理员：删除权限，具体数据范围仍由后端校验。
DELETE rm FROM sys_role_menu rm
JOIN sys_role r ON r.role_id = rm.role_id
WHERE rm.menu_id = 4005
  AND r.role_key NOT IN ('admin','sysadmin','data_entry','director','manager','team_lead');
INSERT IGNORE INTO sys_role_menu (role_id, menu_id)
SELECT r.role_id, m.menu_id FROM sys_role r
JOIN sys_menu m ON m.menu_id = 4005
WHERE r.del_flag='0' AND r.role_key IN ('admin','sysadmin','data_entry','director','manager','team_lead');

-- ============================================================
-- 中标信息：商务推广下三级子模块及功能权限
-- ============================================================
INSERT INTO sys_menu (`menu_id`,`menu_name`,`parent_id`,`order_num`,`path`,`component`,`query`,`route_name`,`is_frame`,`is_cache`,`menu_type`,`visible`,`status`,`perms`,`icon`,`create_by`,`create_time`,`update_by`,`update_time`,`remark`)
VALUES (4010,'中标信息',3980,3,'bid-info',NULL,NULL,'',1,0,'C','0','0','system:bidInfo:list','','system',NOW(),'system',NOW(),'商务推广下中标信息模块')
ON DUPLICATE KEY UPDATE menu_name=VALUES(menu_name),parent_id=VALUES(parent_id),order_num=VALUES(order_num),path=VALUES(path),menu_type=VALUES(menu_type),visible=VALUES(visible),status=VALUES(status),perms=VALUES(perms),update_by='system',update_time=NOW(),remark=VALUES(remark);

INSERT INTO sys_menu (`menu_id`,`menu_name`,`parent_id`,`order_num`,`path`,`component`,`query`,`route_name`,`is_frame`,`is_cache`,`menu_type`,`visible`,`status`,`perms`,`icon`,`create_by`,`create_time`,`update_by`,`update_time`,`remark`) VALUES
(4011,'中标信息查询',4010,1,'',NULL,NULL,'',1,0,'F','0','0','system:bidInfo:query','','system',NOW(),'system',NOW(),''),
(4012,'中标信息新增',4010,2,'',NULL,NULL,'',1,0,'F','0','0','system:bidInfo:add','','system',NOW(),'system',NOW(),''),
(4013,'中标信息修改',4010,3,'',NULL,NULL,'',1,0,'F','0','0','system:bidInfo:edit','','system',NOW(),'system',NOW(),''),
(4014,'中标信息导入',4010,4,'',NULL,NULL,'',1,0,'F','0','0','system:bidInfo:import','','system',NOW(),'system',NOW(),'含本年导入和上年历史导入'),
(4015,'中标信息导出',4010,5,'',NULL,NULL,'',1,0,'F','0','0','system:bidInfo:export','','system',NOW(),'system',NOW(),''),
(4016,'中标信息删除',4010,6,'',NULL,NULL,'',1,0,'F','0','0','system:bidInfo:remove','','system',NOW(),'system',NOW(),'组长级以上')
ON DUPLICATE KEY UPDATE menu_name=VALUES(menu_name),parent_id=VALUES(parent_id),order_num=VALUES(order_num),menu_type=VALUES(menu_type),visible=VALUES(visible),status=VALUES(status),perms=VALUES(perms),update_by='system',update_time=NOW(),remark=VALUES(remark);

-- 清理旧授权：中标信息页面及功能只对组长级以上和管理员开放。
DELETE rm FROM sys_role_menu rm
JOIN sys_role r ON r.role_id = rm.role_id
WHERE rm.menu_id IN (4010,4011,4012,4013,4014,4015,4016)
  AND r.role_key NOT IN ('admin','sysadmin','director','manager','team_lead');

-- 组长级以上和管理员拥有中标信息全部功能；组长的新增和删除范围由后端校验。
INSERT IGNORE INTO sys_role_menu (role_id, menu_id)
SELECT r.role_id, m.menu_id FROM sys_role r
JOIN sys_menu m ON m.menu_id IN (3980,4010,4011,4012,4013,4014,4015,4016)
WHERE r.del_flag='0' AND r.role_key IN ('admin','sysadmin','director','manager','team_lead');

-- 我的待办仅 admin 可见；放在通用授权之后，清理其他角色的历史及通用授权。
DELETE rm FROM sys_role_menu rm
JOIN sys_role r ON r.role_id = rm.role_id
WHERE rm.menu_id = 3001 AND r.role_key <> 'admin';
INSERT IGNORE INTO sys_role_menu (role_id, menu_id)
SELECT r.role_id, m.menu_id FROM sys_role r
CROSS JOIN (SELECT 3001 AS menu_id) m
WHERE r.role_key = 'admin' AND r.del_flag = '0';


COMMIT;

-- === FIELD_MAINTENANCE_RULES_BEGIN ===
-- 表头及下拉设置有效配置快照：不包含业务数据；首次部署生效，不覆盖目标库已有启用规则。
-- configuration_revision: 5
-- crm_business_lead:promotion_product: {"type": "ENUM", "options": [{"id": "original_0", "value": "版本升级类"}, {"id": "original_1", "value": "新品推广-S金数"}, {"id": "original_2", "value": "新品推广-财务公司EAST"}, {"id": "original_3", "value": "新品推广-数据治理"}, {"id": "original_4", "value": "新品推广-统一监管报送"}, {"id": "original_5", "value": "新品推广-一表通"}, {"id": "original_6", "value": "新品推广-征信"}, {"id": "original_7", "value": "功能改造类"}, {"id": "original_8", "value": "接口改造类"}, {"id": "1c9dfa73-d4cf-4978-be77-7f42c60bc470", "value": "新品推广-金数智核"}], "fieldKey": "promotionProduct", "required": false}
INSERT INTO crm_field_rule(rule_key,rule_json,version,enabled,update_by) VALUES(CONVERT(0x63726d5f627573696e6573735f6c6561643a70726f6d6f74696f6e5f70726f64756374 USING utf8mb4),CONVERT(0x7b2274797065223a2022454e554d222c20226f7074696f6e73223a205b7b226964223a20226f726967696e616c5f30222c202276616c7565223a2022e78988e69cace58d87e7baa7e7b1bb227d2c207b226964223a20226f726967696e616c5f31222c202276616c7565223a2022e696b0e59381e68ea8e5b9bf2d53e98791e695b0227d2c207b226964223a20226f726967696e616c5f32222c202276616c7565223a2022e696b0e59381e68ea8e5b9bf2de8b4a2e58aa1e585ace58fb845415354227d2c207b226964223a20226f726967696e616c5f33222c202276616c7565223a2022e696b0e59381e68ea8e5b9bf2de695b0e68daee6b2bbe79086227d2c207b226964223a20226f726967696e616c5f34222c202276616c7565223a2022e696b0e59381e68ea8e5b9bf2de7bb9fe4b880e79b91e7aea1e68aa5e98081227d2c207b226964223a20226f726967696e616c5f35222c202276616c7565223a2022e696b0e59381e68ea8e5b9bf2de4b880e8a1a8e9809a227d2c207b226964223a20226f726967696e616c5f36222c202276616c7565223a2022e696b0e59381e68ea8e5b9bf2de5be81e4bfa1227d2c207b226964223a20226f726967696e616c5f37222c202276616c7565223a2022e58a9fe883bde694b9e980a0e7b1bb227d2c207b226964223a20226f726967696e616c5f38222c202276616c7565223a2022e68ea5e58fa3e694b9e980a0e7b1bb227d2c207b226964223a202231633964666137332d643463662d343937382d626537372d376634326336306263343730222c202276616c7565223a2022e696b0e59381e68ea8e5b9bf2de98791e695b0e699bae6a0b8227d5d2c20226669656c644b6579223a202270726f6d6f74696f6e50726f64756374222c20227265717569726564223a2066616c73657d USING utf8mb4),5,1,CONVERT(0x61646d696e USING utf8mb4))
ON DUPLICATE KEY UPDATE rule_json=IF(enabled=0,VALUES(rule_json),rule_json),version=IF(enabled=0,VALUES(version),version),update_by=IF(enabled=0,VALUES(update_by),update_by),enabled=1;
UPDATE crm_field_rule SET version=GREATEST(version,5) WHERE rule_key='__revision__';

-- 清理已下线的运维补丁版本号自定义表头。
UPDATE crm_field_rule SET rule_json = JSON_REMOVE(rule_json, '$.opsPatchVersion')
WHERE rule_key IN ('__headers__:patch', '__headers__:patchAnomaly')
  AND JSON_CONTAINS_PATH(rule_json, 'one', '$.opsPatchVersion');
INSERT INTO crm_sign_forecast_settings(id,fields_json,version) VALUES(1,CONVERT(0x5b7b226b6579223a22637573746f6d65724e616d65222c226c6162656c223a22e5aea2e688b7e5908de7a7b0222c2274797065223a2274657874222c226f7074696f6e73223a5b5d2c226564697461626c65223a66616c73657d2c7b226b6579223a22736572766963654d616e61676572222c226c6162656c223a22e5aea2e69c8de4b893e59198222c2274797065223a2274657874222c226f7074696f6e73223a5b5d2c226564697461626c65223a66616c73657d2c7b226b6579223a2270726f647563744e616d65222c226c6162656c223a22e4baa7e59381e5908de7a7b0222c2274797065223a2274657874222c226f7074696f6e73223a5b5d2c226564697461626c65223a66616c73657d2c7b226b6579223a226f726967696e616c5573616765222c226c6162656c223a22e58e9fe5a78be59ca8e794a8e78ab6e68081222c2274797065223a2274657874222c226f7074696f6e73223a5b5d2c226564697461626c65223a66616c73657d2c7b226b6579223a226f726967696e616c52656d61726b222c226c6162656c223a22e5a487e6b3a8e8afb4e6988e222c2274797065223a2274657874222c226f7074696f6e73223a5b5d2c226564697461626c65223a66616c73657d2c7b226b6579223a227573616765537461747573222c226c6162656c223a22e59ca8e794a8e78ab6e68081222c2274797065223a22656e756d222c226f7074696f6e73223a5b22e59ca8e794a8222c22e5819ce794a8225d2c226564697461626c65223a747275657d2c7b226b6579223a227369676e65644c61737459656172222c226c6162656c223a223236e5b9b4e698afe590a6e7adbee7bdb2222c2274797065223a22656e756d222c226f7074696f6e73223a5b22e698af222c22e590a6225d2c226564697461626c65223a66616c73657d2c7b226b6579223a227369676e6564416d6f756e74222c226c6162656c223a223236e5b9b4e7adbee7bdb2e98791e9a29d222c2274797065223a22616d6f756e74222c226f7074696f6e73223a5b5d2c226564697461626c65223a66616c73657d2c7b226b6579223a22686973746f72795374617274222c226c6162656c223a22e58e86e58fb2e7bbb4e68aa4e5bc80e5a78be697a5e69c9f222c2274797065223a2264617465222c226f7074696f6e73223a5b5d2c226564697461626c65223a66616c73657d2c7b226b6579223a22686973746f7279456e64222c226c6162656c223a22e58e86e58fb2e7bbb4e68aa4e7bb93e69d9fe697a5e69c9f222c2274797065223a2264617465222c226f7074696f6e73223a5b5d2c226564697461626c65223a66616c73657d2c7b226b6579223a22666f726563617374537461747573222c226c6162656c223a223237e5b9b4e9a284e8aea1e5ae8ce68890e7adbee7bdb2e68385e586b528e4b88be68b89e6a186efbc89222c2274797065223a22656e756d222c226f7074696f6e73223a5b223237e5b9b4e882afe5ae9ae883bde7adbee7bdb2222c22e4b880e5ae9ae4b88de883bde7adbee7bdb2222c223237e5b9b4e58fafe883bde883bde7adbee7bdb2225d2c226564697461626c65223a747275657d2c7b226b6579223a226d61696e7461696e54797065222c226c6162656c223a22e7bbb4e68aa4e5b19ee680a75c6eefbc88e4b88be68b89e6a186efbc89222c2274797065223a22656e756d222c226f7074696f6e73223a5b22e5bbb6e7bbade680a7e7bbb4e68aa4222c22e696b0e5a29ee5aea2e688b72fe4baa7e59381e7bbb4e68aa42de5858de7bbb4e588b0e69c9f222c22e696b0e5a29ee5aea2e688b72fe4baa7e59381e7bbb4e68aa42de58e86e58fb2e4b88de7adbee7bdb2222c22e4b88de5868de7adbe2de8bf9ee7adbee5a49ae5b9b4222c22e4b88de5868de7adbe2de5819ce794a82de88081e7b3bbe7bb9fe58d87e7baa7222c22e4b88de5868de7adbe2de5819ce794a82de7b3bbe7bb9fe69bbfe68da2222c22e4b88de5868de7adbe2de5aea2e688b7e58092e997ad2fe8a2abe59088e5b9b6222c22e4b88de5868de7adbe2de79b91e7aea1e694bfe7ad96e5afbce59091222c22e4b88de5868de7adbe2de680bbe8a18ce7bb9fe4b880e7adbee7bdb2222c22e4b88de5868de7adbe2de5a49ae69cbae69e84e68896e5a49ae6b395e4babae585b1e794a8e4b880e5a597e7b3bbe7bb9f222c22e4b88de5868de7adbe2de68891e58fb8e694bfe7ad96222c22e58e86e58fb2e697a02de5aea2e688b7e69c89e883bde58a9be8bf90e7bbb4222c22e58e86e58fb2e697a02de68c81e7bbade9a1b9e79bae222c22e58e86e58fb2e697a02de4bb85e7adbee9a9bbe59cba222c22e58e86e58fb2e697a02de4bb85e7adbee588b6e5baa6e58c85222c22e58e86e58fb2e697a02de4bb85e7adbee588b6e5baa6e58c85e5928ce9a9bbe59cba222c22e58e86e58fb2e697a02de7b3bbe7bb9fe69caae590afe794a8222c22e4b88de6b689e58f8a2de9a1b9e79baee59ca8e5bbba222c22e4b88de6b689e58f8a2de5858de7bbb4e69c9fe58685222c22e4b88de6b689e58f8a2de5a4a7e78988e69cace58d87e7baa7222c22e4b88de6b689e58f8a2de4baa7e59381e588b6e5baa6225d2c226564697461626c65223a747275657d2c7b226b6579223a22657374696d61746564416d6f756e74222c226c6162656c223a22e9a284e8aea1e7bbb4e68aa4e98791e9a29d5be58d95e4bd8defbc9ae585835d222c2274797065223a22616d6f756e74222c226f7074696f6e73223a5b5d2c226564697461626c65223a747275657d2c7b226b6579223a226d61696e7461696e5374617274222c226c6162656c223a22e696b0e7adbee7bbb4e68aa4e5bc80e5a78be697a5e69c9f222c2274797065223a2264617465222c226f7074696f6e73223a5b5d2c226564697461626c65223a747275657d2c7b226b6579223a226d61696e7461696e456e64222c226c6162656c223a22e696b0e7adbee7bbb4e68aa4e7bb93e69d9fe697a5e69c9f222c2274797065223a2264617465222c226f7074696f6e73223a5b5d2c226564697461626c65223a747275657d2c7b226b6579223a227369676e4d6f6e7468222c226c6162656c223a22e9a284e8aea1e7adbee7bdb2e69c88e4bbbdefbc88e4b88be68b89e6a186efbc89222c2274797065223a22656e756d222c226f7074696f6e73223a5b2231e69c88222c2232e69c88222c2233e69c88222c2234e69c88222c2235e69c88222c2236e69c88222c2237e69c88222c2238e69c88222c2239e69c88222c223130e69c88222c223131e69c88222c223132e69c88225d2c226564697461626c65223a747275657d2c7b226b6579223a22696e766f6963654d6f6e7468222c226c6162656c223a22e9a696e6aca1e5bc80e7a5a8e69c88e4bbbdefbc88e4b88be68b89e6a186efbc89222c2274797065223a22656e756d222c226f7074696f6e73223a5b2231e69c88222c2232e69c88222c2233e69c88222c2234e69c88222c2235e69c88222c2236e69c88222c2237e69c88222c2238e69c88222c2239e69c88222c223130e69c88222c223131e69c88222c223132e69c88225d2c226564697461626c65223a747275657d2c7b226b6579223a226669727374496e766f696365416d6f756e74222c226c6162656c223a22e9a696e6aca1e5bc80e7a5a8e98791e9a29d5c6e5be58d95e4bd8defbc9ae585835d222c2274797065223a22616d6f756e74222c226f7074696f6e73223a5b5d2c226564697461626c65223a747275657d2c7b226b6579223a22616e6e75616c496e766f696365416d6f756e74222c226c6162656c223a22e585a8e5b9b4e58fafe5bc80e7a5a8e98791e9a29d5c6e5be58d95e4bd8defbc9ae585835d222c2274797065223a22616d6f756e74222c226f7074696f6e73223a5b5d2c226564697461626c65223a747275657d2c7b226b6579223a22616e6e75616c5061796d656e74416d6f756e74222c226c6162656c223a22e585a8e5b9b4e58fafe59b9ee6acbee98791e9a29d5c6e5be58d95e4bd8defbc9ae585835d222c2274797065223a22616d6f756e74222c226f7074696f6e73223a5b5d2c226564697461626c65223a747275657d2c7b226b6579223a22646966666572656e6365222c226c6162656c223a22e5b7aee5bc82efbc883237e5b9b4e9a284e8aea1e7adbee7bdb2e98791e9a29d2d3236e5b9b4e5ae9ee99985e7adbee7bdb2e98791e9a29defbc89222c2274797065223a22616d6f756e74222c226f7074696f6e73223a5b5d2c226564697461626c65223a66616c73657d2c7b226b6579223a22646966666572656e6365526561736f6e222c226c6162656c223a22e5b7aee5bc82e68385e586b5e8afb4e6988e5c6eefbc88e4b88be68b89e6a186efbc89222c2274797065223a22656e756d222c226f7074696f6e73223a5b22e5878fe5b0912de78988e69cace58d87e7baa7222c22e5878fe5b0912de68b86e58886e997aee9a298222c22e5878fe5b0912de79b91e7aea1e8a681e6b182e5819ce68aa5222c22e5878fe5b0912de8bf9ee7adbee5a49ae5b9b4222c22e5878fe5b0912de7bbb4e68aa4e88c83e59bb4e5878fe5b091222c22e5878fe5b0912de7bbb4e68aa4e69c9fe99990e58f98e79fad222c22e5878fe5b0912de8aeaee4bbb7222c22e5878fe5b0912de58e82e59586e69bbfe68da2222c22e5a29ee58aa02de68b86e58886e997aee9a298222c22e5a29ee58aa02de58e86e58fb2e4b88de7adbee7bdb2222c22e5a29ee58aa02de58e86e58fb2e8bf9ee7adbee5a49ae5b9b4222c22e5a29ee58aa02de68f90e58d87e98791e9a29d222c22e5a29ee58aa02de7bbb4e68aa4e69c9fe99990e58f98e995bf222c22e5a29ee58aa02de696b0e5a29ee4baa7e59381222c22e5a29ee58aa02de696b0e5a29ee5aea2e688b7222c22e4b88de58f982de98791e9a29de4b8ba30222c22e4b88de58f982de98791e9a29de5bbb6e7bbad225d2c226564697461626c65223a747275657d2c7b226b6579223a2272656d61726b222c226c6162656c223a22e5a487e6b3a8222c2274797065223a2274657874222c226f7074696f6e73223a5b5d2c226564697461626c65223a747275657d5d USING utf8mb4),4) ON DUPLICATE KEY UPDATE fields_json=IF(version<VALUES(version),VALUES(fields_json),fields_json),version=GREATEST(version,VALUES(version));
-- === FIELD_MAINTENANCE_RULES_END ===


-- 新签预测：服务端另行限制实名数据范围及仅 admin 删除/字段设置。
INSERT INTO sys_menu (menu_id,menu_name,parent_id,order_num,path,menu_type,visible,status,perms,create_by,create_time) VALUES (3140,'新签预测',5420,3,'sign-forecast','C','0','0','system:signForecast:list','system',NOW()) ON DUPLICATE KEY UPDATE menu_name=VALUES(menu_name),parent_id=VALUES(parent_id),path=VALUES(path),perms=VALUES(perms);
INSERT INTO sys_menu (menu_id,menu_name,parent_id,order_num,path,menu_type,visible,status,perms,create_by,create_time) VALUES (3141,'新签预测新增',3140,1,'','F','0','0','system:signForecast:add','system',NOW()) ON DUPLICATE KEY UPDATE menu_name=VALUES(menu_name),parent_id=VALUES(parent_id),path=VALUES(path),perms=VALUES(perms);
INSERT INTO sys_menu (menu_id,menu_name,parent_id,order_num,path,menu_type,visible,status,perms,create_by,create_time) VALUES (3142,'新签预测编辑',3140,2,'','F','0','0','system:signForecast:edit','system',NOW()) ON DUPLICATE KEY UPDATE menu_name=VALUES(menu_name),parent_id=VALUES(parent_id),path=VALUES(path),perms=VALUES(perms);
INSERT INTO sys_menu (menu_id,menu_name,parent_id,order_num,path,menu_type,visible,status,perms,create_by,create_time) VALUES (3143,'新签预测导入',3140,3,'','F','0','0','system:signForecast:import','system',NOW()) ON DUPLICATE KEY UPDATE menu_name=VALUES(menu_name),parent_id=VALUES(parent_id),path=VALUES(path),perms=VALUES(perms);
INSERT INTO sys_menu (menu_id,menu_name,parent_id,order_num,path,menu_type,visible,status,perms,create_by,create_time) VALUES (3144,'新签预测导出',3140,4,'','F','0','0','system:signForecast:export','system',NOW()) ON DUPLICATE KEY UPDATE menu_name=VALUES(menu_name),parent_id=VALUES(parent_id),path=VALUES(path),perms=VALUES(perms);
INSERT INTO sys_menu (menu_id,menu_name,parent_id,order_num,path,menu_type,visible,status,perms,create_by,create_time) VALUES (3145,'新签预测删除',3140,5,'','F','0','0','system:signForecast:remove','system',NOW()) ON DUPLICATE KEY UPDATE menu_name=VALUES(menu_name),parent_id=VALUES(parent_id),path=VALUES(path),perms=VALUES(perms);
INSERT INTO sys_menu (menu_id,menu_name,parent_id,order_num,path,menu_type,visible,status,perms,create_by,create_time) VALUES (3146,'新签预测字段设置',3140,6,'','F','0','0','system:signForecast:settings','system',NOW()) ON DUPLICATE KEY UPDATE menu_name=VALUES(menu_name),parent_id=VALUES(parent_id),path=VALUES(path),perms=VALUES(perms);
INSERT INTO sys_role_menu (role_id,menu_id) SELECT DISTINCT rm.role_id,m.menu_id FROM sys_role_menu rm JOIN sys_menu m ON m.menu_id BETWEEN 3140 AND 3144 WHERE rm.menu_id=3301 ON DUPLICATE KEY UPDATE menu_id=VALUES(menu_id);
INSERT INTO sys_role_menu (role_id,menu_id) SELECT r.role_id,m.menu_id FROM sys_role r JOIN sys_menu m ON m.menu_id BETWEEN 3140 AND 3146 WHERE r.role_key='admin' AND r.del_flag='0' ON DUPLICATE KEY UPDATE menu_id=VALUES(menu_id);
INSERT INTO crm_sign_forecast_settings (id,fields_json,version) VALUES (1,'[{"key": "customerName", "label": "客户名称", "type": "text", "options": [], "editable": false}, {"key": "serviceManager", "label": "客服专员", "type": "text", "options": [], "editable": false}, {"key": "productName", "label": "产品名称", "type": "text", "options": [], "editable": false}, {"key": "originalUsage", "label": "在用状态", "type": "text", "options": [], "editable": false}, {"key": "originalRemark", "label": "备注说明", "type": "text", "options": [], "editable": false}, {"key": "usageStatus", "label": "在用状态\\n（下拉框）", "type": "enum", "options": ["在用", "停用"], "editable": true}, {"key": "signedLastYear", "label": "26年是否签署", "type": "enum", "options": ["是", "否"], "editable": false}, {"key": "signedAmount", "label": "26年签署金额", "type": "amount", "options": [], "editable": false}, {"key": "historyStart", "label": "历史维护开始日期", "type": "date", "options": [], "editable": false}, {"key": "historyEnd", "label": "历史维护结束日期", "type": "date", "options": [], "editable": false}, {"key": "forecastStatus", "label": "27年预计完成签署情况(下拉框）", "type": "enum", "options": ["27年肯定能签署", "一定不能签署", "27年可能能签署"], "editable": true}, {"key": "maintainType", "label": "维护属性\\n（下拉框）", "type": "enum", "options": ["延续性维护", "新增客户/产品维护-免维到期", "新增客户/产品维护-历史不签署", "不再签-连签多年", "不再签-停用-老系统升级", "不再签-停用-系统替换", "不再签-客户倒闭/被合并", "不再签-监管政策导向", "不再签-总行统一签署", "不再签-多机构或多法人共用一套系统", "不再签-我司政策", "历史无-客户有能力运维", "历史无-持续项目", "历史无-仅签驻场", "历史无-仅签制度包", "历史无-仅签制度包和驻场", "历史无-系统未启用", "不涉及-项目在建", "不涉及-免维期内", "不涉及-大版本升级", "不涉及-产品制度"], "editable": true}, {"key": "estimatedAmount", "label": "预计维护金额[单位：元]", "type": "amount", "options": [], "editable": true}, {"key": "maintainStart", "label": "新签维护开始日期", "type": "date", "options": [], "editable": true}, {"key": "maintainEnd", "label": "新签维护结束日期", "type": "date", "options": [], "editable": true}, {"key": "signMonth", "label": "预计签署月份（下拉框）", "type": "enum", "options": ["1月", "2月", "3月", "4月", "5月", "6月", "7月", "8月", "9月", "10月", "11月", "12月"], "editable": true}, {"key": "invoiceMonth", "label": "首次开票月份（下拉框）", "type": "enum", "options": ["1月", "2月", "3月", "4月", "5月", "6月", "7月", "8月", "9月", "10月", "11月", "12月"], "editable": true}, {"key": "firstInvoiceAmount", "label": "首次开票金额\\n[单位：元]", "type": "amount", "options": [], "editable": true}, {"key": "annualInvoiceAmount", "label": "全年可开票金额\\n[单位：元]", "type": "amount", "options": [], "editable": true}, {"key": "annualPaymentAmount", "label": "全年可回款金额\\n[单位：元]", "type": "amount", "options": [], "editable": true}, {"key": "difference", "label": "差异（27年预计签署金额-26年实际签署金额）", "type": "amount", "options": [], "editable": false}, {"key": "differenceReason", "label": "差异情况说明\\n（下拉框）", "type": "enum", "options": ["减少-版本升级", "减少-拆分问题", "减少-监管要求停报", "减少-连签多年", "减少-维护范围减少", "减少-维护期限变短", "减少-议价", "减少-厂商替换", "增加-拆分问题", "增加-历史不签署", "增加-历史连签多年", "增加-提升金额", "增加-维护期限变长", "增加-新增产品", "增加-新增客户", "不变-金额为0", "不变-金额延续"], "editable": true}, {"key": "remark", "label": "备注", "type": "text", "options": [], "editable": true}]',1) ON DUPLICATE KEY UPDATE id=VALUES(id);

-- === CRM AI AGENT PERMISSIONS BEGIN ===
-- 核查使用向组长及以上开放；模型、技能和调度管理仍仅由内置 admin 使用。
DELETE FROM sys_role_menu WHERE menu_id IN (5401,5402,5403);
DELETE FROM sys_menu WHERE menu_id=5401 AND perms='crm:agent:full';
INSERT INTO sys_menu (menu_id,menu_name,parent_id,order_num,path,menu_type,visible,status,perms,create_by,create_time) VALUES
(5400,'AI 数据核查',3100,7,'ai-audit','C','0','0','crm:agent:use','system',NOW()),
(5402,'AI 模型与技能管理',5400,2,'','F','0','0','crm:agent:manage','system',NOW()),
(5403,'AI 周度报告调度',5400,3,'','F','0','0','crm:agent:schedule','system',NOW())
ON DUPLICATE KEY UPDATE menu_name=VALUES(menu_name),parent_id=VALUES(parent_id),path=VALUES(path),perms=VALUES(perms);

DELETE rm FROM sys_role_menu rm
JOIN sys_role r ON r.role_id = rm.role_id
WHERE rm.menu_id = 5400 AND r.role_key NOT IN ('admin','sysadmin','director','manager','team_lead','data_entry');
INSERT INTO sys_role_menu (role_id, menu_id)
SELECT role_id, 5400 FROM sys_role
WHERE status = '0' AND del_flag = '0' AND role_key IN ('admin','sysadmin','director','manager','team_lead','data_entry')
ON DUPLICATE KEY UPDATE menu_id = VALUES(menu_id);

-- === CRM AI AGENT PERMISSIONS END ===

-- === CRM AI DATA INDEX BEGIN ===
-- 业务表语义索引，字段与可见性以当前数据库结构及会话授权为准。
INSERT INTO ai_agent_data_index(table_name,label,aliases,purpose,page_path) VALUES
('crm_bid_info','中标信息','中标|中标项目','客户、项目及中标信息主数据',NULL),
('crm_business_lead','商务线索','商务线索|线索跟进','商务线索、负责人、跟进情况及转化状态',NULL),
('crm_business_promotion','商务推广','商务推广|推广信息','商务推广主数据及推广进度',NULL),
('crm_business_promotion_task','商务推广任务','商务推广任务|推广发文','商务推广发文任务主记录',NULL),
('crm_business_promotion_task_detail','商务推广任务明细','推广任务明细|推广待办','推广任务下发、办理人和待办明细',NULL),
('crm_completed_data','已完成数据填报','已完成数据填报|已完成数据|已完成快照|实际完成数据','已完成共享快照明细。按 upload_id 关联批次，sheet_type 区分新签、开票、回款。业务日期在 data_json 中，分别取签署时间、实开票时间和实回款时间。按期间统计使用 count_completed_data。','/task-summary/completed'),
('crm_completed_upload','已完成数据上传批次','已完成上传|已完成导入|已完成批次','已完成数据上传与历史批次。记录数量不是完成量；通过明细表统计业务记录。','/task-summary/completed'),
('crm_contract','合同新签','合同新签|新签信息|合同|新签','合同新签台账。focus 为已完成且合同编号已填写时表示签约环节完成。sign_date 可能保存预计签署时间或同步回填的实际签署时间，actual_amount 为预计/实际签署金额。',NULL),
('crm_contract_anomaly','新签异常','新签异常|合同异常','合同新签异常及处理记录',NULL),
('crm_contract_week_rollover_log','合同预计签署时间清理记录','签署日期清理|周四清理','周度预计签署时间清理日志，不表示实际签署',NULL),
('crm_customer','客户管理','客户管理|客户主数据|客户信息','客户、产品模块、负责人及客户主数据',NULL),
('crm_customer_service','客户服务要求','客户服务要求|服务计划|客户服务','客户服务要求和计划，已办服务看客户服务已完成',NULL),
('crm_customer_service_anomaly','客户服务异常','客户服务异常|服务异常','客户服务计划和执行异常记录',NULL),
('crm_customer_service_done','客户服务已完成','客户服务已完成|已完成服务|服务办结','客户服务计划的实际执行与完成记录，区别于已完成数据填报',NULL),
('crm_customer_service_frequency_log','客户服务频率变更','服务频率变更|服务频次审计','客户服务频率变更的历史审计记录',NULL),
('crm_dispatch_alert_snooze','任务提醒设置','任务提醒设置|提醒暂缓','任务到期弹窗提醒的暂缓设置',NULL),
('crm_dispatch_contract','新签任务来源','新签任务|任务合同','新签任务下发的合同来源数据',NULL),
('crm_dispatch_task','通用任务','任务下发|我的待办|通用任务','任务实例、办理人、截止时间和完成状态',NULL),
('crm_field_rule','字段维护规则','字段维护规则|字段校验','系统字段校验及显示配置',NULL),
('crm_field_rule_change','字段维护变更批次','字段变更批次|字段维护历史','字段维护确认保存的批次',NULL),
('crm_field_rule_change_item','字段维护变更明细','字段变更明细|字段替换记录','字段维护批次的历史替换及变更明细',NULL),
('crm_forecast_data','月度预测数据','月度预测|预测快照|预测数据','预测快照明细，forecast_month 为预测批次月份，sheet_type 区分新签、存量开票及回款。',NULL),
('crm_forecast_upload','月度预测上传批次','预测上传|预测导入|预测批次','月度预测快照上传批次，业务数量以预测明细为准',NULL),
('crm_inspection','走访巡检','走访巡检|巡检|走访','走访和巡检记录，包含日期、负责人及巡检情况',NULL),
('crm_invoice','开票管理','开票管理|开票台账|开票|发票','开票台账，invoice_date 为实际开票日期，invoice_amount 为开票金额。',NULL),
('crm_invoice_anomaly','开票异常','开票异常|发票异常','开票异常及处理记录',NULL),
('crm_invoice_change','开票变更','开票变更|开票改期','开票变更申请及变更结果',NULL),
('crm_issue','售后问题','售后问题|客户问题|售后工单','售后问题、负责人和处理进度',NULL),
('crm_mojiadi','摸家底信息','摸家底|摸家底信息|摸家底数据','客户经理为 service_manager，人员标识为 responsible_user_id。完成按调整后确认日期 after_confirm_date，调整前确认、创建和更新时间是独立口径。人员期间统计使用 count_mojiadi。','/mojiadi/list'),
('crm_other_service','其他服务','其他服务|其他售后服务','其他售后服务及其记录',NULL),
('crm_patch','补丁推送','补丁推送|补丁管理|补丁','补丁推送业务信息与处理状态',NULL),
('crm_patch_anomaly','补丁异常','补丁异常|推送异常','补丁推送异常及处理记录',NULL),
('crm_patch_task','补丁推送任务','补丁任务|补丁推送任务','补丁推送任务主记录',NULL),
('crm_patch_task_detail','补丁推送任务明细','补丁任务明细|补丁待办','补丁任务分发和执行明细',NULL),
('crm_payment','回款管理','回款管理|回款台账|回款','回款台账，payment_date 为实际回款日期，paid_amount 为实际回款金额。',NULL),
('crm_payment_anomaly','回款异常','回款异常|回款逾期异常','回款异常及处理记录',NULL),
('crm_payment_change','回款变更','回款变更|回款改期','回款变更申请及变更结果',NULL),
('crm_pivot_config','透视表配置','透视表配置|透视设置','报表透视设置，不是业务统计结果',NULL),
('crm_project_forecast','项目预测跟踪','项目预测|项目跟踪','项目预测与跟踪信息，区别于月度预测快照',NULL),
('crm_project_handover','结项转售后','结项转售后|项目交接|结项','项目结项与售后交接进度',NULL),
('crm_project_handover_anomaly','结项转售后异常','结项异常|交接异常','结项交接异常及处理记录',NULL),
('crm_sign_forecast','新签预测','新签预测|签约预测','新签预测页面的预测签约和维护信息，区别于月度预测快照',NULL),
('crm_sign_forecast_settings','新签预测字段设置','新签预测字段设置','新签预测列表的列定义及字段配置',NULL),
('crm_user_customer','人员负责客户绑定','负责客户绑定|客户归属','用户与负责客户的绑定关系',NULL),
('crm_visit','客户回访','客户回访|回访','回访记录、回访日期和回访人员',NULL),
('crm_weekly_snapshot','周报汇总快照','周报快照|周报汇总','各周周报汇总的历史快照',NULL),
('crm_weekly_trend','周报数据趋势','周报趋势|周趋势','按周的业务趋势汇总',NULL),
('crm_weekly_update_log','周报更新日志','周报更新|周报提交日志','按人员及模块记录数据更新，更新次数区别于业务完成条数',NULL)
ON DUPLICATE KEY UPDATE label=VALUES(label),aliases=VALUES(aliases),purpose=VALUES(purpose),page_path=VALUES(page_path);
-- === CRM AI DATA INDEX END ===

-- === CRM AI CHECK TEMPLATES BEGIN ===
DELETE FROM ai_agent_check_template
WHERE owner_id IS NULL AND rule_code IN ('payment_over_invoice','bid_contract_amount_gap');

INSERT INTO ai_agent_check_template(owner_id,rule_code,name,instructions) VALUES
(NULL,'invoice_over_contract','合同累计实开票超额','按客户和合同编号跨年合计截至核查日的实开票净额。以开票和回款台账一致填写的合同总额为准，缺失时用合同新签唯一已完成行的金额。累计实开超过合同总额时，核对红冲、增补合同和税额口径。'),
(NULL,'payment_over_contract','合同累计回款与终结','按客户和合同编号跨年汇总截至核查日的实际回款净额，合同总额只取一次。优先取开票及回款台账一致填写的合同金额，缺失时用合同新签唯一已完成行的金额。累计实回等于合同金额即终结，低于合同金额显示余额，超额、合同总额缺失或不一致、实回有金额但缺日期均需复核。开票另按笔次核查。'),
(NULL,'bid_date_consistency','同一线索中标日期一致性','按线索编号查找对应记录，仅在线索处于投果-中标节点时比较打桩日期和中标日期，其他节点不比较该日期。适用时缺日期或两个日期不同时核对原始记录，不要求历史中标补填不存在的线索字段。'),
(NULL,'won_without_contract','中标后 42 天签约时限','同一线索的中标打桩日和中标日期一致时取该日期；仅一边填写时用已有日期。超过 42 个自然日仍无签署证据的提醒催办，逾期后已签的记录实际签署日期。日期冲突、败标、放弃及已标签但缺可用签署日期的记录按各自口径核查。'),
(NULL,'lead_without_contract','已签线索的合同证据','按合同编号和客户名称查找当前及各历史年度最近一次上传的已完成-新签记录。同一合同可以有多个产品，不要求隐藏的合同关联字段。线索没有实际合同签署日期，不比较日期；缺少合同编号、客户名称或找不到对应记录时提醒核对。'),
(NULL,'lead_outcome_conflict','败标或放弃线索状态冲突','保留败标及放弃线索。若同一线索仍显示中标节点、中标状态，或仍挂有中标、签署记录，列出记录供负责人核对。'),
(NULL,'bid_without_lead','中标记录与线索归属核查','按线索编号核对中标与线索。查本周中标缺对应线索，以及可匹配记录的客户名称冲突。历史中标仅在能匹配线索时比较客户名称。'),
(NULL,'overdue_invoice','开票笔次逾期与完成凭据','仅核查需要开票的笔次。按审批后生效的当前应开日期，识别逾期未开或未开足。标为已完成的笔次也需具备截至核查日的实际开票日期及足额凭据。'),
(NULL,'overdue_payment','回款笔次逾期与完成凭据','仅核查需要回款的笔次。按审批后生效的当前应回日期，识别逾期未收或未收足。标为已完成的笔次也需具备截至核查日的实际回款日期及足额凭据。'),
(NULL,'ledger_without_contract','实开实回记录合同归属','按客户和合同编号检查有实际日期、非零金额的开票与回款记录。合同新签已完成行及已完成新签填报均可作为签约证据，缺关联时核对原始凭据及历史覆盖。'),
(NULL,'service_task_overdue','客户服务任务超期与完成凭据','核对已确认年度服务计划下的回访、巡检、问题追踪记录表和服务报告。已下发或激活且过截止日未完成时提醒，标为完成但缺完成日期或日期晚于核查日时核对。'),
(NULL,'issue_date_conflict','售后问题处理日期冲突','按问题编号检查提出、解决及关闭时间。解决时间或关闭时间早于提出时间时，核对售后问题原始记录。')
-- 更新程序规则的默认口径，保留管理员修改的名称、说明及删除状态。
ON DUPLICATE KEY UPDATE instructions=VALUES(instructions);
-- === CRM AI CHECK TEMPLATES END ===

-- SIGNING_CHANGE_MENUS_BEGIN
INSERT INTO sys_menu (menu_id, menu_name, parent_id, order_num, path, menu_type, visible, status, perms, icon, create_by, create_time)
VALUES (4020,'线索变更',3980,3,'signing-change','C','0','0','system:signingChange:list','','system',NOW()),
       (4021,'线索变更查询',4020,1,'','F','0','0','system:signingChange:query','','system',NOW()),
       (4022,'线索变更提交',4020,2,'','F','0','0','system:signingChange:submit','','system',NOW()),
       (4023,'线索变更审批',4020,3,'','F','0','0','system:signingChange:approve','','system',NOW()),
       (4024,'线索变更历史导入',4020,4,'','F','0','0','system:signingChange:import','','system',NOW())
ON DUPLICATE KEY UPDATE menu_name=VALUES(menu_name), parent_id=VALUES(parent_id), order_num=VALUES(order_num), path=VALUES(path), perms=VALUES(perms), menu_type=VALUES(menu_type), status=VALUES(status);
UPDATE sys_menu SET order_num=4 WHERE menu_id=4010 AND parent_id=3980;
UPDATE sys_menu SET order_num=5 WHERE parent_id=3980 AND path='project-forecast';
INSERT INTO sys_role_menu (role_id, menu_id)
SELECT role_id, 4020 FROM sys_role_menu WHERE menu_id=4000
ON DUPLICATE KEY UPDATE role_id=VALUES(role_id);
INSERT INTO sys_role_menu (role_id, menu_id)
SELECT role_id, 4021 FROM sys_role_menu WHERE menu_id=4020
ON DUPLICATE KEY UPDATE role_id=VALUES(role_id);
INSERT INTO sys_role_menu (role_id, menu_id)
SELECT old.role_id, CASE old.menu_id WHEN 3532 THEN 4022 WHEN 3533 THEN 4023 WHEN 3534 THEN 4024 END
FROM sys_role_menu old JOIN sys_role_menu access ON access.role_id=old.role_id AND access.menu_id=4020
WHERE old.menu_id IN (3532,3533,3534)
ON DUPLICATE KEY UPDATE role_id=VALUES(role_id);
-- SIGNING_CHANGE_MENUS_END

-- === CRM DEPARTMENT DATA ENTRY BEGIN ===
-- 同一个角色用于一部/二部，数据范围由账号所属部决定；不得绑定 admin/sysadmin 角色。
START TRANSACTION;
INSERT INTO sys_role (role_id, role_name, role_key, role_sort, data_scope,
    menu_check_strictly, dept_check_strictly, status, del_flag, create_by, create_time, remark)
VALUES (15, '部门管理员', 'data_entry', 7, '4', 1, 1, '0', '0', 'admin', NOW(),
    '页面操作权限同管理员；业务数据和导入按账号所属客服一部/二部隔离')
ON DUPLICATE KEY UPDATE role_name=VALUES(role_name), role_key=VALUES(role_key),
    data_scope=VALUES(data_scope), remark=VALUES(remark);
INSERT INTO sys_role_menu (role_id, menu_id)
SELECT r.role_id, m.menu_id FROM sys_role r CROSS JOIN sys_menu m
WHERE r.role_key='data_entry' AND r.del_flag='0'
ON DUPLICATE KEY UPDATE menu_id=VALUES(menu_id);
-- 已完成：管理员全量替换、部门管理员本部替换；总监/经理/组长按主键增量导入。
DELETE rm FROM sys_role_menu rm JOIN sys_role r ON r.role_id=rm.role_id
JOIN sys_menu m ON m.menu_id=rm.menu_id
WHERE m.perms='system:completed:import' AND r.role_key NOT IN ('admin','sysadmin','data_entry','director','manager','team_lead');
INSERT INTO sys_role_menu(role_id,menu_id)
SELECT r.role_id,m.menu_id FROM sys_role r CROSS JOIN sys_menu m
WHERE m.perms='system:completed:import' AND r.role_key IN ('admin','sysadmin','data_entry','director','manager','team_lead')
  AND r.status='0' AND r.del_flag='0'
ON DUPLICATE KEY UPDATE menu_id=VALUES(menu_id);
COMMIT;
-- === CRM DEPARTMENT DATA ENTRY END ===
-- === 部门汇报独立查看、下载、留档权限（批次七） ===
INSERT INTO sys_menu (menu_id,menu_name,parent_id,order_num,path,menu_type,visible,status,perms,create_by,create_time) VALUES
(5410,'部门汇报',0,15,'department-report','C','0','0','system:departmentReport:view','system',NOW()),
(5411,'部门汇报下载',5410,1,'','F','0','0','system:departmentReport:export','system',NOW()),
(5412,'部门汇报留档',5410,2,'','F','0','0','system:departmentReport:archive','system',NOW())
ON DUPLICATE KEY UPDATE menu_name=VALUES(menu_name),parent_id=VALUES(parent_id),order_num=VALUES(order_num),path=VALUES(path),menu_type=VALUES(menu_type),perms=VALUES(perms);
INSERT INTO sys_role_menu (role_id,menu_id)
SELECT r.role_id,m.menu_id FROM sys_role r JOIN sys_menu m ON m.menu_id IN (5410,5411,5412)
WHERE r.status='0' AND r.del_flag='0' AND r.role_key IN ('admin','sysadmin','director','manager')
ON DUPLICATE KEY UPDATE menu_id=VALUES(menu_id);

-- === 数据维护与数据分析菜单拆分（保持既有子功能权限） ===
START TRANSACTION;
INSERT INTO sys_menu (menu_id,menu_name,parent_id,order_num,path,menu_type,visible,status,perms,icon,create_by,create_time) VALUES
(5420,'数据维护',0,3,'data-maintenance','M','0','0','','database','system',NOW()),
(5421,'预测填报',5420,2,'forecast','C','0','0','system:forecast:list','','system',NOW())
ON DUPLICATE KEY UPDATE menu_name=VALUES(menu_name),parent_id=VALUES(parent_id),order_num=VALUES(order_num),path=VALUES(path),menu_type=VALUES(menu_type),perms=VALUES(perms),icon=VALUES(icon);
UPDATE sys_menu SET menu_name='数据分析' WHERE menu_id=3100;
UPDATE sys_menu SET menu_name='已完成填报',parent_id=5420,order_num=1 WHERE menu_id=3102;
UPDATE sys_menu SET parent_id=5420,order_num=3 WHERE menu_id=3140;
UPDATE sys_menu SET parent_id=5420,order_num=4 WHERE menu_id=3803;
INSERT INTO sys_role_menu (role_id,menu_id)
SELECT DISTINCT role_id,5420 FROM sys_role_menu WHERE menu_id IN (3102,3120,3140,3803)
ON DUPLICATE KEY UPDATE menu_id=VALUES(menu_id);
INSERT INTO sys_role_menu (role_id,menu_id)
SELECT role_id,5421 FROM sys_role_menu WHERE menu_id=3120
ON DUPLICATE KEY UPDATE menu_id=VALUES(menu_id);
DELETE FROM sys_role_menu WHERE menu_id=3103;
DELETE FROM sys_menu WHERE menu_id=3103;
COMMIT;

-- === CRM MODULE ACCESS BEGIN ===
-- 最后统一收口，覆盖上方历史通用授权；仅改菜单与角色授权，不改业务数据。
START TRANSACTION;
-- 数据查询已移除：仅清理其专属菜单和授权，保留所有业务表、字段和其他权限。
DELETE FROM sys_role_menu WHERE menu_id IN (3124,3125,3126);
DELETE FROM sys_menu WHERE menu_id IN (3124,3125,3126);
UPDATE sys_menu SET menu_name='数据分析' WHERE menu_id=3100;
UPDATE sys_menu SET menu_name='任务处理',menu_type='M',perms='' WHERE menu_id=3970;
-- 只拆分导航入口，保留原任务接口、操作权限及数据范围。
INSERT INTO sys_menu(menu_id,menu_name,parent_id,order_num,path,menu_type,visible,status,perms,create_by,create_time) VALUES
(5430,'我的任务',3970,1,'mine','C','0','0','system:dispatch:list','system',NOW()),
(5431,'任务台账',3970,2,'ledger','C','0','0','system:dispatch:list','system',NOW()),
(5432,'任务下发',3970,3,'assign','C','0','0','','system',NOW())
ON DUPLICATE KEY UPDATE menu_name=VALUES(menu_name),parent_id=VALUES(parent_id),order_num=VALUES(order_num),
  path=VALUES(path),menu_type=VALUES(menu_type),visible=VALUES(visible),status=VALUES(status),perms=VALUES(perms);
-- 与前端侧栏保持同序：数据分析、数据维护、合同新签连续排列。
UPDATE sys_menu SET order_num=CASE menu_id
    WHEN 3000 THEN 1 WHEN 3001 THEN 2 WHEN 3970 THEN 3 WHEN 5410 THEN 4
    WHEN 3100 THEN 5 WHEN 5420 THEN 6 WHEN 3300 THEN 7 WHEN 3400 THEN 8
    WHEN 3500 THEN 9 WHEN 3850 THEN 10 WHEN 3600 THEN 11 WHEN 3700 THEN 12
    WHEN 3900 THEN 13 WHEN 3950 THEN 14 WHEN 3980 THEN 15 WHEN 3800 THEN 16 END
WHERE menu_id IN (3000,3001,3970,5410,3100,5420,3300,3400,3500,3850,3600,3700,3900,3950,3980,3800);
UPDATE sys_menu SET parent_id=3100,order_num=7,path='ai-audit' WHERE menu_id=5400;

WITH RECURSIVE module_menus AS (
    SELECT menu_id FROM sys_menu WHERE menu_id IN (3100,5420,3970,5410)
    UNION ALL
    SELECT m.menu_id FROM sys_menu m JOIN module_menus p ON m.parent_id=p.menu_id
)
DELETE FROM sys_role_menu
WHERE menu_id IN (SELECT menu_id FROM module_menus)
  AND role_id IN (SELECT role_id FROM sys_role
    WHERE role_key NOT IN ('admin','sysadmin','director','manager','team_lead','data_entry')
       OR status<>'0' OR del_flag<>'0');

-- 补齐各子模块入口及查看权限；原有导入、删除、管理、留档等操作授权保留。
INSERT INTO sys_role_menu(role_id,menu_id)
SELECT r.role_id,m.menu_id FROM sys_role r CROSS JOIN sys_menu m
WHERE r.status='0' AND r.del_flag='0'
  AND r.role_key IN ('admin','sysadmin','director','manager','team_lead','data_entry')
  AND (m.menu_id IN (3100,5420,3970,5430,5431,3101,3102,3104,3120,3140,3803,5421)
    OR m.perms IN ('system:weekly:list','system:completed:list','system:forecast:list',
      'system:signForecast:list','system:customer:list','system:customer:query',
      'system:dispatch:list','system:businessPromotionTask:list','system:departmentReport:view','crm:agent:use'))
ON DUPLICATE KEY UPDATE menu_id=VALUES(menu_id);

-- 全员开放六个分析/填报入口；员工只授予查看，新签预测保留本人新增、编辑、导入、导出。
INSERT INTO sys_role_menu(role_id,menu_id)
SELECT r.role_id,m.menu_id FROM sys_role r CROSS JOIN sys_menu m
WHERE r.status='0' AND r.del_flag='0'
  AND (m.menu_id IN (3100,5420,3101,3102,3104,3120,3140,5421)
    OR m.perms IN ('system:weekly:list','system:completed:list','system:forecast:list',
      'system:signForecast:list','system:signForecast:add','system:signForecast:edit',
      'system:signForecast:import','system:signForecast:export'))
ON DUPLICATE KEY UPDATE menu_id=VALUES(menu_id);

-- 问题清单及新增向所有有效角色开放；不扩大修改、删除和记录数据范围。
INSERT INTO sys_role_menu(role_id,menu_id)
SELECT r.role_id,m.menu_id FROM sys_role r CROSS JOIN sys_menu m
WHERE r.status='0' AND r.del_flag='0' AND m.menu_id IN (3850,3851,3861,3862)
ON DUPLICATE KEY UPDATE menu_id=VALUES(menu_id);

-- 全员可进入我的任务、任务台账并办理本人任务；数据范围仍由业务接口裁剪。
INSERT INTO sys_role_menu(role_id,menu_id)
SELECT r.role_id,m.menu_id FROM sys_role r CROSS JOIN sys_menu m
WHERE r.status='0' AND r.del_flag='0' AND m.menu_id IN (3970,3971,3972,3973,5430,5431)
ON DUPLICATE KEY UPDATE menu_id=VALUES(menu_id);

-- 任务下发及其四个页签向组长、经理、总监、部门管理员和管理员开放。
DELETE rm FROM sys_role_menu rm JOIN sys_role r ON r.role_id=rm.role_id
WHERE rm.menu_id=5432
  AND (r.role_key NOT IN ('admin','sysadmin','director','manager','team_lead','data_entry') OR r.status<>'0' OR r.del_flag<>'0');
INSERT INTO sys_role_menu(role_id,menu_id)
SELECT r.role_id,m.menu_id FROM sys_role r CROSS JOIN sys_menu m
WHERE r.role_key IN ('admin','sysadmin','director','manager','team_lead','data_entry') AND r.status='0' AND r.del_flag='0'
  AND (m.menu_id=5432 OR m.perms IN ('system:dispatch:import','system:dispatch:add',
    'system:patchTask:list','system:patchTask:add','system:patchTask:edit',
    'system:businessPromotionTask:list','system:businessPromotionTask:add',
    'system:businessPromotionTask:edit','system:businessPromotionTask:remove'))
ON DUPLICATE KEY UPDATE menu_id=VALUES(menu_id);

-- 我的待办严格限定 admin、部门管理员，清理其它角色的既有授权。
DELETE rm FROM sys_role_menu rm JOIN sys_role r ON r.role_id=rm.role_id
WHERE rm.menu_id=3001
  AND (r.role_key NOT IN ('admin','data_entry') OR r.status<>'0' OR r.del_flag<>'0');
INSERT INTO sys_role_menu(role_id,menu_id)
SELECT r.role_id,m.menu_id FROM sys_role r CROSS JOIN sys_menu m
WHERE r.role_key IN ('admin','data_entry') AND r.status='0' AND r.del_flag='0'
  AND m.menu_id=3001
ON DUPLICATE KEY UPDATE menu_id=VALUES(menu_id);
COMMIT;
-- === CRM MODULE ACCESS END ===

-- SHORT_GOAL_MENU_BEGIN
START TRANSACTION;
INSERT INTO sys_menu(menu_id,menu_name,parent_id,order_num,path,menu_type,visible,status,perms,icon,create_by,create_time)
VALUES (5440,'短目标',0,16,'short-goal','C','0','0','system:shortGoal:list','list','system',NOW()),
       (5441,'短目标保存',5440,1,'','F','0','0','system:shortGoal:edit','','system',NOW()),
       (5442,'短目标提交',5440,2,'','F','0','0','system:shortGoal:submit','','system',NOW())
ON DUPLICATE KEY UPDATE menu_name=VALUES(menu_name),parent_id=VALUES(parent_id),order_num=VALUES(order_num),
  path=VALUES(path),menu_type=VALUES(menu_type),visible=VALUES(visible),status=VALUES(status),perms=VALUES(perms),icon=VALUES(icon);
-- 商务推广之后、系统设置之前，与 React 侧栏保持一致。
UPDATE sys_menu SET order_num=17 WHERE menu_id=3800;
INSERT INTO sys_role_menu(role_id,menu_id)
SELECT r.role_id,m.menu_id FROM sys_role r CROSS JOIN sys_menu m
WHERE r.status='0' AND r.del_flag='0' AND m.menu_id IN (5440,5441,5442)
ON DUPLICATE KEY UPDATE menu_id=VALUES(menu_id);
COMMIT;
-- SHORT_GOAL_MENU_END

-- 客服看板第三章：增补已启用的推广产品选项，保留用户自定义选项、必填和其他设置。
START TRANSACTION;
SELECT version INTO @crm_lead_product_revision FROM crm_field_rule WHERE rule_key='__revision__' FOR UPDATE;
UPDATE crm_field_rule
SET rule_json=JSON_ARRAY_APPEND(rule_json, '$.options', JSON_OBJECT('id','system_upgrade','value','制度升级')),
    version=GREATEST(version+1,COALESCE(@crm_lead_product_revision,0)+1), update_by='admin', update_time=NOW()
WHERE rule_key='crm_business_lead:promotion_product' AND enabled=1
  AND JSON_SEARCH(rule_json, 'one', '制度升级', NULL, '$.options[*].value') IS NULL;
SET @crm_lead_product_added := ROW_COUNT();
UPDATE crm_field_rule SET version=version+1 WHERE rule_key='__revision__' AND @crm_lead_product_added > 0;
COMMIT;

-- 市场调研推广独立入口；保留制度升级内部权限码。
UPDATE sys_menu SET menu_name='制度升级推广',remark='制度升级推广信息页' WHERE menu_id=3981;
INSERT INTO sys_menu(menu_id,menu_name,parent_id,order_num,path,is_frame,is_cache,menu_type,visible,status,perms,icon,create_by,create_time,remark) VALUES
(5450,'市场调研推广',3980,2,'market-research',1,0,'C','0','0','system:marketResearch:list','','system',NOW(),'任务固定表样及独立周提交'),
(5451,'市场调研新增',5450,1,'',1,0,'F','0','0','system:marketResearch:add','','system',NOW(),''),
(5452,'市场调研修改',5450,2,'',1,0,'F','0','0','system:marketResearch:edit','','system',NOW(),''),
(5453,'市场调研导入',5450,3,'',1,0,'F','0','0','system:marketResearch:import','','system',NOW(),''),
(5454,'市场调研导出',5450,4,'',1,0,'F','0','0','system:marketResearch:export','','system',NOW(),''),
(5455,'市场调研删除',5450,5,'',1,0,'F','0','0','system:marketResearch:remove','','system',NOW(),'仍按原删除权限及人员范围'),
(5456,'市场调研推广任务下发',3970,25,'',1,0,'F','1','0','system:marketResearch:dispatch','','system',NOW(),'仅内置管理员和部门管理员')
ON DUPLICATE KEY UPDATE menu_name=VALUES(menu_name),parent_id=VALUES(parent_id),order_num=VALUES(order_num),path=VALUES(path),perms=VALUES(perms),remark=VALUES(remark);
INSERT IGNORE INTO sys_role_menu(role_id,menu_id)
SELECT DISTINCT rm.role_id,new_menu.menu_id FROM sys_role_menu rm
JOIN sys_menu old_menu ON old_menu.menu_id=rm.menu_id
JOIN sys_menu new_menu ON new_menu.perms=REPLACE(old_menu.perms,'system:businessPromotion:','system:marketResearch:')
WHERE old_menu.perms LIKE 'system:businessPromotion:%' AND new_menu.menu_id BETWEEN 5450 AND 5455;
INSERT IGNORE INTO sys_role_menu(role_id,menu_id) SELECT role_id,5456 FROM sys_role WHERE role_id=1 OR role_key='data_entry';
DELETE rm FROM sys_role_menu rm JOIN sys_role r ON r.role_id=rm.role_id WHERE rm.menu_id=5456 AND r.role_id!=1 AND r.role_key!='data_entry';
