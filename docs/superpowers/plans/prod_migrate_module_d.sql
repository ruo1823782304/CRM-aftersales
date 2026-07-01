-- ============================================================
-- 模块 D（开票/回款变更）生产迁移脚本 —— 纯语句版（不用动态SQL，避开引号解析问题）
-- 适用：生产存量库 crm_db
-- 执行（务必带 --force：已存在的列/键会报错但跳过继续，不影响其余）：
--   mysql -uroot -p'CrmRoot@2026' --default-character-set=utf8mb4 --force crm_db < /home/crm/sql/prod_migrate_module_d.sql
-- ============================================================

-- ---------- 1) 关键：generate_change（缺它→开票/回款列表查询报错→列表空）----------
ALTER TABLE crm_invoice ADD COLUMN generate_change VARCHAR(5) DEFAULT '否' COMMENT '是否生成变更(是/否)' AFTER need_change;
ALTER TABLE crm_payment ADD COLUMN generate_change VARCHAR(5) DEFAULT '否' COMMENT '是否生成变更(是/否)' AFTER need_change;

-- ---------- 1b) 模块 G 字段（多半已存在，--force 下报 Duplicate column 跳过即可）----------
ALTER TABLE crm_invoice ADD COLUMN cumulative_change_time VARCHAR(50) DEFAULT '' COMMENT '累积变更时间' AFTER change_count;
ALTER TABLE crm_invoice ADD COLUMN focus VARCHAR(20) DEFAULT NULL COMMENT '关注标识' AFTER cumulative_change_time;
ALTER TABLE crm_invoice ADD COLUMN invoice_due_date DATE NULL COMMENT '应开票时间' AFTER focus;
ALTER TABLE crm_invoice ADD COLUMN actual_invoice_time DATE NULL COMMENT '实开票时间';
ALTER TABLE crm_invoice ADD COLUMN contract_no VARCHAR(100) DEFAULT '' COMMENT '合同编号' AFTER actual_invoice_time;
ALTER TABLE crm_invoice ADD COLUMN contract_name VARCHAR(200) DEFAULT '' COMMENT '合同名称' AFTER contract_no;
ALTER TABLE crm_invoice ADD COLUMN contract_amount DECIMAL(15,2) DEFAULT 0 COMMENT '合同金额' AFTER contract_name;
ALTER TABLE crm_invoice ADD COLUMN payment_condition VARCHAR(200) DEFAULT '' COMMENT '支付条件' AFTER contract_amount;
ALTER TABLE crm_invoice ADD COLUMN first_invoice_time DATE NULL COMMENT '第一次应开票时间' AFTER payment_condition;
ALTER TABLE crm_payment ADD COLUMN cumulative_change_time VARCHAR(50) DEFAULT '' COMMENT '累积变更时间' AFTER change_count;
ALTER TABLE crm_payment ADD COLUMN focus VARCHAR(20) DEFAULT NULL COMMENT '关注标识' AFTER cumulative_change_time;
ALTER TABLE crm_payment ADD COLUMN payment_due_date DATE NULL COMMENT '应回款时间' AFTER focus;
ALTER TABLE crm_payment ADD COLUMN actual_payment_time DATE NULL COMMENT '实回款时间';
ALTER TABLE crm_payment ADD COLUMN contract_no VARCHAR(100) DEFAULT '' COMMENT '合同编号' AFTER actual_payment_time;
ALTER TABLE crm_payment ADD COLUMN contract_name VARCHAR(200) DEFAULT '' COMMENT '合同名称' AFTER contract_no;
ALTER TABLE crm_payment ADD COLUMN contract_amount DECIMAL(15,2) DEFAULT 0 COMMENT '合同金额' AFTER contract_name;
ALTER TABLE crm_payment ADD COLUMN payment_condition VARCHAR(200) DEFAULT '' COMMENT '支付条件' AFTER contract_amount;
ALTER TABLE crm_payment ADD COLUMN invoice_time DATE NULL COMMENT '开票时间' AFTER payment_condition;
ALTER TABLE crm_payment ADD COLUMN first_payment_time DATE NULL COMMENT '第一次应回款时间' AFTER invoice_time;

-- ---------- 2) 变更表冗余列 ----------
ALTER TABLE crm_invoice_change ADD COLUMN customer_name VARCHAR(200) DEFAULT '' COMMENT '客户名称(冗余)' AFTER invoice_id;
ALTER TABLE crm_invoice_change ADD COLUMN contract_name VARCHAR(200) DEFAULT '' COMMENT '合同名称(冗余)' AFTER customer_name;
ALTER TABLE crm_invoice_change ADD COLUMN responsible   VARCHAR(100) DEFAULT '' COMMENT '责任人(冗余)' AFTER contract_name;
ALTER TABLE crm_invoice_change ADD COLUMN first_invoice_time DATE NULL COMMENT '第一次应开票时间' AFTER change_count;
ALTER TABLE crm_invoice_change ADD COLUMN cumulative_change_time VARCHAR(100) DEFAULT '' COMMENT '累计变更时间' AFTER changed_time;
ALTER TABLE crm_payment_change ADD COLUMN customer_name VARCHAR(200) DEFAULT '' COMMENT '客户名称(冗余)' AFTER payment_id;
ALTER TABLE crm_payment_change ADD COLUMN contract_name VARCHAR(200) DEFAULT '' COMMENT '合同名称(冗余)' AFTER customer_name;
ALTER TABLE crm_payment_change ADD COLUMN responsible   VARCHAR(100) DEFAULT '' COMMENT '责任人(冗余)' AFTER contract_name;
ALTER TABLE crm_payment_change ADD COLUMN first_payment_time DATE NULL COMMENT '第一次应回款时间' AFTER change_count;
ALTER TABLE crm_payment_change ADD COLUMN cumulative_change_time VARCHAR(100) DEFAULT '' COMMENT '累计变更时间' AFTER changed_time;

