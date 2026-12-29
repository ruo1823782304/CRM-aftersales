// node scripts/check-dashboard-scrollbars.cjs — no browser, production build or server restart.
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const { createRequire } = require('node:module');
const frontend = path.resolve(__dirname, '../frontend');
const req = createRequire(path.join(frontend, 'package.json'));
const React = req('react');
const read = file => fs.readFileSync(path.join(frontend, 'src', file), 'utf8');
const source = read('pages/Dashboard/components/DashboardTable.tsx');
const report = read('pages/AiAgent/departmentReport.html');
const css = read('pages/Dashboard/styles/dashboard.css');

// The resize grip must stay inside its header: even 4px outside creates fake overflow.
for (const [text, selector] of [[report, '.column-resize'], [css, '.dashboard-column-resize']]) {
  const rule = text.slice(text.indexOf(`${selector} {`)).split('}')[0];
  assert.match(rule, /right:\s*0\s*;/, `${selector} must not extend past the table`);
}
assert.match(report, /\.scroll \{ overflow: auto;/);
assert.match(css, /\.dashboard-table-top-scroll \{ overflow-x: auto;/);
assert.match(css, /:is\(\.ant-table-body, \.ant-table-content\) \{ overflow-x: auto;/, 'Real content overflow must remain scrollable');

const element = () => ({ style: {}, scrollLeft: 0, events: {},
  addEventListener(name, fn) { this.events[name] = fn; },
  removeEventListener(name) { delete this.events[name]; },
});
const body = { ...element(), clientWidth: 1000, scrollWidth: 1000 };
const container = { clientWidth: 1002, querySelector: () => body, querySelectorAll: () => [] };
const top = element();
const track = element();
let effect, resize, availableWidth, refIndex = 0, stateIndex = 0;
const hooks = { ...React,
  useRef: () => ({ current: [container, top, track][refIndex++] }),
  useState: initial => stateIndex++ === 0 ? [initial(), () => {}] : [body.clientWidth, value => { availableWidth = value; }],
  useEffect: fn => { effect = fn; },
};
global.ResizeObserver = class {
  constructor(fn) { resize = fn; }
  observe() {}
  disconnect() {}
};
let savedWidths = {};
global.localStorage = { getItem: () => JSON.stringify(savedWidths), setItem: (_, value) => { savedWidths = JSON.parse(value); } };
const compiled = req('esbuild').transformSync(source, { loader: 'tsx', format: 'cjs', jsx: 'transform' }).code;
const loaded = { exports: {} };
new Function('require', 'module', 'exports', compiled)(name => {
  if (name === 'react') return hooks;
  if (name === 'antd') return { Table: 'table' };
  if (name === 'react-resizable') return { Resizable: 'resizable' };
  if (name === './DashboardLabel') return { default: 'label' };
  throw new Error(`Unexpected import: ${name}`);
}, loaded, loaded.exports);
const sized = loaded.exports.default({ tableKey: 'scroll-check', pagination: false,
  columns: [{ dataIndex: 'status', width: 180 }, { dataIndex: 'amount', width: 180 }, { dataIndex: 'count', width: 120 }],
});
const tree = sized.type(sized.props);
assert.equal(tree.props.children[0].props.hidden, true, 'Hide top track before measuring');
assert.equal(tree.props.children[1].props.scroll.x, undefined, 'Fitting columns must not force rc-table into horizontal scroll layout');
assert(Math.abs(tree.props.children[1].props.columns.reduce((sum, column) => sum + column.width, 0) - body.clientWidth) < 0.01, 'Columns still fill the actual body viewport');
const cleanup = effect();
assert.equal(availableWidth, body.clientWidth, 'Resize must use the actual body viewport');
for (const [viewport, content, hidden] of [[1000, 1000, true], [1000, 1001, true], [700, 1000, false], [1000, 1400, false], [1600, 1400, true]]) {
  body.clientWidth = viewport;
  body.scrollWidth = content;
  resize();
  assert.equal(top.hidden, hidden, `Dashboard viewport=${viewport}, content=${content}`);
  assert.equal(track.style.width, `${content}px`);
}
top.scrollLeft = 120;
top.events.scroll();
assert.equal(body.scrollLeft, 120);
body.scrollLeft = 240;
body.events.scroll();
assert.equal(top.scrollLeft, 240);
cleanup();

function tableAt(viewport, props) {
  refIndex = stateIndex = 0;
  body.clientWidth = viewport;
  const table = loaded.exports.default(props);
  return table.type(table.props).props.children[1].props;
}
for (const dataSource of [[], [{ id: 1 }]]) {
  const options = { tableKey: 'bid/forecast/year', dataSource, bordered: true, pagination: false,
    columns: ['customerName', 'leadNumber', 'promotionProduct', 'expectedDate', 'amount'].map(dataIndex => ({ dataIndex })) };
  const fitted = tableAt(1684, options);
  assert.equal(fitted.scroll.x, undefined, 'Empty and populated bid forecasts fit without horizontal scroll configuration');
  assert.equal(fitted.dataSource, dataSource);
}
const pending = { tableKey: 'invoice/pending-changes', bordered: true, dataSource: [], scroll: { x: 1040, y: 360 },
  columns: [100, 110, 220, 160, 90, 120, 110, 110].map((width, index) => ({ dataIndex: `column${index}`, width })) };
let pendingTable = tableAt(1684, pending);
assert.equal(pendingTable.scroll.x, undefined, 'Pending changes fit without forced scrolling');
assert.equal(pendingTable.scroll.y, 360, 'Preserve the caller vertical scrolling setting');
assert.equal(pendingTable.sticky, true, 'Preserve sticky headers');
assert.equal(tableAt(700, pending).scroll.x, 1020, 'Narrow viewport retains real column widths and horizontal scrolling');
pendingTable.columns[0].onHeaderCell(pendingTable.columns[0]).onResize(null, { size: { width: 1500 } });
pendingTable = tableAt(1684, pending);
assert.equal(pendingTable.columns[0].width, 1500, 'Persist dragged widths');
assert(pendingTable.scroll.x > 1684, 'Dragging a column wider enables real scrolling');
assert.equal(tableAt(3000, pending).scroll.x, undefined, 'Restoring a wide viewport removes forced scrolling');
savedWidths = {};

// Exercise the installed rc-table empty-row implementation: forcing scroll.x creates
// a viewport-wide fixed placeholder inside the padded cell even when columns fit.
let tableContext;
const expandedModule = { exports: {} };
const expandedPath = req.resolve('rc-table/lib/Body/ExpandedRow');
const expandedRequire = createRequire(expandedPath);
new Function('require', 'module', 'exports', fs.readFileSync(expandedPath, 'utf8'))(name => {
  if (name === '@rc-component/context') return { useContext: () => tableContext };
  if (name === '../hooks/useRenderTimes') return () => {};
  if (name === '../Cell') return 'cell';
  if (name === '../context/TableContext') return {};
  return expandedRequire(name);
}, expandedModule, expandedModule.exports);
for (const viewport of [1684, 700]) {
  const props = tableAt(viewport, pending);
  tableContext = { componentWidth: viewport + 2, horizonScroll: props.scroll.x !== undefined, fixColumn: false };
  const row = expandedModule.exports.default({ prefixCls: 'ant-table', component: 'tr', cellComponent: 'td', expanded: true, isEmpty: true, children: '暂无数据' });
  const content = row.props.children.props.children;
  if (viewport === 1684) assert.equal(content, '暂无数据', 'Fitting empty tables avoid the extra-width fixed placeholder');
  else assert.equal(content.props.className, 'ant-table-expanded-row-fixed', 'Keep rc-table empty placeholder behavior for genuine overflow');
}

for (const [tableKey, expectedSticky] of [
  ['lead/status-analysis', false], ['lead/conditions', false], ['lead/stakes', false], ['lead/dimension/person', false],
  ['bid/person', false], ['promotion/period/制度升级/week', false], ['promotion/summary/市场推广', false],
  ['contract/growth', true], ['issue/status', true], ['detail/business_lead/business_lead_total', true],
]) {
  refIndex = stateIndex = 0;
  const table = loaded.exports.default({ tableKey, columns: [] });
  assert.equal(table.type(table.props).props.children[1].props.sticky, expectedSticky, `${tableKey}: only the four requested dashboard tabs stop fixing headers`);
}

// Execute the report's real sizing code for wide/narrow views and saved column widths.
const start = report.indexOf('    const syncWidth = () => {');
const end = report.indexOf('    const saveWidth =', start);
assert(start >= 0 && end > start);
const widths = [144, 144, 144];
const defaults = [...widths];
const locked = [false, false, false];
const colgroup = { children: widths.map(() => element()) };
const grid = { style: {} };
const wrap = { clientWidth: 1700, scrollLeft: 0, style: {},
  get scrollWidth() { return Math.max(this.clientWidth, Math.ceil(parseFloat(grid.style.width))); },
};
const reportTop = element();
const fit = new Function('wrap', 'top', 'track', 'widths', 'defaults', 'locked', 'colgroup', 'grid', 'requestAnimationFrame',
  report.slice(start, end) + '\nreturn applyWidths;')(
  wrap, reportTop, element(), widths, defaults, locked, colgroup, grid, fn => fn());
for (const [viewport, hidden] of [[1700, true], [1701, true], [300, false], [1700, true]]) {
  wrap.clientWidth = viewport;
  fit();
  assert.equal(reportTop.hidden, hidden, `Report viewport=${viewport}`);
  assert.equal(wrap.style.overflowX, hidden ? 'hidden' : 'auto', 'Bottom scrollbar uses the same 1px tolerance as the top track');
  if (hidden) assert(Math.abs(parseFloat(grid.style.width) - viewport) < 0.01, 'Stretching columns must not produce fractional fake overflow');
}
locked[0] = true;
widths[0] = 2000;
fit();
assert.equal(reportTop.hidden, false, 'Dragging a column past the viewport must enable scrolling');
wrap.clientWidth = 2600;
fit();
assert.equal(reportTop.hidden, true, 'Widening the viewport must hide scrolling again');
const columnDefaults = new Function('columns', 'tableKey', 'shell', report.slice(
  report.indexOf('    const compact ='), report.indexOf('    const locked =')) + '\nreturn defaults;');
const publicationShell = { classList: { add(name) { this.name = name; } } };
for (const period of [0, 1, 2]) {
  const values = columnDefaults(['发文名称 / 跟进状态', '客户数', '产品数', '成交价（元）', '已完成客户数', '已完成成交价（元）'],
    `promotion-period/制度升级/${period}`, publicationShell);
  assert.deepEqual(values, [480, 144, 144, 144, 144, 144], 'Give publication names enough width in every period');
  widths.splice(0, widths.length, ...values); defaults.splice(0, defaults.length, ...values);
  locked.splice(0, locked.length, ...values.map(() => false)); colgroup.children = values.map(() => element());
  for (const [viewport, hidden] of [[1670, true], [1200, true], [900, false], [1670, true]]) {
    wrap.clientWidth = viewport; fit();
    assert.equal(reportTop.hidden, hidden, 'The wider publication label still scrolls only when content overflows');
    assert(widths[0] >= 480, 'Do not squeeze long publication names back into an equal-width column');
  }
}
assert.equal(publicationShell.classList.name, 'publication-table');
assert.deepEqual(columnDefaults(['分类', '数量'], 'issue/summary', publicationShell), [144, 144], 'Other report tables keep their existing defaults');
assert.match(report, /\.publication-table td:first-child \{ max-width: none; \}/);
assert.match(report, /\.publication-label \{ display: flex; align-items: center; justify-content: center; gap: 7px; \}/);
assert.match(report, /\.publication-label \.expand \{ flex-shrink: 0; margin-right: 0; \}/);
assert.match(report, /\.publication-label \.drill \{[^}]*text-align: center;[^}]*overflow-wrap: anywhere;/);
assert.match(report, /window.addEventListener\('resize', fitTables\)/);
assert.match(report, /document.addEventListener\('fullscreenchange'/);
console.log('PASS: fitting empty/populated tables avoid forced scroll and rc-table fixed placeholders; narrow/dragged/restored views, borders, saved widths, sticky headers and bidirectional scrolling.');
