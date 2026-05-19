-- Restore CRM role permissions according to CRM role/org PRD.
-- Scope:
--   1. staff: business add/edit/import/submit allowed; no delete/note/conclude/task-summary/settings.
--   2. team_lead and above: task-summary, subordinate summary, note/conclude/delete.
--   3. sysadmin/admin keep full system settings.
--   4. director/manager/team_lead can view user/role management, but cannot add/delete/edit/import/assign.

SET NAMES utf8mb4;

START TRANSACTION;

-- System administrator role gets every configured menu/action permission.
INSERT IGNORE INTO sys_role_menu (role_id, menu_id)
SELECT r.role_id, m.menu_id
FROM sys_role r
CROSS JOIN sys_menu m
WHERE r.role_key = 'sysadmin'
  AND r.del_flag = '0';

-- Task summary page entries that exist in the React routes but were missing from sys_menu.
INSERT INTO sys_menu
    (menu_id, menu_name, parent_id, order_num, path, component, query, route_name,
     is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time, remark)
VALUES
    (3103, '周报分析', 3100, 3, 'weekly-analysis', NULL, NULL, '', 1, 0, 'C', '0', '0', 'system:taskSummary:weeklyAnalysis', '', 'system', NOW(), 'CRM task summary weekly analysis'),
    (3104, '已完成分析', 3100, 4, 'completed-analysis', NULL, NULL, '', 1, 0, 'C', '0', '0', 'system:taskSummary:completedAnalysis', '', 'system', NOW(), 'CRM completed analysis'),
    (3105, '周报查看', 3101, 1, '', NULL, NULL, '', 1, 0, 'F', '0', '0', 'system:weekly:list', '', 'system', NOW(), 'CRM weekly report list'),
    (3106, '周报汇总', 3101, 2, '', NULL, NULL, '', 1, 0, 'F', '0', '0', 'system:weekly:consolidate', '', 'system', NOW(), 'CRM weekly report consolidate'),
    (3107, '已完成查看', 3102, 1, '', NULL, NULL, '', 1, 0, 'F', '0', '0', 'system:completed:list', '', 'system', NOW(), 'CRM completed list'),
    (3108, '已完成上传', 3102, 2, '', NULL, NULL, '', 1, 0, 'F', '0', '0', 'system:completed:import', '', 'system', NOW(), 'CRM completed import'),
    (3109, '已完成汇总', 3102, 3, '', NULL, NULL, '', 1, 0, 'F', '0', '0', 'system:completed:consolidate', '', 'system', NOW(), 'CRM completed consolidate'),
    (3110, '已完成导出', 3102, 4, '', NULL, NULL, '', 1, 0, 'F', '0', '0', 'system:completed:export', '', 'system', NOW(), 'CRM completed export'),
    (3756, '导入', 3705, 6, '', NULL, NULL, '', 1, 0, 'F', '0', '0', 'system:customerService:import', '', 'system', NOW(), 'CRM customer service import'),
    (3765, '导入', 3706, 5, '', NULL, NULL, '', 1, 0, 'F', '0', '0', 'system:customerServiceDone:import', '', 'system', NOW(), 'CRM customer service done import')
ON DUPLICATE KEY UPDATE
    menu_name = VALUES(menu_name),
    parent_id = VALUES(parent_id),
    order_num = VALUES(order_num),
    path = VALUES(path),
    menu_type = VALUES(menu_type),
    visible = VALUES(visible),
    status = VALUES(status),
    perms = VALUES(perms),
    update_by = 'system',
    update_time = NOW();

-- Leaders can use task summary and the backend action permissions used by @PreAuthorize.
INSERT IGNORE INTO sys_role_menu (role_id, menu_id)
SELECT r.role_id, m.menu_id
FROM sys_role r
JOIN sys_menu m ON m.menu_id IN (3100, 3101, 3102, 3103, 3104, 3105, 3106, 3107, 3108, 3109, 3110, 3756, 3765)
WHERE r.role_key IN ('director', 'manager', 'team_lead', 'sysadmin')
  AND r.del_flag = '0';

-- Staff must not receive task summary or completed/weekly backend action permissions.
DELETE rm
FROM sys_role_menu rm
JOIN sys_role r ON r.role_id = rm.role_id
JOIN sys_menu m ON m.menu_id = rm.menu_id
WHERE r.role_key = 'staff'
  AND (
      m.menu_id = 3100
      OR m.parent_id = 3100
      OR m.parent_id IN (3101, 3102, 3103, 3104)
      OR m.perms LIKE 'system:taskSummary:%'
      OR m.perms LIKE 'system:weekly:%'
      OR m.perms LIKE 'system:completed:%'
  );

