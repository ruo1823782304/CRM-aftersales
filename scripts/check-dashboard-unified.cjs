// No browser, app build or server restart. Exercise real data functions and component callbacks.
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const { createRequire } = require('node:module');
const frontend = path.resolve(__dirname, '../frontend');
const req = createRequire(path.join(frontend, 'package.json'));
const React = req('react');
const read = file => fs.readFileSync(path.join(frontend, 'src/pages/Dashboard', file), 'utf8');
let seeds = [], stateIndex = 0, updates = {}, effects = [], contextValue = { filters: { dashboardUserId: '4' }, scope: '授权范围', ready: true };
let accountId = 3;
const hooks = { ...React, useState: initial => {
  const index = stateIndex++, value = index < seeds.length ? seeds[index] : typeof initial === 'function' ? initial() : initial;
  return [value, next => { updates[index] = typeof next === 'function' ? next(value) : next; }];
}, useMemo: calculate => calculate(), useEffect: effect => effects.push(effect), useRef: initial => ({ current: initial }), useContext: () => contextValue };
const calls = [], csvExports = [], opened = [];
const api = { get: async (url, config) => { calls.push({ url, params: config?.params }); return { data: /queryOptions$|contractOptions$/.test(url) ? {
  people: [{ userId: 4, nickName: '人员4' }], departments: [{ value: 300, label: '部门', userIds: [4] }],
} : { rows: [], total: {} } }; } };
const components = new Proxy({}, { get: (_, name) => name });
const workspaceMock = { default: 'workspace', WorkspaceMetrics: 'metrics', DashboardSection: 'section' };
function load(file, overrides = {}) {
  const code = req('esbuild').transformSync(read(file), { loader: file.endsWith('.tsx') ? 'tsx' : 'ts', format: 'cjs', jsx: 'transform' }).code;
  const mod = { exports: {} };
  new Function('require', 'module', 'exports', 'React', code)(name => {
    if (Object.hasOwn(overrides, name)) return { __esModule: true, ...overrides[name] };
    if (name === 'react') return hooks;
    if (['antd', '@douyinfe/semi-ui', '@ant-design/icons', 'recharts'].includes(name) || name.endsWith('/SemiDataPage')) return components;
    if (name.endsWith('/PermissionContext')) return { usePermission: () => ({ currentUserId: accountId }) };
    if (name.endsWith('/request')) return { __esModule: true, default: api };
    if (name === './DashboardWorkspace') return { __esModule: true, ...workspaceMock };
    if (name === './DashboardQuery') return { useDashboardQuery: () => contextValue };
    if (name === './DashboardLabel') return { __esModule: true, default: name, DashboardSegmented: 'Segmented', DashboardTimeProvider: 'time-provider' };
    if (name === './DashboardDetailContext') return { DashboardDetailProvider: 'provider', useDashboardDetail: () => detail => opened.push(detail) };
    if (name.endsWith('/statistics')) return statistics;
    if (name.endsWith('/detailGroups')) return detailGroups;
    if (name.endsWith('/businessDates')) return { formatBusinessDate: value => value?.slice(0, 10) };
    if (name.endsWith('/businessLead')) return { BUSINESS_LEAD_STAKES: [{ key: 'decisionMakerStakeDate', label: '决策人' }, { key: 'winningPlanStakeDate', label: '方案' }] };
    if (name.endsWith('/exportTable')) return { exportTableToCsv: (...args) => csvExports.push(args) };
    if (name === 'react-router-dom') return { useNavigate: () => route => opened.push(route) };
    return { __esModule: true, default: name };
  }, mod, mod.exports, React);
  return mod.exports;
}
function render(Component, props = {}, state = []) { seeds = state; stateIndex = 0; updates = {}; effects = []; return Component(props); }
function all(node) { return !node || typeof node !== 'object' ? [] : Array.isArray(node) ? node.flatMap(all) : [node, ...all(node.props?.children), ...all(node.props?.items?.map(item => item.children))]; }
const statistics = load('utils/statistics.ts');
const detailGroups = load('utils/detailGroups.ts');
const { visibleStatisticRows, statisticSummary } = statistics;
const fields = ['amount', 'customerCount', 'recordCount'];
const zero = { amount: 0, customerCount: 0, recordCount: 0 };
const fixtures = [{ ...zero, key: 'zero' }, { ...zero, key: 'record', recordCount: 1 }, { ...zero, key: 'negative', amount: -1 },
  { ...zero, key: 'small', amount: 0.000001 }, { ...zero, key: 'null', amount: null }, { ...zero, key: 'missing', amount: undefined },
  { ...zero, key: 'invalid', amount: 'bad' }, { ...zero, key: 'total', isSummary: true },
  { ...zero, key: 'parent', children: [{ ...zero, key: 'child0' }, { ...zero, key: 'child1', recordCount: 1 }] },
  { ...zero, key: 'empty-parent', children: [{ ...zero }] }];
const visible = visibleStatisticRows(fixtures, fields);
assert.deepEqual(visible.map(row => row.key), ['record', 'negative', 'small', 'null', 'missing', 'invalid', 'total', 'parent']);
assert.equal(visible.at(-1).children.length, 1);
assert.equal(fixtures.at(-2).children.length, 2, 'display filtering does not mutate data');
assert.equal(statisticSummary(undefined, '元'), '—');
assert.equal(statisticSummary(0, '元'), '0 元');
assert.equal(statisticSummary(-1, '元'), '-1 元');

const taxonomy = load('anomalyTaxonomy.ts', { '../Issue/anomalyOptions': { ISSUE_ANOMALY_OPTIONS: [] } });
const Anomaly = load('components/AnomalyStatsTable.tsx', { '../anomalyTaxonomy': taxonomy });
{
  const tree = render(Anomaly.default, { module: 'patch', suppliedRows: [], suppliedTotal: 2 }, [[], false]);
  const table = all(tree).find(node => node.type === './DashboardTable');
  assert(table, 'patch anomalies without classifications still show the real total');
  assert.equal(table.props.dataSource.length, 1, 'patch keeps its existing rule to hide unclassified category rows');
  assert.equal(table.props.dataSource[0].count, 2);
  table.props.columns.find(column => column.dataIndex === 'count').render(2, table.props.dataSource[0]).props.onClick();
  assert.deepEqual(opened.at(-1).filters, {}, 'patch total opens all anomalous source records');
}
for (const module of ['contract', 'invoice', 'payment']) {
  const countKey = module === 'contract' ? 'productCount' : 'count';
  const rows = [{ category: '未分类', detail: '未分类', [countKey]: 2, customerCount: 1, totalCustomerCount: 1, amount: 0 },
    { category: '一类', detail: '未分类', [countKey]: 1, customerCount: 1, totalCustomerCount: 1, amount: -10 }];
  const tree = render(Anomaly.default, { module, suppliedRows: rows, suppliedTotal: 3 }, [rows, false]);
  const table = all(tree).find(node => node.type === './DashboardTable');
  assert(table, `${module}: real anomaly groups render a table instead of an empty state`);
  assert.equal(table.props.dataSource.at(-1).count, 3);
  for (const row of table.props.dataSource.filter(row => !row.isSummary)) {
    table.props.columns.find(column => column.dataIndex === 'count').render(row.count, row).props.onClick();
    assert.deepEqual(opened.at(-1).filters, { anomalyCategory: row.group, anomalyDetail: row.sub }, 'unclassified group filter cannot include other categories');
  }
  all(tree).find(node => node.type === 'Button' && node.props.children === '导出').props.onClick();
  assert.deepEqual(csvExports.at(-1)[2], table.props.dataSource, 'anomaly export matches visible groups and total');
}

