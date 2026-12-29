// Actual component callbacks; no browser, application build or business data writes.
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const req = require('node:module').createRequire(path.resolve(__dirname, '../frontend/package.json'));
const React = req('react');
const root = path.resolve(__dirname, '..');
let state, cursor, effects, calls = [], rejectSave = false, saveGate;
let filters = { dashboardUserId: '2' }, period = 'all', loadConfig;
const persisted = new Map();
const hooks = { ...React, useState(initial) {
  const index = cursor++;
  if (!(index in state)) state[index] = typeof initial === 'function' ? initial() : initial;
  const scope = state;
  return [scope[index], value => { scope[index] = typeof value === 'function' ? value(scope[index]) : value; }];
}, useId() { return hooks.useState(() => `pivot-${cursor}`)[0]; }, useRef(initial) { return hooks.useState(() => ({ current: initial }))[0]; }, useEffect(fn, deps) {
  const index = cursor++, previous = state[index];
  if (!previous || deps.some((dep, i) => dep !== previous.deps[i])) {
    previous?.cleanup?.();
    state[index] = { deps };
    const scope = state;
    effects.push(() => { scope[index].cleanup = fn(); });
  }
}, useMemo: fn => fn(), useCallback: fn => fn };
const types = { exports: {} };
const compile = file => req('esbuild').transformSync(fs.readFileSync(path.join(root, file), 'utf8'), { loader: file.endsWith('tsx') ? 'tsx' : 'ts', format: 'cjs', jsx: 'automatic' }).code;
new Function('module', 'exports', compile('frontend/src/components/PivotTable/types.ts'))(types, types.exports);
const formats = { exports: {} };
new Function('module', 'exports', compile('frontend/src/components/PivotTable/formatValue.ts'))(formats, formats.exports);
const engine = { exports: {} };
new Function('require', 'module', 'exports', compile('frontend/src/components/PivotTable/pivotEngine.ts'))(name =>
  name === './types' ? types.exports : formats.exports, engine, engine.exports);
