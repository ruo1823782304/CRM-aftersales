SET NAMES utf8mb4;

START TRANSACTION;

UPDATE crm_contract c
JOIN sys_user u ON u.nick_name = (c.responsible COLLATE utf8mb4_general_ci) AND u.status = '0' AND u.del_flag = '0'
SET c.responsible_user_id = u.user_id
WHERE (c.responsible_user_id IS NULL OR c.responsible_user_id <> u.user_id)
  AND c.responsible IS NOT NULL
  AND c.responsible <> '';

UPDATE crm_invoice i
JOIN sys_user u ON u.nick_name = (i.responsible COLLATE utf8mb4_general_ci) AND u.status = '0' AND u.del_flag = '0'
SET i.responsible_user_id = u.user_id
WHERE (i.responsible_user_id IS NULL OR i.responsible_user_id <> u.user_id)
  AND i.responsible IS NOT NULL
  AND i.responsible <> '';

UPDATE crm_payment p
JOIN sys_user u ON u.nick_name = (p.responsible COLLATE utf8mb4_general_ci) AND u.status = '0' AND u.del_flag = '0'
SET p.responsible_user_id = u.user_id
WHERE (p.responsible_user_id IS NULL OR p.responsible_user_id <> u.user_id)
  AND p.responsible IS NOT NULL
  AND p.responsible <> '';

UPDATE crm_customer_service s
JOIN sys_user u ON u.nick_name = (s.responsible COLLATE utf8mb4_general_ci) AND u.status = '0' AND u.del_flag = '0'
SET s.responsible_user_id = u.user_id
WHERE (s.responsible_user_id IS NULL OR s.responsible_user_id <> u.user_id)
  AND s.responsible IS NOT NULL
  AND s.responsible <> '';

UPDATE crm_customer_service_done d
JOIN sys_user u ON u.nick_name = (d.responsible COLLATE utf8mb4_general_ci) AND u.status = '0' AND u.del_flag = '0'
SET d.responsible_user_id = u.user_id
WHERE (d.responsible_user_id IS NULL OR d.responsible_user_id <> u.user_id)
  AND d.responsible IS NOT NULL
  AND d.responsible <> '';

UPDATE crm_visit v
JOIN sys_user u ON u.nick_name = (v.responsible COLLATE utf8mb4_general_ci) AND u.status = '0' AND u.del_flag = '0'
SET v.responsible_user_id = u.user_id
WHERE (v.responsible_user_id IS NULL OR v.responsible_user_id <> u.user_id)
  AND v.responsible IS NOT NULL
  AND v.responsible <> '';

UPDATE crm_inspection i
JOIN sys_user u ON u.nick_name = (i.responsible COLLATE utf8mb4_general_ci) AND u.status = '0' AND u.del_flag = '0'
SET i.responsible_user_id = u.user_id
WHERE (i.responsible_user_id IS NULL OR i.responsible_user_id <> u.user_id)
  AND i.responsible IS NOT NULL
  AND i.responsible <> '';

UPDATE crm_other_service o
JOIN sys_user u ON u.nick_name = (o.responsible COLLATE utf8mb4_general_ci) AND u.status = '0' AND u.del_flag = '0'
SET o.responsible_user_id = u.user_id
WHERE (o.responsible_user_id IS NULL OR o.responsible_user_id <> u.user_id)
  AND o.responsible IS NOT NULL
  AND o.responsible <> '';

UPDATE crm_patch p
JOIN sys_user u ON u.nick_name = (p.service_manager COLLATE utf8mb4_general_ci) AND u.status = '0' AND u.del_flag = '0'
SET p.service_manager_user_id = u.user_id
WHERE (p.service_manager_user_id IS NULL OR p.service_manager_user_id <> u.user_id)
  AND p.service_manager IS NOT NULL
  AND p.service_manager <> '';

UPDATE crm_issue i
JOIN sys_user u ON u.nick_name = (i.primary_responsible COLLATE utf8mb4_general_ci) AND u.status = '0' AND u.del_flag = '0'
SET i.primary_responsible_user_id = u.user_id
WHERE (i.primary_responsible_user_id IS NULL OR i.primary_responsible_user_id <> u.user_id)
  AND i.primary_responsible IS NOT NULL
  AND i.primary_responsible <> '';

COMMIT;
