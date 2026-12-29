const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const { createRequire, Module } = require('node:module');
const frontend = path.resolve(__dirname, '../frontend');
const req = createRequire(path.join(frontend, 'package.json'));
const esbuild = req('esbuild');
global.localStorage = { getItem: () => null, setItem() {} };
require.extensions['.css'] = () => {};

const stats = [
  { conditionKey: 'customerHasBudget', conditionValue: '是', count: 3 },
  { conditionKey: 'decisionMakerStakeDate', conditionValue: '已打桩', count: 2 },
  { conditionKey: 'decisionMakerStakeDate', conditionValue: '未填写', count: 1 },
  { conditionKey: 'winningPlanStakeDate', conditionValue: '已打桩', count: 1 },
  { conditionKey: 'winningPlanStakeDate', conditionValue: '未填写', count: 2 },
];
global.leadStakesFixture = async (url, config) => {
  if (url === '/getInfo') return { permissions: ['system:dashboard:list'] };
  if (url.endsWith('/businessLeadStats')) return { data: { analysisStats: [], conditionStats: stats } };
  if (url.endsWith('/detail')) return { data: { columns: { decisionMakerStakeDate: '搞清核心决策人打桩日期' }, rows: [{ decisionMakerStakeDate: '2026-06-20 15:30:00' }] } };
  return { data: {} };
};
const filename = path.join(frontend, '__lead_stakes_check.cjs');
const compiled = new Module(filename, module);
compiled.filename = filename;
compiled.paths = Module._nodeModulePaths(frontend);
compiled._compile(esbuild.buildSync({
  stdin: { contents: "export * from './pages/Dashboard/components/BusinessLeadConditionTable'; export { loadDepartmentReport } from './pages/AiAgent/departmentReportData'; export * from './utils/businessDates';", resolveDir: path.join(frontend, 'src'), loader: 'tsx' },
  bundle: true, packages: 'external', platform: 'node', format: 'cjs', write: false,
  // Synchronous esbuild doesn't support plugins: the existing request module is never called by the pure data checks.
}).outputFiles[0].text, filename);

(async () => {
  const { businessLeadConditionData, businessLeadStakeData, isBusinessDateField, loadDepartmentReport } = compiled.exports;
  assert.deepEqual(businessLeadConditionData(stats).values, ['是', '否', '未填写']);
  const stakes = businessLeadStakeData(stats);
  assert.equal(stakes.length, 5);
  assert.equal(stakes[0].counts['已打桩'], 2);
  assert.equal(stakes[3].counts['已打桩'], 1);
  for (const stake of stakes) assert.ok(isBusinessDateField(stake.conditionKey));
  const catalog = JSON.parse(fs.readFileSync(path.resolve(frontend, '../RuoYi-Vue-master/ruoyi-system/src/main/resources/crm/field-maintenance-catalog.json'), 'utf8'));
  const lead = catalog.find(m => m.key === 'businessLead');
  assert.ok(lead.fields.some(f => f.key === 'stakeDate'));
  for (const old of ['expectedOutputAmount', 'stakeStatus', 'fiveStakeExecution', 'fiveStakeDate', 'fiveStakeReviewDate', 'expectedChangeDate', 'changeCount', 'anomalyReason'])
    assert.ok(!lead.fields.some(f => f.key === old), old);
  for (const stake of stakes) assert.ok(lead.fields.some(f => f.key === stake.conditionKey && f.type === 'DATE'));

  // Compile with a request stub to exercise the real report table assembly.
  const result = await esbuild.build({
    stdin: { contents: "export { loadDepartmentReport } from './pages/AiAgent/departmentReportData';", resolveDir: path.join(frontend, 'src'), loader: 'ts' },
    bundle: true, packages: 'external', platform: 'node', format: 'cjs', write: false,
    plugins: [{ name: 'request-fixture', setup(build) {
      build.onResolve({ filter: /utils\/request$/ }, () => ({ path: 'request', namespace: 'fixture' }));
      build.onLoad({ filter: /.*/, namespace: 'fixture' }, () => ({ contents: 'export default { get: global.leadStakesFixture };' }));
    } }],
  });
  const reportModule = new Module(filename, module); reportModule.filename = filename; reportModule.paths = compiled.paths;
  reportModule._compile(result.outputFiles[0].text, filename);
  const { report, drills } = await reportModule.exports.loadDepartmentReport();
  const table = report.sections.flatMap(s => s.groups).flatMap(g => g.tables || []).find(t => t.id === 'lead/stakes');
  assert.equal(table, undefined, 'Current department report keeps only the confirmed lead status table');
  console.log('Lead stakes frontend checks passed: independent counts, date metadata, current fields and unchanged report scope.');
})().catch(error => { console.error(error); process.exitCode = 1; });
