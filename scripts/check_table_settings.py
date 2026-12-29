"""Run: python scripts/check_table_settings.py. Checks published scope and shared integration."""
import json
import re
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
SOURCE = ROOT / 'RuoYi-Vue-master'
CATALOG = SOURCE / 'ruoyi-system/src/main/resources/crm/field-maintenance-catalog.json'
tables = json.loads(CATALOG.read_text(encoding='utf-8'))
routes = (ROOT / 'frontend/src/contexts/FieldRuleContext.tsx').read_text(encoding='utf-8')
app = (ROOT / 'frontend/src/App.tsx').read_text(encoding='utf-8')
catalog = {table['key']: table for table in tables}
assert tables and len(catalog) == len(tables), 'Catalog must have unique, nonempty table keys'
bindings = re.findall(r"'([^']+)': \['([^']+)', '([^']+)'\]", routes.split('type FieldContext')[0])
for route, key, api in bindings:
    assert key in catalog and catalog[key]['api'] == api, (route, key, api)
    assert f'path="{route.lstrip("/")}"' in app, f'Field settings route is missing: {route}'
# A shared page can select a second catalog via an explicit boundary (e.g. market promotion).
for page in (ROOT / 'frontend/src/pages').rglob('*.tsx'):
    for key, api in re.findall(r"<FieldRulesBoundary\s+table=\{\['([^']+)', '([^']+)'\]\}", page.read_text(encoding='utf-8')):
        assert key in catalog and catalog[key]['api'] == api, (str(page), key, api)
for table in tables:
    keys = [field['key'] for field in table['fields']]
    assert len(keys) == len(set(keys)), table['key']
    assert all(key not in ('id', 'owner_id') for key in keys), 'Identity columns cannot be configured'
    for field in table['fields']:
        assert field['excelLabels'], (table['key'], field['key'])
        if field['type'] == 'ENUM' and field['editable']:
            assert field['options'], (table['key'], field['key'])
controllers = SOURCE / 'ruoyi-admin/src/main/java/com/ruoyi/controller'
apis = {table['api'] for table in tables}
for controller in controllers.glob('*.java'):
    text = controller.read_text(encoding='utf-8')
    if not any(f'@RequestMapping("{api}")' in text for api in apis):
        continue
    if 'WorkbookFactory.create(file.getInputStream())' in text:
        assert 'CrmFieldWorkbookHook.normalizeImport(' in text, f'{controller.name}: import must normalize configured headers (including delegated workbook readers)'
service = (SOURCE / 'ruoyi-system/src/main/java/com/ruoyi/system/service/CrmFieldMaintenanceService.java').read_text(encoding='utf-8')
assert 'public Preview preview(' not in service and 'applyMigration(' not in service
assert '"admin".equals(SecurityUtils.getUsername())' in service
assert not (ROOT / 'frontend/src/pages/Settings/FieldMaintenance.tsx').exists()
assert '/settings/fields' not in (ROOT / 'frontend/src/layouts/MainLayout.tsx').read_text(encoding='utf-8')
assert 'DELETE FROM sys_menu WHERE menu_id IN (4900,4901,4902)' in (ROOT / '03_crm_init_data.sql').read_text(encoding='utf-8')
for name in ['List', 'Anomaly']:
    page = (ROOT / f'frontend/src/pages/Contract/{name}.tsx').read_text(encoding='utf-8')
    assert '<TableSettings' in page or '<SemiToolbar' in page, f'{name}: shared toolbar must expose field settings'
assert re.search(r'<TableSettings\b', (ROOT / 'frontend/src/components/SemiDataPage.tsx').read_text(encoding='utf-8'))
print(f'Table settings coverage passed: {len(tables)} catalog entries, {len(bindings)} route bindings, import normalization, admin guard and retired workflow removal.')