const { default: Forecast, cashForecastViewRows } = load('components/ChangeForecastTable.tsx');
const forecasts = [{ needChange: '无需变更', focus: '2周', amount: 0, customerCount: 1, roundCount: 1 },
  { needChange: '无需变更', focus: '小计', amount: 0, customerCount: 1, roundCount: 1 },
  { needChange: '合计', focus: '合计', amount: 0, customerCount: 1, roundCount: 1 }];
const periods = ['下周', '本月'].flatMap((focus, index) => [{ category: '标准维护', focus, amount: index ? -0.00001 : 0, actualAmount: index ? 0.00002 : 0, remainingAmount: index ? -0.00003 : 0, customerCount: 1, roundCount: 1 },
  { category: '商务款', focus, amount: 0, actualAmount: 0, remainingAmount: 0, customerCount: 0, roundCount: 0 },
  { category: '合计', focus, amount: index ? -0.00001 : 0, actualAmount: index ? 0.00002 : 0, remainingAmount: index ? -0.00003 : 0, customerCount: 1, roundCount: 1 }]);
for (const view of ['246', 'nextWeek', 'month']) {
  const rows = cashForecastViewRows(forecasts, periods, view);
  assert(rows.some(row => row.isSummary));
  if (view !== '246') { assert.equal(rows.length, 2); assert(rows.every(row => row.focus === (view === 'nextWeek' ? '下周' : '本月'))); }
  const tree = render(Forecast, { forecast: forecasts, periodForecast: periods, view, amountLabel: '开票金额', countLabel: '开票笔次', moduleType: 'invoice' });
  const table = all(tree).find(node => node.type === './DashboardTable');
  const header = all(tree).find(node => node.type === './SectionHeader');
  header.props.onExport();
  assert.equal(table.props.columns.find(column => column.dataIndex === 'amount').title, view === 'month' ? '预计开票总额' : '开票金额');
  assert(csvExports.at(-1)[1].some(column => column.title === (view === 'month' ? '预计开票总额' : '开票金额')));
  assert.deepEqual(csvExports.at(-1)[2], table.props.dataSource.flatMap(row => [row, ...(row.children || [])]), 'current-view export equals filtered rows');
  table.props.columns[1].render(0, rows.at(-1)).props.onClick();
  assert.equal(opened.at(-1).filters.period, view === '246' ? undefined : view);
  if (view === 'month') {
    assert.deepEqual(csvExports.at(-1)[1].map(column => column.title), table.props.columns.map(column => column.title));
    assert.deepEqual(table.props.columns.slice(1,3).map(column => column.dataIndex), ['stockAmount','newSignAmount']);
    assert.equal(opened.at(-1).filters.forecastSource, 'stock');
    table.props.columns[2].render(0, rows.at(-1)).props.onClick();
    assert.equal(opened.at(-1).filters.forecastSource, 'newSign');
    assert(csvExports.at(-1)[1].some(column => column.title === '存量预测开票金额'));
    assert(csvExports.at(-1)[1].some(column => column.title === '新签预测开票金额'));
    assert.deepEqual(table.props.columns.map(column => column.dataIndex), ['label','stockAmount','newSignAmount','amount','actualAmount','remainingAmount','customerCount','roundCount']);
    for (const [field, group, title] of [['actualAmount','done','实际开票金额'], ['remainingAmount','remaining','剩余开票金额']]) {
      table.props.columns.find(column => column.dataIndex === field).render(rows.at(-1)[field], rows.at(-1)).props.onClick();
      assert.equal(opened.at(-1).filters.completionGroup, group);
      const exported = csvExports.at(-1)[1].find(column => column.title === title);
      assert.equal(exported.type, 'number'); assert.equal(exported.get(rows.at(-1)), rows.at(-1)[field]);
    }
  } else {
    assert(!table.props.columns.some(column => ['actualAmount','remainingAmount'].includes(column.dataIndex)));
  }
  assert(!csvExports.at(-1)[0].includes('下周本月'), 'no period union export');
}
{
  const tree = render(Forecast, { forecast: forecasts, periodForecast: periods, view: 'month', amountLabel: '回款金额', countLabel: '回款笔次', moduleType: 'payment' });
  const table = all(tree).find(node => node.type === './DashboardTable');
  assert.deepEqual(table.props.columns.map(column => column.title), ['预测分类', '预计回款金额', '实际回款金额', '剩余回款金额', '客户数', '回款笔次']);
  all(tree).find(node => node.type === './SectionHeader').props.onExport();
  assert(csvExports.at(-1)[1].some(column => column.title === '预计回款金额'));
  assert.deepEqual(csvExports.at(-1)[1].map(column => column.title), table.props.columns.map(column => column.title));
  table.props.columns[1].render(0, table.props.dataSource.at(-1)).props.onClick();
  assert.match(opened.at(-1).title, /预计回款金额明细$/);
  for (const [index, group, field] of [[2,'done','actualAmount'], [3,'remaining','remainingAmount']]) {
    const row = table.props.dataSource.at(-1);
    table.props.columns[index].render(row[field], row).props.onClick();
    assert.equal(opened.at(-1).filters.completionGroup, group);
    assert.equal(csvExports.at(-1)[1].find(column => column.title === table.props.columns[index].title).get(row),row[field]);
  }
}
const missing = cashForecastViewRows([{ needChange: '需要变更', focus: '2周', amount: null, roundCount: 0, customerCount: 0 }], [], '246');
assert(cashForecastViewRows([], [{ category: '商务款', focus: '本月', amount: 0, actualAmount: 10, remainingAmount: -10, customerCount: 0, roundCount: 0 }], 'month').some(row => row.category === '商务款'), 'actual-only category must remain visible');
assert(missing.some(row => row.needChange === '需要变更'), 'missing values do not become an all-zero row');