-- Business leaders can view user/role management, but cannot mutate system settings.
DELETE rm
FROM sys_role_menu rm
JOIN sys_role r ON r.role_id = rm.role_id
JOIN sys_menu m ON m.menu_id = rm.menu_id
WHERE r.role_key IN ('director', 'manager', 'team_lead')
  AND (
      m.menu_id = 3803
      OR m.parent_id = 3803
      OR m.perms IN (
          'system:user:add', 'system:user:edit', 'system:user:remove', 'system:user:import',
          'system:user:resetPwd', 'system:user:authMenu', 'system:user:authData',
          'system:role:add', 'system:role:edit', 'system:role:remove'
      )
  );

INSERT IGNORE INTO sys_role_menu (role_id, menu_id)
SELECT r.role_id, m.menu_id
FROM sys_role r
JOIN sys_menu m ON m.menu_id IN (3800, 3801, 3802, 3811, 3816, 3821)
WHERE r.role_key IN ('director', 'manager', 'team_lead')
  AND r.del_flag = '0';

-- Staff cannot see any system settings menu.
DELETE rm
FROM sys_role_menu rm
JOIN sys_role r ON r.role_id = rm.role_id
JOIN sys_menu m ON m.menu_id = rm.menu_id
WHERE r.role_key = 'staff'
  AND (
      m.menu_id = 3800
      OR m.parent_id = 3800
      OR m.parent_id IN (3801, 3802, 3803)
  );

-- Staff business permissions: list/query/export plus add/edit/import/submit/progress.
-- Excludes delete, leader note, leader conclude, approval, task summary, and system settings.
INSERT IGNORE INTO sys_role_menu (role_id, menu_id)
SELECT r.role_id, m.menu_id
FROM sys_role r
JOIN sys_menu m ON m.menu_id IN (
    3000, 3001,
    3300, 3301, 3302, 3311, 3312, 3313, 3315, 3316, 3321, 3322, 3323,
    3400, 3401, 3402, 3403, 3411, 3412, 3413, 3415, 3416, 3421, 3422, 3423, 3431, 3432,
    3500, 3501, 3502, 3503, 3511, 3512, 3513, 3515, 3516, 3521, 3522, 3523, 3531, 3532,
    3600, 3601, 3602, 3611, 3612, 3613, 3615, 3616, 3621, 3622, 3623, 3837, 3838, 3839, 3840,
    3700, 3701, 3702, 3703, 3704, 3705, 3706,
    3711, 3712, 3713, 3715, 3716,
    3721, 3722, 3723, 3725, 3726,
    3731, 3732, 3733, 3735, 3736,
    3741, 3742, 3743,
    3751, 3752, 3753, 3755, 3756,
    3761, 3762, 3764, 3765,
    3850, 3851, 3852, 3861, 3862, 3863, 3865, 3866, 3871, 3872
)
WHERE r.role_key = 'staff'
  AND r.del_flag = '0';

-- Clean any accidental staff leader/admin permissions.
DELETE rm
FROM sys_role_menu rm
JOIN sys_role r ON r.role_id = rm.role_id
JOIN sys_menu m ON m.menu_id = rm.menu_id
WHERE r.role_key = 'staff'
  AND (
      m.perms REGEXP ':(remove|note|conclude|approve)$'
      OR m.perms IN ('system:contractAnomaly:dispatch')
  );

-- Team leaders were missing the whole after-sale issue module; restore it with leader actions.
INSERT IGNORE INTO sys_role_menu (role_id, menu_id)
SELECT r.role_id, m.menu_id
FROM sys_role r
JOIN sys_menu m ON m.menu_id IN (
    3850, 3851, 3852,
    3861, 3862, 3863, 3864, 3865, 3866,
    3871, 3872, 3873, 3874
)
WHERE r.role_key = 'team_lead'
  AND r.del_flag = '0';

-- Patch task is a business capability; staff can add/edit, leaders can also delete.
INSERT IGNORE INTO sys_role_menu (role_id, menu_id)
SELECT r.role_id, m.menu_id
FROM sys_role r
JOIN sys_menu m ON m.menu_id IN (3837, 3838, 3839, 3840, 3841)
WHERE r.role_key IN ('director', 'manager', 'team_lead', 'sysadmin')
  AND r.del_flag = '0';

COMMIT;
