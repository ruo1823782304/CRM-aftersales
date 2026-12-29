// Execute the actual forecast form/callbacks without a browser, server or database.
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const req = require('node:module').createRequire(path.resolve(__dirname, '../frontend/package.json'));
const ts = req('typescript');
const React = req('react');
const Module = require('node:module');
const { renderToStaticMarkup } = req('react-dom/server');
const dayjs = req('dayjs');
const source = fs.readFileSync(path.resolve(__dirname, '../frontend/src/pages/TaskSummary/ForecastAnalysis.tsx'), 'utf8');
const ast = ts.createSourceFile('ForecastAnalysis.tsx', source, ts.ScriptTarget.Latest, true, ts.ScriptKind.TSX);
const handlers = {};
let createModal, uploadBar, normalizePivot;
function visit(node) {
  if (ts.isVariableDeclaration(node) && ['openCreate', 'handleCreate', 'scopeFilters', 'buildColumns'].includes(node.name.getText(ast))) handlers[node.name.getText(ast)] = node.initializer.getText(ast);
  if (ts.isFunctionDeclaration(node) && node.name?.text === 'UploadBar') uploadBar = node.getText(ast);
  if (ts.isFunctionDeclaration(node) && node.name?.text === 'normalizeForecastPivotConfig') normalizePivot = node.getText(ast);
  if (ts.isJsxElement(node) && node.openingElement.tagName.getText(ast) === 'Modal' && node.openingElement.getText(ast).includes('createTarget')) createModal = node.getText(ast);
  ts.forEachChild(node, visit);
}
visit(ast);
const evaluate = (code, bindings) => new Function(...Object.keys(bindings), ts.transpileModule(`return (${code});`, {
  compilerOptions: { jsx: ts.JsxEmit.React, target: ts.ScriptTarget.ES2020 },
}).outputText)(...Object.values(bindings));
const FORECAST_SHEETS = [{ key: 'xinqian', label: '预测新签' }, { key: 'kaipiao_stock', label: '预测存量开票' }, { key: 'huikuan_stock', label: '预测存量回款' }];
const FORECAST_STATUS = ['预测本月完成', '已完成', '本月不可完成'];
const FORECAST_REPORTING_TIMES = ['月初预测', '月中预测'];
const normalize = evaluate(normalizePivot, { FORECAST_STATUS });
const legacyPivot = {
  rows: [{ field: '关注标识', title: '关注标识', type: 'string' }],
  cols: [{ field: '客户经理', title: '客户经理', type: 'string' }],
  values: [{ field: '关注标识', title: '自定义计数', agg: 'count' },
    { field: '应付金额', title: '应付金额', agg: 'sum', format: { kind: 'number', decimals: 2, thousand: true } }],
  filters: [{ field: '关注标识', values: ['预计可完成', '本月不可完成'] }],
  slicers: [{ field: '关注标识', title: '关注标识', multiple: true, selected: ['预测可完成'],
    options: [{ value: '预计可完成', label: '预计可完成' }, { value: '已完成', label: '已完成' }] }],
};
const normalizedPivot = normalize(legacyPivot);
for (const axis of ['rows', 'values', 'filters', 'slicers']) assert.equal(normalizedPivot[axis][0].field, '完成情况');
assert.equal(normalizedPivot.rows[0].title, '完成情况');
assert.equal(normalizedPivot.values[0].title, '自定义计数', 'Keep custom metric names');
assert.deepEqual(normalizedPivot.cols, legacyPivot.cols, 'Other dimensions are unchanged');
assert.deepEqual(normalizedPivot.filters[0].values, ['预测本月完成', '本月不可完成']);
assert.deepEqual(normalizedPivot.slicers[0].selected, ['预测本月完成']);
assert.deepEqual(normalizedPivot.slicers[0].options[0], { value: '预测本月完成', label: '预测本月完成' });
assert.equal(normalizedPivot.values[1].format.thousand, false);
assert.equal(legacyPivot.rows[0].field, '关注标识', 'Loading does not mutate the saved input');
assert.deepEqual(normalize(normalizedPivot), normalizedPivot, 'Configuration migration is idempotent');
assert.deepEqual(normalize({ rows: null, cols: null, values: null, filters: null, slicers: null }).rows, [], 'Legacy empty config slots remain supported');
assert.deepEqual(normalize({ ...legacyPivot, rows: [...legacyPivot.rows, { field: '完成情况', title: '已保存完成情况', type: 'string' }] }).rows,
  [{ field: '完成情况', title: '已保存完成情况', type: 'string' }], 'Prefer existing completion dimension instead of creating duplicates');