const fixture = { generatedAt: '2026-12-03', keyMetrics: {}, completed: { kaipiao: {}, huikuan: {} },
  forecast: [], categoryPeriodForecast: [], pendingChanges: [], anomalies: { rows: [], totalCount: 0 },
  statusSummary: [], byManager: [], periodTotals: {}, patchModuleStats: [], versionStats: [], customerStats: [],
  periodStats: { week: [], month: [], quarter: [], year: [] }, moduleStats: [], progressByManager: [],
  statusStats: [], anomalyByManager: [], managerStats: [], adjustmentStats: [], overview: {}, stakeWeekStats: [],
  analysisStats: [], statusCategoryStats: [], conditionStats: [], dimensionStats: {}, forecastRows: [], periodAnalysis: [] };
{
  const Contract = load('components/ContractPanel.tsx', { './AnomalyStatsTable': Anomaly,
    '../utils/contractWorkspace': { exportContractCsv: (...args) => csvExports.push(args) } }).default;
  const data = { ...fixture, completedActualAmount: 120,
    forecastProgress: [{ status: '应完成', estimatedAmount: 100, customerCount: 1 }, { status: '已完成', estimatedAmount: 100, customerCount: 1 }],
    growthStats: [{ growthType: '增加', estimatedAmount: 100, actualAmount: 120, diffAmount: 20, customerCount: 1 }] };
  for (const [view, label, tableKey, metricKey, field, value] of [
    ['progress', '完成进度统计', 'contract/forecast-progress', 'contract_forecast_dimension', 'forecastStatus', '应完成'],
    ['growth', '已完成-实际与预测比对', 'contract/growth', 'contract_growth', 'amountChangeDirection', '增加'],
  ]) {
    const panel = render(Contract, {}, [data, false, ['2周'], '246', 0, null, view]);
    const sections = all(panel).find(node => node.type === 'Collapse' && node.props.className === 'contract-analysis-sections').props.items;
    assert(!all(sections.find(section => section.key === 'forecast').children).some(node => node.props?.tableKey === 'contract/forecast-progress'), 'Progress moves out of the forecast section');
    const analysis = sections.find(section => section.key === 'growth');
    assert.equal(all(analysis.label).find(node => node.props?.className === 'contract-section-title').props.children[0].props.children, '已完成-实际与预测比对');
    const toggle = all(analysis.children).find(node => node.type === 'Segmented');
    assert.deepEqual(toggle.props.options.map(option => option.label), ['完成进度统计', '已完成-实际与预测比对']);
    assert.equal(toggle.props.value, view);
    toggle.props.onChange(view === 'progress' ? 'growth' : 'progress');
    assert.equal(updates[6], view === 'progress' ? 'growth' : 'progress', 'Switching selects the other card');
    const tables = all(analysis.children).filter(node => node.type === './DashboardTable');
    assert.equal(tables.length, 1, 'Only the selected card is shown');
    const table = tables[0];
    assert.equal(table.props.tableKey, tableKey);
    all(analysis.children).find(node => node.type === './SectionHeader').props.onExport();
    assert.equal(csvExports.at(-1)[0], label);
    assert.deepEqual(csvExports.at(-1)[2], table.props.dataSource, 'Export follows the selected card');
    const row = table.props.dataSource[0];
    const drill = all(table.props.columns.find(column => column.dataIndex === 'customerCount').render(row.customerCount, row))[0];
    assert.equal(drill.props.metricKey, metricKey);
    assert.deepEqual(drill.props.filters, { [field]: value });
    assert(drill.props.title.startsWith(label), 'Drilldown uses the renamed card title');
    analysis.children.props.value({ moduleType: 'contract', metricKey, title: drill.props.title, filters: drill.props.filters });
    assert.deepEqual(opened.at(-1).filters, { ...contextValue.filters, [field]: value, dashboardScopeLabel: contextValue.scope }, 'Shared query scope survives either card');
  }
  const contractCards = all(render(Contract, {}, [data, false])).find(node => node.type === './DashboardMetricCards').props.metrics;
  for (const card of contractCards) {
    let selection = null;
    for (let click = 1; click <= 5; click++) {
      const panel = render(Contract, {}, [data, false, ['2周'], '246', 0, selection]);
      all(panel).find(node => node.type === 'provider').props.value(card.detail);
      selection = updates[5];
      assert.equal(!!selection, click % 2 === 1, `${card.key}: alternate expand/collapse on every click`);
      const next = render(Contract, {}, [data, false, ['2周'], '246', 0, selection]);
      assert.equal(all(next).some(node => node.type === './ContractClassification'), !!selection, 'Collapse removes the classification so reopening fetches again');
    }
  }
}
const expectedCards = { Invoice: ['已完成开票', '预测开票', '变更待审批', '异常统计'], Payment: ['已完成回款', '预测回款', '变更待审批', '异常统计'],
  Issue: ['异常统计', '问题汇总', '问题处理情况'], Patch: ['补丁推送按周／月／年分类统计', '补丁推送按周／月／年任务统计', '异常统计'], Service: ['客户关怀按周／月／季／年任务统计', '客户关怀下周／下月／本季任务预测', '按责任人统计'] };
for (const [name, cards] of Object.entries(expectedCards)) {
  const { default: Panel } = load(`components/${name}Panel.tsx`);
  const wrapper = render(Panel);
  assert.equal(wrapper.type, 'workspace');
  const child = wrapper.props.children(fixture);
  const tree = render(child.type, child.props);
  assert.deepEqual(all(tree).filter(node => node.type === 'section').map(node => node.props.title), cards, `${name}: all business cards retained`);
  if (['Patch', 'Service'].includes(name)) {
    for (const section of all(tree).filter(node => node.type === 'section')) {
      const header = all(section).find(node => node.type === './SectionHeader');
      if (header) assert.equal(header.props.title, section.props.title, 'Expanded and collapsed titles agree');
    }
  }
  const metrics = all(tree).find(node => node.type === 'metrics');
  assert.equal(metrics.props.metrics.length, { Invoice: 6, Payment: 6, Issue: 7, Patch: 3, Service: 3 }[name]);
  assert.equal(metrics.props.singleRow, undefined, 'responsive wrapping metrics');
  if (name === 'Patch') assert(all(tree).some(node => node.props?.children === '查看确认不推送记录 →'));
  if (name === 'Issue') assert(all(tree).some(node => node.type === './DashboardTable' && node.props.tableKey.includes('status')));
}
const workspace = load('components/DashboardWorkspace.tsx');
let tree = render(workspace.WorkspaceMetrics, { metrics: [{ key: 'month', label: '本月', value: 0, tone: 'danger', detail: { moduleType: 'invoice', metricKey: 'invoice_period_forecast', title: '本月', filters: { period: 'month' } } }] });
const provider = all(tree).find(node => node.type === 'provider');
const metric = all(tree).find(node => node.type === './DashboardMetricCards');
assert.equal(metric.props.metrics[0].tone, 'normal', 'zero anomaly not red');
provider.props.value(metric.props.metrics[0].detail);
tree = render(workspace.WorkspaceMetrics, { metrics: metric.props.metrics }, [updates[0]]);
const analysis = all(tree).find(node => node.type === './DashboardClassification');
assert.equal(analysis.props.selection.filters.dashboardUserId, '4');
assert.equal(analysis.props.selection.filters.period, 'month');
analysis.props.onClose(); assert.equal(updates[0], null);
const workspaceCards = [metric.props.metrics[0], { ...metric.props.metrics[0], key: 'week', detail: { ...metric.props.metrics[0].detail, filters: { period: 'week' } } }];
let metricSelection = null;
for (const [index, expanded] of [[0, true], [0, false], [0, true], [1, true], [1, false], [0, true]]) {
  tree = render(workspace.WorkspaceMetrics, { metrics: workspaceCards }, [metricSelection]);
  all(tree).find(node => node.type === 'provider').props.value(workspaceCards[index].detail);
  metricSelection = updates[0];
  assert.equal(!!metricSelection, expanded, 'Shared metrics toggle, including cards with the same metricKey and different periods');
  tree = render(workspace.WorkspaceMetrics, { metrics: workspaceCards }, [metricSelection]);
  assert.equal(all(tree).some(node => node.type === './DashboardClassification'), expanded);
  assert.equal(all(tree).find(node => node.type === './DashboardMetricCards').props.selectedMetricKey, expanded ? workspaceCards[index].key : undefined);
}
assert.deepEqual(render(workspace.DashboardSection, { title: '统计', caption: '金额', summary: '0 元', children: '内容' }).props.defaultActiveKey, []);

const saved = new Map();
global.localStorage = { getItem: key => saved.get(key) || null, setItem: (key, value) => saved.set(key, value), removeItem: key => saved.delete(key) };
const query = { dashboardDeptId: '300', dashboardUserId: '4', dashboardKeyword: '客户100%' };
contextValue = { filters: query, scope: '部门 / 人员4 / 客户100%', ready: true };
tree = render(workspace.default, { moduleType: 'invoice', label: '开票', children: () => 'data' }, [fixture, false, 0]);
const detailProvider = all(tree).find(node => node.type === 'provider');
detailProvider.props.value({ moduleType: 'invoice', metricKey: 'invoice_period_forecast', title: '明细', filters: { period: 'month' } });
assert.equal(opened.at(-1).filters.dashboardKeyword, query.dashboardKeyword);
assert.equal(opened.at(-1).filters.period, 'month');
assert(!all(tree).some(node => node.props?.className === 'contract-search'), 'Module panels no longer duplicate the common header search');

const { default: Classification } = load('components/DashboardClassification.tsx');
tree = render(Classification, { selection: { moduleType: 'invoice', metricKey: 'invoice_period_forecast', title: '本月', filters: query }, scope: '范围' },
  ['category', '标准维护', { rows: [{ label: '标准维护', value: '标准维护', amount: 0, customerCount: 1, recordCount: 1 }], total: { amount: 0, customerCount: 1, recordCount: 1 } }, false, false, 0]);
