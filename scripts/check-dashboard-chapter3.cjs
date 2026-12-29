const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const Module = require('node:module');
const frontend = path.resolve(__dirname, '../frontend');
const req = Module.createRequire(path.join(frontend, 'package.json'));
require.extensions['.css'] = () => {};
(async () => {
  const bundle = await req('esbuild').build({
    stdin: { contents: "export { changeForecastRows } from './pages/Dashboard/components/ChangeForecastTable'; export { issueMetrics } from './pages/Dashboard/components/IssuePanel'; export { patchMetrics } from './pages/Dashboard/components/PatchPanel'; export { isBusinessDateField, formatBusinessDate } from './utils/businessDates';", resolveDir: path.join(frontend, 'src'), loader: 'ts' },
    bundle: true, packages: 'external', platform: 'node', format: 'cjs', write: false,
  });
  const loaded = new Module(path.join(frontend, '__chapter3.cjs'), module);
  loaded.paths = Module._nodeModulePaths(frontend);
  loaded._compile(bundle.outputFiles[0].text, loaded.id);
  const { changeForecastRows, issueMetrics, patchMetrics, isBusinessDateField, formatBusinessDate } = loaded.exports;
  assert.ok(isBusinessDateField('expectedDate'));
  assert.equal(formatBusinessDate('2026-12-02 09:30:00'), '2026-12-02');
  assert.ok(isBusinessDateField('closeTime'));
  const rows = changeForecastRows([
    { category: '标准维护', focus: '下周', amount: 0, roundCount: 1, customerCount: 1 },
    { category: '标准维护', focus: '小计', amount: 0, roundCount: 1, customerCount: 1 },
    { category: '合计', focus: '合计', amount: 0, roundCount: 1, customerCount: 1 },
  ], ['下周', '本月'], true);
  assert.equal(rows.length, 2);
  assert.equal(rows[0].children.length, 1);
  assert.equal(rows[0].children[0].category, '标准维护');
  assert.equal(rows[0].amount, 0, 'zero-value business record remains visible');
  assert.equal(rows[1].customerCount, 1, 'use backend distinct total');
  const issues = issueMetrics({ weekClosedCount: 5, weekClosedNewCount: 2, weekClosedHistoricalCount: 3, pendingCount: 3 });
  assert.deepEqual(issues.map(row => row.key), ['total', 'weekNew', 'historical', 'weekClosed', 'pending', 'anomaly', 'starred']);
  const closed = issues.find(row => row.key === 'weekClosed');
  assert.equal(closed.value, 5);
  assert.equal(closed.label, '本周关闭');
  assert.equal(closed.note, '本周关闭历史 3 个\n本周关闭新增 2 个');
  assert.equal(closed.detail.filters, undefined, 'merged card opens all closures');
  assert.equal(issueMetrics({}).find(row => row.key === 'weekClosed').note, '本周关闭历史 0 个\n本周关闭新增 0 个');
  assert.match(fs.readFileSync(path.join(frontend, 'src/pages/Dashboard/styles/dashboard.css'), 'utf8'), /\.dashboard-metric-note\s*\{[^}]*white-space:\s*pre-line;/);
  assert.equal(issues.find(row => row.key === 'pending').label, '进行中问题数量');
  assert.equal(issues.find(row => row.key === 'weekClosed').detail.metricKey, 'issue_week_closed');
  const patch = patchMetrics({ monthShouldCustomers: 1, monthShouldPush: 2, monthProductCount: 2, monthPatchCount: 2 });
  assert.equal(patch.find(row => row.key === 'month').value, 1);
  assert.match(patch.find(row => row.key === 'month').note, /应推 2 项/);
  const read = name => fs.readFileSync(path.join(frontend, 'src/pages/Dashboard/components', name + '.tsx'), 'utf8');
  assert.match(read('ContractPanel'), /contract_category_period_forecast/);
  assert.match(read('PaymentPanel'), /本月预计回款金额/);
  assert.doesNotMatch(read('PaymentPanel'), /label: '已超期回款金额'/);
  assert.match(read('BusinessPromotionBrowser'), /promotionType, period, publicationName/);
  assert.match(read('MojiadiPanel'), /activePeriod=\{period\}/);
  assert.match(read('BusinessLeadPanel'), /business_lead_activity/);
  assert.match(read('BusinessLeadPanel'), /本周新增按确认线索日期、本周有动作按记录最新修改时间/);
  assert.match(read('HandoverPanel'), /本周按关注标识“本周新增”/);
  assert.match(read('BidInfoPanel'), /中标时间=本周中标/);
  assert.match(fs.readFileSync(path.join(frontend, 'src/pages/BusinessLead/List.tsx'), 'utf8'), /rules=\{\['contractNo', 'currentStage', 'statusCategory', 'leadConfirmationDate'\]/);
  assert.match(read('BidInfoPanel'), /本年总体预期金额/);
  console.log('PASS chapter 3 frontend: category grouping, zero records, closure cards, customer/task units, template wiring');
})().catch(error => { console.error(error); process.exitCode = 1; });
