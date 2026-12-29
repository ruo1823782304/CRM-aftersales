// Run: node scripts/check-business-date-display.cjs (no server or build).
const assert = require('node:assert/strict');
const path = require('node:path');
const Module = require('node:module');
const fs = require('node:fs');
const frontend = path.resolve(__dirname, '../frontend');
const req = Module.createRequire(path.join(frontend, 'package.json'));
const React = req('react');
const { renderToStaticMarkup } = req('react-dom/server');
require.extensions['.css'] = () => {};

(async () => {
global.localStorage = { getItem: () => null, setItem() {} };
const filename = path.join(frontend, '__date_display_check.cjs');
const compiled = new Module(filename, module);
compiled.filename = filename;
compiled.paths = Module._nodeModulePaths(frontend);
compiled._compile((await req('esbuild').build({
  stdin: { contents: "export { default as Table } from './components/FreezableTable'; export { FieldRuleContext } from './contexts/FieldRuleContext'; export * from './utils/businessDates'; export { getCompletedDetailValue } from './pages/TaskSummary/completedAnalysisData'; export { default as EvidenceDetails } from './pages/AiAgent/EvidenceDetails';", resolveDir: path.join(frontend, 'src'), loader: 'tsx' },
  bundle: true, packages: 'external', platform: 'node', format: 'cjs', write: false, loader: { '.css': 'empty' },
  plugins: [{ name: 'evidence-expand-state', setup(build) {
    build.onResolve({ filter: /^react$/ }, args => args.importer.endsWith('EvidenceDetails.tsx')
      ? { path: 'evidence-hooks', namespace: 'check' } : undefined);
    build.onLoad({ filter: /.*/, namespace: 'check' }, () => ({ contents:
      'export const useState = value => [typeof value === "boolean" ? !!globalThis.dateCheckEvidenceOpen : value, () => {}];' }));
  } }],
})).outputFiles[0].text, filename);
const { Table, FieldRuleContext, formatBusinessDate, isBusinessDateField, getCompletedDetailValue, EvidenceDetails } = compiled.exports;
const { EXPECTED_DATE_FIELDS, isPastBusinessDate } = compiled.exports;
for (const [now, yesterday, today] of [
  ['2026-12-13T15:59:59Z', '2026-12-12', '2026-12-13'],
  ['2026-12-13T16:00:00Z', '2026-12-13', '2026-12-14'],
  ['2027-01-01T00:00:00+08:00', '2026-12-31', '2027-01-01'],
  ['2024-03-01T00:00:00+08:00', '2024-02-29', '2024-03-01'],
]) {
  assert(isPastBusinessDate(yesterday, new Date(now)));
  assert(!isPastBusinessDate(today + ' 00:00:00', new Date(now)), 'Today at midnight remains selectable');
  assert(!isPastBusinessDate(null, new Date(now)), 'Do not introduce a required rule');
}
const ts = req('typescript');
const formSource = fs.readFileSync(path.join(frontend, 'src/components/SemiAntCompat.tsx'), 'utf8');
const formAst = ts.createSourceFile('form.tsx', formSource, ts.ScriptTarget.Latest, true, ts.ScriptKind.TSX);
const formItemCode = formAst.statements.find(node => ts.isFunctionDeclaration(node) && node.name?.text === 'FormItem').getText(formAst);
const FormContext = {}, TestFieldContext = {}, WeeklyContext = {};
let meta, cloned, childProps = {};
const testForm = { __getValue: () => null, __registerField: (_name, value) => { meta = value; }, __subscribe: () => {} };
const hooks = { useContext: context => context === FormContext ? testForm : context === TestFieldContext ? { fields: {} } : new Set(),
  useEffect: callback => callback(), useState: () => [0, () => {}] };
const mockReact = { isValidElement: () => true, cloneElement: (_child, props) => { cloned = props; return { props }; }, createElement: () => ({}) };
const testFormItem = new Function('React', 'useContext', 'useEffect', 'useState', 'FormContext', 'FieldRuleContext', 'WeeklyRequiredContext',
  'EXPECTED_DATE_FIELDS', 'isPastBusinessDate', 'isEmptyValue', 'configuredFieldError', 'extractValue', 'RuleField',
  ts.transpileModule(formItemCode + '; return FormItem;', { compilerOptions: { jsx: ts.JsxEmit.React, target: ts.ScriptTarget.ES2020 } }).outputText
)(mockReact, hooks.useContext, hooks.useEffect, hooks.useState, FormContext, TestFieldContext, WeeklyContext,
  EXPECTED_DATE_FIELDS, isPastBusinessDate, value => value == null || value === '', () => undefined, value => value, () => {});
const today = req('dayjs')(new Intl.DateTimeFormat('sv-SE', { timeZone: 'Asia/Shanghai' }).format(new Date()));
for (const name of EXPECTED_DATE_FIELDS) {
  testFormItem({ name, label: '预计日期', children: { props: childProps } });
  assert(cloned.disabledDate(today.subtract(1, 'day')), name);
  assert(!cloned.disabledDate(today), name);
  assert(!cloned.disabledDate(today.add(1, 'day')), name);
  assert.match(meta.validate(today.subtract(1, 'day')), /不能早于当天/);
  assert.equal(meta.validate(today), undefined);
  assert.equal(meta.validate(null), undefined);
}
childProps = { disabledDate: value => value.isSame(today.add(1, 'day'), 'day') };
testFormItem({ name: 'signDate', label: '预计签署时间', children: { props: childProps } });
assert(cloned.disabledDate(today.add(1, 'day')), 'Preserve an existing stricter disabledDate');
for (const name of ['completionTime', 'actualCompleteDate', 'maintainStart', 'registerTime']) {
  testFormItem({ name, label: '实际日期', children: { props: {} } });
  assert.equal(cloned.disabledDate, undefined, 'Actual dates stay unrestricted');
  assert.equal(meta.validate(today.subtract(1, 'day')), undefined);
}
testFormItem({ name: 'expectedCompletionTime', label: '预计完成时间', children: { props: { disabled: true } } });
assert.equal(cloned.disabledDate, undefined, 'Read-only computed dates stay unchanged');
console.log('PASS: expected date controls and save validation reject yesterday, allow today, preserve existing restrictions and actual dates.');
const catalog = JSON.parse(fs.readFileSync(path.join(frontend, '../RuoYi-Vue-master/ruoyi-system/src/main/resources/crm/field-maintenance-catalog.json'), 'utf8'));
for (const table of catalog) for (const field of table.fields) {
  if (field.storage !== 'DATE' && field.type !== 'DATE') continue;
  for (const key of [field.key, field.column, field.label, ...field.excelLabels]) assert.ok(isBusinessDateField(key), key);
}
for (const [input, expected] of [
  ['2026-10-28 14:35:00', '2026-10-28'], ['2026/1/2 09:10:00', '2026-01-02'],
  ['2026-12-31T16:00:00Z', '2027-01-01'], ['2026-11-01T00:30:00+09:00', '2026-10-31'],
  [new Date('2026-10-28T18:00:00Z'), '2026-10-29'], ['', ''], [null, null], ['无效日期', '无效日期'],
]) assert.equal(formatBusinessDate(input), expected);
for (const key of ['amount', 'cumulativeChangeTime', 'expectedChangeDays', 'planYear', 'createTime', 'updateTime', 'operTime', '备注时间'])
  assert.ok(!isBusinessDateField(key), key);
const raw = { 合同签署时间: '2026-10-28 14:35:00', 维护开始日期: '2026-11-01 09:10:00', 合同编号: '2026-10-28 14:35:00' };
assert.equal(getCompletedDetailValue(raw, '签署时间', 'xinqian'), '2026-10-28');
assert.equal(getCompletedDetailValue(raw, '维护开始日期', 'xinqian'), '2026-11-01');
assert.equal(getCompletedDetailValue(raw, '合同编号', 'xinqian'), raw.合同编号);
assert.equal(raw.合同签署时间, '2026-10-28 14:35:00', 'Formatting must not mutate raw values');
const html = renderToStaticMarkup(React.createElement(FieldRuleContext.Provider, {
  value: { version: 0, refresh: async () => {}, fields: { date: { storage: 'DATE' } } },
}, React.createElement(Table, {
  columns: [
    { title: '日期', key: 'date', dataIndex: 'date', width: 150, render: value => React.createElement('span', { title: value }, value) },
    { title: '分组', children: [{ title: '日期', key: 'nested', dataIndex: 'nested', type: 'date', width: 150 }] },
    { title: '金额', key: 'amount', dataIndex: 'amount', width: 150 },
    { title: '维护结束时间', key: 'maintainEnd', dataIndex: 'maintainEnd', width: 150 },
    { title: '审计时间', key: 'createTime', dataIndex: 'createTime', width: 150 },
  ],
  dataSource: [{ id: 1, date: '2026-10-28 14:35:00', nested: '2026-12-31 09:10:00', amount: '123.45',
    maintainEnd: '2027-01-01 16:17:18', createTime: '2026-10-28 12:34:56' }],
  rowKey: 'id', freezeOptions: [], frozenColumnKeys: [], scrollX: 450, topOffset: 0, pagination: false,
})));
for (const value of ['2026-10-28', '2026-12-31', '123.45']) assert.ok(html.includes(value), value);
for (const time of ['14:35', '09:10', '16:17:18']) assert.ok(!html.includes(time), time);
assert.ok(html.includes('2026-10-28 12:34:56'), 'Audit timestamps retain precision');
const evidenceProps = { evidence: { query: {}, result: {
  rows: [{ maintain_start: '2026-10-28 14:35:00', 签署时间: '2026-12-31T16:00:00Z', 合同编号: 'HT-123' }],
} } };
const collapsed = renderToStaticMarkup(React.createElement(EvidenceDetails, evidenceProps));
assert.ok(collapsed.includes('查询明细（1 条）') && !collapsed.includes('HT-123'), 'Evidence rows load into the markup only after expanding');
globalThis.dateCheckEvidenceOpen = true;
const evidence = renderToStaticMarkup(React.createElement(EvidenceDetails, evidenceProps));
delete globalThis.dateCheckEvidenceOpen;
assert.ok(evidence.includes('2026-10-28') && evidence.includes('2027-01-01') && evidence.includes('HT-123'));
assert.ok(!evidence.includes('14:35') && !evidence.includes('16:00'));
console.log('Business date display passed: catalog coverage, drilldowns, Shanghai time, raw precision and audit exceptions.');
})().catch(error => { console.error(error); process.exitCode = 1; });