const chart = all(tree).find(node => node.type === './ContractCharts');
assert.equal(chart.props.selectedValue, '标准维护');
const table = all(tree).find(node => node.type === './ContractDataTable');
assert.equal(table.props.rows.length, 1, 'legend selection filters table before drilldown');
assert(!table.props.columns.some(column => column.title === '操作'));
assert(!all(tree).some(node => node.props?.children === '导出'));
console.log('PASS: five module feature cards, shared query/detail propagation, metric analysis, period/export isolation, zero/negative/missing/parent rows, summary and selection callbacks');

const six = { Handover: ['结项转售后按周／月／年项目统计', '结项异常明细（按人）', '异常统计', '结项转售后情况'],
  Mojiadi: ['摸家底统计'], BusinessLead: ['五个桩子本周新打情况', '线索统计', '线索维度分析'],
  BidInfo: ['待中标按月／年预测（与已中标结果分开）', '中标情况'], BusinessPromotion: ['制度升级按周／月／年跟进统计'] };
for (const [name, cards] of Object.entries(six)) {
  const Panel = load(`components/${name}Panel.tsx`).default;
  for (const promotionType of name === 'BusinessPromotion' ? ['制度升级', '市场推广'] : [undefined]) {
    const wrapper = render(Panel, { promotionType });
    assert.equal(wrapper.type, 'workspace', `${name}: shared query and detail scope`);
    const content = wrapper.props.children({ ...fixture, dimensionStats: name === 'BusinessLead' ? [] : {} });
    const panel = render(content.type, content.props);
    assert.deepEqual(all(panel).filter(node => node.type === 'section').map(node => node.props.title), promotionType === '市场推广' ? ['市场推广按周／月／年跟进统计'] : cards);
    if (['Handover', 'BidInfo', 'BusinessPromotion'].includes(name)) {
      const section = all(panel).find(node => node.type === 'section');
      assert.equal(all(section).find(node => node.type === './SectionHeader').props.title, section.props.title);
    }
    const metrics = all(panel).find(node => node.type === 'metrics');
    assert.equal(metrics.props.metrics.length, { Handover: 3, Mojiadi: 3, BusinessLead: 4, BidInfo: 6, BusinessPromotion: 3 }[name]);
    assert(metrics.props.metrics.every(row => row.detail), `${name}: all metric entries retained, including zero values`);
    if (promotionType) assert(metrics.props.metrics.every(row => row.detail.filters.promotionType === promotionType));
  }
}
{
  const wrapper = render(load('components/MojiadiPanel.tsx').default);
  const child = wrapper.props.children(fixture);
  const panel = render(child.type, child.props, ['month', '', '按调整类型统计']);
  assert.equal(all(panel).find(node => node.type === 'section').props.title, '摸家底按周／月／年调整统计');
  assert.equal(all(panel).find(node => node.type === './MojiadiAdjustmentTable').props.heading, '摸家底按周／月／年调整统计');
}
const Promotion = load('components/BusinessPromotionPanel.tsx');
const promoFields = { productCount: 0, customerCount: 0, recordCount: 0, dealPrice: 0, completedCustomerCount: 0, completedDealPrice: 0 };
const promotionData = { ...fixture, periodAnalysis: [
  { ...promoFields, period: 'week', publicationName: '零类' },
  { ...promoFields, period: 'week', publicationName: '零金额有任务', recordCount: 1 },
  { ...promoFields, period: 'week', publicationName: '负金额', dealPrice: -1 },
  { ...promoFields, period: 'week', publicationName: '微小金额', dealPrice: .000001 },
  { ...promoFields, period: 'week', publicationName: '缺失', dealPrice: null },
  { ...promoFields, period: 'week', publicationName: '父类' },
  { ...promoFields, period: 'week', publicationName: '父类', followStatus: '客服跟进' },
  { ...promoFields, period: 'week', publicationName: '父类', followStatus: '客服跟进', productName: '产品', recordCount: 1 },
  { ...promoFields, period: 'week', publicationName: null },
  { ...promoFields, period: 'month', publicationName: '月类', recordCount: 2 },
  { ...promoFields, period: 'month', publicationName: null, recordCount: 2 },
] };
for (const period of ['week', 'month', 'year']) {
  const child = render(Promotion.default).props.children(promotionData);
  const panel = render(child.type, child.props, [period]);
  const browser = all(panel).find(node => node.type === './BusinessPromotionBrowser');
  const header = all(panel).find(node => node.type === './SectionHeader');
  header.props.onExport();
  const displayed = [...browser.props.publications, { ...browser.props.total, key: 'total', label: '合计', isSummary: true }];
  const flattened = displayed.flatMap(row => [row, ...(row.children || []).flatMap(child => [child, ...(child.children || [])])]);
  assert.deepEqual(csvExports.at(-1)[2], flattened, 'promotion export matches complete visible hierarchy');
  assert(csvExports.at(-1)[0].endsWith(period));
  assert.equal(browser.props.period, period);
  if (period === 'week') assert.deepEqual(displayed.map(row => row.label), ['零金额有任务', '负金额', '微小金额', '缺失', '父类', '合计']);
  if (period === 'month') assert.deepEqual(displayed.map(row => row.label), ['月类', '合计']);
  if (period === 'year') assert.deepEqual(displayed.map(row => row.label), ['合计']);
}
const Handover = load('components/HandoverPanel.tsx');
assert(Number.isNaN(Handover.handoverStatusRows([{ adjustType: '本周新增', status: '待处理', count: null }])[0].count), 'missing source count not converted to zero');
const handoverData = { ...fixture, periodStats: { ...fixture.periodStats, month: [{ status: '已办结', count: 2, anomalyCount: 0 }, { status: '待处理', count: 0, anomalyCount: 0 }] } };
let content = render(Handover.default).props.children(handoverData);
tree = render(content.type, content.props, ['month']);
let periodTable = all(tree).find(node => node.type === './DashboardTable' && node.props.tableKey === 'handover/period/month');
all(tree).find(node => node.type === './SectionHeader').props.onExport();
assert.deepEqual(csvExports.at(-1)[2], periodTable.props.dataSource);
assert.equal(periodTable.props.dataSource.length, 1);
assert.equal(periodTable.props.columns[1].render(2, periodTable.props.dataSource[0]).props.filters.period, 'month');
assert.equal(all(tree).find(node => node.type === 'section').props.summary, '2 项');
const Bid = load('components/BidInfoPanel.tsx').default;
const bidData = { ...fixture, yearCount: 1, dimensionStats: { product: [
  { dimensionValue: '零类', weekCount: 0, weekAmount: 0, monthCount: 0, monthAmount: 0, yearCount: 0, yearAmount: 0 },
  { dimensionValue: '有记录', weekCount: 0, weekAmount: 0, monthCount: 1, monthAmount: 0, yearCount: 1, yearAmount: 0 },
] }, forecastRows: [{ sourceKey: 'lead:1', customerName: '客户', expectedDate: '2026-12-03', amount: 0 }, { sourceKey: 'lead:2', customerName: '客户', expectedDate: '2026-11-03', amount: -1 }] };
content = render(Bid).props.children(bidData);
tree = render(content.type, content.props, ['month', 'product']);
periodTable = all(tree).find(node => node.type === './DashboardTable' && node.props.tableKey === 'bid/forecast/month');
const bidTable = all(tree).find(node => node.type === './DashboardTable' && node.props.tableKey === 'bid/product');
const bidHeaders = all(tree).filter(node => node.type === './SectionHeader');
assert.equal(bidHeaders[1].props.title, '中标情况', 'Bid title occupies its own header row');
const bidSection = all(tree).find(node => node.type === 'section' && node.props.title === '中标情况');
const bidDimensions = React.Children.toArray(bidSection.props.children).find(node => node.props?.['aria-label'] === '中标情况维度切换');
assert(bidDimensions, 'Dimension switch is on a separate row beneath the header');
bidDimensions.props.onChange('phase'); assert.equal(updates[1], 'phase', 'Separate row preserves dimension switching');
const dashboardPage = render(load('index.tsx').default);
assert.equal(React.Children.toArray(dashboardPage.props.children)[0].type, './components/ModuleStatsCard', 'Module card starts the page without the workspace title or spacer');
bidHeaders[0].props.onExport(); assert.deepEqual(csvExports.at(-1)[2], periodTable.props.dataSource);
assert.equal(periodTable.props.dataSource.length, 1, 'zero-valued real forecast record is retained in its month');
bidHeaders[1].props.onExport(); assert.deepEqual(csvExports.at(-1)[2], bidTable.props.dataSource);
assert.deepEqual(bidTable.props.dataSource.map(row => row.dimensionValue), ['有记录', '合计']);
assert.equal(bidTable.props.columns[1].render(1, bidTable.props.dataSource[0]).props.filters.dimension, 'product');
const Analysis = load('components/BusinessLeadAnalysisTable.tsx');
tree = render(Analysis.default, { rows: [{ statusCategory: '意向沟通', count: 0, outputAmount: 0 }, { statusCategory: '关系建联', count: 1, outputAmount: 0 }, { statusCategory: '未分类', count: 0, outputAmount: null }] });
assert.deepEqual(all(tree).find(node => node.type === './DashboardTable').props.dataSource.map(row => row.statusCategory), ['关系建联', '未分类', '合计']);
assert.equal(Analysis.normalizeBusinessLeadAnalysisRows([]).length, 9, 'report normalization still retains all established categories');
const leadOutput = Analysis.normalizeBusinessLeadAnalysisRows([{ statusCategory: '意向沟通', count: 2, outputAmount: 3.5, expectedOutputAmount: 99 }]);
assert.equal(leadOutput.at(-1).outputAmount, 3.5, 'lead/report total uses output, ignoring legacy expected output');
assert(!('expectedOutputAmount' in leadOutput.at(-1)));
const Adjustment = load('components/MojiadiAdjustmentTable.tsx', { '../../Mojiadi/options': {
  MAINTAIN_TYPE_OPTIONS: ['新增数据', '历史数据修正', '删除数据'], ADJUST_CONTENT_OPTIONS: ['客户名称调整', '整条删除'],
} }).default;
const adjustmentStats = [{ maintainType: '新增数据', adjustContent: '客户名称调整', thisWeek: 0, biWeek: 0, thisMonth: 2, thisYear: 2 }];
const Mojiadi = load('components/MojiadiPanel.tsx');
const metricStats = [
  { maintainType: '新增数据', thisWeek: 2, thisMonth: 5, thisYear: 11 },
  { maintainType: '新增数据', thisWeek: '3', thisMonth: '7', thisYear: '13' },
  { maintainType: '历史数据修正', thisWeek: 7, thisMonth: 17, thisYear: 23 },
  { maintainType: '删除数据', thisWeek: 11, thisMonth: 19, thisYear: 29 },
];
const mojiadiCards = Mojiadi.mojiadiMetrics(metricStats);
assert.deepEqual(mojiadiCards.map(card => card.label), ['本周修改', '本月修改', '本年修改']);
assert.deepEqual(mojiadiCards.map(card => card.value), [23, 48, 76]);
assert.deepEqual(mojiadiCards.map(card => card.note), [
  '本周修改-新增 5 条\n本周修改-修改 7 条\n本周修改-删除 11 条',
  '本月修改-新增 12 条\n本月修改-修改 17 条\n本月修改-删除 19 条',
  '本年修改-新增 24 条\n本年修改-修改 23 条\n本年修改-删除 29 条',
]);
for (const card of mojiadiCards) {
  assert.equal(card.detail.metricKey, 'mojiadi_period');
  assert.deepEqual(card.detail.filters, { period: card.key }, 'Total includes all three maintenance types');
}
assert.deepEqual(Mojiadi.mojiadiMetrics([]).map(card => card.value), [0, 0, 0]);
assert(Mojiadi.mojiadiMetrics([]).every(card => card.note.split('\n').every(line => line.endsWith(' 0 条'))));
const missingMojiadiCards = Mojiadi.mojiadiMetrics([{ maintainType: '删除数据', thisWeek: null, thisMonth: 0, thisYear: 0 }]);
assert(Number.isNaN(missingMojiadiCards[0].value), 'Missing counts remain unknown');
assert(missingMojiadiCards[0].note.endsWith('本周修改-删除 — 条'));
assert.deepEqual(missingMojiadiCards.slice(1).map(card => card.value), [0, 0]);
const mojiadiRoot = render(Mojiadi.default);
const mojiadiContent = mojiadiRoot.props.children({ keyMetrics: {}, managerStats: [], adjustmentStats: metricStats });
tree = render(mojiadiContent.type, mojiadiContent.props);
assert.deepEqual(all(tree).find(node => node.type === 'metrics').props.metrics, mojiadiCards, 'Homepage uses the shared three-card definition');
for (const period of ['week', 'month']) {
  tree = render(Adjustment, { stats: adjustmentStats, activePeriod: period, maintainType: '新增数据', onDetail: () => {} });
  const table = all(tree).find(node => node.type === './DashboardTable');
  all(tree).find(node => node.type === './SectionHeader').props.onExport();
  assert.equal(table.props.dataSource.length, period === 'week' ? 1 : 2, 'zero visibility recomputed per view');
  assert.deepEqual(csvExports.at(-1)[2], table.props.dataSource);
  assert(table.props.tableKey.includes(period));
  assert(csvExports.at(-1)[0].includes(period === 'week' ? '本周' : '本月'));
}
for (const [moduleType, metricKey, groupBy] of [['handover', 'handover_period', 'status'], ['mojiadi', 'mojiadi_period', 'maintainType'],
  ['business_lead', 'business_lead_total', 'statusCategory'], ['business_lead', 'business_lead_week_changed', 'statusCategory'], ['bid_info', 'bid_forecast', 'promotionProduct'], ['bid_info', 'bid_outlook', 'outlookSource'], ['business_promotion', 'business_promotion_period', 'publicationName']]) {
  tree = render(Classification, { selection: { moduleType, metricKey, title: '分类', filters: query }, scope: '授权', onOpenDetail: detail => opened.push(detail) },
    [groupBy, '分类甲', { rows: [{ label: '分类甲', value: '分类甲', amount: 0, customerCount: 1, recordCount: 1 }], total: { amount: 0, customerCount: 1, recordCount: 1 } }, false, false, 0]);
  const table = all(tree).find(node => node.type === './ContractDataTable');
  assert.equal(table.props.rows.length, 1);
  table.props.columns.find(column => column.key === 'recordCount').render(1, table.props.rows[0]).props.onClick();
  assert.equal(opened.at(-1).filters.drillField, groupBy);
  assert.equal(opened.at(-1).filters.drillValue, '分类甲');
  assert.equal(opened.at(-1).filters.dashboardUserId, '4');
}
for (const promotionType of ['制度升级', '市场推广']) {
  tree = render(workspace.default, { moduleType: 'business_promotion', label: promotionType, promotionType, children: () => null }, [fixture, false, 0]);
  all(tree).find(node => node.type === 'provider').props.value({ moduleType: 'business_promotion', metricKey: 'business_promotion_period', filters: { period: 'month' } });
  assert.equal(opened.at(-1).filters.promotionType, promotionType);
  assert.equal(opened.at(-1).filters.dashboardKeyword, query.dashboardKeyword);
}
console.log('PASS: all module cards retained; shared query and promotion-specific scope, period/zero/missing hierarchy and matching exports');

