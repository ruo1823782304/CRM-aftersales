// Run: node scripts/check-completed-sheet-sort.cjs (no browser or services required)
const assert = require('node:assert/strict');
const path = require('node:path');
const Module = require('node:module');
const frontend = path.resolve(__dirname, '../frontend');
const requireFrontend = Module.createRequire(path.join(frontend, 'package.json'));
require.extensions['.css'] = () => {};
const compiled = new Module(path.join(frontend, '__completed_sheet_check.cjs'), module);
compiled.paths = Module._nodeModulePaths(frontend);
compiled._compile(requireFrontend('esbuild').buildSync({
  entryPoints: [path.join(frontend, 'src/pages/TaskSummary/CompletedSummary.tsx')],
  bundle: true, packages: 'external', platform: 'node', format: 'cjs', write: false,
}).outputFiles[0].text, compiled.id);
const { sortCompletedRows, filterCompletedRows, CompletedSheetTable } = compiled.exports;
const React = requireFrontend('react');
const { renderToStaticMarkup } = requireFrontend('react-dom/server');

for (const sheet of ['xinqian_standard', 'xinqian_product', 'xinqian_work_order', 'xinqian_commerce']) {
  const product = ['xinqian_product', 'xinqian_commerce'].includes(sheet);
  const date = product ? '合同签署时间' : '签署时间';
  const customer = product ? '实际客户名称' : '客户名称';
  const row = (id, day, name, item) => ({ id, [date]: day, [customer]: name, 产品名称: item });
  const rows = [row(1, '2026-01-08', 'A', 'A'), row(2, '2026-11-26', 'B', 'A'),
    row(3, '2026/11/26', 'A', 'B'), row(4, '2026-11-26 10:30:00', 'A', 'A'), row(5, '', 'A', 'A')];
  assert.deepEqual(sortCompletedRows(sheet, rows).map(r => r.id), [4, 3, 2, 1, 5], sheet);
  assert.deepEqual(rows.map(r => r.id), [1, 2, 3, 4, 5], 'Keep imported row order intact');
}
for (const [sheet, date, otherDate] of [['kaipiao', '实开票时间', '应开票时间'], ['huikuan', '实回款时间', '预计回款时间']]) {
  const rows = [
    { id: 1, [date]: '2026-01-08', [otherDate]: '2026-11-27', 客户名称: 'A' },
    { id: 2, [date]: '2026-11-26', 客户名称: 'B' },
    { id: 3, [date]: '2026-11-26', 客户名称: 'A' },
    { id: 4, [date]: null, [otherDate]: '2026-11-27', 客户名称: 'A' },
  ];
  assert.deepEqual(sortCompletedRows(sheet, rows).map(r => r.id), [2, 3, 1, 4],
    'Use actual completion date only; same-date invoice/payment rows keep their original order');
}

const columns = ['客户名称', '产品名称', '签署时间', '维护金额'].map(field => ({
  title: field, key: field, dataIndex: field, width: 140, ellipsis: true, ...(field === '签署时间' ? { type: 'date' } : {}),
}));
const rows = Array.from({ length: 60 }, (_, id) => ({ _rowKey: id, 客户名称: id % 2 ? 'B' : 'A',
  产品名称: id % 3 ? '产品B' : '产品A', 签署时间: id % 2 ? '2026-11-26 10:30:00' : '2026-01-08',
  维护金额: id === 0 ? '1,000' : id === 1 ? '20' : '' }));
const props = { sheetKey: 'xinqian_standard', state: { data: rows, columns, loaded: true, loading: false } };
const sort = (table, field) => table.columns.find(c => c.dataIndex === field).title.props.children[0].props.onClick({ stopPropagation() {} });
const filter = (table, field, values) => table.columns.find(c => c.dataIndex === field).title.props.children[1].props.onChange(values);