-- 回填冗余列（从源单据 JOIN 取）
UPDATE crm_invoice_change c JOIN crm_invoice i ON c.invoice_id=i.id
  SET c.customer_name=i.customer_name,
      c.contract_name=i.contract_name,
      c.responsible=i.responsible,
      c.first_invoice_time=COALESCE(c.first_invoice_time, i.first_invoice_time),
      c.cumulative_change_time=IF(c.cumulative_change_time IS NULL OR c.cumulative_change_time='', i.cumulative_change_time, c.cumulative_change_time)
  WHERE (c.customer_name='' OR c.customer_name IS NULL)
     OR c.first_invoice_time IS NULL
     OR c.cumulative_change_time='' OR c.cumulative_change_time IS NULL;
UPDATE crm_payment_change c JOIN crm_payment p ON c.payment_id=p.id
  SET c.customer_name=p.customer_name,
      c.contract_name=p.contract_name,
      c.responsible=p.responsible,
      c.first_payment_time=COALESCE(c.first_payment_time, p.first_payment_time),
      c.cumulative_change_time=IF(c.cumulative_change_time IS NULL OR c.cumulative_change_time='', p.cumulative_change_time, c.cumulative_change_time)
  WHERE (c.customer_name='' OR c.customer_name IS NULL)
     OR c.first_payment_time IS NULL
     OR c.cumulative_change_time='' OR c.cumulative_change_time IS NULL;

-- 状态默认值语义迁移：旧默认'待审批'且从未走流程的 → '待提交'
UPDATE crm_invoice_change SET status='待提交' WHERE status='待审批' AND approval_time IS NULL AND changed_time IS NULL;
UPDATE crm_payment_change SET status='待提交' WHERE status='待审批' AND approval_time IS NULL AND changed_time IS NULL;

-- ---------- 3) 导入权限菜单 3434/3534 + 角色授权 ----------
INSERT INTO sys_menu (menu_id, menu_name, parent_id, order_num, path, component, is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time, remark)
VALUES (3434,'导入',3403,4,'',NULL,1,0,'F','0','0','system:invoiceChange:import','#','admin',NOW(),'')
ON DUPLICATE KEY UPDATE menu_name=VALUES(menu_name), parent_id=VALUES(parent_id), perms=VALUES(perms), menu_type=VALUES(menu_type), update_time=NOW();
INSERT INTO sys_menu (menu_id, menu_name, parent_id, order_num, path, component, is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time, remark)
VALUES (3534,'导入',3503,4,'',NULL,1,0,'F','0','0','system:paymentChange:import','#','admin',NOW(),'')
ON DUPLICATE KEY UPDATE menu_name=VALUES(menu_name), parent_id=VALUES(parent_id), perms=VALUES(perms), menu_type=VALUES(menu_type), update_time=NOW();
INSERT IGNORE INTO sys_role_menu (role_id, menu_id) SELECT role_id, 3434 FROM sys_role_menu WHERE menu_id = 3403;
INSERT IGNORE INTO sys_role_menu (role_id, menu_id) SELECT role_id, 3534 FROM sys_role_menu WHERE menu_id = 3503;

-- ---------- 4) 唯一键查重（以下两条都应返回 0 行）----------
SELECT '开票变更撞键' AS chk, customer_name, change_round, change_count, COUNT(*) c
  FROM crm_invoice_change GROUP BY customer_name, change_round, change_count HAVING c>1;
SELECT '回款变更撞键' AS chk, customer_name, change_round, change_count, COUNT(*) c
  FROM crm_payment_change GROUP BY customer_name, change_round, change_count HAVING c>1;

-- ---------- 5) 建唯一键（若上面查重有行→本段报 1062，--force 下跳过；并条后再单独建）----------
ALTER TABLE crm_invoice_change ADD UNIQUE KEY uk_change (customer_name, change_round, change_count);
ALTER TABLE crm_payment_change ADD UNIQUE KEY uk_change (customer_name, change_round, change_count);

-- ---------- 6) 验证 ----------
SELECT TABLE_NAME, COLUMN_NAME FROM information_schema.COLUMNS WHERE TABLE_SCHEMA=DATABASE()
  AND COLUMN_NAME IN ('generate_change','focus','invoice_due_date','payment_due_date','actual_invoice_time','actual_payment_time','first_invoice_time','first_payment_time','cumulative_change_time','customer_name')
  AND TABLE_NAME IN ('crm_invoice','crm_payment','crm_invoice_change','crm_payment_change') ORDER BY TABLE_NAME, COLUMN_NAME;
SELECT TABLE_NAME, INDEX_NAME FROM information_schema.STATISTICS WHERE TABLE_SCHEMA=DATABASE() AND INDEX_NAME='uk_change';
SELECT menu_id, perms FROM sys_menu WHERE menu_id IN (3434,3534);
