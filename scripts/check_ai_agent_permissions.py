"""Run: python scripts/check_ai_agent_permissions.py -u root crm_db (password via MYSQL_PWD).

Uses a disposable isolated database; never modifies the selected business database.
"""
import subprocess
import sys
from uuid import uuid4
from pathlib import Path
import xml.etree.ElementTree as ET

root = Path(__file__).resolve().parents[1]
source = (root / '03_crm_init_data.sql').read_text(encoding='utf-8')
block = source.split('-- === CRM AI AGENT PERMISSIONS BEGIN ===', 1)[1].split(
    '-- === CRM AI AGENT PERMISSIONS END ===', 1)[0]
modules = source.split('-- === CRM MODULE ACCESS BEGIN ===', 1)[1].split(
    '-- === CRM MODULE ACCESS END ===', 1)[0]
setup = """
CREATE TABLE sys_role (role_id BIGINT PRIMARY KEY, role_name VARCHAR(30),
    role_key VARCHAR(100), role_sort INT, status CHAR(1), del_flag CHAR(1));
CREATE TABLE sys_role_menu (role_id BIGINT, menu_id BIGINT, PRIMARY KEY(role_id,menu_id));
CREATE TABLE sys_menu (menu_id BIGINT PRIMARY KEY, menu_name VARCHAR(100),
    parent_id BIGINT, order_num INT, path VARCHAR(200), menu_type CHAR(1), visible CHAR(1),
    status CHAR(1), perms VARCHAR(100), create_by VARCHAR(64), create_time DATETIME);
INSERT INTO sys_role (role_id,role_name,role_key,role_sort,status,del_flag) VALUES
(1,'Admin','admin',1,'0','0'),(2,'Sysadmin','sysadmin',2,'0','0'),
(3,'Director','director',3,'0','0'),(4,'Manager','manager',4,'0','0'),
(5,'Lead','team_lead',5,'0','0'),(6,'Staff','staff',6,'0','0'),
(7,'Other','other',7,'0','0'),(8,'Disabled','team_lead',8,'1','0'),
(9,'Deleted','manager',9,'0','2'),(10,'Department admin','data_entry',10,'0','0');
INSERT INTO sys_role_menu VALUES (6,5400),(7,5400),(5,5402),(5,5403),(6,3104);
INSERT INTO sys_menu (menu_id,parent_id,menu_type,perms) VALUES
(3000,0,'C',''),(3001,0,'C',''),(3100,0,'M',''),(5420,0,'M',''),
(3300,0,'M',''),(3970,0,'C','system:dispatch:list'),(5410,0,'C','system:departmentReport:view'),
(3101,3100,'C',''),(3102,5420,'C',''),(3104,3100,'C',''),(3120,3100,'C',''),
(3140,5420,'C','system:signForecast:list'),(3803,5420,'C','system:customer:list'),
(5421,5420,'C','system:forecast:list'),(3105,3101,'F','system:weekly:list'),
(3107,3102,'F','system:completed:list'),(3831,3803,'F','system:customer:query'),
(3124,3100,'C','system:taskSummary:dataQuery'),(3125,3124,'F','system:dataQuery:list'),
(3126,3124,'F','system:dataQuery:export'),(9990,3101,'M',''),(9991,9990,'F','extra:deep'),
(3971,3970,'F','system:dispatch:list'),(3972,3970,'F','system:dispatch:edit'),
(3973,3970,'F','system:dispatch:export'),(3974,3970,'F','system:dispatch:import'),
(3975,3970,'F','system:dispatch:add'),(3991,3970,'F','system:businessPromotionTask:list'),
(3992,3970,'F','system:businessPromotionTask:add'),(3993,3970,'F','system:businessPromotionTask:edit'),
(3994,3970,'F','system:businessPromotionTask:remove'),
(3837,3700,'C','system:patchTask:list'),(3839,3837,'F','system:patchTask:add'),(3840,3837,'F','system:patchTask:edit'),
(3122,3120,'F','system:forecast:import'),(3301,3300,'C','system:contract:list'),
(3141,3140,'F','system:signForecast:add'),(3142,3140,'F','system:signForecast:edit'),
(3143,3140,'F','system:signForecast:import'),(3144,3140,'F','system:signForecast:export'),
(3145,3140,'F','system:signForecast:remove'),(3146,3140,'F','system:signForecast:settings'),
(3108,3102,'F','system:completed:export');
INSERT INTO sys_role_menu VALUES (6,9991),(7,5420),(8,3971),(9,3104),
(2,3001),(3,3124),(5,3125),(5,3122),(6,3301);
"""
check = """
SELECT CONCAT('use=',GROUP_CONCAT(role_id ORDER BY role_id)) FROM sys_role_menu WHERE menu_id=5400;
SELECT CONCAT('manage=',COUNT(*)) FROM sys_role_menu WHERE menu_id IN (5401,5402,5403);
SELECT CONCAT('unrelated=',COUNT(*)) FROM sys_role_menu WHERE role_id=6 AND menu_id=3104;
"""
module_check = """
SELECT CONCAT('ai-parent=',parent_id) FROM sys_menu WHERE menu_id=5400;
SELECT CONCAT('order=',GROUP_CONCAT(menu_id ORDER BY order_num)) FROM sys_menu WHERE menu_id IN (3100,5420,3300);
SELECT CONCAT('restricted=',GROUP_CONCAT(role_id ORDER BY role_id)) FROM sys_role_menu WHERE menu_id=3001;
SELECT CONCAT('query-menus=',COUNT(*)) FROM sys_menu WHERE menu_id IN (3124,3125,3126);
SELECT CONCAT('query-grants=',COUNT(*)) FROM sys_role_menu WHERE menu_id IN (3124,3125,3126);
SELECT CONCAT('report=',GROUP_CONCAT(role_id ORDER BY role_id)) FROM sys_role_menu WHERE menu_id=5410;
SELECT CONCAT('customer=',GROUP_CONCAT(role_id ORDER BY role_id)) FROM sys_role_menu WHERE menu_id=3803;
SELECT CONCAT('staff-restricted=',COUNT(*)) FROM sys_role_menu WHERE role_id IN (6,7,8,9) AND menu_id NOT IN (3301,3970,3971,3972,3973,5430,5431,3100,5420,3101,3102,3104,3120,3140,5421,3105,3107,3141,3142,3143,3144);
SELECT CONCAT('staff-analysis=',COUNT(*)) FROM sys_role_menu WHERE role_id=6 AND menu_id IN (3100,5420,3101,3102,3104,3120,3140,5421,3105,3107);
SELECT CONCAT('staff-sign=',COUNT(*)) FROM sys_role_menu WHERE role_id=6 AND menu_id IN (3141,3142,3143,3144);
SELECT CONCAT('staff-write=',COUNT(*)) FROM sys_role_menu WHERE role_id=6 AND menu_id IN (3122,3108,3145,3146);
SELECT CONCAT('inactive-tasks=',COUNT(*)) FROM sys_role_menu WHERE role_id IN (8,9) AND menu_id IN (3970,3971,3972,3973,5430,5431);
SELECT CONCAT('unrelated-business=',COUNT(*)) FROM sys_role_menu WHERE role_id=6 AND menu_id=3301;
SELECT CONCAT('existing-import=',COUNT(*)) FROM sys_role_menu WHERE role_id=5 AND menu_id=3122;
SELECT CONCAT('no-extra-import=',COUNT(*)) FROM sys_role_menu WHERE role_id=4 AND menu_id=3122;
SELECT CONCAT('tasks-type=',menu_type) FROM sys_menu WHERE menu_id=3970;
SELECT CONCAT('task-children=',GROUP_CONCAT(CONCAT(menu_id,':',path) ORDER BY order_num)) FROM sys_menu WHERE menu_id IN (5430,5431,5432) AND parent_id=3970;
SELECT CONCAT('mine=',GROUP_CONCAT(role_id ORDER BY role_id)) FROM sys_role_menu WHERE menu_id=5430;
SELECT CONCAT('ledger=',GROUP_CONCAT(role_id ORDER BY role_id)) FROM sys_role_menu WHERE menu_id=5431;
SELECT CONCAT('assign=',GROUP_CONCAT(role_id ORDER BY role_id)) FROM sys_role_menu WHERE menu_id=5432;
SELECT CONCAT('dispatch-import=',GROUP_CONCAT(role_id ORDER BY role_id)) FROM sys_role_menu WHERE menu_id=3974;
SELECT CONCAT('dispatch-generate=',GROUP_CONCAT(role_id ORDER BY role_id)) FROM sys_role_menu WHERE menu_id=3975;
SELECT CONCAT('dispatch-process=',GROUP_CONCAT(role_id ORDER BY role_id)) FROM sys_role_menu WHERE menu_id=3972;
SELECT CONCAT('dispatch-export=',GROUP_CONCAT(role_id ORDER BY role_id)) FROM sys_role_menu WHERE menu_id=3973;
SELECT CONCAT('promotion-edit=',GROUP_CONCAT(role_id ORDER BY role_id)) FROM sys_role_menu WHERE menu_id=3993;
SELECT CONCAT('patch-add=',GROUP_CONCAT(role_id ORDER BY role_id)) FROM sys_role_menu WHERE menu_id=3839;
"""
command = ['mysql', '--default-character-set=utf8mb4', '--batch', '--skip-column-names', *sys.argv[1:]]
database = 'crm_module_access_test_' + uuid4().hex
subprocess.run(command, input=f'CREATE DATABASE `{database}` CHARACTER SET utf8mb4;',
               text=True, encoding='utf-8', capture_output=True, check=True)
