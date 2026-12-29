"""Run with MYSQL_PWD set: python scripts/check_completed_upload_sql.py -u root crm_db.

Exercises the actual notice Mapper SQL in a disposable database; no business data is touched.
"""
import re
import subprocess
import sys
import uuid
import xml.etree.ElementTree as ET
from pathlib import Path

root = Path(__file__).resolve().parents[1]
sql = (root / '02_crm_schema.sql').read_text(encoding='utf-8')
ddl = re.search(r'CREATE TABLE IF NOT EXISTS `crm_completed_import_log`.*?;', sql, re.S).group()
mapper = ET.parse(root / 'RuoYi-Vue-master/ruoyi-system/src/main/resources/mapper/system/CrmCompletedUploadMapper.xml').getroot()
query = mapper.find("select[@id='selectLatestImportNotice']").text
insert = mapper.find("insert[@id='insertImportNotice']")
initial = ''.join(insert.itertext())
normal = insert.text
command = ['mysql', '--default-character-set=utf8mb4', '--batch', '--skip-column-names', *sys.argv[1:]]

def run(statement):
    result = subprocess.run(command, input=statement, text=True, encoding='utf-8', capture_output=True)
    if result.returncode:
        raise RuntimeError(result.stderr)
    return result.stdout.splitlines()

def bind(statement, values):
    return re.sub(r'#\{([^}]+)\}', lambda m: 'NULL' if values[m[1]] is None
                  else "'" + str(values[m[1]]).replace("'", "''") + "'", statement)

database = 'crm_completed_upload_check_' + uuid.uuid4().hex
run(f'CREATE DATABASE `{database}` CHARACTER SET utf8mb4;')
try:
    statements = [f'USE `{database}`;', ddl, ddl,
        "CREATE TABLE sys_user(user_id BIGINT PRIMARY KEY,dept_id BIGINT,del_flag CHAR(1));",
        "CREATE TABLE sys_dept(dept_id BIGINT PRIMARY KEY,ancestors VARCHAR(200));",
        "INSERT INTO sys_dept VALUES(100,'0'),(201,'0,100'),(303,'0,100,201'),(304,'0,100,201'),(300,'0,100,200');",
        "INSERT INTO sys_user VALUES(1,100,'0'),(2,303,'0'),(3,201,'0'),(4,303,'0'),(5,303,'0'),(6,304,'0'),(7,300,'0');"]
    expected = []
    for index, (writer, name, dept, checks) in enumerate([
        (1, 'admin', None, {1: 'admin', 5: 'admin', 6: 'admin', 7: 'admin'}),
        (2, '2admin', 201, {1: 'admin', 5: '2admin', 6: '2admin', 7: 'admin'}),
        (3, 'manager', 201, {3: 'manager', 5: 'manager', 6: 'manager', 7: 'admin'}),
        (4, 'team_lead', 303, {1: 'admin', 3: 'manager', 4: 'team_lead', 5: 'team_lead', 6: 'manager', 7: 'admin'}),
    ]):
        values = dict(id=8, uploaderId=writer, uploaderName=name, deptId=dept,
                      fileName=name + '.xlsx', createTime='2026-11-27 10:30:00.000')
        statements.append(bind(initial if index == 0 else normal, values) + ';')
        if index == 0:
            statements.extend([bind(initial, values) + ';', 'SELECT COUNT(*) FROM crm_completed_import_log;'])
            expected.append('1')
        for viewer, uploader in checks.items():
            statements.append(bind(query, dict(uploadId=8, viewerId=viewer)) + ';')
            expected.append(f'8\t{ {"admin": 1, "2admin": 2, "manager": 3, "team_lead": 4}[uploader]}\t{uploader}\t'
                            + ('NULL' if uploader == 'admin' else '303' if uploader == 'team_lead' else '201')
                            + f'\t{uploader}.xlsx\t2026-11-27 10:30:00.000')
    actual = run('\n'.join(statements))
    assert actual == expected, f'Expected {expected}, got {actual}'
finally:
    assert database.startswith('crm_completed_upload_check_') and re.fullmatch(r'[a-z0-9_]+', database)
    run(f'DROP DATABASE `{database}`;')
print('Completed upload SQL checks passed: global/department/manager/team visibility, sibling isolation, timestamp ties and idempotent initial notice.')