const Changes = load('components/BusinessLeadChanges.tsx', { '../utils/contractWorkspace': { exportContractCsv: (...args) => csvExports.push(args) } });
const changed = { leadId: 1, actionId: 1, id: '1:1', leadNumber: 'L1', leadName: '线索', customerName: '客户100%',
  changeField: 'statusCategory', fieldLabel: '状态分类', beforeValue: '关系建联', afterValue: '方案交流', actor: 'staff', actionTime: '2026-12-03 12:34:56' };
const changeRows = [changed, { ...changed, id: '2:1', actionId: 2 }, { ...changed, id: '3:1', actionId: 3, leadId: 2 },
  { ...changed, id: '4:1', actionId: 4, actor: 'leader', actionTime: '2026-12-04 09:00:00', beforeValue: '方案交流', afterValue: '关系建联' },
  { ...changed, id: '4:2', actionId: 4, actor: 'leader', actionTime: '2026-12-04 09:00:00', changeField: 'amount', fieldLabel: '金额', beforeValue: null, afterValue: '0' }];
const changeSummary = Changes.summarizeLeadChanges(changeRows);
assert.equal(changeSummary.leadCount, 2);
assert.equal(changeSummary.actionCount, 4);
assert.equal(changeSummary.leads.length, 2, 'Exactly one row per lead, even when names and numbers match');
assert.deepEqual(changeSummary.leads[0].actors, ['staff', 'leader'], 'Show all distinct editors without dropping repeated edits');
const unloggedLead = { ...changed, leadId: 3, actionId: null, actor: null, changeField: null, actionTime: null, updateTime: '2026-12-03 10:00:00' };
const unloggedSummary = Changes.summarizeLeadChanges([unloggedLead]);
assert.equal(unloggedSummary.leadCount, 1, 'Card leads without collected changes must remain visible');
assert.equal(unloggedSummary.actionCount, 0, 'A missing log is not an invented action');
assert.equal(unloggedSummary.fieldCount, 0);
assert.deepEqual(unloggedSummary.leads[0].actors, []);
assert.equal(unloggedSummary.leads[0].actionTime, unloggedLead.updateTime);
assert.equal(changeSummary.leads[0].actionTime, '2026-12-04 09:00:00', 'Latest logged time does not depend on input order');
assert.equal(changeSummary.leads[0].rows.length, 4, 'Retain every field change, including reversions');
assert.deepEqual(Changes.summarizeLeadChanges([]).leads, []);
tree = render(Changes.default, { filters: query, scope: '范围', onClose() {} }, [changeRows, false, false, 0, null]);
const changeTables = all(tree).filter(node => node.type === './DashboardTable');
assert.equal(changeTables.length, 1, 'Remove the field-transition summary table');
assert.deepEqual(changeTables[0].props.columns.map(column => column.title), ['线索名称', '线索编号', '修改人', '修改时间']);
assert.deepEqual(changeTables[0].props.dataSource, changeSummary.leads);
const actorButtons = all(changeTables[0].props.columns[2].render(changeSummary.leads[0].actors, changeSummary.leads[0])).filter(node => node.type === 'button');
assert.equal(changeTables[0].props.columns[2].align, 'center');
const actorGroup = changeTables[0].props.columns[2].render(changeSummary.leads[0].actors, changeSummary.leads[0]);
assert.equal(actorGroup.props.style.justifyContent, 'center', 'All editor names are centered together');
assert.equal(actorGroup.props.style.flexWrap, 'wrap', 'Wrapped lines remain centered');
assert.equal(changeTables[0].props.columns[2].render([], unloggedSummary.leads[0]), '未采集修改人');
assert.deepEqual(actorButtons.map(node => node.props.children), ['staff', 'leader']);
assert(actorButtons.every(node => node.props.className === 'dashboard-drilldown'), 'Every editor is a blue drilldown button');
actorButtons[0].props.onClick();
assert.deepEqual(updates[4], { leadId: 1, actor: 'staff' });
all(tree).find(node => node.type === './SectionHeader').props.onExport();
assert.equal(csvExports.at(-1)[2].length, 2, 'Export also has one row per lead');
assert.equal(csvExports.at(-1)[1][2].get(csvExports.at(-1)[2][0]), 'staff、leader', 'Export includes all editors');
tree = render(Changes.default, { filters: query, scope: '范围', onClose() {} }, [changeRows, false, false, 0, updates[4]]);
let drawer = all(tree).find(node => node.type === 'Drawer');
assert(drawer.props.open);
let actionTables = all(drawer).filter(node => node.type === './DashboardTable');
assert.equal(actionTables.length, 2, 'Only this editor and this lead; repeated actions stay separate');
assert(actionTables.every(node => node.props.showHeader === false));
for (const table of actionTables) {
  assert.deepEqual(table.props.dataSource.map(row => row.label), ['修改字段', '修改前', '修改后'], 'Three horizontal comparison rows in order');
  assert.deepEqual(table.props.dataSource.map(row => table.props.columns[1].render(null, row).props.children), ['状态分类', '关系建联', '方案交流']);
}
tree = render(Changes.default, { filters: query, scope: '范围', onClose() {} }, [changeRows, false, false, 0, { leadId: 1, actor: 'leader' }]);
drawer = all(tree).find(node => node.type === 'Drawer');
actionTables = all(drawer).filter(node => node.type === './DashboardTable');
assert.equal(actionTables.length, 1, 'Fields from the same edit share one three-row table');
assert.deepEqual(actionTables[0].props.dataSource.map(row => actionTables[0].props.columns[1].render(null, row).props.children), ['状态分类', '方案交流', '关系建联']);
assert.deepEqual(actionTables[0].props.dataSource.map(row => actionTables[0].props.columns[2].render(null, row).props.children), ['金额', '（空）', '0'], 'Blank and zero stay distinct');
drawer.props.onClose();
assert.equal(updates[4], null, 'Closing clears the selected editor');
const manyEditors = Changes.summarizeLeadChanges(Array.from({ length: 30 }, (_, index) => ({ ...changed, actor: `editor${index}`, actionId: index + 1 })));
tree = render(Changes.default, { filters: query, scope: '范围', onClose() {} }, [manyEditors.leads[0].rows, false, false, 0, null]);
const editorsColumn = all(tree).find(node => node.type === './DashboardTable').props.columns[2];
assert.equal(all(editorsColumn.render(manyEditors.leads[0].actors, manyEditors.leads[0])).filter(node => node.type === 'button').length, 30, 'Never truncate editor names');
for (const state of [[[], true, false, 0, null], [[], false, true, 0, null]]) {
  tree = render(Changes.default, { filters: query, scope: '范围', onClose() {} }, state);
  assert(!all(tree).some(node => typeof node.props?.children === 'string' && node.props.children.includes('本周 0 条线索')), 'Loading/failure cannot claim a zero count');
}
const leadPanel = load('components/BusinessLeadPanel.tsx').default;
const leadContent = render(leadPanel).props.children({ ...fixture, dimensionStats: [] });
tree = render(leadContent.type, leadContent.props);
assert.equal(all(tree).find(node => node.type === './DashboardDrilldown' && node.props.value.startsWith('查看本周具体变化')).props.metricKey,
  'business_lead_activity', 'The separate natural-week entry retains its original action log');