const java = fs.readFileSync(path.resolve(__dirname, '../RuoYi-Vue-master/ruoyi-system/src/main/java/com/ruoyi/system/service/impl/CrmForecastServiceImpl.java'), 'utf8');
const headers = [...java.matchAll(/SHEET_HEADERS.put\(SHEET_(\w+), new String\[\]\{([^}]+)}/g)].map(match => [...match[2].matchAll(/"([^"]+)"/g)].map(m => m[1]));
const contractTypes = [...java.match(/CONTRACT_TYPES = List.of\(([^)]+)\)/)[1].matchAll(/"([^"]+)"/g)].map(match => match[1]);
assert.deepEqual(contractTypes, ['维护合同', '制度合同', '商务合同']);
const paymentTypes = [...java.match(/PAYMENT_TYPES = List.of\(([^)]+)\)/)[1].matchAll(/"([^"]+)"/g)].map(match => match[1]);
assert.deepEqual(paymentTypes, ['项目尾款', '维护', '制度包', '商务']);
assert.equal(headers.length, 3);
for (const fields of headers) assert.equal(fields.filter(name => name === '完成情况').length, 1, 'All three sheets have one status in metadata');
for (const fields of headers) assert(!fields.includes('关注标识'), 'Monthly forecast metadata must not expose the obsolete focus status');
const buildColumns = evaluate(handlers.buildColumns, { React, canManage: true, STATUS_COLOR: {}, Tag: 'Tag', Select: 'Select',
  readOnly: false, FORECAST_STATUS, handleStatusChange() {}, Button: 'Button', EditOutlined: 'EditOutlined', openEdit() {} });
for (const fields of headers) {
  const columns = buildColumns('sheet', fields.map(dataIndex => ({ title: dataIndex, dataIndex, key: dataIndex })));
  assert.equal(columns.filter(column => column.title === '完成情况').length, 1, 'The actual table keeps only the editable status column');
  assert.equal(columns[0].dataIndex, '_status');
  assert.equal(columns[0].render('本月不可完成', { _id: 1, _rowKey: 0 }).props.value, '本月不可完成');
}
const sheetStates = Object.fromEntries(FORECAST_SHEETS.map((sheet, i) => [sheet.key, { loaded: true,
  columns: headers[i].filter(name => name !== '年初日期').map(name => ({ title: name, dataIndex: name, ...(name === '合同类型' ? { options: contractTypes.join(',') } : name === '款项类型' ? { options: paymentTypes.join(',') } : {}) })) }]));
function descendants(element) {
  if (!React.isValidElement(element)) return [];
  return [element, ...React.Children.toArray(element.props.children).flatMap(descendants)];
}

