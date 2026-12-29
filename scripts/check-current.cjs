// Run from any directory: node scripts/check-current.cjs [check-file ...]
// Explicit list: new scripts must be reviewed for browser/service/database side effects before joining.
const { execFile } = require('node:child_process');
const path = require('node:path');
const root = path.resolve(__dirname, '..');
const checks = [
  'check_field_schema.py', 'check_table_settings.py', 'check_java_module_boundaries.py', 'check_patch_anomaly_query.py',
  'check-ai-evidence.cjs', 'check-data-check.cjs', 'check-bid-check-export.cjs', 'check-biweek.cjs',
  'check-business-date-display.cjs', 'check-business-ui.cjs', 'check-customer-service-dates.cjs',
  'check-completed-sheet-sort.cjs', 'check-completed-upload.cjs', 'check-contract-ui.cjs',
  'check-dashboard-chapter3.cjs', 'check-dashboard-completed-comparison.cjs',
  'check-dashboard-detail-columns.cjs', 'check-dashboard-detail-groups.cjs', 'check-dashboard-labels.cjs', 'check-dashboard-motion.cjs', 'check-dashboard-pagination.cjs', 'check-dashboard-scrollbars.cjs', 'check-dashboard-unified.cjs',
  'check-data-query-removed.cjs', 'check-data-validation-notice.cjs', 'check-department-default-filters.cjs',
  'check-download-response.cjs', 'check-edit-clearing.cjs', 'check-employee-analysis.cjs', 'check-form-field-colors.cjs', 'check-import-confirmation.cjs',
  'check-lead-change-editors.cjs', 'check-lead-stakes.cjs', 'check-lead-summary-read.cjs',
  'check-issue-create.cjs', 'check-record-create.cjs', 'check-forecast-create.cjs',
  'check-market-promotion-dashboard.cjs', 'check-market-research.cjs', 'check-market-research-pivot.cjs', 'check-module-menu.cjs',
  'check-mojiadi-grouped-header.cjs', 'check-page-render.cjs', 'check-promotion-browser.cjs',
  'check-promotion-summary.cjs', 'check-promotion-field-permissions.cjs', 'check-record-sort.cjs', 'check-short-goal-page.cjs', 'check-short-goal-autosave.cjs',
  'check-sidebar-theme.cjs', 'check-sign-forecast-import.cjs', 'check-table-presentation.cjs', 'check-table-guides.cjs', 'check-unified-filters.cjs', 'check-weekly-submit.cjs', 'check-department-report.mjs', 'check-weekly-pivot.mjs',
];
const requested = process.argv.slice(2);
const unknown = requested.filter(name => !checks.includes(name));
if (unknown.length) {
  console.error(`未登记的检查：${unknown.join('、')}。可运行项：\n${checks.join('\n')}`);
  process.exit(2);
}
const pending = requested.length ? [...new Set(requested)] : [...checks];
const total = pending.length;
const failures = [];
let completed = 0;
async function worker() {
  while (pending.length) {
    const name = pending.shift();
    const python = name.endsWith('.py');
    const args = [path.join(__dirname, name), ...(name === 'check-promotion-summary.cjs' ? ['--data-only'] : [])];
    const result = await new Promise(resolve => {
      execFile(python ? 'python' : process.execPath, args, {
        cwd: root, encoding: 'utf8', timeout: 180000, maxBuffer: 8 * 1024 * 1024,
        env: { ...process.env, PYTHONIOENCODING: 'utf-8' }, windowsHide: true,
      }, (error, stdout, stderr) => resolve({ error, output: stdout + stderr }));
    });
    console.log(`[${++completed}/${total}] ${result.error ? 'FAIL' : 'PASS'} ${name}`);
    if (result.error) failures.push({ name, ...result });
  }
}
console.log('现行源码自检：不打开浏览器、不构建或重启应用、不连接业务数据库。');
Promise.all(Array.from({ length: Math.min(3, total) }, worker)).then(() => {
  for (const { name, error, output } of failures) {
    console.error(`\n--- ${name} (${error.code ?? error.signal ?? error.message}) ---\n${output || error.message}`);
  }
  console.log(`\n通过 ${total - failures.length}/${total}；失败 ${failures.length}。`);
  console.log('未运行：数据库/Java 专项、浏览器验收和已被新版检查替代的历史脚本，范围见 scripts/README.md。');
  process.exitCode = failures.length ? 1 : 0;
}).catch(error => { console.error(error); process.exitCode = 1; });
