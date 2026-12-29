"""Run with MYSQL_PWD set: python scripts/check_patch_version_schema.py (local DB; temporary writes only)."""
import json
from pathlib import Path
import re
import subprocess

ROOT = Path(__file__).resolve().parents[1]


def query(sql):
    result = subprocess.run(
        ['mysql', '--host=localhost', '--user=root', '--database=crm_db',
         '--default-character-set=utf8mb4', '--batch', '--raw', '--skip-column-names'],
        input=sql, capture_output=True, text=True, encoding='utf-8',
    )
    assert result.returncode == 0, result.stderr
    return result.stdout.strip()


if __name__ == '__main__':
    schema = (ROOT / '02_crm_schema.sql').read_text(encoding='utf-8')
    for table in ('crm_patch', 'crm_patch_task', 'crm_patch_task_detail'):
        body = re.search(rf'CREATE TABLE IF NOT EXISTS `{table}` \((.*?)\) ENGINE', schema, re.S)[1]
        assert int(re.search(r'`patch_version`\s+VARCHAR\((\d+)\)', body)[1]) >= 100, table
    catalog = json.loads((ROOT / 'RuoYi-Vue-master/ruoyi-system/src/main/resources/crm/field-maintenance-catalog.json').read_text(encoding='utf-8'))
    fields = [field for table in catalog for field in table['fields'] if field['ruleKey'] == 'crm_patch:patch_version' and field['targets']]
    assert fields and all(field['length'] >= 100 for field in fields)
    widths = dict(line.split('\t') for line in query("""
        SELECT TABLE_NAME, CHARACTER_MAXIMUM_LENGTH FROM information_schema.COLUMNS
        WHERE TABLE_SCHEMA=DATABASE() AND COLUMN_NAME='patch_version'
          AND TABLE_NAME IN ('crm_patch','crm_patch_task','crm_patch_task_detail');
    """).splitlines())
    assert len(widths) == 3 and int(widths['crm_patch']) >= max(100, *(int(n) for n in widths.values())), widths
    assert query("""
        SET SESSION sql_mode='STRICT_TRANS_TABLES';
        CREATE TEMPORARY TABLE patch_version_check LIKE crm_patch;
        INSERT INTO patch_version_check (customer_name, patch_version) VALUES
            ('check-50', REPEAT('A',50)), ('check-51',REPEAT('A',51)),
            ('check-100', REPEAT('A',100)), ('check-unicode', REPEAT('补',100));
        SELECT COUNT(*), MAX(CHAR_LENGTH(patch_version)),
            SUM(BINARY patch_version = BINARY REPEAT('补',100)) FROM patch_version_check;
    """) == '4\t100\t1'
    print('Patch version check passed: schema/catalog match; 50/51/100 characters and Unicode saved without truncation.')