// Render the real component's hooks and invoke its header callbacks without a DOM/browser.
function inspect(actions = [], sheetProps = props) {
  let result;
  let step = 0;
  renderToStaticMarkup(React.createElement(function Check() {
    const tables = [CompletedSheetTable(sheetProps), CompletedSheetTable(sheetProps)]
      .map(element => element.props.children.props.children.props);
    result = tables;
    if (step < actions.length) actions[step++](tables[0]);
    return null;
  }));
  return result;
}
let [table, untouched] = inspect([
  t => t.pagination.onChange(2),
  t => filter(t, '客户名称', ['B']),
  t => filter(t, '产品名称', ['产品A']),
  t => filter(t, '签署时间', ['2026-11-26']),
]);
assert.equal(table.pagination, false, 'At most 50 filtered rows need no pagination');
assert.equal(table.dataSource.length, 10, 'Filters combine across all rows before pagination');
assert.ok(table.dataSource.every(r => r.客户名称 === 'B' && r.产品名称 === '产品A'));
assert.equal(untouched.dataSource.length, 60, 'Sheet state stays independent');
const [paged] = inspect([t => t.pagination.onChange(2), t => filter(t, '客户名称', ['A', 'B'])]);
assert.equal(paged.pagination.current, 1, 'Filtering resets pagination when more than 50 rows remain');
[table] = inspect([t => sort(t, '维护金额')]);
assert.deepEqual(table.dataSource.slice(0, 2).map(r => r.维护金额), ['20', '1,000']);
[table] = inspect([t => sort(t, '维护金额'), t => sort(t, '维护金额')]);
assert.deepEqual(table.dataSource.slice(0, 2).map(r => r.维护金额), ['1,000', '20']);
assert.ok(table.dataSource.slice(2).every(r => r.维护金额 === ''), 'Empty amounts stay last in both directions');
[table] = inspect([t => filter(t, '客户名称', ['B']), t => filter(t, '客户名称', [])]);
assert.deepEqual(table.dataSource, sortCompletedRows(props.sheetKey, rows), 'Reset restores default order');
const html = renderToStaticMarkup(React.createElement(CompletedSheetTable, props));
assert.match(html, /crm-column-sort-icons/);
assert.match(html, /aria-label="筛选客户名称"/);
for (const sheetKey of ['xinqian_standard', 'xinqian_product', 'xinqian_work_order', 'xinqian_commerce', 'kaipiao', 'huikuan']) {
  const sheetProps = { ...props, sheetKey, state: { ...props.state,
    columns: columns.map((column, index) => ({ ...column, width: index === 0 ? 220 : 140, ellipsis: true })),
  } };
  const [sheetTable] = inspect([], sheetProps);
  assert.equal(sheetTable.scroll.x, 640, `${sheetKey}: header and body must share the sum of column widths`);
  assert.equal(sheetTable.sticky, true, 'Keep the sticky header');
  assert.equal(sheetTable.className, 'crm-fixed-table');
  assert.equal(sheetTable.scroll.y, '100%', 'All six sheets scroll inside the bounded body');
  const markup = renderToStaticMarkup(React.createElement(CompletedSheetTable, sheetProps));
  const tables = [...markup.matchAll(/<table\b[^>]*style="([^"]*)"/g)];
  assert.equal(tables.length, 2, 'Render the separate sticky header and body tables');
  for (const [, style] of tables) {
    assert.match(style, /(?:^|;)width:640px(?:;|$)/);
    assert.match(style, /(?:^|;)table-layout:fixed(?:;|$)/);
  }
}
console.log('PASS: all six sheet orders, blank dates, header sorting/filtering, numeric amounts, pagination reset and independent sheets');
console.log('PASS: all six sheets share fixed header/body widths and retain sticky headers');

