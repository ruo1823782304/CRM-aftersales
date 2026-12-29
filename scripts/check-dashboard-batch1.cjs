const assert = require('node:assert/strict');
const path = require('node:path');
const fs = require('node:fs');
const Module = require('node:module');
const frontend = path.resolve(__dirname, '../frontend');
const req = Module.createRequire(path.join(frontend, 'package.json'));
require.extensions['.css'] = () => {};
const React = req('react');
const { renderToStaticMarkup } = req('react-dom/server');
const options = ['2周', '4周', '6周', '已超期', '60天内', '90天内'];
const defaults = options.slice(0, 4);
const calls = [];
const records = options.map((focus, i) => ({ focus, customer: i < 4 ? '客户甲' : '客户乙', amount: 10 + i }));
const sourceRows = ['标准维护', '文件交换', '制度升级', '商务款项', '项目尾款', '旧分类', null];
globalThis.batchOneRequest = async (url, { params = {} } = {}) => {
  calls.push({ url, params });
  if (url === '/getInfo') return { permissions: ['system:dashboard:list', 'system:completed:list'] };
  if (url === '/crm/completed/latest') return { data: { id: 1 } };
  if (url === '/crm/completed/uploads') return { data: [] };
  if (url === '/crm/completed/sheetData') return { data: ['kaipiao', 'huikuan'].includes(params.sheetType) ? sourceRows.map((category, i) => ({ dataJson: JSON.stringify({
    [params.sheetType === 'kaipiao' ? '开票大类' : '回款大类']: category,
    [params.sheetType === 'kaipiao' ? '开票金额' : '回款金额']: 10.25,
    客户名称: i === 1 ? '客户乙' : '客户甲', 回款笔次: '相同笔次',
  }) })) : [] };
  if (url === '/crm/dashboard/contractStats') {
    const ranges = params.focusRanges ? params.focusRanges.split(',') : options;
    const selected = records.filter(row => ranges.includes(row.focus));
    return { data: { forecast: [...selected.map(row => ({ focus: row.focus, estimatedAmount: row.amount, customerCount: 1, productCount: 1 })),
      { focus: '合计', estimatedAmount: selected.reduce((s, r) => s + r.amount, 0), customerCount: new Set(selected.map(r => r.customer)).size, productCount: selected.length }] } };
  }
  if (url === '/crm/dashboard/detail') {
    if (params.moduleType === 'contract') return { data: { columns: [{ key: 'focus', title: '关注区间' }], rows: records.filter(row => params.focusRanges.split(',').includes(row.focus)), total: 6 } };
    const expected = params.moduleType === 'invoice' ? 'expectedInvoiceTime' : 'expectedPaymentTime';
    const due = params.moduleType + 'DueDate';
    const keys = [due, ...(params.needChange === '需要变更' ? [] : [expected]), ...(params.needChange === '无需变更' ? [] : ['expectedChangeTime', 'changeReason', 'changeCount'])];
    return { data: { columns: keys.map(key => ({ key, title: key })), rows: [{ [due]: '2026-11-24 12:34:56', [expected]: null, expectedChangeTime: '2026-12-02 12:34:56', changeReason: '<script>unsafe</script>', changeCount: 2 }], total: 1 } };
  }
  if (/\/(invoice|payment)Stats$/.test(url)) return { data: { forecast: [
    { needChange: '无需变更', focus: '2周', amount: 10, customerCount: 1, roundCount: 1 },
    { needChange: '需要变更', focus: '4周', amount: 20, customerCount: 1, roundCount: 1 },
    { needChange: '无需变更', focus: '小计', amount: 10, customerCount: 1, roundCount: 1 },
    { needChange: '需要变更', focus: '小计', amount: 20, customerCount: 1, roundCount: 1 },
    { needChange: '合计', focus: '合计', amount: 30, customerCount: 1, roundCount: 2 },
  ] } };
  return { data: {} };
};
(async () => {
  const bundle = await req('esbuild').build({
    stdin: { contents: "export { loadDepartmentReport } from './pages/AiAgent/departmentReportData'; export { default as CompletedCategoryTable } from './pages/Dashboard/components/CompletedCategoryTable'; export { contractForecastRows, CONTRACT_FOCUS_OPTIONS, DEFAULT_CONTRACT_FOCUS } from './pages/Dashboard/components/ContractPanel'; export { buildReportHtml } from './pages/AiAgent/departmentReportHtml';", resolveDir: path.join(frontend, 'src'), loader: 'ts' },
    bundle: true, packages: 'external', platform: 'node', format: 'cjs', write: false,
    plugins: [{ name: 'batch1-fixtures', setup(build) {
      build.onResolve({ filter: /utils\/request$/ }, () => ({ path: 'request', namespace: 'fixture' }));
      build.onLoad({ filter: /.*/, namespace: 'fixture' }, () => ({ contents: 'export default { get: globalThis.batchOneRequest };' }));
    } }],
  });
  const loaded = new Module(path.join(frontend, '__batch1.cjs'), module);
  loaded.paths = Module._nodeModulePaths(frontend); loaded._compile(bundle.outputFiles[0].text, loaded.id);
  const { loadDepartmentReport, CompletedCategoryTable, contractForecastRows, CONTRACT_FOCUS_OPTIONS, DEFAULT_CONTRACT_FOCUS, buildReportHtml } = loaded.exports;
  assert.deepEqual(CONTRACT_FOCUS_OPTIONS, options); assert.deepEqual(DEFAULT_CONTRACT_FOCUS, defaults);
  const template = fs.readFileSync(path.join(frontend, 'src/pages/AiAgent/departmentReport.html'), 'utf8');
  for (const selection of [undefined, ['2周'], ['4周', '60天内'], []]) {
    const selected = selection === undefined ? defaults : selection.length ? selection : options;
    const snapshot = await loadDepartmentReport(selection);
    const tables = snapshot.report.sections.flatMap(s => s.groups.flatMap(g => g.tables));
    const contract = tables.find(t => t.title === '新签 2、4、6 预测');
    assert.deepEqual(contract.rows.map(r => r.cells[0].value), [...selected, '合计']);
    const expected = records.filter(row => selected.includes(row.focus));
    const total = contract.rows.at(-1);
    assert.equal(total.cells[1].value, expected.reduce((s, r) => s + r.amount, 0));
    assert.equal(total.cells[2].value, new Set(expected.map(row => row.customer)).size);
    assert.equal(total.cells[3].value, expected.length);
    assert(contract.note.includes(selected.join('、')));
    await snapshot.drills.get(total.cells[1].drill).load();
    assert.equal(calls.at(-1).params.focusRanges, selected.join(','));
    assert.equal(calls.at(-1).params.focus, undefined);
    const html = buildReportHtml(template, snapshot.report, {});
    assert(html.includes(selected.join('、')));
    for (const label of ['开票', '回款']) {
      const completed = tables.find(t => t.title === `已完成${label}【单位：元】`);
      assert.deepEqual(completed.rows.slice(0, 4).map(r => r.cells[0].value), ['标准维护', '制度升级', '商务款', '项目尾款']);
      const annual = completed.columns.findIndex(title => title.startsWith('本年'));
      assert.equal(completed.rows[0].cells[annual].value, 20.5);
      assert.equal(completed.rows.at(-1).cells[annual].value, 71.75);
      assert(completed.note.includes('异常分类'));
      const detail = await snapshot.drills.get(completed.rows[0].cells[annual].drill).load();
      assert.equal(detail.rows.length, 2);
      assert(detail.columns.includes(label + '大类'));
      const cash = tables.find(t => t.title === label + '预测');
      for (const row of cash.rows) {
        const detail = await snapshot.drills.get(row.cells[1].drill).load();
        const changed = row.cells[0].value === '需要变更';
        const unchanged = row.cells[0].value === '无需变更';
        const expectedKey = label === '开票' ? 'expectedInvoiceTime' : 'expectedPaymentTime';
        assert.equal(detail.columns.includes(expectedKey), !changed);
        assert.equal(detail.columns.includes('expectedChangeTime'), !unchanged);
        assert.equal(detail.rows[0][0], '2026-11-24');
      }
    }
  }
  assert.equal(contractForecastRows([{ focus: '合计', customerCount: 1 }], defaults).at(-1).customerCount, 1);
  const selection = ['2周'];
  const snapshot = await loadDepartmentReport(selection);
  selection.push('90天内');
  const contract = snapshot.report.sections.flatMap(s => s.groups.flatMap(g => g.tables)).find(t => t.title === '新签 2、4、6 预测');
  await snapshot.drills.get(contract.rows.at(-1).cells[1].drill).load();
  assert.equal(calls.at(-1).params.focusRanges, '2周', 'Generated drill scope must be frozen');
  const html = renderToStaticMarkup(React.createElement(CompletedCategoryTable, {
    moduleType: 'invoice', title: '已完成开票', countLabel: '开票笔数',
    section: { classificationRows: [{ category: '标准维护', amount: 20.5, customerCount: 2, recordCount: 2 }, { category: '异常分类：旧分类', amount: 3 }], totalThisYear: 23.5, totalCustomerCount: 2, totalRecordCount: 3 },
  }));
  assert(html.includes('异常分类数据')); assert(!html.includes('维护类')); assert(!html.includes('商务类'));
  assert(html.includes('商务款')); assert(html.includes('项目尾款'));
  console.log('PASS: batch 1 dashboard rendering, range scopes/totals, report mappings, forecast details and offline scope');
})().catch(error => { console.error(error); process.exitCode = 1; });