const cardMetrics = all(tree).find(node => node.type === 'metrics').props.metrics;
tree = render(workspace.WorkspaceMetrics, { metrics: cardMetrics });
all(tree).find(node => node.type === 'provider').props.value(cardMetrics[2].detail);
const selectedCard = updates[0];
assert.equal(selectedCard.metricKey, 'business_lead_week_changed');
tree = render(workspace.WorkspaceMetrics, { metrics: cardMetrics }, [selectedCard]);
const changesPanel = all(tree).find(node => node.type === './BusinessLeadChanges');
assert(changesPanel, 'Clicking the actual activity card opens the four-column lead table directly');
assert(!all(tree).some(node => node.type === './DashboardClassification'), 'No old classification table or chart for this card');
assert.deepEqual(changesPanel.props.filters, { ...contextValue.filters, changeScope: 'week_changed' }, 'Use the same cohort as the activity card');
assert.equal(changesPanel.props.scope, contextValue.scope);
assert.equal(changesPanel.key, JSON.stringify([selectedCard, contextValue.filters]), 'Scope changes remount and clear old drilldowns');
assert.equal(all(tree).find(node => node.type === './DashboardMetricCards').props.selectedMetricKey, 'weekActivityCount');
changesPanel.props.onClose();
assert.equal(updates[0], null, 'Close collapses the selected card analysis');
tree = render(workspace.WorkspaceMetrics, { metrics: cardMetrics }, [cardMetrics[0].detail]);
assert(all(tree).some(node => node.type === './DashboardClassification'), 'Other cards retain their original behavior');
const section = render(workspace.DashboardSection, { title: '结项期间分析', dimension: '流程状态', caption: '本周', summary: '1 项', children: '' });
assert(all(section.props.items[0].label).some(node => node.type === 'small' && node.props.children.join('') === '按流程状态'), 'Collapsed section shows its concise dimension');

