// No browser, application build or server restart. Execute the real components with minimal hook adapters.
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const { createRequire } = require('node:module');
const Module = require('node:module');
const frontend = path.resolve(__dirname, '../frontend');
const req = createRequire(path.join(frontend, 'package.json'));
const React = req('react');
const source = file => fs.readFileSync(path.join(frontend, 'src', file), 'utf8');
let seeds = [], stateIndex = 0, updated = {}, effects = [], refFixture = null;
const hooks = { ...React, useState: initial => {
  const index = stateIndex++;
  const value = index < seeds.length ? seeds[index] : typeof initial === 'function' ? initial() : initial;
  return [value, next => { updated[index] = typeof next === 'function' ? next(value) : next; }];
}, useMemo: calculate => calculate(), useRef: initial => ({ current: refFixture || initial }), useEffect: effect => effects.push(effect) };
const calls = [], details = [];
const api = { get: async (url, config) => {
  calls.push({ url, params: config?.params });
  return { data: url.endsWith('/contractOptions') ? { people: [{ userId: 4, nickName: '人员4' }], departments: [{ value: 200, userIds: [4], label: '部门200' }] } : { rows: [], total: {} } };
} };
const components = new Proxy({}, { get: (_target, name) => name });
const context = { DashboardDetailProvider: 'provider', useDashboardDetail: () => request => details.push(request) };
function load(file, overrides = {}) {
  const compiled = req('esbuild').transformSync(source(file), { loader: file.endsWith('.tsx') ? 'tsx' : 'ts', format: 'cjs', jsx: 'transform' }).code;
  const module = { exports: {} };
  new Function('require', 'module', 'exports', compiled)(name => {
    if (Object.hasOwn(overrides, name)) return { __esModule: true, ...overrides[name] };
    if (name === 'react') return hooks;
    if (name === 'antd' || name === '@douyinfe/semi-ui' || name === '@ant-design/icons' || name === 'recharts' || name.endsWith('/SemiDataPage')) return components;
    if (name.endsWith('/PermissionContext')) return { usePermission: () => ({ currentUserId: 3 }) };
    if (name.endsWith('/request')) return { __esModule: true, default: api };
    if (name === './DashboardDetailContext') return context;
    if (name.endsWith('/statistics')) return load('pages/Dashboard/utils/statistics.ts');
    return { __esModule: true, default: name };
  }, module, module.exports);
  return module.exports;
}
function render(Component, props, state = []) {
  seeds = state; stateIndex = 0; updated = {}; effects = [];
  return Component(props);
}
function all(node) {
  if (!node || typeof node !== 'object') return [];
  if (Array.isArray(node)) return node.flatMap(all);
  return [node, ...all(node.props?.children)];
}
const savedQueries = new Map();
global.localStorage = { getItem: key => savedQueries.get(key) || null, setItem: (key, value) => savedQueries.set(key, value), removeItem: key => savedQueries.delete(key) };
const panelSource = source('pages/Dashboard/components/ContractPanel.tsx');
const beforePath = path.resolve(__dirname, '../tmp/contract-workspace-before/frontend/src/pages/Dashboard/components/ContractPanel.tsx');
if (fs.existsSync(beforePath)) {
  const before = fs.readFileSync(beforePath, 'utf8');
  for (const metric of new Set([...before.matchAll(/metricKey="([^"]+)"/g)].map(match => match[1])))
    assert(panelSource.includes(`metricKey="${metric}"`), `Retain existing drill entry: ${metric}`);
  for (const match of before.matchAll(/title: '([^']+)', get:/g))
    assert(panelSource.includes(`title: '${match[1]}', get:`), `Retain existing CSV field: ${match[1]}`);
}
const { anomalyDisplayRows } = load('pages/Dashboard/components/AnomalyStatsTable.tsx', {
  '../anomalyTaxonomy': load('pages/Dashboard/anomalyTaxonomy.ts', {
    '../Issue/anomalyOptions': load('pages/Issue/anomalyOptions.ts'),
  }),
});
const forecastExports = [];
const { default: Panel, contractForecastRows } = load('pages/Dashboard/components/ContractPanel.tsx', {
  './AnomalyStatsTable': { default: './AnomalyStatsTable', anomalyDisplayRows },
  '../utils/contractWorkspace': { exportContractCsv: (...args) => forecastExports.push(args) },
});
const forecast = contractForecastRows([{ focus: '2周', estimatedAmount: 0, customerCount: 1, productCount: 1 },
  { focus: '合计', estimatedAmount: 0, customerCount: 1, productCount: 1 }]);
assert.deepEqual(forecast.map(row => row.focus), ['2周', '合计'], 'Hide absent rows; retain zero amount records');
const filter = { dashboardDeptId: '200', dashboardUserId: '4', dashboardKeyword: '客户甲,100%' };
const fixture = { generatedAt: '2026-12-02', forecast: [], categoryPeriodForecast: [], forecastProgress: [
  { status: '应完成', customerCount: 1, productCount: 2, estimatedAmount: 0 },
  { status: '已完成', customerCount: 1, productCount: 1, estimatedAmount: 0 }],
  growthStats: [{ growthType: '相等', customerCount: 1, productCount: 1, estimatedAmount: 0, actualAmount: 0 }],
  completed: { xinqian: { rows: [], classificationRows: [] } }, anomalies: { rows: [] } };
const state = [fixture, false, ['2周'], '246', { people: [], departments: [] }, filter, filter, 0, null, false, ''];
let tree = render(Panel, {}, state);
const sections = all(tree).find(node => node.type === 'Collapse');
assert.deepEqual(sections.props.items.map(item => item.key), ['completed', 'forecast', 'growth', 'anomaly']);
assert.deepEqual(sections.props.defaultActiveKey, [], 'Existing analysis tables remain accessible and collapsed initially');
assert(!panelSource.includes('简洁总览'));
assert(!all(tree).some(node => node.type === './ContractClassification'), 'No initial classification table');
assert(!all(tree).some(node => node.type === './ContractCharts'), 'No initial overview charts');
assert(all(tree).some(node => node.props?.className === 'contract-metric-row'));
assert(!all(tree).some(node => node.props?.className === 'contract-metric-analysis'), 'No analysis card until a metric is selected');
assert(!panelSource.includes('contract-metric-rail'));
assert.equal(all(tree).filter(node => node.type === 'Select').length, 2);
assert.equal(all(tree).filter(node => node.type === 'Input').length, 1);
assert.equal(all(tree).find(node => node.type === 'SemiFilterGrid').props.style.gridTemplateColumns, 'minmax(0, 1fr)', 'Hover search controls stay equally wide in one column');
const save = all(tree).find(node => node.type === 'Button' && node.props.children === '保存查询');
save.props.onClick();
assert.deepEqual(updated[6], filter, 'Save query applies all three filters');
assert.deepEqual(JSON.parse(savedQueries.get('crm_contract_dashboard_query:3')), filter, 'Saved query is account-specific');
const reset = all(tree).find(node => node.type === 'Button' && node.props.children === '重置');
reset.props.onClick();
assert.deepEqual(updated[6], {});
assert(!savedQueries.has('crm_contract_dashboard_query:3'));
const overviewProvider = all(tree).find(node => node.type === 'provider');
overviewProvider.props.value({ moduleType: 'contract', metricKey: 'contract_category_period_forecast', title: '下周', filters: { period: 'nextWeek' } });
assert.deepEqual(updated[8].request.filters, { ...filter, period: 'nextWeek' }, 'Global filters reach metric classification');
const selection = updated[8];
tree = render(Panel, {}, [...state.slice(0, 8), selection, false, '']);
const detailRegion = all(tree).find(node => node.props?.className === 'contract-metric-analysis');
assert(all(tree).findIndex(node => node.props?.className === 'contract-metric-row') < all(tree).indexOf(detailRegion), 'The analysis card follows the entire horizontal metric row');
const classification = all(detailRegion).find(node => node.type === './ContractClassification');
assert(classification, 'Clicking a horizontal metric opens the analysis card below');
classification.props.onOpenDetail({ ...selection.request, filters: { ...selection.request.filters, drillField: 'category', drillValue: '维护' } });
assert.equal(details.at(-1).filters.dashboardKeyword, filter.dashboardKeyword);
assert.equal(details.at(-1).filters.period, 'nextWeek');
assert.equal(details.at(-1).filters.drillValue, '维护');
// Summary cards must use the same totals and forecast mode as their existing detail tables.
const summaryData = { ...fixture,
  completed: { xinqian: { ...fixture.completed.xinqian, totalThisWeek: 651300 } },
  forecast: [{ focus: '2周', estimatedAmount: 100 }, { focus: '合计', estimatedAmount: 1234.56 }],
  categoryPeriodForecast: [{ period: 'nextWeek', category: '维护', amount: 0, customerCount: 1, productCount: 3 },
    { period: 'nextWeek', category: '商务', amount: 100, customerCount: 1, productCount: 1 },
    { period: 'nextWeek', category: '合计', amount: 100, customerCount: 2, productCount: 4 },
    { period: 'month', category: '维护', amount: 100, customerCount: 17, productCount: 49 },
    { period: 'month', category: '商务', amount: 100, customerCount: 1, productCount: 1 },
    { period: 'month', category: '制度包', amount: 0, customerCount: 0, productCount: 0 },
    { period: 'month', category: '合计', amount: 200, customerCount: 18, productCount: 50 },
    { period: 'union', category: '合计', amount: 250, customerCount: 19, productCount: 51 }],
  periodDateLabels: { nextWeek: '2026-12-04 ~ 2026-12-10', month: '2026-12-01 ~ 2026-12-31' },
  growthStats: [{ growthType: '减少', customerCount: 1, productCount: 1, diffAmount: -100 }],
  anomalies: { rows: [{ category: '一类', detail: '不能应签尽签', productCount: 2 },
    { category: '二类', detail: '已超期但未超过2个月', productCount: 3 }] },
};
const summaryCards = (data, view = '246') => all(render(Panel, {}, [data, false, ['2周'], view, ...state.slice(4)]))
  .find(node => node.type === 'Collapse');
const summaryValues = cards => cards.props.items.map(item => all(item.label).find(node => node.type === 'strong').props.children);
const focusCards = summaryCards(summaryData);
assert.equal(focusCards.props.expandIconPosition, 'end');
assert.deepEqual(summaryValues(focusCards), ['651,300 元', '1,234.56 元', '-100 元', '5 个']);
assert(focusCards.props.items.every(item => all(item.label).some(node => node.props?.['aria-hidden'] === 'true')), 'Icons are decorative; section labels stay readable');
assert(all(focusCards.props.items[3].label).some(node => node.props?.className === 'contract-section-summary contract-section-summary-danger'));
assert(!panelSource.includes('期间并集'), 'No period union row or summary on this page');
for (const [view, label, amount] of [['246', '新签维护 2、4、6 预测', '1,234.56 元'], ['nextWeek', '下周预测', '100 元'], ['month', '本月预测', '200 元']]) {
  const cards = summaryCards(summaryData, view);
  const nodes = all(cards.props.items[1].children);
  const header = nodes.find(node => node.type === './SectionHeader' && node.props.title?.props?.['aria-label'] === '新签预测切换');
  const switcher = header.props.title;
  assert.deepEqual(switcher.props.options, [{ label: '新签维护 2、4、6 预测', value: '246' },
    { label: '下周预测', value: 'nextWeek' }, { label: '本月预测', value: 'month' }]);
  switcher.props.onChange(view);
  assert.equal(updated[3], view, 'Each option selects its own forecast view');
  assert.equal(summaryValues(cards)[1], amount);
  const table = nodes.find(node => node.props?.tableKey?.startsWith('contract/focus-forecast')).props;
  header.props.onExport();
  const [filename, columns, rows] = forecastExports.at(-1);
  assert.equal(filename, label);
  assert.equal(rows, table.dataSource, 'Export uses exactly the visible rows');
  assert.deepEqual(columns.map(column => column.title), table.columns.map(column => column.title));
  if (view === '246') {
    assert.equal(table.columns[0].filters.length, 6, 'Maintenance focus filters remain available');
    assert(table.dataSource.every(row => !row.period));
    continue;
  }
  assert.equal(table.columns[0].filters, undefined);
  assert.equal(table.tableKey, `contract/focus-forecast/${view}`);
  assert.deepEqual(rows.map(row => row.focus), ['维护', '商务', '合计']);
  assert(rows.every(row => row.period === view), 'Exclude the other period and the union');
  assert.equal(rows.at(-1).customerCount, view === 'nextWeek' ? 2 : 18);
  for (const row of rows) for (const column of table.columns.slice(1)) {
    const drill = column.render(row[column.dataIndex], row).props;
    assert.equal(drill.metricKey, 'contract_category_period_forecast');
    assert.deepEqual(drill.filters, { period: view, ...(row.isSummary ? {} : { category: row.category }) });
  }
  const notes = nodes.filter(node => node.type === 'p').map(node => React.Children.toArray(node.props.children).join('')).join('');
  assert(notes.includes(summaryData.periodDateLabels[view]));
  assert(!notes.includes(summaryData.periodDateLabels[view === 'nextWeek' ? 'month' : 'nextWeek']));
}
const zeroPeriod = summaryCards({ ...fixture, categoryPeriodForecast: [
  { period: 'nextWeek', category: '合计', amount: 0, customerCount: 0, productCount: 0 },
] }, 'nextWeek');
assert.equal(summaryValues(zeroPeriod)[1], '0 元');
assert.equal(all(zeroPeriod.props.items[1].children).find(node => node.props?.tableKey === 'contract/focus-forecast/nextWeek').props.dataSource.length, 1, 'Keep the selected period total even when it is zero');
assert.deepEqual(summaryValues(summaryCards({})), ['—', '—', '—', '—'], 'Missing data must not look like a measured zero');
const emptyCards = summaryCards({ ...fixture, completed: { xinqian: { rows: [], totalThisWeek: 0 } },
  forecast: [{ focus: '合计', estimatedAmount: 0 }] });
assert.deepEqual(summaryValues(emptyCards), ['0 元', '0 元', '0 元', '0 个']);
assert(!all(emptyCards.props.items[3].label).some(node => node.props?.className?.includes('summary-danger')), 'No red alert for zero anomalies');
assert.equal(all(focusCards.props.items[3].children).find(node => node.type === './AnomalyStatsTable').props.suppliedRows, summaryData.anomalies.rows, 'Summary and detail share the exact anomaly dataset');
const { default: MetricCards } = load('pages/Dashboard/components/DashboardMetricCards.tsx', {
  '../../../utils/businessDates': { formatBusinessDate: value => String(value || '').slice(0, 10) },
});
const card = { key: 'completed', value: 100, label: '本年已完成金额', note: '2 个客户 / 3 份合同', detail: selection.request };
let cards = render(MetricCards, { metrics: [card], generatedAt: '2026-12-02', revealMetaOnSelect: true });
assert(!all(cards).some(node => node.props?.className === 'dashboard-metric-meta'), 'Source/date metadata hidden until clicked');
assert(all(cards).some(node => node.props?.className === 'dashboard-metric-note'), 'Customer/contract counts remain visible');
cards = render(MetricCards, { metrics: [card], generatedAt: '2026-12-02', revealMetaOnSelect: true, selectedMetricKey: 'completed' });
assert(all(cards).some(node => node.props?.className === 'dashboard-metric-meta'), 'Selected metric reveals metadata');
const { default: Classification } = load('pages/Dashboard/components/ContractClassification.tsx', {
  '../utils/contractWorkspace': { contractRangeLabel: () => 'scope' },
});
const clicks = [];
const classified = render(Classification, { selection: selection.request, scope: 'scope', onOpenDetail: value => clicks.push(value), onClose() {} },
  ['category', { rows: [{ value: '维护', label: '维护', amount: 0, customerCount: 1, recordCount: 1 }], total: { recordCount: 1 } }, false, false, 0, null]);
effects[0]();
assert.deepEqual(calls.at(-1).params, { ...filter, period: 'nextWeek', metricKey: 'contract_category_period_forecast', groupBy: 'category' });
const classifiedTable = all(classified).find(node => node.type === './ContractDataTable');
assert(!classifiedTable.props.columns.some(column => ['action', 'recordCount'].includes(column.key)), 'No action or business-record column');
assert.equal(classifiedTable.props.columns.find(column => column.key === 'label').render, undefined, 'Only blue numbers drill down');
classifiedTable.props.columns.find(column => column.key === 'amount').render(0, classifiedTable.props.rows[0]).props.onClick();
assert.deepEqual(clicks.at(-1).filters, { ...filter, period: 'nextWeek', drillField: 'category', drillValue: '维护' });
const chartNode = all(classified).find(node => node.type === './ContractCharts');
assert.deepEqual(chartNode.props.rows, [{ value: '维护', label: '维护', amount: 0, customerCount: 1, recordCount: 1 }], 'Chart uses the exact current classification dataset');
const selectedClassification = render(Classification, { selection: selection.request, scope: 'scope', onOpenDetail() {}, onClose() {} },
  ['category', { rows: [{ value: '维护', amount: 0 }, { value: '商务', amount: 10 }], total: {} }, false, false, 0, '维护']);
assert.deepEqual(all(selectedClassification).find(node => node.type === './ContractDataTable').props.rows.map(row => row.value), ['维护'], 'Chart selection shows the matching classification, without an unrelated total');
const { default: Charts } = load('pages/Dashboard/components/ContractCharts.tsx');
const chartSelections = [];
const charts = render(Charts, { ...chartNode.props, rows: [{ value: '维护', label: '维护', amount: 10 }, { value: '商务', label: '商务', amount: 0 }],
  total: { amount: 10 }, onSelect: value => chartSelections.push(value) });
assert(!all(charts).some(node => node.type === 'Bar' || node.type === 'BarChart'), 'Circular charts only');
const pie = all(charts).find(node => node.type === 'Pie');
assert(pie.props.innerRadius > 0, 'Use a donut instead of a bar chart');
const ActualPie = req('recharts').Pie;
const composed = ActualPie.getComposedData({ item: React.createElement(ActualPie, { ...pie.props, children: null }),
  offset: { top: 0, left: 0, width: 400, height: 236 } });
assert.equal(composed.sectors[0].value, 10, 'Recharts reserves sector.value for the numeric magnitude');
pie.props.onClick(composed.sectors[0]);
assert.equal(chartSelections.at(-1), '维护', 'A sector selects a classification instead of skipping it');
const legends = all(charts).filter(node => node.props?.className === 'contract-ring-legend-item');
assert.equal(legends.length, 2, 'Zero-value business classes remain in the legend');
legends[1].props.onClick();
assert.equal(chartSelections.at(-1), '商务', 'Zero-value legend items still select a classification');
const zeroChart = render(Charts, { ...chartNode.props, onSelect: value => chartSelections.push(value) });
assert(!all(zeroChart).some(node => node.type === 'Pie'), 'Do not invent sectors for an all-zero dataset');
assert(all(zeroChart).some(node => node.type === 'circle'), 'All-zero records show a neutral ring and keep their legend');
const signedChart = render(Charts, { ...chartNode.props, rows: [{ value: '增加', amount: 10 }, { value: '减少', amount: -2 }],
  total: { amount: 8 }, onSelect() {} });
const signedRings = all(signedChart).filter(node => node.type === 'Pie');
assert.equal(signedRings.length, 2, 'Positive and negative money have separate rings');
assert.equal(signedRings[1].props.data[0].amount, -2, 'Keep the original signed value');
assert.equal(signedRings[1].props.data[0].magnitude, 2, 'Only ring geometry uses magnitude');
const countsChart = render(Charts, { ...chartNode.props, rows: [{ value: 'A', customerCount: 4 }, { value: 'B', customerCount: 5 }],
  total: { customerCount: 6 }, hasContracts: true, onSelect() {} }, ['customers']);
assert(all(countsChart).some(node => node.type === 'strong' && node.props.children === '6'), 'Ring center uses the overall distinct total, not a sum of overlapping groups');
const { default: DataTable } = load('pages/Dashboard/components/ContractDataTable.tsx');
const table = render(DataTable, { tableKey: 'test', columns: [{ key: 'amount', title: '金额', dataIndex: 'amount' }], rows: [] });
const freezable = all(table).find(node => node.type === '../../../components/FreezableTable');
assert.deepEqual(freezable.props.pagination.pageSizeOptions, [20, 50, 100]);
assert.equal(freezable.props.stickyHeader, true);
assert.equal(freezable.props.bodyHeight, undefined, 'Small classifications do not reserve a large blank table body');
assert.deepEqual(freezable.props.frozenColumnKeys, [], 'Previously saved frozen columns are no longer applied');
assert(freezable.props.columns[0].onHeaderCell().onResize, 'Column drag remains available');
assert(!all(table).some(node => node.type === 'SemiToolbar' || node.type === 'Button'), 'No export/print/freeze toolbar');
freezable.props.onChange({ pagination: { currentPage: 3, pageSize: 50 }, sorter: { dataIndex: 'amount', sortOrder: 'descend' } });
const savedPage = updated[2], savedSort = updated[3];
const resizedPage = render(DataTable, { tableKey: 'test', columns: [{ key: 'amount', dataIndex: 'amount', width: 150 }], rows: [] }, [{}, 1200, savedPage, savedSort]);
const resizedGrid = all(resizedPage).find(node => node.type === '../../../components/FreezableTable');
assert.equal(resizedGrid.props.pagination.current, 3, 'Viewport width changes preserve pagination');
assert.equal(resizedGrid.props.pagination.pageSize, 50);
assert.equal(resizedGrid.props.columns[0].sortOrder, 'descend', 'Viewport width changes preserve sorting');
const fitColumns = [{ key: 'category', width: 150 }, { key: 'amount', width: 160 }, { key: 'customerCount', width: 90 }, { key: 'contractCount', width: 90 }];
for (const [widths, viewport] of [[{}, 1000], [{ category: 500 }, 1000], [{ category: 1400 }, 1000], [{ category: 1400 }, 2000], [{ category: 100, amount: 100, customerCount: 100, contractCount: 100 }, 1000]]) {
  const fit = render(DataTable, { tableKey: 'fit-check', columns: fitColumns, rows: [] }, [widths, viewport]);
  const grid = all(fit).find(node => node.type === '../../../components/FreezableTable');
  const base = fitColumns.reduce((sum, column) => sum + (widths[column.key] ?? column.width), 0);
  assert(Math.abs(grid.props.scrollX - Math.max(base, viewport)) < .001, 'Columns fill the table viewport without an empty right area');
  assert.equal(grid.props.tableLayout, 'fixed');
  if (widths.category) assert.equal(grid.props.columns[0].width, widths.category, 'Keep a resized column at its chosen pixel width');
}
const viewport = { clientWidth: 1000 };
refFixture = { clientWidth: 1200, querySelector: selector => { assert.equal(selector, '.semi-table-body'); return viewport; } };
let onResize, disconnected = false;
global.ResizeObserver = class {
  constructor(callback) { onResize = callback; }
  observe(element) { assert.equal(element, viewport); }
  disconnect() { disconnected = true; }
};
render(DataTable, { tableKey: 'viewport-check', columns: fitColumns, rows: [] });
const cleanupMeasure = effects[0]();
assert.equal(updated[1], 1000, 'Fit the actual table body, excluding outside padding/borders');
viewport.clientWidth = 700; onResize(); assert.equal(updated[1], 700);
viewport.clientWidth = 1500; onResize(); assert.equal(updated[1], 1500);
cleanupMeasure(); assert(disconnected);
refFixture = null; delete global.ResizeObserver;
const { exportContractCsv } = load('pages/Dashboard/utils/contractWorkspace.ts', {
  './exportTable': { exportTableToCsv: (_title, columns, rows) => calls.push({ safeValues: rows.map(columns[0].get) }) },
});
exportContractCsv('安全 CSV', [{ title: '值', get: row => row.value }], [{ value: '=1+1' }, { value: -10 }]);
assert.deepEqual(calls.at(-1).safeValues, ["'=1+1", -10]);
const css = source('pages/Dashboard/styles/dashboard.css');
assert(css.includes('.contract-search:hover .contract-search-popover'));
assert(css.includes('.contract-search:focus-within .contract-search-popover'));
assert(css.includes('.contract-metric-row .dashboard-metric-grid { grid-template-columns: repeat(5, minmax(0, 1fr))'));
assert(css.includes('gap: 16px; align-items: stretch; padding: 16px; background: #fff;'), 'Table and donut share an aligned white panel');
assert(css.includes('.contract-classification-content .semi-table-pagination-outer { margin-top: auto;'), 'Pagination aligns with the shared panel bottom');
assert(css.includes('.contract-classification-controls') && css.includes('margin: 14px 0 16px'));
assert(css.includes('.contract-data-table .semi-contract-page { margin-top: 0; }'), 'Embedded tables must not inherit the page-level negative top margin');
const drawer = source('pages/Dashboard/components/DashboardDetailDrawer.tsx');
assert.match(drawer, /\.\.\.\(request\.filters \|\| \{\}\),\s*keyword,/);
assert.match(drawer, /includes\(request.moduleType\) \? failed/);
assert.match(source('pages/AiAgent/departmentReportData.ts'), /focusDateLabels/);
assert.match(source('pages/AiAgent/departmentReportData.ts'), /categoryPeriodForecast/);
async function savedQueryRestoreCheck() {
  savedQueries.set('crm_contract_dashboard_query:3', JSON.stringify(filter));
  render(Panel, {}, [fixture, false, ['2周'], '246', { people: [], departments: [] }, {}, {}, 0, null, false, '']);
  effects[0]();
  await Promise.resolve();
  assert.deepEqual(updated[6], filter, 'Account query restores department, owner and search together');
  savedQueries.set('crm_contract_dashboard_query:3', JSON.stringify({ dashboardUserId: '999' }));
  render(Panel, {}, [fixture, false, ['2周'], '246', { people: [], departments: [] }, {}, {}, 0, null, false, '']);
  effects[0]();
  await Promise.resolve();
  assert.equal(updated[6].dashboardUserId, undefined, 'Restored owner options cannot exceed backend authorization');
  savedQueries.clear();
}
async function reportCheck() {
  const reportCalls = [];
  global.getContractReportFixture = async (url, { params = {} } = {}) => {
    reportCalls.push({ url, params });
    if (url === '/getInfo') return { permissions: ['system:dashboard:list'] };
    if (url === '/crm/dashboard/contractStats') return { data: {
      forecast: [{ focus: '2周', estimatedAmount: 0, customerCount: 1, productCount: 1 }, { focus: '合计', estimatedAmount: 0, customerCount: 1, productCount: 1 }],
      focusDateLabels: { '2周': '2026-12-02 ~ 2026-12-16' }, periodDateLabels: { nextWeek: '2026-12-04 ~ 2026-12-10', month: '2026-12-01 ~ 2026-12-31' },
      categoryPeriodForecast: [{ period: 'nextWeek', category: '维护', amount: 0, customerCount: 1, productCount: 1 },
        { period: 'nextWeek', category: '商务', amount: 0, customerCount: 0, productCount: 0 },
        { period: 'union', category: '合计', amount: 0, customerCount: 1, productCount: 1 }],
    } };
    if (url === '/crm/dashboard/detail') return { data: { columns: [{ key: 'expectedDate', title: '预计签署时间' }, { key: 'amount', title: '签署金额' }], rows: [{ expectedDate: '2026-12-02', amount: 0 }], total: 1 } };
    return { data: {} };
  };
  const output = await req('esbuild').build({
    stdin: { contents: "export { loadDepartmentReport } from './pages/AiAgent/departmentReportData'; export { buildReportHtml } from './pages/AiAgent/departmentReportHtml';", resolveDir: path.join(frontend, 'src'), loader: 'ts' },
    bundle: true, packages: 'external', platform: 'node', format: 'cjs', write: false,
    plugins: [{ name: 'contract-report-fixture', setup(build) {
      build.onResolve({ filter: /utils\/request$/ }, () => ({ path: 'request', namespace: 'fixture' }));
      build.onLoad({ filter: /.*/, namespace: 'fixture' }, () => ({ contents: 'export default { get: globalThis.getContractReportFixture };' }));
    } }],
  });
  require.extensions['.css'] = () => {};
  const mod = new Module(path.join(frontend, '__contract_report_check.cjs'), module);
  mod.paths = Module._nodeModulePaths(frontend); mod._compile(output.outputFiles[0].text, mod.id);
  const snapshot = await mod.exports.loadDepartmentReport();
  const report = snapshot.report.sections.flatMap(section => section.groups.flatMap(group => group.tables)).find(table => table.id === 'forecast/contract');
  assert.deepEqual(report.rows.map(row => row.cells[0].value), ['2周（2026-12-02 ~ 2026-12-16）', '合计']);
  assert.equal(report.views.length, 2);
  assert.equal(report.views[1].rows.length, 2, 'Report hides empty forecast groups and retains zero amount records');
  assert(report.views[1].note.includes('2026-12-04 ~ 2026-12-10'));
  await snapshot.drills.get(report.rows[0].cells[1].drill).load();
  assert.equal(reportCalls.at(-1).params.focus, '2周');
  assert.equal(reportCalls.at(-1).params.focusRanges, '2周,4周,6周,已超期,60天内,90天内');
  const periodDetail = await snapshot.drills.get(report.views[1].rows[0].cells[1].drill).load();
  assert.equal(reportCalls.at(-1).params.period, 'nextWeek');
  assert.equal(reportCalls.at(-1).params.category, '维护');
  const html = mod.exports.buildReportHtml(source('pages/AiAgent/departmentReport.html'), snapshot.report, { [report.views[1].rows[0].cells[1].drill]: periodDetail });
  assert(html.includes('2026-12-04 ~ 2026-12-10'));
  assert(html.includes('contract_category_period_forecast'));
  console.log('PASS: horizontal metrics, analysis card below, aligned full-width table/donut, zero/signed rings, distinct totals, query/filter/export and report regressions.');
}
savedQueryRestoreCheck().then(reportCheck).catch(error => { console.error(error); process.exitCode = 1; });
