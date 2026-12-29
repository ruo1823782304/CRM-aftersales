// Run: node scripts/check-data-query-removed.cjs. No build, browser or database writes.
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const root = path.resolve(__dirname, '..');
const system = 'RuoYi-Vue-master/ruoyi-system/src/main/java/com/ruoyi/system/';
for (const file of [
  'frontend/src/pages/TaskSummary/DataQuery.tsx', 'frontend/src/api/dataQuery.ts',
  'RuoYi-Vue-master/ruoyi-admin/src/main/java/com/ruoyi/controller/CrmDataQueryController.java',
  system + 'service/ICrmDataQueryService.java', system + 'service/impl/CrmDataQueryServiceImpl.java',
  ...['Column', 'Condition', 'Request', 'Result', 'Table'].map(name => system + `domain/vo/CrmDataQuery${name}.java`),
]) assert(!fs.existsSync(path.join(root, file)), `Removed feature file returned: ${file}`);

function scan(directory) {
  for (const entry of fs.readdirSync(path.join(root, directory), { withFileTypes: true })) {
    const file = path.join(directory, entry.name);
    if (entry.isDirectory()) scan(file);
    else if (/\.(tsx?|java|xml|json|ya?ml)$/.test(entry.name))
      assert(!/CrmDataQuery|dataQuery|data-query|TaskSummaryDataQuery/.test(fs.readFileSync(path.join(root, file), 'utf8')),
        `Stale feature dependency: ${file}`);
  }
}
scan('frontend/src');
for (const entry of fs.readdirSync(path.join(root, 'RuoYi-Vue-master'), { withFileTypes: true })) {
  const directory = `RuoYi-Vue-master/${entry.name}/src/main`;
  if (entry.isDirectory() && fs.existsSync(path.join(root, directory))) scan(directory);
}
const sql = fs.readFileSync(path.join(root, '03_crm_init_data.sql'), 'utf8');
assert(!/dataQuery|data-query/.test(sql), 'Migration must not recreate feature menus or permissions');
for (const table of ['sys_role_menu', 'sys_menu'])
  assert(sql.includes(`DELETE FROM ${table} WHERE menu_id IN (3124,3125,3126);`), `Missing cleanup: ${table}`);
require('./check-module-menu.cjs');
console.log('Data query removal passed: no page, route, API, backend or runtime references; menu cleanup and other module role gates retained.');