async function sharedQueries() {
  {
    const originalGet = api.get;
    let resolveOld, captured;
    api.get = (url, config) => { captured = { url, params: config.params }; return new Promise(resolve => { resolveOld = resolve; }); };
    const cardFilters = { ...query, changeScope: 'week_changed' };
    render(Changes.default, { filters: cardFilters, scope: '范围', onClose() {} }, [changeRows, false, false, 0, { leadId: 1, actor: 'staff' }]);
    const cleanup = effects[0]();
    assert.equal(captured.url, '/crm/dashboard/detail');
    assert.equal(captured.params.metricKey, 'business_lead_changes');
    assert.equal(captured.params.changeScope, 'week_changed', 'The activity card explicitly requests its own period and cohort');
    for (const [key, value] of Object.entries(query)) assert.equal(captured.params[key], value, 'Keep every shared scope filter');
    assert.equal(updates[4], null, 'New query clears the previous editor');
    cleanup();
    updates = {};
    resolveOld({ data: { rows: changeRows } });
    await new Promise(setImmediate);
    assert.deepEqual(updates, {}, 'A response after unmount cannot restore old scope data');
    api.get = originalGet;
  }
  const ContractClassification = load('components/ContractClassification.tsx', {
    '../utils/contractWorkspace': { contractRangeLabel: () => '当前期间' },
  }).default;
  for (const [Component, moduleType] of [[ContractClassification, 'contract'], [Classification, 'invoice']]) {
    const rows = [0, 91500, -23000, 638000.01, 65641.02, 1253541.03].map((amount, index) => ({ label: `分类${index}`, value: String(index), amount, customerCount: index + 1, recordCount: 1 }));
    const data = { rows, total: { amount: 12535410.3, customerCount: 18, recordCount: 6 } };
    const initial = moduleType === 'contract' ? ['responsible', data, false, false, 0, null] : ['responsible', null, data, false, false, 0];
    const tree = render(Component, { selection: { moduleType, metricKey: moduleType === 'contract' ? 'contract_category_period_forecast' : 'invoice_period_forecast', title: '本月', filters: query }, scope: '范围', onOpenDetail: detail => opened.push(detail) }, initial);
    const table = all(tree).find(node => node.type === './ContractDataTable');
    for (const [key, width] of [['amount', '12ch'], ['customerCount', '2ch']]) {
      const column = table.props.columns.find(column => column.key === key);
      for (const row of table.props.rows) {
        const cell = column.render(row[key], row);
        assert.equal(cell.props.style.width, width, 'A column shares one centered number width, including its longest total');
        assert(cell.props.className.includes('dashboard-aligned-number'));
        assert.equal(cell.props.children, Number(row[key]).toLocaleString('zh-CN', { maximumFractionDigits: 2 }), 'Keep zero, signs, separators and variable decimal places');
      }
      column.render(rows[1][key], rows[1]).props.onClick();
      assert.equal(opened.at(-1).filters.drillValue, '1', 'Number alignment preserves drilldown');
    }
    if (moduleType === 'invoice') assert.equal(table.props.columns.find(column => column.key === 'amount').render(null, rows[0]), '—');
  }
  const numberStyle = read('styles/dashboard.css').match(/\.dashboard-aligned-number\s*\{([^}]+)\}/)[1];
  for (const rule of ['display: inline-block', 'text-align: left', 'font-variant-numeric: tabular-nums', 'white-space: nowrap']) assert(numberStyle.includes(rule));
  for (const [Component, moduleType, endpoint, dataIndex] of [[ContractClassification, 'contract', 'contractClassification', 1], [Classification, 'invoice', 'classification', 2]]) {
    const originalGet = api.get, requests = [];
    api.get = async (url, config) => {
      requests.push({ url, params: config.params });
      return { data: { rows: [{ value: requests.length }], total: {} } };
    };
    const props = { selection: { moduleType, metricKey: `${moduleType}_completed`, title: '已完成', filters: query }, scope: '授权范围' };
    for (let version = 1; version <= 3; version++) {
      render(Component, props);
      const cleanup = effects[0]();
      if (version === 2) cleanup(); // Collapse while the preceding request is still pending.
      await new Promise(setImmediate);
      assert.equal(updates[dataIndex]?.rows[0].value, version === 2 ? undefined : version, 'Reopening reads fresh data; a response after collapse is discarded');
      assert.equal(requests.at(-1).url, `/crm/dashboard/${endpoint}`);
      assert.equal(requests.at(-1).params.dashboardUserId, query.dashboardUserId);
      cleanup();
    }
    assert.equal(requests.length, 3, 'Each expansion issues a new classification request');
    api.get = originalGet;
  }
  const Query = load('components/DashboardQuery.tsx');
  const timeLabels = load('../../utils/timeLabels.ts');
  const sourceUpload = { id: 1, status: '共享快照', updateTime: '2026-12-31 15:30:00' };
  const undated = { __sheet: 'kaipiao', __year: 2026, 开票大类: '标准维护', 开票金额: 100, 开票性质: '本周开票' };
  const analysis = load('../TaskSummary/completedAnalysisData.ts', {
    '../../utils/timeLabels': timeLabels,
    '../../api/completed': { getUploadList: async () => ({ data: [sourceUpload] }),
      getSheetData: async () => ({ data: [{ dataJson: JSON.stringify(undated), params: { businessYear: 2026 } }] }) },
  });
  const cashSection = analysis.BOSS_SECTIONS.find(section => section.sheet === 'kaipiao');
  const beforeNewYear = analysis.buildBossRows(cashSection, [undated], [], '', '', new Date(2026, 11, 31));
  const afterNewYear = analysis.buildBossRows(cashSection, [undated], [], '', '', new Date(2027, 0, 1));
  assert.equal(beforeNewYear.find(row => row.isSummary).thisYear, 100, 'Current undated amount keeps its original total');
  assert.equal(afterNewYear.find(row => row.isSummary).thisYear, 0, 'Old undated amount cannot drift into the next year');
  assert.equal(afterNewYear.find(row => row.isSummary).thisWeek, 0, 'Old weekly nature cannot drift into the next year');
  assert.equal(analysis.filterCompletedDrillRows(cashSection, [undated], '标准维护', 'thisYear', '', '', new Date(2027, 0, 1)).length, 0);
  assert.equal((await analysis.getCompletedHistoryUpload(new Date(2027, 0, 1))).id, 1, 'Last-year source remains available before the first new-year upload');
  assert.equal((await analysis.loadTaggedRows(1, ['kaipiao']))[0].__year, 2026);
  assert(!analysis.getCompletedDetailColumns([undated], 'kaipiao').some(column => column.key === '__year'), 'Internal year metadata is not a business/export column');
  const chinaYear = Number(new Intl.DateTimeFormat('en', { timeZone: 'Asia/Shanghai', year: 'numeric' }).format(new Date()));
  let yearProvider = render(Query.DashboardQueryProvider, { moduleType: 'invoice', children: null });
  let yearSelect = all(yearProvider.props.children.props.value).find(node => node.type === 'SemiFilterItem' && node.props.label === '年度').props.children;
  assert.equal(yearSelect.props.value, String(chinaYear), 'New query defaults to the current Shanghai year');
  assert(yearSelect.props.optionList.some(option => option.value === String(chinaYear + 1)), 'Next-year plans can be selected');
  const yearFilters = { ...query, dashboardYear: '2025' };
  yearProvider = render(Query.DashboardQueryProvider, { moduleType: 'invoice', children: null }, ['', { filters: query, labels: {} }, yearFilters]);
  all(yearProvider.props.children.props.value).find(node => node.type === 'Button' && node.props.children === '保存查询').props.onClick();
  assert.equal(Query.readDashboardQuery('crm_dashboard_query:3').filters.dashboardYear, '2025');
  yearProvider = render(Query.DashboardQueryProvider, { moduleType: 'payment', children: null });
  assert.equal(yearProvider.props.value.filters.dashboardYear, '2025', 'Annual query survives module switches');
  yearProvider = render(Query.DashboardQueryProvider, { moduleType: 'invoice', children: null }, ['', { filters: yearFilters, labels: {} }, { ...query, dashboardYear: String(chinaYear) }]);
  all(yearProvider.props.children.props.value).find(node => node.type === 'Button' && node.props.children === '保存查询').props.onClick();
  assert.equal(Query.readDashboardQuery('crm_dashboard_query:3').filters.dashboardYear, undefined, 'Selecting current year restores automatic rollover');
  saved.clear();
  const snapshot = { filters: query, labels: { department: '部门', person: '人员4' } };
  const options = { moduleType: 'invoice', people: [{ userId: 4, nickName: '人员4' }], departments: [{ value: 300, label: '部门', userIds: [4] }] };
  for (const moduleType of ['contract', 'invoice']) for (const userIds of [undefined, null, 4, '[4]', {}, [], [4]]) {
    const draft = { dashboardYear: '2025', dashboardKeyword: '客户', dashboardUserId: '4' };
    const departmentOptions = { ...options, moduleType, departments: [{ value: 304, label: '客服二部二组', userIds }] };
    const searchTree = state => all(render(Query.DashboardQueryProvider, { moduleType, children: null }, ['', { filters: {}, labels: {} }, state, departmentOptions]).props.children.props.value);
    const control = (nodes, label) => nodes.find(node => node.type === 'SemiFilterItem' && node.props.label === label).props.children;
    control(searchTree(draft), '部门').props.onChange('304');
    const selectedDraft = updates[2];
    assert.equal(selectedDraft.dashboardDeptId, '304', 'Department selection survives incomplete member metadata');
    assert.equal(selectedDraft.dashboardUserId, Array.isArray(userIds) && userIds.includes(4) ? '4' : '', 'Unknown members cannot retain a person from another department');
    assert.equal(selectedDraft.dashboardYear, '2025');
    assert.equal(selectedDraft.dashboardKeyword, '客户');
    let nodes = searchTree(selectedDraft);
    assert.equal(control(nodes, '人员').props.optionList.length, Array.isArray(userIds) && userIds.includes(4) ? 1 : 0, 'Unknown members never expand the people list');
    control(nodes, '年度').props.onChange('2027');
    assert.equal(updates[2].dashboardYear, '2027', 'Other controls remain usable');
    nodes.find(node => node.type === 'Button' && node.props.children === '保存查询').props.onClick();
    assert.equal(updates[1].filters.dashboardDeptId, '304', 'The selected department still reaches the shared query');
    control(nodes, '部门').props.onChange(undefined);
    nodes = searchTree(updates[2]);
    assert.equal(control(nodes, '人员').props.optionList.length, 1, 'Clearing the department restores authorized people');
    nodes.find(node => node.type === 'Button' && node.props.children === '重置').props.onClick();
    assert.deepEqual(updates[1].filters, {});
  }
  let provider = render(Query.DashboardQueryProvider, { moduleType: 'invoice', children: null }, ['', snapshot, query, options, false, 0]);
  all(provider.props.children.props.value).find(node => node.type === 'Button' && node.props.children === '保存查询').props.onClick();
  assert.deepEqual(JSON.parse(saved.get('crm_dashboard_query:3')).filters, query);
  for (const moduleType of ['contract', 'invoice', 'payment', 'issue', 'patch', 'service', 'handover', 'mojiadi', 'business_lead', 'bid_info', 'business_promotion']) {
    provider = render(Query.DashboardQueryProvider, { moduleType, children: null });
    assert.deepEqual(provider.props.value.filters, query, `${moduleType}: applied query survives tab switches and remounting`);
    assert.equal(all(provider).find(node => node.type === 'time-provider').props.value.moduleType, moduleType, 'Hover hints use the active module time rules');
    assert(provider.props.value.ready);
    const queryEffect = effects[0]; queryEffect(); await new Promise(setImmediate);
    assert.equal(updates[3].moduleType, moduleType, 'Current module options load without replacing shared filters');
    assert.equal(updates[1], undefined, 'New module options never clear a selection that is unauthorized in that module');
    contextValue = provider.props.value;
    calls.length = 0;
    if (moduleType === 'contract') render(load('components/ContractPanel.tsx').default);
    else render(workspace.default, { moduleType, label: moduleType, children: () => null });
    effects.forEach(effect => effect()); await new Promise(setImmediate);
    const overview = calls.find(call => /Overview$|\/overview$/.test(call.url));
    assert(overview, `${moduleType}: overview requested`);
    for (const [key, value] of Object.entries(query)) assert.equal(overview.params[key], value, `${moduleType}: shared criterion ${key} reaches backend`);
  }
  contextValue = { filters: query, scope: '范围', ready: false };
  calls.length = 0;
  render(workspace.default, { moduleType: 'invoice', label: '开票', children: () => null });
  effects.forEach(effect => effect()); await new Promise(setImmediate);
  assert.equal(calls.length, 0, 'Wait for account/saved query before loading statistics');
  accountId = 9;
  provider = render(Query.DashboardQueryProvider, { moduleType: 'invoice', children: null });
  assert.deepEqual(provider.props.value.filters, {}, 'Saved filters are isolated by account');
  accountId = 3;
  provider = render(Query.DashboardQueryProvider, { moduleType: 'invoice', children: null });
  all(provider.props.children.props.value).find(node => node.type === 'Button' && node.props.children === '重置').props.onClick();
  assert.deepEqual(Query.readDashboardQuery('crm_dashboard_query:3').filters, {}, 'Explicit reset clears the common query');
  saved.set('crm_dashboard_query:3', '{bad JSON');
  provider = render(Query.DashboardQueryProvider, { moduleType: 'invoice', children: null });
  assert.equal(provider.props.value.ready, false, 'Unreadable saved query cannot silently load unfiltered statistics');
  saved.clear();
  console.log('PASS: directional lead changes/actors/deduplication/details/export, concise dimensions, shared filters across every dashboard, remount/account isolation and explicit reset');
}
sharedQueries().catch(error => { console.error(error); process.exitCode = 1; });