const dates = { exports: {} };
new Function('require', 'module', 'exports', compile('frontend/src/utils/businessDates.ts'))(req, dates, dates.exports);
const api = {
  researchPivotConfig: async id => { calls.push(['config', id]); return loadConfig ? await loadConfig : { data: { configJson: persisted.get(id) || '' } }; },
  researchPivotData: async (id, scope) => { calls.push(['data', id, scope]); return { data: { data: [{ serviceManager: '本人', f3: '反馈', recordCount: 1 }], fields: [{ field: 'f3', title: '反馈', type: 'string' }] } }; },
  saveResearchPivotConfig: async (id, json) => { calls.push(['save', id, json]); if (saveGate) await saveGate; if (rejectSave) throw Error('save failed'); persisted.set(id, json); },
};
const loaded = { exports: {} };
new Function('require', 'module', 'exports', compile('frontend/src/pages/Dashboard/components/MarketResearchPivot.tsx'))(name => {
  if (name === 'react') return hooks;
  if (name === 'react/jsx-runtime') return req(name);
  if (name === '@douyinfe/semi-ui') return { Button: 'Button', Spin: 'Spin' };
  if (name.endsWith('/PivotTable/types')) return types.exports;
  if (name.endsWith('/PivotTable')) return { __esModule: true, default: 'PivotTable' };
  if (name.endsWith('/marketResearch')) return api;
  if (name === './DashboardQuery') return { useDashboardQuery: () => ({ filters, ready: true }) };
  throw Error(name);
}, loaded, loaded.exports);
const nodes = tree => React.Children.toArray(tree).flatMap(node => React.isValidElement(node) ? [node, ...nodes(node.props.children)] : []);
const render = () => { cursor = 0; effects = []; const tree = loaded.exports.default({ taskId: 8, period }); effects.forEach(fn => fn()); return nodes(tree); };
const reset = () => { state?.forEach(value => value?.cleanup?.()); state = []; };
const tick = () => new Promise(resolve => setImmediate(resolve));
const pivot = () => render().find(node => node.type === 'PivotTable');
const button = () => render().find(node => node.type === 'Button');
function checkPivotControls() {
  const result = { columns: [{ key: 'focus' }], dataSource: [], chartData: [{ name: '是', amount: 3 }, { name: '否', amount: 17 }] };
  const load = name => {
    const module = { exports: {} };
    new Function('require', 'module', 'exports', compile(`frontend/src/components/PivotTable/${name}`))(name => {
      if (name === 'react') return hooks;
      if (name === 'react/jsx-runtime') return req(name);
      if (name === './types') return types.exports;
      if (name === './formatValue') return formats.exports;
      if (name === './pivotEngine') return { computePivot: () => result, getPivotDetails: engine.exports.getPivotDetails };
      if (name.endsWith('/businessDates')) return dates.exports;
      if (name === 'antd') return { Drawer: 'Drawer' };
      if (name === '@douyinfe/semi-ui' || name === '@douyinfe/semi-icons' || name === 'recharts')
        return new Proxy({}, { get: (_target, key) => String(key) });
      return { __esModule: true, default: name.replace('./', '') };
    }, module, module.exports);
    return module.exports.default;
  };
  reset();
  const Pivot = load('index.tsx');
  const field = { field: 'focus', title: '状态', type: 'string' };
  const props = { data: [], fields: [field], initialConfig: { ...types.exports.EMPTY_CONFIG, rows: [field], chartType: 'bar' } };
  let changed;
  const renderPivot = () => { cursor = 0; effects = []; return nodes(Pivot({ ...props, onConfigChange: config => { changed = config; } })); };
  let controls = renderPivot();
  assert.deepEqual(controls.filter(node => node.type === 'DropZone').map(node => node.props.zone), ['rows', 'cols', 'values']);
  assert.deepEqual(controls.filter(node => node.type === 'DropZone').map(node => node.props.title), ['行分组', '列分组', '统计指标']);
  const sidebar = controls.find(node => node.type === 'aside');
  assert.equal(sidebar.props.hidden, false);
  assert.deepEqual(nodes(sidebar.props.children).filter(node => ['FieldPanel', 'SlicerBar', 'DropZone'].includes(node.type)).map(node => node.type), ['FieldPanel', 'SlicerBar', 'DropZone', 'DropZone', 'DropZone']);
  const toggle = () => controls.find(node => node.type === 'Button' && node.props['aria-controls'] === sidebar.props.id);
  assert.equal(toggle().props['aria-expanded'], true);
  toggle().props.onClick(); controls = renderPivot();
  assert.equal(controls.find(node => node.type === 'aside').props.hidden, true);
  assert.equal(toggle().props['aria-expanded'], false);
  assert.equal(changed, undefined, 'Collapsing does not save or change business config');
  assert(controls.some(node => node.type === 'PivotGrid'), 'Results remain mounted when configuration is collapsed');
  toggle().props.onClick(); controls = renderPivot();
  assert.deepEqual(controls.find(node => node.type === 'DropZone').props.items, props.initialConfig.rows, 'Expanding preserves the configured fields');
  assert(!controls.some(node => node.type === 'FilterControls'));
  controls.find(node => node.type === 'ViewSwitcher').props.onChange('chart');
  assert.equal(changed.chartType, 'pie', 'Entering chart view defaults to pie');
  controls = renderPivot();
  assert.equal(controls.filter(node => node.type === 'PivotChart').length, 1);
  assert.equal(controls.filter(node => node.type === 'PivotGrid').length, 0);
  const caption = (config, fields = props.fields) => {
    reset(); cursor = 0; effects = [];
    return nodes(Pivot({ ...props, fields, initialConfig: config }));
  };
  const captionText = controls => controls.find(node => node.props.className === 'pivot-metric-caption')?.props.children.join('');
  const metric = { field: 'focus', title: '客户经理', agg: 'count' };
  let captionNodes = caption({ ...props.initialConfig, values: [metric] });
  assert.equal(captionText(captionNodes), '记录数（条）');
  assert.equal(captionNodes.find(node => node.props.className === 'pivot-metric-caption').props.tabIndex, 0);
  assert.match(captionNodes.find(node => node.type === 'Tooltip').props.content, /统计字段：客户经理；聚合方式：计数；显示方式：原值/);
  assert.equal(captionText(caption({ ...props.initialConfig, values: [] })), '记录数（条）');
  assert.equal(captionText(caption({ ...props.initialConfig, values: [{ ...metric, alias: '反馈条数' }] })), '反馈条数 · 计数（条）');
  assert.equal(captionText(caption({ ...props.initialConfig, values: [{ ...metric, showAs: 'pctOfCol' }] })), '记录数 · 占列百分比（%）');
  assert.equal(captionText(caption({ ...props.initialConfig, values: [{ ...metric, format: { kind: 'percent', decimals: 1 } }] })), '记录数（%）');
  assert.equal(captionText(caption({ ...props.initialConfig, values: [{ ...metric, title: '金额', agg: 'sum', format: { kind: 'currency', symbol: '¥', decimals: 2 } }] })), '金额 · 求和（¥）');
  assert.equal(captionText(caption({ ...props.initialConfig, values: [{ ...metric, agg: 'countDistinct' }] })), '客户经理 · 不重复计数');
  assert.equal(captionText(caption({ ...props.initialConfig, values: [metric, { ...metric, field: 'other' }] })), '记录数（条）', 'Unavailable fields are normalized before caption selection');
  assert.equal(captionText(caption({ ...props.initialConfig, values: [metric, { field: 'amount', title: '金额', agg: 'sum' }] },
    [field, { field: 'amount', title: '金额', type: 'number' }])), undefined, 'Multiple metrics rely on their individual column headings');
  const ViewSwitcher = load('ViewSwitcher.tsx');
  assert.deepEqual(nodes(ViewSwitcher({ value: 'table', onChange() {} })).filter(node => node.type === 'Radio').map(node => node.props.value), ['table', 'chart']);
  const Chart = load('PivotChart.tsx');
  const chartConfig = types.exports.normalizeConfig({ rows: [field], values: [{ field: 'amount', title: '调研记录数', agg: 'sum' }] });
  const chartRows = [{ focus: '是', amount: 3 }, { focus: '否', amount: 17 }];
  const chartProps = { config: chartConfig, chartType: 'pie', isSingleRowDim: true, onChartTypeChange: value => { changed = value; } };
  const renderChart = (rows = chartRows, override = {}) => {
    cursor = 0;
    const config = override.config || chartConfig;
    return nodes(Chart({ ...chartProps, ...override, result: engine.exports.computePivot(rows, config) }));
  };
  const textOf = children => React.Children.toArray(children).map(child => React.isValidElement(child) ? textOf(child.props.children) : String(child)).join('');
  for (const [single, rows, config, expected] of [
    [true, chartRows, chartConfig, 'pie'], [false, chartRows, chartConfig, 'bar'],
    [true, chartRows.map(row => ({ ...row, manager: row.focus })), { ...chartConfig, cols: [{ field: 'manager', title: '客户经理' }] }, 'bar'],
    [true, [{ focus: '负数', amount: -1 }], chartConfig, 'bar'],
    [true, [{ focus: '零', amount: 0 }], chartConfig, 'bar'],
    [true, Array.from({ length: 11 }, (_, i) => ({ focus: String(i), amount: i + 1 })), chartConfig, 'bar'],
  ]) {
    reset();
    const chart = renderChart(rows, { config, isSingleRowDim: single });
    const select = chart.find(node => node.props['aria-label'] === '图表类型');
    assert.equal(select.props.value, expected);
    assert.deepEqual(select.props.optionList.map(option => option.value), ['pie', 'bar', 'line', 'stackedBar', 'area']);
    assert(chart.some(node => node.type === (expected === 'pie' ? 'PieChart' : 'BarChart')));
    for (const bar of chart.filter(node => node.type === 'Bar')) assert.equal(bar.props.maxBarSize, 56);
    select.props.onChange('line'); assert.equal(changed, 'line');
  }
  reset();
  let chart = renderChart();
  const legend = chart.find(node => node.props['aria-label'] === '分类数值与占比');
  assert.match(textOf(legend.props.children), /否17.0085.0%是3.0015.0%/);
  assert.match(textOf(chart.find(node => node.props.className === 'pivot-chart-heading').props.children), /调研记录数（求和）.*状态/);
  const pieTooltip = chart.find(node => node.type === 'Tooltip' && typeof node.props.content === 'function').props.content;
  assert.match(textOf(pieTooltip({ active: true, payload: [{ name: '是', value: 3 }] })), /状态：是.*3.00 · 15.0%/);
  const longName = '一个超过十二个汉字的完整机构名称用于验证全文';
  chart = renderChart([{ focus: longName, amount: -3 }]);
  assert.equal(chart.find(node => node.type === 'BarChart').props.layout, 'vertical');
  const axis = chart.find(node => node.type === 'YAxis');
  const tick = nodes(axis.props.tick({ x: 1, y: 1, payload: { value: longName } }));
  assert.equal(tick.find(node => node.type === 'title').props.children, longName);
  const label = chart.find(node => node.type === 'LabelList');
  assert.equal(label.props.formatter(-3), '-3.00');
  for (const [value, expected, extra] of [
    [0.25, '25.00%', { showAs: 'pctOfTotal' }],
    [0.25, '25.0%', { format: { kind: 'percent', decimals: 1 } }],
    [1234.5, '¥1,234.50', { format: { kind: 'currency', symbol: '¥', decimals: 2 } }],
    [3, '3', { agg: 'count' }],
  ]) {
    const config = { ...chartConfig, values: [{ ...chartConfig.values[0], ...extra }] };
    chart = renderChart(chartRows, { config, chartType: 'bar' });
    assert.equal(chart.find(node => node.type === 'LabelList').props.formatter(value), expected);
    assert.equal(chart.find(node => node.type === 'XAxis').props.tickFormatter(value), expected);
  }
  const multipleConfig = { ...chartConfig, values: [chartConfig.values[0], { field: 'money', title: '金额', agg: 'sum', format: { kind: 'currency', symbol: '¥', decimals: 2 } }] };
  const multipleRows = chartRows.map(row => ({ ...row, money: row.amount * 100 }));
  reset(); chart = renderChart(multipleRows, { config: multipleConfig, chartType: 'bar' });
  assert.deepEqual(chart.filter(node => node.type === 'Bar').map(node => node.props.dataKey), ['调研记录数']);
  chart.find(node => node.props['aria-label'] === '图表统计指标').props.onChange('money');
  chart = renderChart(multipleRows, { config: multipleConfig, chartType: 'bar' });
  assert.deepEqual(chart.filter(node => node.type === 'Bar').map(node => node.props.dataKey), ['金额'], 'Different metrics do not share an ambiguous numeric axis');
  assert.equal(chart.find(node => node.type === 'LabelList').props.formatter(300), '¥300.00');
  chart = renderChart(chartRows, { chartType: 'bar' });
  assert.deepEqual(chart.filter(node => node.type === 'Bar').map(node => node.props.dataKey), ['调研记录数'], 'Removing a selected metric falls back to an available metric');
  reset();
  const manyRows = Array.from({ length: 51 }, (_, i) => ({ focus: `分类${i}`, amount: i }));
  const beforeChart = JSON.stringify(manyRows);
  chart = renderChart(manyRows, { chartType: 'bar' });
  const barData = chart.find(node => node.type === 'BarChart').props.data;
  assert.equal(barData.length, 50); assert.equal(barData[0]['调研记录数'], 50); assert.equal(barData.at(-1)['调研记录数'], 1);
  assert.match(textOf(chart.find(node => node.props.className === 'pivot-chart-note').props.children), /51.*前 50.*完整结果/);
  assert.equal(JSON.stringify(manyRows), beforeChart, 'Chart truncation never mutates pivot source records');
  for (const type of ['line', 'area', 'stackedBar']) {
    chart = renderChart(chartRows, { chartType: type });
    assert(chart.some(node => node.type === ({ line: 'LineChart', area: 'AreaChart', stackedBar: 'BarChart' })[type]));
  }
  console.log('PASS: readable chart headings, full labels, pie values/percentages, zero/negative/many-category fallback, unit formatting, metric isolation, Top 50 and chart switching.');
  reset(); cursor = 0;
  const Slicers = load('SlicerBar.tsx');
  const duplicate = [{ field: 'focus', title: '状态', multiple: true, selected: ['是'] }, { field: 'focus', title: '状态', multiple: true, selected: ['否'] }];
  const slicers = nodes(Slicers({ slicers: duplicate, data: [], onDropField() {}, onChange: next => { changed = next; } })).filter(node => node.type?.name === 'SlicerItem');
  slicers[0].props.onChange(['其他']);
  assert.deepEqual(changed[1].selected, ['否'], 'Migrated same-field criteria remain independently editable');
  slicers[1].props.onRemove(); assert.deepEqual(changed, [duplicate[0]]);
  reset(); cursor = 0;
  const FieldPanel = load('FieldPanel.tsx');
  const fields = [field, { field: 'amount', title: '金额', type: 'number' }, { field: 'date', title: '日期', type: 'date' }];
  const fieldNodes = nodes(FieldPanel({ fields, usedFields: new Set(['focus']) }));
  const tags = fieldNodes.filter(node => node.type === 'Tag');
  assert.deepEqual(tags.map(node => node.props.color), ['light-blue', 'grey', 'grey']);
  assert.deepEqual(tags.map(node => node.props.prefixIcon.type), ['IconText', 'IconHash', 'IconCalendar']);
  assert.equal(fieldNodes.filter(node => node.type === 'IconTick').length, 1);
  let dragged;
  fieldNodes.find(node => node.props.draggable).props.onDragStart({ dataTransfer: { setData: (_type, value) => { dragged = JSON.parse(value); } } });
  assert.deepEqual(dragged, { ...field, from: 'available' });
  reset();
  const DropZone = load('DropZone.tsx');
  const value = { ...fields[1], agg: 'sum' };
  const dropProps = { title: '统计指标', zone: 'values', items: [value], showAgg: true, onRemove: key => { changed = key; },
    onAggChange: (key, agg) => { changed = [key, agg]; }, onValueSettingChange: next => { changed = next; }, onDrop: (field, from) => { changed = [field, from]; } };
  const renderDrop = () => { cursor = 0; return nodes(DropZone(dropProps)); };
  let drop = renderDrop();
  const agg = drop.find(node => node.type === 'Select');
  assert.deepEqual(agg.props.optionList.map(option => option.value), Object.keys(types.exports.AGG_LABELS));
  agg.props.onChange('countDistinct'); assert.deepEqual(changed, ['amount', 'countDistinct']);
  drop.find(node => node.props['aria-label'] === '设置金额').props.onClick({ stopPropagation() {} });
  drop = renderDrop();
  const modal = drop.find(node => node.type === 'ValueFieldSettingModal');
  assert.equal(modal.props.visible, true); assert.deepEqual(modal.props.value, value);
  const updated = { ...value, alias: '金额合计' };
  modal.props.onOk(updated); assert.deepEqual(changed, updated);
  drop.find(node => node.props['aria-label'] === '移除金额').props.onClick({ stopPropagation() {} }); assert.equal(changed, 'amount');
  drop[0].props.onDrop({ preventDefault() {}, dataTransfer: { getData: () => JSON.stringify(dragged) } });
  assert.deepEqual(changed, [field, 'available']);
  reset();
  const Grid = load('PivotGrid.tsx');
  const columns = [{ key: 'focus', width: 130 }, { key: 'amount', width: 140, align: 'right', className: 'pivot-number-cell' }];
  const gridResult = { ...result, columns, dataSource: [{ key: 'a', children: [{ key: 'b' }] }, { key: 'total', _isGrandTotal: true }] };
  const renderGrid = () => { cursor = 0; return nodes(Grid({ result: gridResult })); };
  let grid = renderGrid(), table = grid.find(node => node.type === 'Table');
  assert.equal(table.props.columns, columns); assert.equal(table.props.dataSource, gridResult.dataSource);
  assert.equal(table.props.scroll.x, 270, 'Few columns do not force a 760px horizontal overflow');
  assert.equal(table.props.bordered, true, 'Pivot results use the reference table grid borders');
  grid.find(node => node.type === 'a').props.onClick();
  assert.deepEqual(renderGrid().find(node => node.type === 'Table').props.expandedRowKeys, ['a']);
  assert.equal(table.props.onRow(gridResult.dataSource[1]).style.fontWeight, 600);
  gridResult.columns = [{ key: 'group', children: Array.from({ length: 10 }, (_, i) => ({ key: String(i), width: 115 })) }];
  assert.equal(renderGrid().find(node => node.type === 'Table').props.scroll.x, 1150, 'Grouped wide results retain full horizontal scrolling');
  reset(); cursor = 0;
  const numberColumn = { key: 'amount', dataIndex: 'amount', title: '金额', metric: { field: 'amount', title: '金额', agg: 'sum' }, render: (_value, record) => String(record.amount) };
  const originalColumns = [{ key: 'group', children: [numberColumn] }];
  let clicked;
  table = nodes(Grid({ result: { ...gridResult, columns: originalColumns }, onDrilldown: (record, column) => { clicked = [record, column]; } })).find(node => node.type === 'Table');
  const raw = { _rowPath: ['是'], amount: 0 };
  const cell = table.props.columns[0].children[0].render(0, raw, 0);
  assert.equal(cell.type, 'button'); assert.equal(cell.props.children, '0');
  let stopped = false;
  cell.props.onClick({ stopPropagation() { stopped = true; } });
  assert(stopped); assert.deepEqual(clicked, [raw, numberColumn]);
  assert.equal(originalColumns[0].children[0].render(null, raw), '0', 'Drilldown does not replace the engine renderer');
  reset();
  const drillProps = { ...props, fields: [field, { field: 'amount', title: '金额', type: 'number' }],
    data: [{ focus: '是', amount: 5, hidden: '不提供给明细列' }, { focus: '是', amount: -5 }, { focus: '否', amount: 20 }],
    initialConfig: { ...types.exports.EMPTY_CONFIG, rows: [field], values: [numberColumn.metric] } };
  const renderDrill = () => { cursor = 0; effects = []; return nodes(Pivot(drillProps)); };
  let drillControls = renderDrill();
  drillControls.find(node => node.type === 'PivotGrid').props.onDrilldown(raw, numberColumn);
  drillControls = renderDrill();
  let drawer = drillControls.find(node => node.type === 'PivotDetailDrawer');
  assert(drawer); assert.equal(drawer.props.detail.rows.length, 2); assert.equal(drawer.props.detail.value, '0');
  assert.equal(drawer.props.detail.title, '状态：是');
  const DetailDrawer = load('PivotDetailDrawer.tsx');
  let closed = false;
  const drawerNodes = nodes(DetailDrawer({ ...drawer.props, onClose() { closed = true; } }));
  const shell = drawerNodes.find(node => node.type === 'Drawer');
  assert.equal(shell.props.width, '80%'); assert.equal(shell.props.placement, 'right');
  shell.props.onClose(); assert(closed);
  const detailTable = drawerNodes.find(node => node.props.tableKey?.startsWith('crm_pivot_detail:'));
  assert.deepEqual(detailTable.props.columns.map(column => column.key), ['focus', 'amount'], 'Only authorized field metadata becomes visible columns');
  assert.equal(detailTable.props.rows[0].source, drillProps.data[0]);
  assert.equal(nodes(detailTable.props.columns[1].render(null, detailTable.props.rows[1])).find(node => node.type === 'span').props.children, '-5');
  drawer.props.onClose(); assert(!renderDrill().some(node => node.type === 'PivotDetailDrawer'));
  renderDrill().find(node => node.type === 'PivotGrid').props.onDrilldown(raw, numberColumn);
  drillProps.data = [...drillProps.data];
  assert(!renderDrill().some(node => node.type === 'PivotDetailDrawer'), 'A changed dataset immediately hides old details');
  renderDrill().find(node => node.type === 'PivotGrid').props.onDrilldown(raw, numberColumn);
  renderDrill().find(node => node.type === 'DropZone' && node.props.zone === 'cols').props.onDrop(field, 'available');
  assert(!renderDrill().some(node => node.type === 'PivotDetailDrawer'), 'Changed group/filter config invalidates old details');
  const css = fs.readFileSync(path.join(root, 'frontend/src/global.css'), 'utf8');
  req('esbuild').transformSync(css, { loader: 'css' });
  assert.match(css, /\.pivot-config-panel\[hidden\]\s*\{\s*display: none/);
  assert.match(css, /@container \(max-width: 760px\)/);
  assert.match(css, /\.pivot-grid \.semi-table\s*\{\s*min-width: 100%/);
  assert.match(css, /min-width: 100%;\s*table-layout: fixed/);
  assert.match(css, /\.pivot-layout\s*\{[^}]*grid-template-columns: minmax\(0, 1fr\)/);
  assert.match(css, /\.pivot-drop-zones\s*\{[^}]*grid-template-columns: repeat\(3, minmax\(0, 1fr\)\)/);
  assert.match(css, /\.pivot-cell-drilldown\s*\{[^}]*color: var\(--semi-color-primary\)[^}]*text-decoration: none/s);
  assert.match(css, /\.pivot-grid \.semi-table :is\(th, td\),[^}]*text-align: center !important/s);
  for (const [file, component] of [['CompletedAnalysis.tsx', 'AdvancedPivotAnalysis'], ['ForecastAnalysis.tsx', 'PivotPanel']]) {
    const page = fs.readFileSync(path.join(root, 'frontend/src/pages/TaskSummary', file), 'utf8');
    const panel = page.slice(page.indexOf(`function ${component}(`));
    assert.match(panel, /tabPosition="top"\s+type="card"\s+className="pivot-sheet-tabs"/);
    assert(!panel.includes('点击左侧数据表'));
  }
  console.log('PASS: grouped numeric/zero drill buttons, matching drawer details, authorized columns, 80% right drawer, stale detail guards, stacked workspace and horizontal sheet cards.');
  console.log('PASS: collapsible sidebar without config writes, field types/selection/dragging, aggregation/settings/removal, full-width narrow/wide results and expansion.');
  console.log('PASS: all shared pivot controls remove filter/split, chart entry defaults to pie, invalid pie falls back to bar, chart order, bar width and independent migrated slicers.');
}
(async () => {
  reset(); render(); await tick();
  assert(!button(), 'No save button is needed');
  assert(!render().some(node => node.props.role === 'status'), 'No routine autosave message');
  assert.equal(calls.filter(call => call[0] === 'save').length, 0, 'Loading does not overwrite the saved config');
  const config = { ...types.exports.EMPTY_CONFIG, rows: [{ field: 'f3', title: '反馈', type: 'string' }], slicers: [{ field: 'f3', title: '反馈', multiple: true, selected: ['反馈'] }] };
  let release; saveGate = new Promise(resolve => { release = resolve; });
  pivot().props.onConfigChange(config);
  assert.equal(calls.filter(call => call[0] === 'save').length, 1, 'Changes save immediately');
  const newer = { ...config, cols: [{ field: 'serviceManager', title: '客户经理', type: 'string' }] };
  pivot().props.onConfigChange({ ...config, values: [{ field: 'recordCount', title: '记录数', agg: 'sum' }] });
  pivot().props.onConfigChange(newer);
  assert.equal(calls.filter(call => call[0] === 'save').length, 1, 'Only one write is in flight');
  release(); await tick(); saveGate = null;
  assert.equal(calls.filter(call => call[0] === 'save').length, 2, 'Rapid changes coalesce to the latest config');
  assert.deepEqual(JSON.parse(persisted.get(8)), newer);
  rejectSave = true;
  const failed = { ...newer, filters: [{ field: 'f3', values: ['反馈'] }] };
  pivot().props.onConfigChange(failed); await tick();
  assert.deepEqual(pivot().props.initialConfig, failed, 'Failure preserves the draft');
  assert(button(), 'A failed automatic save can be retried'); rejectSave = false;
  period = 'month'; render(); await tick();
  assert.deepEqual(pivot().props.initialConfig, failed, 'Period changes preserve the config draft');
  assert.equal(calls.filter(call => call[0] === 'config').length, 1);
  assert.deepEqual(calls.filter(call => call[0] === 'data').at(-1)[2], { dashboardUserId: '2', period: 'month' });
  await button().props.onClick(); assert(!button());
  reset(); render(); await tick();
  assert.deepEqual(pivot().props.initialConfig, types.exports.normalizeConfig(failed), 'Remount restores server config');
  let finish; saveGate = new Promise(resolve => { finish = resolve; });
  pivot().props.onConfigChange(config); pivot().props.onConfigChange(newer); reset(); finish(); await tick(); saveGate = null;
  assert.deepEqual(JSON.parse(persisted.get(8)), newer, 'Leaving the panel still drains pending writes');
  let resolveOld; loadConfig = new Promise(resolve => { resolveOld = resolve; });
  render(); reset(); loadConfig = null;
  resolveOld({ data: { configJson: JSON.stringify(newer) } }); await tick();
  assert.equal(state.length, 0, 'Unmounted request must not update the next instance');
  console.log('PASS: automatic save without a save button, serialized/coalesced changes, server restore, scopes/periods, failures, panel exit and stale responses.');
  checkPivotControls();
})().catch(error => { console.error(error); process.exitCode = 1; });