const managers = [
  { userId: 10, nickName: '甲', deptId: 201, deptName: '一组' },
  { userId: 11, nickName: '乙', deptId: 202, deptName: '二组' },
  { userId: 12, nickName: '同名', deptId: 201, deptName: '一组' },
  { userId: 13, nickName: '同名', deptId: 202, deptName: '二组' },
];
const emptyFilters = { customerName: '', manager: 'all', groups: [], nature: [] };
for (const sheetKey of ['xinqian_standard', 'xinqian_product', 'xinqian_work_order', 'xinqian_commerce', 'kaipiao', 'huikuan']) {
  const nature = sheetKey === 'kaipiao' ? '开票性质' : sheetKey === 'huikuan' ? '回款性质' : '新签性质';
  const owner = sheetKey === 'kaipiao' ? '开票责任人' : sheetKey === 'huikuan' ? '回款责任人' : '客服专员';
  const records = [
    { _rowKey: 0, 客户名称: '厦门银行', _responsibleUserId: 10, [owner]: '甲', [nature]: '本周签署' },
    { _rowKey: 1, 实际客户名称: '厦门银行', [owner]: '乙', [nature]: '历史完成（非本月）' },
    { _rowKey: 2, 客户名称: '上海银行', [owner]: '甲', [nature]: '本月签署（非本周）' },
    { _rowKey: 3, 客户名称: '厦门银行', [owner]: '同名', [nature]: '历史' },
    { _rowKey: 4, 客户名称: '厦门银行', [owner]: '', 客户经理: '甲', [nature]: '历史' },
    { _rowKey: 5, 客户名称: '厦门银行', _responsibleUserId: 11, [owner]: '甲', [nature]: '历史' },
  ];
  const filterRows = changes => filterCompletedRows(sheetKey, records, { ...emptyFilters, ...changes }, managers);
  assert.deepEqual(filterRows({ nature: ['本周'] }).map(row => row._rowKey), [0], `${sheetKey}: do not match 非本周`);
  assert.deepEqual(filterRows({ nature: ['历史'] }).map(row => row._rowKey), [1, 3, 4, 5]);
  assert.equal(filterRows({ nature: ['本周', '历史'] }).length, 5, 'Nature multi-select uses OR');
  assert.deepEqual(filterRows({ customerName: ' 厦门 ', manager: '10', groups: ['201'], nature: ['本周'] }).map(row => row._rowKey), [0]);
  assert.deepEqual(filterRows({ manager: '11', groups: ['202'] }).map(row => row._rowKey), [1, 5], 'Stable ID wins; legacy owner names remain supported');
  assert.equal(filterRows({ manager: '10', groups: ['202'] }).length, 0, 'Manager and group combine with AND');
  assert.deepEqual(filterRows({ groups: ['201', '202'] }).map(row => row._rowKey), [0, 1, 2, 5], 'Ambiguous/missing owners never use financial customer-manager columns');
  assert.deepEqual(filterRows({}), records, 'Clearing conditions restores all permitted rows');
  const [filteredTable] = inspect([], { sheetKey, state: { data: records, columns, loaded: true, loading: false },
    filters: { ...emptyFilters, nature: ['本周'] }, managers });
  assert.deepEqual(filteredTable.dataSource.map(row => row._rowKey), [0], 'The actual table applies shared filters');
  assert.equal(filteredTable.pagination, false);
}
console.log('PASS: shared customer/manager/group/nature filters across six sheets, legacy fields, ID ownership, duplicate names and reset');

// The content scrollport's vertical padding also offsets native sticky headers/scrollbars.
const fs = require('node:fs');
const ts = requireFrontend('typescript');
const layout = ts.createSourceFile('MainLayout.tsx', fs.readFileSync(path.join(frontend, 'src/layouts/MainLayout.tsx'), 'utf8'), ts.ScriptTarget.Latest, true, ts.ScriptKind.TSX);
let contentStyle;
function visit(node) {
  if (ts.isJsxOpeningElement(node) && node.tagName.getText(layout) === 'Content') {
    contentStyle = node.attributes.properties.find(attribute => attribute.name?.getText(layout) === 'style').initializer.expression.getText(layout);
  }
  ts.forEachChild(node, visit);
}
visit(layout);
assert(contentStyle, 'Check the real layout scroll container');
const readStyle = new Function('location', `return (${contentStyle});`);
for (const pathname of ['/data-maintenance/completed', '/data-maintenance/forecast']) {
  const style = readStyle({ pathname });
  assert.equal(style.padding, '0 20px', `${pathname}: sticky edges reach the scrollport top/bottom, retaining horizontal space`);
  assert.equal(style.overflowY, 'auto');
  assert.equal(style.flex, 1);
}
for (const pathname of ['/dashboard', '/task-summary/forecast-analysis', '/data-maintenance/sign-forecast']) {
  assert.equal(readStyle({ pathname }).padding, 20, `${pathname}: keep existing layout`);
}
console.log('PASS: completed/forecast reporting share unpadded vertical scrollport edges; other routes keep their spacing');
const { MemoryRouter } = requireFrontend('react-router-dom');
const pageHtml = renderToStaticMarkup(React.createElement(MemoryRouter, null, React.createElement(compiled.exports.default)));
assert.match(pageHtml, /<div class="crm-fixed-page" style="padding-top:20px">/, 'Completed title retains its original top space inside the bounded page');
