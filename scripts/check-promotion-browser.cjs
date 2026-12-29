// node scripts/check-promotion-browser.cjs — real component callbacks, no browser/build/business writes.
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const req = require('node:module').createRequire(path.resolve(__dirname, '../frontend/package.json'));
const React = req('react');
const source = fs.readFileSync(path.resolve(__dirname, '../frontend/src/pages/Dashboard/components/BusinessPromotionBrowser.tsx'), 'utf8');
const code = req('esbuild').transformSync(source, { loader: 'tsx', format: 'cjs', jsx: 'automatic' }).code;
const states = [], deps = [], cleanup = [];
let index, effectIndex, effects = [], fail = false, pending = false;
const requests = [], opened = [], exported = [];
const filters = { dashboardDeptId: '201', dashboardUserId: '108', dashboardYear: '2026', dashboardKeyword: '核对' };
const records = [
  { id: 1, customerName: ' 客户甲 ', productModule: '产品一', serviceManager: '经理甲', followStatus: '客服跟进', quotation: .1, dealPrice: null },
  { id: 2, customerName: '客户甲', productModule: '产品一', serviceManager: '经理甲', followStatus: '已签署合同', quotation: .2, dealPrice: 20 },
  { id: 3, customerName: '客户乙', productModule: '产品一', serviceManager: '经理乙', followStatus: '停止跟进', quotation: null, dealPrice: 0 },
  { id: 4, customerName: '客户甲', productModule: '产品二', serviceManager: '经理甲', followStatus: '已签署合同', quotation: null, dealPrice: -1.01 },
  { id: 5, customerName: ' ', productModule: null, followStatus: null, quotation: null, dealPrice: null },
];
const other = [{ id: 6, customerName: '客户丙', productModule: '产品三', followStatus: '商务跟进', quotation: 50, dealPrice: null }];
const hooks = { ...React, useState(initial) {
  const slot = index++;
  if (!(slot in states)) states[slot] = typeof initial === 'function' ? initial() : initial;
  return [states[slot], value => { states[slot] = typeof value === 'function' ? value(states[slot]) : value; }];
}, useMemo: fn => fn(), useRef: () => ({ current: null }), useEffect(fn, values) {
  const slot = effectIndex++;
  if (values === undefined || JSON.stringify(deps[slot]) !== JSON.stringify(values)) {
    deps[slot] = values; cleanup[slot]?.(); effects.push(() => { cleanup[slot] = fn(); });
  }
} };
const loaded = { exports: {} };
const mocks = {
  react: hooks, 'react/jsx-runtime': req('react/jsx-runtime'),
  antd: { Alert: 'Alert', Empty: 'Empty', Spin: 'Spin' }, '@douyinfe/semi-ui': { Button: 'Button', Tag: 'Tag', Select: 'Select' },
  '../../../components/FreezableTable': { default: 'FreezableTable' },
  '../../../components/ColumnFreezeControl': { default: 'ColumnFreezeControl', useColumnFreeze: (key, columns) => ({
    freezeOptions: columns.filter(c => c.key !== 'action').map(c => ({ label: c.title, value: c.key })),
    draftFrozenColumnKeys: [], frozenColumnKeys: [], setDraftFrozenColumnKeys() {}, confirmFrozenColumns() {},
  }) },
  '../../../components/SemiDataPage': { SemiTableCard: 'SemiTableCard', SemiToolbar: 'SemiToolbar' },
  '../../../utils/request': { default: { get: (url, { params }) => {
    requests.push({ url, params });
    const rows = params.publicationName === '发文乙' ? other : params.publicationName ? records : [...records, ...other];
    const response = { data: { rows, total: rows.length + (fail ? 1 : 0) } };
    if (pending) return new Promise(resolve => requests.at(-1).resolve = () => resolve(response));
    return Promise.resolve(response);
  } } },
  '../../../utils/businessDates': { formatBusinessDate: value => value?.slice(0, 10) },
  './DashboardDetailContext': { useDashboardDetail: () => detail => opened.push(detail) },
  './DashboardQuery': { useDashboardQuery: () => ({ filters, scope: '2026年；客服二部 / 颜悦' }) },
  '../utils/exportTable': { exportTableToCsv: (...args) => exported.push(args) },
  '../utils/statistics': { statisticSummary: (value, unit) => value == null ? '—' : `${value} ${unit}` },
};
global.localStorage = { getItem: () => '{}', setItem() {} };
new Function('require', 'module', 'exports', code)(name => {
  assert(name in mocks, `Unexpected import: ${name}`); return { __esModule: true, ...mocks[name] };
}, loaded, loaded.exports);
const { promotionDetailRows, default: Browser } = loaded.exports;
// Heights now come from a bounded flex layout, never from the table's own content.
assert(!source.includes('--promotion-browser-table-height'), 'Do not restore the self-measurement feedback loop');
const styles = req('postcss').parse(fs.readFileSync(path.resolve(__dirname, '../frontend/src/pages/Dashboard/styles/dashboard.css'), 'utf8'));
function hasStyle(selector, prop, value) {
  let found = false;
  styles.walkRules(selector, rule => { found ||= rule.nodes.some(node => node.prop === prop && (value instanceof RegExp ? value.test(node.value) : node.value === value)); });
  assert(found, `${selector}: ${prop} must be ${value}`);
}
hasStyle('.contract-analysis-sections > .ant-collapse-item-active:has(.promotion-browser)', 'height', 'calc(100dvh - 104px)');
hasStyle('.promotion-browser', 'flex', '1');
hasStyle('.promotion-browser', 'min-height', '0');
hasStyle('.promotion-browser-layout', 'min-height', '0');
hasStyle('.promotion-browser-publications', 'overflow-y', 'auto');
hasStyle('.promotion-browser-publications', 'scrollbar-width', 'none');
hasStyle('.promotion-browser-publications::-webkit-scrollbar', 'display', 'none');
hasStyle('.promotion-browser-table', 'min-height', '0');
hasStyle('.promotion-browser-table .semi-table-body', 'overflow-y', 'auto');
hasStyle('.promotion-browser-table .semi-table-body', 'flex', '1');
hasStyle('.promotion-browser-table .semi-table-body', 'height', '0');
hasStyle('.promotion-browser-table .semi-table-body', 'max-height', 'none');
// Every real Semi wrapper needs a shrinking flex chain, including its inner Spin.
for (const cls of ['crm-freezable-table', 'semi-contract-table-wrap', 'semi-table-wrapper', 'semi-spin', 'semi-spin-children', 'semi-table-fixed-header', 'semi-table-container']) {
  let matched = false;
  styles.walkRules(rule => {
    if (rule.selector.startsWith('.promotion-browser-table') && rule.selector.includes(`.${cls}`))
      matched ||= rule.nodes.some(node => node.prop === 'flex' && node.value === '1')
        && rule.nodes.some(node => node.prop === 'min-height' && node.value === '0');
  });
  assert(matched, `${cls} must not grow with intrinsic table content`);
}
const original = JSON.stringify(records);
const products = promotionDetailRows(records, 'products');
assert.equal(products.length, 2, 'Missing product names do not inflate product counts');
assert.equal(products[0].customerCount, 2, 'Same customer on two tasks is counted once');
assert.equal(products[0].recordCount, 3);
assert.equal(products[0].quotation, .3, 'Sum currency in cents');
assert(products[0].followStatus.includes('客服跟进中'));
assert(!products[0].followStatus.includes('项'), 'Do not show task counts in the status text');
assert.equal(products[1].quotation, null, 'Missing quotation must not become zero');
assert.equal(products[1].dealPrice, -1.01, 'Keep negative amounts');
const customers = promotionDetailRows(records, 'customers');
assert.equal(customers.length, 4, 'Customer/product follow-up records must not collapse into one summary');
assert.deepEqual(customers.map(row => [row.value, row.productModule, row.followStatus]), [
  ['客户甲', '产品一', '客服跟进中'], ['客户甲', '产品一', '已签署合同'],
  ['客户乙', '产品一', '停止跟进'], ['客户甲', '产品二', '已签署合同'],
]);
assert.equal(customers[0].quotation, .1);
assert.equal(customers[1].quotation, .2, 'Keep the amount associated with the displayed follow-up record');
assert.equal(promotionDetailRows(records, 'tasks').length, 5, 'Unfilled records remain visible as tasks');
assert.equal(JSON.stringify(records), original);
const total = { productCount: 3, customerCount: 3, recordCount: 6, dealPrice: 18.99, completedCustomerCount: 1, completedDealPrice: 18.99 };
const props = { period: 'year', promotionType: '制度升级', total, publications: [
  { ...total, productCount: 2, customerCount: 2, recordCount: 5, publicationName: '发文甲', children: [
    { followStatus: '客服跟进', recordCount: 1 }, { followStatus: '停止跟进', recordCount: 1 }, { followStatus: '已签署合同', recordCount: 2 },
  ] }, { publicationName: '发文乙', productCount: 1, customerCount: 1, recordCount: 1, children: [{ followStatus: '商务跟进', recordCount: 1 }] },
] };
function all(node) { return !React.isValidElement(node) ? [] : [node, ...React.Children.toArray([node.props.children, node.props.actions, node.props.freeze]).flatMap(all)]; }
function render() { index = effectIndex = 0; return all(Browser(props)); }
async function settle() { effects.splice(0).forEach(fn => fn()); await new Promise(resolve => setImmediate(resolve)); return render(); }
const table = nodes => nodes.find(node => node.type === 'FreezableTable').props;
const click = (nodes, label) => {
  const button = nodes.find(node => node.type === 'button' && node.props['aria-label'] === label); assert(button, label); button.props.onClick(); return render();
};
(async () => {
  let nodes = render();
  assert.equal(table(nodes).dataSource.length, 0, 'Do not show stale data while loading');
  assert.equal(table(nodes).bodyHeight, '100%', 'Keep separate fixed headers while flex allocates the real body height');
  nodes = await settle();
  assert.equal(table(nodes).dataSource.length, 4);
  assert.deepEqual(table(nodes).columns.slice(0, 3).map(column => column.title), ['客户名称', '产品名称', '跟进情况']);
  assert(!table(nodes).columns.some(column => column.title === '任务数'));
  const metrics = nodes.filter(node => node.props.className === 'promotion-browser-metric');
  assert.deepEqual(metrics.slice(0, 2).map(node => node.props['aria-label']), ['查看客户数', '查看产品数']);
  assert.equal(metrics[0].props['aria-pressed'], true, 'Customer view is selected on first load');
  assert(!metrics.some(node => node.props['aria-label'] === '查看任务数'));
  assert(!nodes.some(node => node.type === 'SemiToolbar'), 'Remove the duplicate view-switch toolbar');
  for (const label of ['产品情况', '客户情况', '任务明细'])
    assert(!nodes.some(node => node.type === 'Button' && node.props.children === label), 'Metrics remain the only view switches');
  const toolbar = nodes.find(node => node.props.className === 'promotion-browser-toolbar');
  assert(toolbar, 'Use one row for follow-status filters, freeze and export');
  const controls = all(toolbar);
  assert(controls.some(node => node.props['aria-label'] === '跟进情况筛选'));
  assert(controls.some(node => node.type === 'ColumnFreezeControl'));
  assert(controls.some(node => node.type === 'Button' && node.props.children === '导出当前列表'));
  assert(!nodes.some(node => node.type === 'Select'), 'Show a clickable catalog instead of a dropdown');
  const catalog = nodes.find(node => node.props.className === 'promotion-browser-publications');
  assert.equal(catalog.props.tabIndex, 0, 'Allow keyboard scrolling as well as wheel scrolling');
  const publications = all(catalog).filter(node => node.props.className === 'promotion-publication');
  assert.equal(publications.length, props.publications.length + 1, 'Render every publication and the all-publications option');
  assert.equal(publications.find(node => node.props['aria-label'] === '选择发文：发文甲').props['aria-pressed'], true);
  assert.equal(table(nodes).compactBottomArea, true, 'Keep page information and pagination on one compact line');
  assert.deepEqual(requests[0].params, { ...filters, moduleType: 'business_promotion', metricKey: 'business_promotion_period', promotionType: '制度升级', period: 'year', publicationName: '发文甲', includeTotal: true });
  nodes = click(nodes, '查看客户数');
  assert.equal(table(nodes).columns[0].title, '客户名称');
  assert.equal(table(nodes).dataSource.length, 4);
  const row = table(nodes).dataSource[0];
  table(nodes).columns[0].render(row.value, row).props.onClick();
  nodes = render();
  assert.equal(opened.at(-1).filters.customerName, '客户甲');
  assert.equal(opened.at(-1).filters.productName, '产品一');
  assert.equal(opened.at(-1).filters.followStatus, '客服跟进', 'Drilldown preserves the displayed record status');
  assert.equal(opened.at(-1).filters.period, 'year');
  assert(opened.at(-1).title.includes('客服二部 / 颜悦'));
  assert.equal(table(nodes).rowClassName(row), 'promotion-selected-row', 'Keep selected row after closing the drawer');
  nodes = click(nodes, '查看产品数');
  const product = table(nodes).dataSource[0];
  table(nodes).columns[0].render(product.value, product).props.onClick();
  assert.equal(opened.at(-1).filters.productName, '产品一');
  assert(!table(nodes).columns.some(column => column.title === '任务数'));
  nodes = click(render(), '查看成交价（元）');
  assert.equal(table(nodes).dataSource.length, 5);
  assert.deepEqual(table(nodes).columns.slice(0, 2).map(column => column.title), ['客户名称', '产品名称']);
  assert(table(nodes).columns.some(column => column.key === 'quotation'));
  assert(table(nodes).columns.some(column => column.key === 'progress'));
  table(nodes).pagination.onChange(1, 50); nodes = render();
  assert.equal(table(nodes).pagination.pageSize, 50);
  nodes = click(nodes, '查看已完成客户数');
  assert.equal(table(nodes).dataSource.length, 2, 'The completed customer has two separate product follow-up records');
  assert(table(nodes).dataSource.every(row => row.value === '客户甲'));
  nodes.find(node => node.type === 'Button' && node.props.children === '导出当前列表').props.onClick();
  assert.deepEqual(exported.at(-1)[1].map(column => column.title), table(nodes).columns.filter(column => column.key !== 'action').map(column => column.title));
  assert.equal(exported.at(-1)[2].length, 2);
  assert(!exported.at(-1)[1].some(column => column.title === '任务数'));
  nodes.find(node => node.type === 'Button' && Array.isArray(node.props.children) && node.props.children[0] === '停止跟进').props.onClick();
  nodes = render();
  assert.equal(table(nodes).dataSource.length, 1);
  assert.equal(table(nodes).dataSource[0].value, '客户乙');
  pending = true;
  nodes = click(nodes, '选择发文：发文乙');
  assert.equal(table(nodes).dataSource.length, 0);
  await settle();
  requests.at(-1).resolve(); nodes = await settle();
  assert.equal(table(nodes).dataSource[0].value, '客户丙');
  assert.equal(requests.length, 2, 'Changing view and status reuses the same authorized publication records');
  nodes = click(nodes, '选择发文：全部发文'); pending = false; nodes = await settle();
  assert.equal(requests.at(-1).params.publicationName, undefined, 'The catalog retains all-publications browsing');
  assert.equal(table(nodes).dataSource.length, 5);
  assert.equal(nodes.find(node => node.props['aria-label'] === '选择发文：全部发文').props['aria-pressed'], true);
  pending = false; fail = true;
  props.period = 'month'; render(); nodes = await settle();
  assert(nodes.some(node => node.type === 'Alert'), 'Partial responses must show a recoverable error, never incomplete counts');
  console.log('PASS: clickable publication catalog, bounded independent scrolling, hidden left scrollbar, overflow-only right scrollbar, pagination reserve, compact toolbar, scoped details, exports and failed responses.');
})().catch(error => { console.error(error); process.exitCode = 1; });