// Exercise the same header hooks as completed reporting, on all three forecast sheets.
require.extensions['.css'] = () => {};
const compiled = new Module(path.resolve(__dirname, '../frontend/__forecast_table_check.cjs'), module);
compiled.paths = Module._nodeModulePaths(path.resolve(__dirname, '../frontend'));
compiled._compile(req('esbuild').buildSync({
  entryPoints: [path.resolve(__dirname, '../frontend/src/pages/TaskSummary/ForecastAnalysis.tsx')],
  bundle: true, packages: 'external', platform: 'node', format: 'cjs', write: false,
  loader: { '.css': 'empty' },
}).outputFiles[0].text, compiled.id);
const { ForecastSheetTable } = compiled.exports;
const { MemoryRouter } = req('react-router-dom');
const fillHtml = renderToStaticMarkup(React.createElement(MemoryRouter, null, React.createElement(compiled.exports.default, { mode: 'fill' })));
assert.match(fillHtml, /class="forecast-fill-workspace crm-fixed-page" style="padding-top:20px"/, 'Forecast title keeps top space inside the bounded workspace');
const dateFields = [...java.match(/DATE_HEADERS = Set.of\(([\s\S]*?)\);/)[1].matchAll(/"([^"]+)"/g)].map(match => match[1]);
const numberFields = [...java.match(/NUMBER_HEADERS = Set.of\(([\s\S]*?)\);/)[1].matchAll(/"([^"]+)"/g)].map(match => match[1]);
const sortHeader = (table, field) => table.columns.find(column => column.dataIndex === field).title.props.children[0].props.onClick({ stopPropagation() {} });
const filterHeader = (table, field, values) => table.columns.find(column => column.dataIndex === field).title.props.children[1].props.onChange(values);
for (const [index, sheet] of FORECAST_SHEETS.entries()) {
  const columns = ['_status', ...headers[index].filter(field => field !== '年初日期' && field !== '完成情况')].map(field => ({
    title: field === '_status' ? '完成情况' : field, key: field, dataIndex: field, width: 140,
    type: dateFields.includes(field) ? 'date' : numberFields.includes(field) ? 'number' : 'text',
  })).concat([{ title: '操作', key: '_operation', width: 80, sortable: false }]);
  const amount = columns.find(column => column.type === 'number').dataIndex;
  const date = columns.find(column => column.type === 'date').dataIndex;
  const data = Array.from({ length: 70 }, (_, id) => ({ _id: id, _status: id % 2 ? '已完成' : '预测本月完成',
    客户名称: id % 2 ? '客户B' : '客户A', 客户经理: id % 3 ? '经理甲' : '经理乙', 合同编号: id === 0 ? '0010' : '0002',
    [amount]: id === 0 ? '1,000' : id === 1 ? '20' : '', [date]: id % 2 ? '2026/12/18 10:30:00' : '2026-12-17' }));
  const rowSelection = { selectedRowKeys: [60], onChange() {} };
  const props = { columns, data, customerFilter: '', statusFilter: '', rowSelection };
  function inspect(actions = [], overrides = {}) {
    let result, step = 0;
    renderToStaticMarkup(React.createElement(function Check() {
      result = [ForecastSheetTable({ ...props, ...overrides }).props, ForecastSheetTable(props).props];
      if (step < actions.length) actions[step++](result[0]);
      return null;
    }));
    return result;
  }
  let [table, untouched] = inspect([table => table.pagination.onChange(2),
    table => filterHeader(table, '客户名称', ['客户B']), table => filterHeader(table, '客户经理', ['经理乙']),
    table => filterHeader(table, date, ['2026-12-18']), table => filterHeader(table, '_status', ['已完成'])]);
  assert.equal(table.pagination.current, 1, `${sheet.key}: header filtering resets page`);
  assert.equal(table.dataSource.length, 12, 'Combine column filters before pagination');
  assert.equal(untouched.dataSource.length, 70, 'Independent sheet hooks');
  [table] = inspect([table => sortHeader(table, amount)]);
  assert.deepEqual(table.dataSource.slice(0, 2).map(row => row[amount]), ['20', '1,000']);
  [table] = inspect([table => sortHeader(table, amount), table => sortHeader(table, amount)]);
  assert.deepEqual(table.dataSource.slice(0, 2).map(row => row[amount]), ['1,000', '20']);
  assert(table.dataSource.slice(2).every(row => row[amount] === ''), 'Blank numbers stay last');
  [table] = inspect([table => sortHeader(table, date)]);
  assert.equal(table.dataSource[0][date], '2026-12-17');
  [table] = inspect([table => sortHeader(table, '合同编号')]);
  assert.equal(table.dataSource[0]['合同编号'], '0002', 'Identifiers retain leading zeroes');
  [table] = inspect([table => filterHeader(table, '客户名称', ['客户B']), table => filterHeader(table, '客户名称', [])]);
  assert.deepEqual(table.dataSource, data, 'Reset restores the loaded order');
  [table] = inspect([table => filterHeader(table, '客户经理', ['经理乙'])], { customerFilter: '客户A', statusFilter: '预测本月完成' });
  assert.equal(table.dataSource.length, 12, 'Toolbar and header filters combine');
  [table] = inspect([], { customerFilter: '无匹配客户' });
  assert.equal(table.dataSource.length, 0);
  assert(table.columns[0].title.props.children[1], 'Empty results retain header filters');
  assert.equal(table.rowSelection, rowSelection, 'Selection and editing remain attached to record IDs');
  assert.equal(table.columns.at(-1).title, '操作');
  assert.equal(table.sticky, true);
  assert.equal(table.className, 'crm-fixed-table');
  assert.equal(table.scroll.y, '100%', 'All three sheets put scrolling inside the bounded table body');
  assert.deepEqual(table.pagination.pageSizeOptions, [20, 50, 100]);
  const markup = renderToStaticMarkup(React.createElement(ForecastSheetTable, props));
  assert.match(markup, /crm-column-sort-icons/);
  assert.match(markup, /aria-label="筛选客户名称"/);
}
const css = fs.readFileSync(path.resolve(__dirname, '../frontend/src/pages/TaskSummary/weekly-analysis.css'), 'utf8');
assert.match(css, /\.forecast-fill-header\s*\{[^}]*flex-wrap: nowrap;[^}]*overflow-x: auto;/);
assert.match(css, /\.forecast-fill-filter-row > \.semi-contract-filter-grid\s*\{[^}]*display: flex;[^}]*flex-wrap: nowrap;[^}]*gap: 12px;/);
assert.match(css, /\.forecast-fill-filter-row \.semi-contract-filter-item\s*\{[^}]*flex: 1 0 160px;/);
assert(!css.includes('--forecast-filter-width'), 'Remove cramped per-control widths');
assert.match(source, /className="forecast-fill-header"[\s\S]*?<UploadBar[\s\S]*?<div className="forecast-fill-filter-row"/);
const header = source.slice(source.indexOf('<div className="forecast-fill-header">'), source.indexOf('<div className="dashboard-glass-card forecast-fill-card crm-fixed-page">'));
assert(header.includes('{controls}') && header.includes('删除选中'), 'Actions sit beside upload/add in the title row');
const filterRow = source.slice(source.indexOf('<div className="forecast-fill-filter-row">'), source.indexOf('{!month ? <Empty'));
assert(filterRow.includes('<SemiFilterGrid>') && filterRow.includes('{scopeFilters}'));
assert(!filterRow.includes('{controls}') && !filterRow.includes('<Button'), 'Filter row contains only equally spaced fields');
for (const [isTeamLead, isGroupFilter, labels] of [[false, false, ['预测月份']], [true, false, ['预测月份', '客户经理']], [false, true, ['预测月份', '客户经理', '组别']]]) {
  const fields = evaluate(handlers.scopeFilters, { React, mode: 'fill', isTeamLead, isGroupFilter, SemiFilterItem: 'FilterItem',
    monthSelect: 'month', managerSelect: 'manager', groupSelect: 'group' });
  assert.deepEqual(descendants(fields).filter(node => node.type === 'FilterItem').map(node => node.props.label), labels, 'Named scope filters respect the original role visibility');
}
assert(!source.includes('tabBarExtraContent='), 'Fill controls no longer occupy the title row');
console.log('PASS: three forecast sheets sort/filter complete data, normalize dates/numbers, combine filters, reset pagination, preserve selection and keep compact single-row toolbars.');

