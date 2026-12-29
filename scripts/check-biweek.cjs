// Run: node scripts/check-biweek.cjs (no browser or server required).
const assert = require('node:assert/strict');
const path = require('node:path');
const Module = require('node:module');
const frontend = path.resolve(__dirname, '../frontend');
const req = Module.createRequire(path.join(frontend, 'package.json'));
require.extensions['.css'] = () => {};
const compiled = new Module(path.join(frontend, '__biweek_check.cjs'), module);
compiled.paths = Module._nodeModulePaths(frontend);
compiled._compile(req('esbuild').buildSync({
  stdin: { contents: "export * from './utils/timeLabels'; export * from './pages/TaskSummary/completedAnalysisData';",
    resolveDir: path.join(frontend, 'src'), loader: 'ts' },
  bundle: true, packages: 'external', platform: 'node', format: 'cjs', write: false,
}).outputFiles[0].text, compiled.id);
const { getDashboardBiWeekRange, getBiWeekRange, isInBiWeek, buildBossRows, filterCompletedDrillRows, completedPeriods, BOSS_SECTIONS } = compiled.exports;
const date = text => new Date(`${text}T00:00:00`);
for (const [today, first, last, label] of [
  ['2026-12-14', '2026-11-27', '2026-12-10', '2026.11.27-2026.12.10'],
  ['2026-12-17', '2026-11-27', '2026-12-10', '2026.11.27-2026.12.10'],
  ['2026-12-18', '2026-12-04', '2026-12-17', '2026.12.4-2026.12.17'],
  ['2026-12-20', '2026-12-04', '2026-12-17', '2026.12.4-2026.12.17'],
  ['2026-12-21', '2026-12-04', '2026-12-17', '2026.12.4-2026.12.17'],
  ['2026-11-26', '2026-11-06', '2026-11-19', '2026.11.6-2026.11.19'],
  ['2026-11-27', '2026-11-13', '2026-11-26', '2026.11.13-2026.11.26'],
  ['2027-01-01', '2026-12-18', '2026-12-31', '2026.12.18-2026.12.31'],
  ['2027-01-11', '2026-12-25', '2027-01-07', '2026.12.25-2027.1.7'],
  ['2024-03-01', '2024-02-16', '2024-02-29', '2024.2.16-2024.2.29'],
  ['2024-03-04', '2024-02-16', '2024-02-29', '2024.2.16-2024.2.29'],
]) {
  const now = date(today);
  const start = date(first);
  const end = new Date(`${last}T23:59:59.999`);
  assert.equal(getBiWeekRange(now), label, today);
  for (const [value, expected] of [[new Date(+start - 1), false], [start, true], [end, true], [new Date(+end + 1), false]]) {
    assert.equal(isInBiWeek(value, now), expected, `${today}: ${value}`);
  }
  for (const section of BOSS_SECTIONS) {
    assert.equal(completedPeriods(section.sheet, now).find(period => period.key === 'biWeek').title, `双周（${label}）`);
    for (const sheet of section.sheets || [section.sheet]) {
      const field = sheet === 'kaipiao' ? '实开票时间' : sheet === 'huikuan' ? '实回款时间'
        : ['xinqian_product', 'xinqian_commerce'].includes(sheet) ? '合同签署时间' : '签署时间';
      const dates = [new Date(+start - 86400000), start, end, new Date(+end + 1)];
      const rows = dates.map((value, i) => ({
        id: i, __sheet: sheet, [field]: `${value.getFullYear()}-${String(value.getMonth() + 1).padStart(2, '0')}-${String(value.getDate()).padStart(2, '0')}`,
        维护金额: 2 ** i, 售卖金额: 2 ** i, 开票金额: 2 ** i, 回款金额: 2 ** i,
        开票大类: '标准维护', 回款大类: '标准维护',
        客户经理: '不能作为开票回款归属的客户经理',
        开票责任人: ['组内其他人', '颜悦', '张瑶瑶', '其他经理'][i],
        回款责任人: ['组内其他人', '颜悦', '张瑶瑶', '其他经理'][i],
        客服专员: ['组内其他人', '颜悦', '张瑶瑶', '其他经理'][i],
      }));
      const totals = buildBossRows(section, rows, [], '', '', now);
      assert.equal(totals.at(-1).biWeek, 6, `${today}: ${sheet} total`);
      const category = totals.find(row => !row.isSummary && row.biWeek === 6).category;
      assert.deepEqual(filterCompletedDrillRows(section, rows, category, 'biWeek', '', '', now).map(row => row.id), [2, 1],
        `${today}: ${sheet} drilldown must match total`);
      for (const [owners, expectedIds, expectedTotal] of [[['颜悦'], [1], 2], [['颜悦', '张瑶瑶'], [2, 1], 6], [[], [], 0]]) {
        assert.equal(buildBossRows(section, rows, [], owners, '', now).at(-1).biWeek, expectedTotal, 'Selected owners filter totals without including their teams');
        assert.deepEqual(filterCompletedDrillRows(section, rows, category, 'biWeek', owners, '', now).map(row => row.id), expectedIds, 'Owner-filtered drilldown matches the summary');
      }
      if (['kaipiao', 'huikuan'].includes(sheet)) {
        assert.equal(buildBossRows(section, rows, [], '不能作为开票回款归属的客户经理', '', now).at(-1).biWeek, 0);
        const blankOwners = rows.map(row => ({ ...row, 开票责任人: '', 回款责任人: '' }));
        assert.equal(buildBossRows(section, blankOwners, [], '不能作为开票回款归属的客户经理', '', now).at(-1).biWeek, 0);
      }
    }
  }
}
console.log('PASS: shared biweek labels, completed analysis totals and drilldowns; Thursday/Friday, weekends, month/year and leap-year boundaries');

// 首页、已完成分析和部门汇报统一周五双周范围。
for (const [today, expected] of [['2026-12-07', '2026.11.20-2026.12.3'], ['2026-12-14', '2026.11.27-2026.12.10'], ['2026-12-16', '2026.11.27-2026.12.10'], ['2026-12-17', '2026.11.27-2026.12.10'], ['2026-12-18', '2026.12.4-2026.12.17'], ['2026-12-20', '2026.12.4-2026.12.17'], ['2026-12-21', '2026.12.4-2026.12.17'], ['2027-01-01', '2026.12.18-2026.12.31'], ['2027-01-11', '2026.12.25-2027.1.7'], ['2024-03-01', '2024.2.16-2024.2.29'], ['2024-03-04', '2024.2.16-2024.2.29']]) {
  assert.equal(getDashboardBiWeekRange(date(today)), expected, today);
}
console.log("PASS: dashboard Friday biweek labels; completed analysis uses the same Friday range");

assert.equal(getBiWeekRange(new Date('2026-12-17T15:59:59Z')), '2026.11.27-2026.12.10');
assert.equal(getBiWeekRange(new Date('2026-12-17T16:00:00Z')), '2026.12.4-2026.12.17');