try:
    # Actual employee aggregate SQL, against isolated tables; never query/write business rows.
    mapper = ET.parse(root / 'RuoYi-Vue-master/ruoyi-system/src/main/resources/mapper/system/CrmWeeklyTrendMapper.xml')
    aggregate = mapper.find("select[@id='selectPersonalSummary']").text
    aggregate = aggregate.replace('#{userId}', '108').replace('#{nickName}', "'Self'").replace('#{weekStart}', "'2026-12-01'").replace('#{weekEnd}', "'2026-12-08'")
    personal_setup = ''
    personal_expected = []
    for module, owner, name in [
        ('contract', 'responsible_user_id', 'responsible'), ('invoice', 'responsible_user_id', 'responsible'),
        ('payment', 'responsible_user_id', 'responsible'), ('issue', 'primary_responsible_user_id', 'primary_responsible'),
        ('patch', 'service_manager_user_id', 'service_manager'), ('customer_service', 'responsible_user_id', 'responsible'),
        ('project_handover', 'responsible_user_id', 'service_manager'), ('mojiadi', 'responsible_user_id', 'service_manager'),
        ('business_promotion', 'responsible_user_id', 'service_manager'), ('business_lead', 'responsible_user_id', 'customer_relation_owner'),
        ('bid_info', 'responsible_user_id', 'customer_relation_owner'), ('project_forecast', 'customer_manager_user_id', 'customer_manager')]:
        personal_setup += f"CREATE TABLE crm_{module} ({owner} BIGINT, {name} VARCHAR(100), create_time DATETIME, update_time DATETIME, focus_type VARCHAR(30), responsible_user_ids VARCHAR(100));\n"
        for uid, nickname in [(108, 'Self'), (109, 'Self'), ('NULL', 'Self'), ('NULL', 'Other'), (109, 'Other')]:
            personal_setup += f"INSERT INTO crm_{module} VALUES ({uid},'{nickname}','2026-12-02','2026-12-03','本周新增',NULL);\n"
        stock = 1 if module == 'project_forecast' else 2
        if module == 'business_lead':
            personal_setup += "INSERT INTO crm_business_lead VALUES (109,'Other','2026-12-02','2026-12-03','本周新增','108,109'), (108,'Self','2026-12-02','2026-12-03','本周新增','109');\n"
            stock += 1
        personal_expected.append(f"{'handover' if module == 'project_handover' else module}\t{stock}\t{0 if module == 'mojiadi' else stock}\t{stock}")
    personal = subprocess.run(command, input=f'USE `{database}`;\n' + personal_setup + aggregate + ';',
        text=True, encoding='utf-8', capture_output=True, check=True)
    if personal.stdout.splitlines() != personal_expected:
        raise AssertionError(f'Personal aggregate mismatch: {personal.stdout}')
    result = subprocess.run(command,
        input=f'USE `{database}`;\n' + setup + block + check + block + check + modules + module_check + modules + module_check,
        text=True, encoding='utf-8', capture_output=True)