(async () => {
  for (const sheet of FORECAST_SHEETS) {
    let target, values = { previous: 'old sheet' };
    const open = evaluate(handlers.openCreate, { canManage: true, readOnly: false, month: '2026-12', activeSheet: sheet.key, sheetStates, FORECAST_STATUS,
      createForm: { resetFields: () => { values = {}; }, setFieldsValue: value => Object.assign(values, value) }, setCreateTarget: value => { target = value; } });
    open(); assert.deepEqual(target, { month: '2026-12', sheetType: sheet.key }); assert.equal(values.previous, undefined);
    const Form = Object.assign(() => {}, { Item: 'FormItem' });
    const modal = evaluate(createModal, { React, Modal: 'Modal', Form, Input: 'Input', InputNumber: 'InputNumber', DatePicker: 'DatePicker', Select: 'Select',
      FORECAST_SHEETS, FORECAST_STATUS, FORECAST_REPORTING_TIMES, sheetStates, activeSheet: sheet.key, createTarget: target, createContractType: '维护合同',
      createForm: {}, creating: false, createPending: { current: false }, setCreateTarget() {}, handleCreate() {} });
    const items = descendants(modal).filter(node => node.type === 'FormItem');
    assert.deepEqual(items.map(node => node.props.name), sheetStates[sheet.key].columns.map(column => column.dataIndex));
    const time = items.find(node => node.props.name === '预测填报时间');
    assert.deepEqual(time.props.children.props.options.map(option => option.value), FORECAST_REPORTING_TIMES);
    const contractType = items.find(node => node.props.name === '合同类型');
    if (contractType) assert.deepEqual(contractType.props.children.props.options.map(option => option.value), contractTypes);
    const paymentType = items.find(node => node.props.name === '款项类型');
    if (paymentType) assert.deepEqual(paymentType.props.children.props.options.map(option => option.value), paymentTypes);
    for (const scenario of ['ok', 'failed', 'invalid', 'double', 'readonly', 'staff']) {
      const calls = []; let closed = 0, refreshed = 0, release;
      const gate = new Promise(resolve => { release = resolve; });
      const pending = { current: false };
      const run = evaluate(handlers.handleCreate, { createTarget: target, canManage: scenario !== 'staff', readOnly: scenario === 'readonly', createPending: pending,
        setCreating() {}, dayjs, createForm: { validateFields: async () => { if (scenario === 'invalid') throw Error('invalid'); return { 客户名称: '客户', 维护开始时间: dayjs('2026-12-18'), 预测填报时间: '月中预测' }; } },
        createForecastRow: async (...args) => { calls.push(args); if (scenario === 'failed') throw Error('failed'); if (scenario === 'double') await gate; },
        message: { success() {} }, setCreateTarget: () => closed++, onChanged: () => refreshed++ });
      const result = run(); if (scenario === 'double') { await run(); release(); } await result;
      assert.equal(calls.length, ['staff', 'readonly', 'invalid'].includes(scenario) ? 0 : 1);
      if (calls.length) { assert.deepEqual(calls[0].slice(0, 2), ['2026-12', sheet.key]); assert.equal(calls[0][2]['维护开始时间'], '2026-12-18'); }
      assert.equal(closed, ['ok', 'double'].includes(scenario) ? 1 : 0); assert.equal(refreshed, closed); assert.equal(pending.current, false);
    }
  }
  const bar = evaluate(uploadBar, { React, Space: 'Space', Tag: 'Tag', Upload: 'Upload', Button: 'Button', PlusOutlined: 'Plus', UploadOutlined: 'UploadIcon' });
  const args = { currentMonth: '2026-12', disabled: false, replaceAll: true, uploading: false, onUpload() {} };
  assert(!descendants(bar(args)).some(node => node.props.children === '新增'));
  assert(descendants(bar({ ...args, onAdd() {}, addDisabled: false })).some(node => node.props.children === '新增'));
  console.log('PASS: three sheet forms, reporting options, clean drafts, target month/sheet, save/failure/validation, duplicate request guard and readonly/staff guards.');
})().catch(error => { console.error(error); process.exitCode = 1; });
