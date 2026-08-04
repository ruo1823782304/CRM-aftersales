-- Restore CRM role permissions according to CRM role/org PRD.
-- Scope:
--   1. staff: business add/edit/import/submit allowed; no delete/note/conclude/task-summary/settings.
--   2. team_lead and above: task-summary, subordinate summary, note/conclude/delete.
--   3. sysadmin/admin keep full system settings.
--   4. director/manager/team_lead can view user/role management, but cannot add/delete/edit/import/assign.

SET NAMES utf8mb4;

START TRANSACTION;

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
VALUES (3100,'任务汇总',0,3,'task-summary',NULL,NULL,'',1,0,'M','0','0','','chart','','2026-04-09 09:48:47','',NULL,'') ON DUPLICATE KEY UPDATE menu_name=VALUES(menu_name), parent_id=VALUES(parent_id), order_num=VALUES(order_num), path=VALUES(path), component=VALUES(component), query=VALUES(query), route_name=VALUES(route_name), is_frame=VALUES(is_frame), is_cache=VALUES(is_cache), menu_type=VALUES(menu_type), visible=VALUES(visible), status=VALUES(status), perms=VALUES(perms), icon=VALUES(icon), update_by="system", update_time=NOW();
INSERT INTO sys_menu (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
VALUES (3101,'周报汇总',3100,1,'weekly',NULL,NULL,'',1,0,'C','0','0','system:taskSummary:weekly','','','2026-04-09 09:51:58','',NULL,'') ON DUPLICATE KEY UPDATE menu_name=VALUES(menu_name), parent_id=VALUES(parent_id), order_num=VALUES(order_num), path=VALUES(path), component=VALUES(component), query=VALUES(query), route_name=VALUES(route_name), is_frame=VALUES(is_frame), is_cache=VALUES(is_cache), menu_type=VALUES(menu_type), visible=VALUES(visible), status=VALUES(status), perms=VALUES(perms), icon=VALUES(icon), update_by="system", update_time=NOW();
INSERT INTO sys_menu (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
VALUES (3102,'已完成汇总',3100,2,'completed',NULL,NULL,'',1,0,'C','0','0','system:taskSummary:completed','','','2026-04-09 09:51:58','',NULL,'') ON DUPLICATE KEY UPDATE menu_name=VALUES(menu_name), parent_id=VALUES(parent_id), order_num=VALUES(order_num), path=VALUES(path), component=VALUES(component), query=VALUES(query), route_name=VALUES(route_name), is_frame=VALUES(is_frame), is_cache=VALUES(is_cache), menu_type=VALUES(menu_type), visible=VALUES(visible), status=VALUES(status), perms=VALUES(perms), icon=VALUES(icon), update_by="system", update_time=NOW();
INSERT INTO sys_menu (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
VALUES (3103,'周报分析',3100,3,'weekly-analysis',NULL,NULL,'',1,0,'C','0','0','system:taskSummary:weeklyAnalysis','','system','2026-04-15 20:03:29','system','2026-04-15 20:04:52','CRM task summary weekly analysis') ON DUPLICATE KEY UPDATE menu_name=VALUES(menu_name), parent_id=VALUES(parent_id), order_num=VALUES(order_num), path=VALUES(path), component=VALUES(component), query=VALUES(query), route_name=VALUES(route_name), is_frame=VALUES(is_frame), is_cache=VALUES(is_cache), menu_type=VALUES(menu_type), visible=VALUES(visible), status=VALUES(status), perms=VALUES(perms), icon=VALUES(icon), update_by="system", update_time=NOW();
INSERT INTO sys_menu (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
VALUES (3104,'已完成分析',3100,4,'completed-analysis',NULL,NULL,'',1,0,'C','0','0','system:taskSummary:completedAnalysis','','system','2026-04-15 20:03:29','system','2026-04-15 20:04:52','CRM completed analysis') ON DUPLICATE KEY UPDATE menu_name=VALUES(menu_name), parent_id=VALUES(parent_id), order_num=VALUES(order_num), path=VALUES(path), component=VALUES(component), query=VALUES(query), route_name=VALUES(route_name), is_frame=VALUES(is_frame), is_cache=VALUES(is_cache), menu_type=VALUES(menu_type), visible=VALUES(visible), status=VALUES(status), perms=VALUES(perms), icon=VALUES(icon), update_by="system", update_time=NOW();
INSERT INTO sys_menu (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
VALUES (3105,'周报查看',3101,1,'',NULL,NULL,'',1,0,'F','0','0','system:weekly:list','','system','2026-04-15 20:03:29','system','2026-04-15 20:04:52','CRM weekly report list') ON DUPLICATE KEY UPDATE menu_name=VALUES(menu_name), parent_id=VALUES(parent_id), order_num=VALUES(order_num), path=VALUES(path), component=VALUES(component), query=VALUES(query), route_name=VALUES(route_name), is_frame=VALUES(is_frame), is_cache=VALUES(is_cache), menu_type=VALUES(menu_type), visible=VALUES(visible), status=VALUES(status), perms=VALUES(perms), icon=VALUES(icon), update_by="system", update_time=NOW();
INSERT INTO sys_menu (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
VALUES (3106,'周报汇总',3101,2,'',NULL,NULL,'',1,0,'F','0','0','system:weekly:consolidate','','system','2026-04-15 20:03:29','system','2026-04-15 20:04:52','CRM weekly report consolidate') ON DUPLICATE KEY UPDATE menu_name=VALUES(menu_name), parent_id=VALUES(parent_id), order_num=VALUES(order_num), path=VALUES(path), component=VALUES(component), query=VALUES(query), route_name=VALUES(route_name), is_frame=VALUES(is_frame), is_cache=VALUES(is_cache), menu_type=VALUES(menu_type), visible=VALUES(visible), status=VALUES(status), perms=VALUES(perms), icon=VALUES(icon), update_by="system", update_time=NOW();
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
-- 数据查询：任务汇总 3100 下，紧跟预测分析 3120
INSERT INTO sys_menu (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
VALUES (3124,'数据查询',3100,6,'data-query',NULL,NULL,'',1,0,'C','0','0','system:taskSummary:dataQuery','','system','2026-06-24 10:00:00','system','2026-06-24 10:00:00','CRM data query') ON DUPLICATE KEY UPDATE menu_name=VALUES(menu_name), parent_id=VALUES(parent_id), order_num=VALUES(order_num), path=VALUES(path), component=VALUES(component), query=VALUES(query), route_name=VALUES(route_name), is_frame=VALUES(is_frame), is_cache=VALUES(is_cache), menu_type=VALUES(menu_type), visible=VALUES(visible), status=VALUES(status), perms=VALUES(perms), icon=VALUES(icon), update_by="system", update_time=NOW();
INSERT INTO sys_menu (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
VALUES (3125,'数据查询查看',3124,1,'',NULL,NULL,'',1,0,'F','0','0','system:dataQuery:list','','system','2026-06-24 10:00:00','system','2026-06-24 10:00:00','CRM data query list') ON DUPLICATE KEY UPDATE menu_name=VALUES(menu_name), parent_id=VALUES(parent_id), order_num=VALUES(order_num), path=VALUES(path), component=VALUES(component), query=VALUES(query), route_name=VALUES(route_name), is_frame=VALUES(is_frame), is_cache=VALUES(is_cache), menu_type=VALUES(menu_type), visible=VALUES(visible), status=VALUES(status), perms=VALUES(perms), icon=VALUES(icon), update_by="system", update_time=NOW();
INSERT INTO sys_menu (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
VALUES (3126,'数据查询导出',3124,2,'',NULL,NULL,'',1,0,'F','0','0','system:dataQuery:export','','system','2026-06-24 10:00:00','system','2026-06-24 10:00:00','CRM data query export') ON DUPLICATE KEY UPDATE menu_name=VALUES(menu_name), parent_id=VALUES(parent_id), order_num=VALUES(order_num), path=VALUES(path), component=VALUES(component), query=VALUES(query), route_name=VALUES(route_name), is_frame=VALUES(is_frame), is_cache=VALUES(is_cache), menu_type=VALUES(menu_type), visible=VALUES(visible), status=VALUES(status), perms=VALUES(perms), icon=VALUES(icon), update_by="system", update_time=NOW();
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
VALUES (3705,'客户服务',3700,5,'service',NULL,NULL,'',1,0,'C','0','0','system:customerService:list','#','admin','2026-04-14 12:03:29','',NULL,'') ON DUPLICATE KEY UPDATE menu_name=VALUES(menu_name), parent_id=VALUES(parent_id), order_num=VALUES(order_num), path=VALUES(path), component=VALUES(component), query=VALUES(query), route_name=VALUES(route_name), is_frame=VALUES(is_frame), is_cache=VALUES(is_cache), menu_type=VALUES(menu_type), visible=VALUES(visible), status=VALUES(status), perms=VALUES(perms), icon=VALUES(icon), update_by="system", update_time=NOW();
INSERT INTO sys_menu (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
VALUES (3706,'客户服务已完成',3700,6,'done',NULL,NULL,'',1,0,'C','0','0','system:customerServiceDone:list','#','admin','2026-04-14 12:03:29','',NULL,'') ON DUPLICATE KEY UPDATE menu_name=VALUES(menu_name), parent_id=VALUES(parent_id), order_num=VALUES(order_num), path=VALUES(path), component=VALUES(component), query=VALUES(query), route_name=VALUES(route_name), is_frame=VALUES(is_frame), is_cache=VALUES(is_cache), menu_type=VALUES(menu_type), visible=VALUES(visible), status=VALUES(status), perms=VALUES(perms), icon=VALUES(icon), update_by="system", update_time=NOW();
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
VALUES (3803,'客户管理',3800,4,'customers',NULL,NULL,'',1,0,'C','0','0','system:customer:list','tree','','2026-04-09 09:58:39','',NULL,'') ON DUPLICATE KEY UPDATE menu_name=VALUES(menu_name), parent_id=VALUES(parent_id), order_num=VALUES(order_num), path=VALUES(path), component=VALUES(component), query=VALUES(query), route_name=VALUES(route_name), is_frame=VALUES(is_frame), is_cache=VALUES(is_cache), menu_type=VALUES(menu_type), visible=VALUES(visible), status=VALUES(status), perms=VALUES(perms), icon=VALUES(icon), update_by="system", update_time=NOW();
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

-- 数据查询授权：与预测分析一致，授予 director(10)/manager(11)/team_lead(12)
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`)
SELECT r.role_id, m.menu_id
FROM (SELECT 10 AS role_id UNION ALL SELECT 11 UNION ALL SELECT 12) r
CROSS JOIN (SELECT 3124 AS menu_id UNION ALL SELECT 3125 UNION ALL SELECT 3126) m;

-- ============================================================
-- Non-admin role permissions (full snapshot, idempotent)
-- director(10) / manager(11) / team_lead(12) / staff(13)
-- 557 grants total - source of truth from dev DB
-- ============================================================
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (10,3000);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (10,3001);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (10,3100);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (10,3101);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (10,3102);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (10,3103);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (10,3104);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (10,3105);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (10,3106);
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
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (11,3001);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (11,3100);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (11,3101);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (11,3102);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (11,3103);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (11,3104);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (11,3105);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (11,3106);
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
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (12,3001);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (12,3100);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (12,3101);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (12,3102);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (12,3103);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (12,3104);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (12,3105);
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (12,3106);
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
INSERT IGNORE INTO sys_role_menu (`role_id`, `menu_id`) VALUES (13,3001);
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
(4005,'线索跟进删除',4000,5,'',NULL,NULL,'',1,0,'F','0','0','system:businessLead:remove','','system',NOW(),'system',NOW(),'仅admin')
ON DUPLICATE KEY UPDATE menu_name=VALUES(menu_name),parent_id=VALUES(parent_id),order_num=VALUES(order_num),menu_type=VALUES(menu_type),visible=VALUES(visible),status=VALUES(status),perms=VALUES(perms),update_by='system',update_time=NOW();

-- 全体有效业务角色：菜单、查询、修改、导入、导出；不授予删除。
INSERT IGNORE INTO sys_role_menu (role_id, menu_id)
SELECT r.role_id, m.menu_id FROM sys_role r
JOIN sys_menu m ON m.menu_id IN (3980,4000,4001,4002,4003,4004)
WHERE r.del_flag='0';

-- admin/sysadmin：删除权限。
INSERT IGNORE INTO sys_role_menu (role_id, menu_id)
SELECT r.role_id, m.menu_id FROM sys_role r
JOIN sys_menu m ON m.menu_id = 4005
WHERE r.del_flag='0' AND r.role_key IN ('admin','sysadmin');

COMMIT;