finally:
    subprocess.run(command, input=f'DROP DATABASE `{database}`;',
                   text=True, encoding='utf-8', capture_output=True, check=True)
if result.returncode:
    raise RuntimeError(result.stderr)
expected = ['use=1,2,3,4,5,10', 'manage=0', 'unrelated=1'] * 2
expected += ['ai-parent=3100', 'order=3100,5420,3300', 'restricted=1,10', 'query-menus=0', 'query-grants=0',
             'report=1,2,3,4,5,10', 'customer=1,2,3,4,5,10', 'staff-restricted=0',
             'staff-analysis=10', 'staff-sign=4', 'staff-write=0', 'inactive-tasks=0',
             'unrelated-business=1', 'existing-import=1', 'no-extra-import=0', 'tasks-type=M',
             'task-children=5430:mine,5431:ledger,5432:assign', 'mine=1,2,3,4,5,6,7,10',
             'ledger=1,2,3,4,5,6,7,10', 'assign=1,2,3,4,5,10',
             'dispatch-import=1,2,3,4,5,10', 'dispatch-generate=1,2,3,4,5,10',
             'dispatch-process=1,2,3,4,5,6,7,10', 'dispatch-export=1,2,3,4,5,6,7,10',
             'promotion-edit=1,2,3,4,5,10', 'patch-add=1,2,3,4,5,10'] * 2
actual = result.stdout.splitlines()
if actual != expected:
    raise AssertionError(f'Expected {expected}, got {actual}')
print('Module permissions passed: employee analysis/read-only grants, retained sign forecast operations, personal aggregate SQL, leader restrictions and idempotent replay.')
