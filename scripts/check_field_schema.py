"""Run: python scripts/check_field_schema.py. Check startup placeholders against the catalog."""
import json
import re
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
RESOURCES = ROOT / 'RuoYi-Vue-master/ruoyi-system/src/main/resources/crm'
tables = json.loads((RESOURCES / 'field-maintenance-catalog.json').read_text(encoding='utf-8'))
fields = {}
guarded = set()
for table in tables:
    guarded.add(table['table'])
    for field in table['fields']:
        if not field['editable'] and field['type'] != 'ENUM':
            continue
        fields.setdefault(field['ruleKey'], field)
        guarded.update(target['table'] for target in field['targets'])
expected = {'__revision__'} | {f'__table__:{table}' for table in guarded}
expected.update(key for key, field in fields.items() if field['editable'])
for path in [ROOT / '02_crm_schema.sql', RESOURCES / 'field-maintenance-schema.sql']:
    sql = path.read_text(encoding='utf-8')
    inserts = re.findall(r'INSERT IGNORE INTO `?crm_field_rule`?\s*\(.*?;', sql, re.S)
    placeholders = set(re.findall(r"\('([^']+)',0,0\)", '\n'.join(inserts)))
    missing = expected - placeholders
    assert not missing, f'{path.name}: missing startup placeholders: {sorted(missing)}'
# Startup recovery runs even with active rules. Keep its entire script additive and inert.
startup = (RESOURCES / 'field-maintenance-schema.sql').read_text(encoding='utf-8')
statements = [part.strip() for part in re.sub(r'(?m)^\s*--[^\n]*', '', startup).split(';') if part.strip()]
assert re.fullmatch(r"CREATE TABLE IF NOT EXISTS `crm_field_rule`\s*\(.*\) ENGINE=.*", statements[0], re.S)
for statement in statements[1:]:
    assert re.fullmatch(
        r"INSERT IGNORE INTO `?crm_field_rule`?\s*\(`?rule_key`?,\s*`?version`?,\s*`?enabled`?\)\s*VALUES\s*"
        r"\('[^']+',0,0\)(?:\s*,\s*\('[^']+',0,0\))*", statement, re.S
    ), f'Unsafe startup SQL: {statement}'
print(f'Field schema check passed: {len(expected)} startup placeholders in both SQL files.')
