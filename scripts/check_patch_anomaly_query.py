"""Execute the shared SELECT in memory; --database additionally checks MySQL's real schema with EXPLAIN."""
import argparse
from pathlib import Path
import re
import sqlite3
import subprocess
import xml.etree.ElementTree as ET

ROOT = Path(__file__).resolve().parents[1]
mapper = ET.parse(ROOT / 'RuoYi-Vue-master/ruoyi-system/src/main/resources/mapper/system/CrmPatchAnomalyMapper.xml').getroot()
nodes = {node.get('id'): node for node in mapper}


def sql(node):
    """Render the real unfiltered/admin query; optional MyBatis predicates are absent."""
    if node.tag == 'include':
        return sql(nodes[node.get('refid')])
    if node.tag == 'if':
        return ''
    text = (node.text or '') + ''.join(sql(child) + (child.tail or '') for child in node)
    return ' WHERE ' + re.sub(r'^\s*and\b', '', text, flags=re.I) if node.tag == 'where' else text


setup = """
CREATE TEMPORARY TABLE crm_patch (
  id INTEGER, service_manager TEXT, customer_name TEXT, product_module TEXT, version TEXT,
  patch_version TEXT, patch_push_time TEXT, patch_notify_time TEXT, remark TEXT,
  receiver TEXT, receiver_confirmed TEXT, customer_update_time TEXT,
  suggest_update_time TEXT, push_status TEXT
);
CREATE TEMPORARY TABLE crm_patch_anomaly (
  id INTEGER, patch_id INTEGER, anomaly_category TEXT, anomaly_detail TEXT, progress TEXT,
  leader_note TEXT, status TEXT, create_time TEXT, update_time TEXT
);
INSERT INTO crm_patch (id, customer_name, suggest_update_time, push_status, patch_push_time, receiver_confirmed)
VALUES (1, 'overdue', '2000-01-01', '未推送', NULL, NULL),
       (2, 'unconfirmed', NULL, '已推送', '2026-12-01 10:30:00', '否'),
       (3, 'resolved', NULL, '已推送', '2026-12-01 10:30:00', '是');
INSERT INTO crm_patch_anomaly (id, patch_id, create_time) VALUES (1, 1, '2026-12-01'),
       (2, 2, '2026-12-02'), (3, 3, '2026-12-03');
"""
list_sql = sql(nodes['selectAnomalyList'])
detail_sql = sql(nodes['selectAnomalyById']).replace('#{id}', '2')
queries = [f'SELECT id, patch_push_time FROM ({statement}) checked ORDER BY id' for statement in (list_sql, detail_sql)]
expected = [(1, None), (2, '2026-12-01 10:30:00')]

if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--database', action='store_true', help='Read-only MySQL EXPLAIN; MYSQL_PWD is required')
    args = parser.parse_args()
    with sqlite3.connect(':memory:') as connection:
        connection.create_function('CURDATE', 0, lambda: '2026-12-11')
        connection.executescript(setup)
        assert connection.execute(queries[0]).fetchall() == expected
        assert connection.execute(queries[1]).fetchall() == expected[1:]
    if args.database:
        import os
        assert os.environ.get('MYSQL_PWD'), 'Set MYSQL_PWD before the read-only MySQL check'
        result = subprocess.run(['mysql', '--host=localhost', '--user=root', '--database=crm_db',
            '--default-character-set=utf8mb4', '--batch', '--raw', '--skip-column-names'],
            input=';\n'.join('EXPLAIN ' + statement for statement in (list_sql, detail_sql)) + ';',
            capture_output=True, text=True, encoding='utf-8')
        assert result.returncode == 0, result.stderr
        assert result.stdout.strip(), 'MySQL returned no query plan'
    controller = (ROOT / 'RuoYi-Vue-master/ruoyi-admin/src/main/java/com/ruoyi/controller/CrmPatchAnomalyController.java').read_text(encoding='utf-8')
    assert controller.count('anomalyService.selectAnomalyList(query)') == 2, 'List and export must use the shared query'
    print('PASS: patch anomaly list/export query and detail SELECT; null/present push dates and resolved-row exclusion ('
          + ('SQLite memory + MySQL EXPLAIN against actual schema' if args.database else 'SQLite memory check; MySQL not run') + ').')
