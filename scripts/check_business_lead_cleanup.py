"""线索旧字段清理自检。--mysql 使用 MYSQL_PWD，仅创建/删除随机命名的隔离测试库。"""
import os
from pathlib import Path
import re
import subprocess
import sys
import uuid
import xml.etree.ElementTree as ET

ROOT = Path(__file__).resolve().parents[1]
SYSTEM = ROOT / 'RuoYi-Vue-master/ruoyi-system/src/main'
MIGRATION = ROOT / 'RuoYi-Vue-master/sql/20261027_remove_business_lead_legacy_fields.sql'


def check():
    migration = MIGRATION.read_text(encoding='utf-8')
    retired = re.search(r"SET @lead_legacy_columns := '([^']+)'", migration)[1].split(',')
    assert len(set(retired)) == 22 and 'registration_date' not in retired
    schema = (ROOT / '02_crm_schema.sql').read_text(encoding='utf-8')
    create = re.search(r'CREATE TABLE IF NOT EXISTS `crm_business_lead`\s*\(.*?\) ENGINE=.*?;', schema, re.S)[0]
    mapper_path = SYSTEM / 'resources/mapper/system/CrmBusinessLeadMapper.xml'
    mapper = ET.parse(mapper_path).getroot()
    sql = mapper_path.read_text(encoding='utf-8')
    domain = (SYSTEM / 'java/com/ruoyi/system/domain/CrmBusinessLead.java').read_text(encoding='utf-8')
    for column in retired:
        prop = re.sub(r'_([a-z])', lambda match: match[1].upper(), column)
        assert f'`{column}`' not in create, column
        assert not re.search(r'\b' + column + r'\b', sql), column
        assert not re.search(r'private \w+ ' + prop + r';', domain), prop
        assert not re.search(r'\b(?:get|set)' + prop[0].upper() + prop[1:] + r'\(', domain), prop
    assert '`registration_date`' in create and 'order by registration_date desc, id desc' in sql
    columns = set(re.findall(r'^\s*`(\w+)`', create, re.M))
    mapped = {field.attrib['column'] for field in mapper.find('resultMap')}
    assert columns == mapped, (columns - mapped, mapped - columns)
    insert = ''.join(mapper.find("insert[@id='insert']").itertext())
    names, values = re.search(r'\((.*?)\)\s*values\s*\((.*?)\)', insert, re.S).groups()
    assert len(names.split(',')) == len(values.split(','))
    assert set(re.findall(r'#\{(\w+)\}', values)) <= set(re.findall(r'private \w+ (\w+);', domain)) | {'createBy', 'createTime', 'updateBy', 'updateTime'}
    for table, required in [('crm_bid_info', 'business_line'), ('crm_issue', 'registrant'), ('crm_issue', 'follow_up_plan')]:
        block = re.search(r'CREATE TABLE IF NOT EXISTS `' + table + r'`\s*\(.*?\) ENGINE=', schema, re.S)[0]
        assert f'`{required}`' in block, (table, required)
    print('Static checks passed: 22 retired columns removed; current columns, INSERT alignment and other modules preserved.')
    return retired, create, migration, mapper, insert


def check_mysql(retired, create, migration, mapper, insert):
    assert os.environ.get('MYSQL_PWD'), '请通过 MYSQL_PWD 提供本地测试账号密码'
    database = 'crm_lead_cleanup_test_' + uuid.uuid4().hex
    assert re.fullmatch(r'crm_lead_cleanup_test_[a-f0-9]{32}', database)

    def query(sql, use_database=True):
        command = ['mysql', '--host=127.0.0.1', '--user=root', '--default-character-set=utf8mb4', '--batch', '--skip-column-names']
        if os.environ.get('MYSQL_TCP_PORT'):
            command += ['--port=' + os.environ['MYSQL_TCP_PORT']]
        if use_database:
            command += ['--database=' + database]
        result = subprocess.run(command, input=sql, capture_output=True, text=True, encoding='utf-8')
        assert result.returncode == 0, result.stderr
        return result.stdout.strip()

    query(f'CREATE DATABASE `{database}` CHARACTER SET utf8mb4;', False)
    try:
        query(create)
        # 当前结构无旧列：迁移应直接跳过，也不能创建无意义备份。
        query(migration)
        assert query("SHOW TABLES LIKE 'bak_crm_business_lead_legacy_20261027'") == ''
        query('ALTER TABLE crm_business_lead ' + ', '.join(f'ADD COLUMN `{column}` TEXT NULL' for column in retired))
        query("INSERT INTO crm_business_lead(id,lead_number,registration_date,follow_up_description,lead_description) "
              "VALUES(1,'KEEP-1','2026-10-01','现行业务说明','历史描述');")
        query('CREATE TABLE crm_issue(registrant TEXT, follow_up_plan TEXT); '
              "INSERT INTO crm_issue VALUES('问题登记人','问题后续计划'); "
              'CREATE TABLE crm_bid_info(business_line TEXT); INSERT INTO crm_bid_info VALUES(\'中标条线\');')
        query('CREATE TABLE bak_crm_business_lead_legacy_20261027 LIKE crm_business_lead; '
              "INSERT INTO bak_crm_business_lead_legacy_20261027(id,lead_number) VALUES(99,'KEEP-1');")
        try:
            query(migration)
            raise AssertionError('备份缺行时不应继续删列')
        except AssertionError as error:
            assert 'business_lead_backup_incomplete_abort' in str(error), error
        assert query("SHOW COLUMNS FROM crm_business_lead LIKE 'lead_description'"), '备份失败后旧列必须保留'
        query('DELETE FROM bak_crm_business_lead_legacy_20261027 WHERE id=99;')
        query(migration)
        query(migration)
        assert query("SELECT COUNT(*) FROM information_schema.COLUMNS WHERE TABLE_SCHEMA=database() "
                     "AND TABLE_NAME='crm_business_lead' AND COLUMN_NAME IN (" + ','.join(repr(column) for column in retired) + ')') == '0'
        assert query('SELECT lead_description FROM bak_crm_business_lead_legacy_20261027 WHERE id=1') == '历史描述'
        assert query('SELECT registration_date,follow_up_description FROM crm_business_lead WHERE id=1') == '2026-10-01\t现行业务说明'
        assert query('SELECT registrant,follow_up_plan FROM crm_issue') == '问题登记人\t问题后续计划'
        assert query('SELECT business_line FROM crm_bid_info') == '中标条线'
        # 实际执行清理后的Mapper INSERT及列表/详情共用SELECT，防止删列后运行时才报错。
        def literal(match):
            return {'leadNumber': "'NEW-2'", 'customerName': "'测试客户'", 'customerRelationOwner': "'测试负责人'", 'focusFlag': "'本周新增'"}.get(match[1], 'NULL')
        query(re.sub(r'#\{(\w+)\}', literal, insert))
        select = ''.join(mapper.find("sql[@id='selectColumns']").itertext())
        assert len(query(select + ' order by registration_date desc, id desc').splitlines()) == 2
        assert query('SELECT COUNT(*) FROM crm_business_lead') == '2'
        print('MySQL checks passed: backup, failure guard, repeated migration, current INSERT/SELECT and other modules preserved.')
    finally:
        query(f'DROP DATABASE `{database}`;', False)


if __name__ == '__main__':
    result = check()
    if '--mysql' in sys.argv:
        check_mysql(*result)
