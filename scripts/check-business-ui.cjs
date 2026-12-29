// node scripts/check-business-ui.cjs — real component/effect checks, no browser or production build.
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const { createRequire } = require('node:module');
const root = path.resolve(__dirname, '..');
const req = createRequire(path.join(root, 'frontend/package.json'));
const ts = req('typescript');
const React = req('react');
require.extensions['.css'] = () => {};
const read = file => fs.readFileSync(path.join(root, 'frontend/src', file), 'utf8');
const source = read('components/FreezableTable.tsx');
const ast = ts.createSourceFile('FreezableTable.tsx', source, ts.ScriptTarget.Latest, true, ts.ScriptKind.TSX);
const layout = ts.createSourceFile('MainLayout.tsx', read('layouts/MainLayout.tsx'), ts.ScriptTarget.Latest, true, ts.ScriptKind.TSX);
let scope, filteredScope, effect;
function visit(node, tree, callback) { callback(node, tree); ts.forEachChild(node, child => visit(child, tree, callback)); }
visit(layout, layout, (node, tree) => {
  if (ts.isVariableDeclaration(node) && node.name.getText(tree) === 'recordWorkspace') scope = node.initializer.getText(tree);
  if (ts.isVariableDeclaration(node) && node.name.getText(tree) === 'filteredWorkspace') filteredScope = node.initializer.getText(tree);
});
const applies = new Function('pathname', 'const location = {pathname}; return ' + scope);
const pages = [
  'data-maintenance/sign-forecast', 'data-maintenance/customers', 'task-dispatch/assign', 'contract/list', 'contract/anomaly',
  'invoice/list', 'invoice/anomaly', 'invoice/change', 'payment/list', 'payment/anomaly', 'payment/change',
  'issue/list', 'issue/anomaly', 'patch/list', 'patch/anomaly', 'patch/task',
  'care/service', 'care/anomaly', 'care/done', 'handover/list', 'handover/anomaly', 'mojiadi/list',
  'business-promotion/list', 'business-promotion/lead-follow-up', 'business-promotion/signing-change',
  'business-promotion/bid-info', 'business-promotion/project-forecast', 'short-goal', 'settings/logs',
];
const app = read('App.tsx');
for (const page of pages) {
  assert(app.includes('path="' + page + '"'), 'Coverage must name a real route: ' + page);
  assert(applies('/' + page), 'Route missing shared UI: ' + page);
}
for (const page of ['/dashboard', '/todo', '/task-dispatch/mine',
  '/task-summary/forecast-analysis', '/data-maintenance/completed', '/settings/users', '/settings/roles'])
  assert(!applies(page), 'Do not opt unrelated modules into the fixed layout: ' + page);

let contentClass;
visit(layout, layout, (node, tree) => {
  if (!ts.isJsxOpeningElement(node) || node.tagName.getText(tree) !== 'Content') return;
  contentClass = node.attributes.properties.find(prop => ts.isJsxAttribute(prop) && prop.name.text === 'className').initializer.expression.getText(tree);
});
const contentClassFor = new Function('pathname', 'recordWorkspace', 'roleLevel', 'const location = {pathname}, permission = {roleLevel}; const filteredWorkspace = ' + filteredScope + '; return ' + contentClass);
assert.equal(contentClassFor('/task-dispatch/assign', true), 'crm-record-workspace crm-dispatch-workspace',
  'Assignment must constrain the actual layout Content directly, before any child/tab is mounted');
assert.equal(contentClassFor('/contract/list', true), 'crm-record-workspace');
const filteredPages = ['/data-maintenance/completed', '/data-maintenance/forecast', '/todo', '/task-dispatch/mine', '/task-dispatch/ledger', '/settings/users', '/settings/roles'];
for (const page of filteredPages)
  assert.equal(contentClassFor(page, false, 'admin'), 'crm-filtered-workspace', `${page}: constrain the real Content`);
assert.equal(contentClassFor('/settings/users', false, 'staff'), undefined, 'Personal profile keeps its existing layout');
for (const page of ['/dashboard', '/department-report', '/task-summary/completed-analysis', '/task-summary/forecast-analysis', '/settings/ai-agent'])
  assert.equal(contentClassFor(page, false, 'admin'), undefined, 'Analysis, report and configuration layouts remain unchanged');

let headerStyle;
visit(layout, layout, (node, tree) => {
  if (ts.isJsxOpeningElement(node) && node.tagName.getText(tree) === 'Header')
    headerStyle = node.attributes.properties.find(prop => ts.isJsxAttribute(prop) && prop.name.text === 'style').initializer.expression.getText(tree);
});
const header = new Function('return (' + headerStyle + ');')();
assert.equal(header.height, 48);
assert.equal(header.lineHeight, '48px');
assert.equal(header.flexShrink, 0, 'System header must retain its height');
assert.match(source, /const LAYOUT_HEADER_HEIGHT = 48;/, 'Shared viewport fallback follows the reduced header');

// Render the actual shared table with lightweight hook stubs and inspect the original callbacks.
let effects = [], measuredHeight;
const hookReact = { ...React,
  useContext: () => ({ fields: {} }),
  useMemo: fn => fn(),
  useRef: () => ({ current: null }),
  useState: () => [measuredHeight, () => {}],
  useEffect: fn => { effects.push(fn); },
};
const loaded = { exports: {} };
const compiled = req('esbuild').transformSync(source, { loader: 'tsx', format: 'cjs', jsx: 'transform' }).code;
new Function('require', 'module', 'exports', compiled)(name => {
  if (name === 'react') return hookReact;
  if (name.endsWith('/FieldRuleContext')) return { FieldRuleContext: {} };
  if (name === '@douyinfe/semi-ui') return { Table: 'SemiTable' };
  if (name.endsWith('/businessDates')) return { formatBusinessDate: value => value, isBusinessDateField: () => false };
  if (name.endsWith('/ColumnFreezeControl')) return { getColumnKey: column => String(column.key ?? column.dataIndex ?? '') };
  throw Error('Unexpected dependency: ' + name);
}, loaded, loaded.exports);
let savedWidth, visibleColumns;
const resize = (_, data) => { savedWidth = data.size.width; };
const onPageChange = () => {};
const rowSelection = { selectedRowKeys: [3], onChange() {}, getCheckboxProps: row => ({ disabled: row.closed }) };
const rows = [{ id: 3, customer: '客户', amount: 10 }];
const columns = [
  { key: 'customer', dataIndex: 'customer', title: '客户', width: 200, onHeaderCell: () => ({ onResize: resize }) },
  { key: 'amount', dataIndex: 'amount', title: '金额', width: 120 },
  { key: 'action', title: '操作', fixed: 'right', width: 80, render: () => '修改' },
];
const props = { columns, frozenColumnKeys: ['amount'], freezeOptions: [{ value: 'amount', label: '金额' }],
  scrollX: 448, topOffset: 130, sticky: true, rowSelection, dataSource: rows, rowKey: 'id',
  recordSort: { columns: list => list.map(column => ({ ...column, sortMarker: true })),
    ensureVisible: value => { visibleColumns = value; } },
  pagination: { current: 2, pageSize: 50, total: 157, showSizeChanger: true, pageSizeOptions: ['20', '50', '100'], onChange: onPageChange },
};
const tree = loaded.exports.default(props);
const top = tree.props.children[0];
const table = tree.props.children[1].props.children;
effects[0]();
assert.equal(visibleColumns, columns);
assert.equal(top.props.hidden, true, 'No empty scrollbar strip before measuring');
assert.deepEqual(table.props.columns.map(c => c.key), ['amount', 'customer', 'action']);
assert.equal(table.props.columns[0].fixed, 'left');
assert.equal(table.props.columns[2].fixed, 'right');
assert.equal(table.props.columns[2].resize, false);
assert(table.props.columns.every(c => c.sortMarker), 'Retain the supplied header sort/filter composition');
const customer = table.props.columns.find(c => c.key === 'customer');
assert.equal(customer.resize, true);
table.props.resizable.onResize({ ...customer, width: 275 });
assert.equal(savedWidth, 275, 'Keep original resize/persistence callback');
assert.equal(table.props.dataSource, rows);
assert.equal(table.props.rowSelection.onChange, rowSelection.onChange);
assert.equal(table.props.rowSelection.getCheckboxProps, rowSelection.getCheckboxProps);
assert.deepEqual(table.props.rowSelection.selectedRowKeys, [3]);
assert.equal(table.props.rowSelection.fixed, true);
assert.deepEqual(table.props.pagination.pageSizeOpts, [20, 50, 100]);
assert.equal(table.props.pagination.onChange, onPageChange);
assert.equal(table.props.pagination.currentPage, 2);
assert.equal(table.props.pagination.pageSize, 50);
measuredHeight = 412;
const measured = loaded.exports.default(props).props.children[1].props;
assert.equal(measured.style['--semi-contract-body-height'], '412px', 'CSS custom height needs units');
assert.equal(measured.children.props.scroll.y, 412);
for (const columnLayoutKey of [1000, 994, 700, 1600]) {
  const resized = loaded.exports.default({ ...props, columnLayoutKey }).props.children[1].props;
  assert.equal(resized.children.key, String(columnLayoutKey), 'Reinitialize only Semi cached column widths');
  assert.equal(resized.children.props.columnLayoutKey, undefined, 'Do not forward the layout key to Semi/DOM');
  assert.equal(resized.children.props.scroll.y, 412, 'Width reinitialization retains the measured body height');
}

// Execute the actual observer effect, including hidden tabs, group headers, no pagination and dialogs.
visit(ast, ast, (node, tree) => {
  if (ts.isCallExpression(node) && node.expression.getText(tree) === 'useEffect'
    && node.arguments[0]?.getText(tree).includes('topScrollRef.current')) effect = node.arguments[0].getText(tree);
});
assert(effect);
const effectCode = req('esbuild').transformSync('const effect = ' + effect, { loader: 'ts', format: 'cjs' }).code;
function runEffect(inWorkspace, grouped = false, hasPagination = true, collapsedInner = false) {
  const element = () => ({ style: {}, scrollLeft: 0, events: {},
    addEventListener(name, fn) { this.events[name] = fn; },
    removeEventListener(name) { delete this.events[name]; },
  });
  const track = element(), top = { ...element(), hidden: true, firstElementChild: track };
  const body = { ...element(), clientWidth: 1000, scrollWidth: 1000 };
  const header = { offsetHeight: grouped ? 76 : 42 };
  const pagination = hasPagination ? { offsetHeight: 44 } : null;
  let height, available = 800, resize, disconnected = false;
  const observed = [];
  const viewport = { get clientHeight() { return available; } };
  const wrap = {
    parentElement: collapsedInner ? viewport : null,
    closest: selector => inWorkspace && selector.split(', ').includes(inWorkspace === 'drilldown' ? '.crm-drilldown-drawer' : '.crm-record-workspace') ? {} : null,
    get clientHeight() { return collapsedInner ? 138 : available - (top.hidden ? 0 : 8); },
    querySelector: selector => ({ '.semi-table-body': body, '.semi-table-header': header,
      '.semi-table-pagination-outer': pagination }[selector]),
  };
  top.offsetHeight = 8;
  const cleanup = new Function('topScrollRef', 'tableWrapRef', 'setMeasuredBodyHeight', 'ResizeObserver',
    effectCode + '\nreturn effect();')({ current: top }, { current: wrap }, value => { height = value; },
    class { constructor(fn) { resize = fn; } observe(value) { observed.push(value); } disconnect() { disconnected = true; } });
  assert(observed.includes(wrap) && observed.includes(header) && observed.includes(body));
  if (collapsedInner) assert(observed.includes(viewport), 'Resize the outer allocated viewport, even when the inner table still has a stale one-row height');
  for (const [viewport, content, hidden] of [[1000, 1000, true], [1000, 1001, true],
    [700, 1000, false], [1000, 1400, false], [1600, 1400, true]]) {
    body.clientWidth = viewport; body.scrollWidth = content; resize();
    assert.equal(top.hidden, hidden);
    assert.equal(top.style.width, viewport + 'px', 'Use actual body width, excluding the vertical scrollbar');
    assert.equal(track.style.width, content + 'px');
    assert.equal(height, inWorkspace ? available - (hidden ? 0 : 8) - header.offsetHeight - (pagination?.offsetHeight ?? 0) : undefined);
  }
  const previous = height;
  body.clientWidth = 0; available = 0; resize();
  assert.equal(height, previous, 'Do not collapse hidden tab content to 1px');
  body.clientWidth = 700;
  for (const newAvailable of [500, 440, 800]) {
    available = newAvailable; resize();
    assert.equal(height, inWorkspace ? available - 8 - header.offsetHeight - (pagination?.offsetHeight ?? 0) : undefined,
      'Toolbar wrapping, notices and restored size must recalculate the data area');
  }
  top.scrollLeft = 120; top.events.scroll(); assert.equal(body.scrollLeft, 120);
  body.scrollLeft = 240; body.events.scroll(); assert.equal(top.scrollLeft, 240);
  cleanup(); assert(disconnected); assert.deepEqual(top.events, {}); assert.deepEqual(body.events, {});
}
runEffect(true); runEffect(true, true); runEffect(true, false, false); runEffect(false);
runEffect('drilldown'); runEffect('drilldown', true); runEffect('drilldown', false, false);
runEffect(true, false, true, true); runEffect('drilldown', false, true, true);

const css = read('global.css');
req('postcss').parse(css);
// Semi inserts a motion wrapper even when tab animations are disabled.
// It must pass the remaining height through to the task filter/table cards.
const semiBase = path.dirname(req.resolve('@douyinfe/semi-ui'));
const TabPane = req(path.join(semiBase, 'tabs/TabPane.js')).default;
const TabsContext = req(path.join(semiBase, 'tabs/tabs-context.js')).default;
const { renderToStaticMarkup } = req('react-dom/server');
const fixedStyles = req('postcss').parse(css);
const semiWorkspace = ':is(.crm-record-workspace, .crm-drilldown-drawer) .crm-freezable-table';
const semiChain = fixedStyles.nodes.find(rule => rule.type === 'rule' && rule.selector.startsWith(semiWorkspace)
  && rule.selector.includes('.semi-table-wrapper > .semi-spin > .semi-spin-children'));
assert(semiChain, 'Constrain every installed Semi table/spin wrapper so its content cannot grow past the page and push pagination below it');
for (const selector of ['.semi-contract-table-wrap', '.semi-table-wrapper', '.semi-table-wrapper > .semi-spin',
  '.semi-table-wrapper > .semi-spin > .semi-spin-children', '.semi-table-fixed-header', '.semi-table-container'])
  assert(semiChain.selector.includes(selector), 'Missing installed Semi wrapper: ' + selector);
for (const [prop, value] of Object.entries({ flex: '1', 'min-height': '0', 'min-width': '0', display: 'flex', 'flex-direction': 'column' }))
  assert(semiChain.nodes.some(node => node.prop === prop && node.value === value), `Semi container chain needs ${prop}: ${value}`);
const semiBody = fixedStyles.nodes.find(rule => rule.type === 'rule' && rule.selector === `${semiWorkspace} .semi-table-body`);
for (const [prop, value] of Object.entries({ flex: '1', 'min-height': '0', height: '0', 'max-height': 'none' }))
  assert(semiBody?.nodes.some(node => node.prop === prop && node.value === value), `Semi body must use remaining flex height via ${prop}`);
for (const prop of ['height', 'max-height']) assert(semiBody.nodes.some(node => node.prop === prop && node.important), 'Override the legacy body-height custom property and inline scroll.y cap');
const semiControls = fixedStyles.nodes.find(rule => rule.type === 'rule' && rule.selector === `${semiWorkspace} :is(.semi-table-header, .semi-table-pagination-outer)`);
assert(semiControls?.nodes.some(node => node.prop === 'flex' && node.value === 'none'), 'Semi headers and pagination retain their own space');
for (const count of [0, 4, 20]) {
  const markup = renderToStaticMarkup(React.createElement(req('@douyinfe/semi-ui').Table, {
    className: 'semi-contract-table', columns: [{ dataIndex: 'name', title: '名称', width: 180 }],
    dataSource: Array.from({ length: count }, (_, id) => ({ id, name: `task ${id}` })), rowKey: 'id',
    scroll: { x: 180, y: 800 }, pagination: { currentPage: 1, pageSize: 20, total: count },
  }));
  for (const wrapper of ['semi-table-wrapper', 'semi-spin-children', 'semi-table-fixed-header', 'semi-table-container',
    'semi-table-header', 'semi-table-body', 'semi-table-pagination-outer'])
    assert(markup.includes(wrapper), `Cover real installed Semi DOM with ${count} tasks: ${wrapper}`);
}
for (const selector of ['.crm-record-workspace .semi-contract-page .semi-contract-table-card',
  '.crm-record-workspace .semi-contract-page .semi-contract-table-card > .semi-card-body']) {
  const rule = fixedStyles.nodes.find(rule => rule.type === 'rule' && rule.selector === selector);
  for (const [prop, value] of Object.entries({ flex: '1', 'min-height': '0', display: 'flex', 'flex-direction': 'column' }))
    assert(rule.nodes.some(node => node.prop === prop && node.value === value), `${selector} must pass allocated height via ${prop}`);
  assert(!rule.nodes.some(node => node.prop === 'height' && node.value === '100%'), 'The card body must use its allocated flex height instead of a percentage of an automatic card height');
}
const fixedChain = fixedStyles.nodes.find(rule => rule.type === 'rule' && rule.selector.includes('.crm-fixed-table .ant-table-container') && rule.selector.includes('.ant-tabs-tabpane-active'));
assert(fixedChain, 'Pass available height through both the real Ant tab and table containers');
for (const [prop, value] of Object.entries({ flex: '1', 'min-height': '0', 'min-width': '0', display: 'flex', 'flex-direction': 'column' }))
  assert(fixedChain.nodes.some(node => node.prop === prop && node.value === value), `Ant container chain needs ${prop}: ${value}`);
for (const selector of ['.crm-fixed-loading > .ant-spin-container', '.crm-fixed-card > .ant-card-body',
  '.crm-fixed-tabs > .ant-tabs-content-holder', '.crm-fixed-table > .ant-spin-nested-loading > .ant-spin-container',
  '.crm-fixed-table .ant-table-body'])
  assert(fixedChain.selector.includes(selector), 'Missing installed Ant wrapper: ' + selector);
const fixedBody = fixedStyles.nodes.find(rule => rule.type === 'rule' && rule.selector === '.crm-filtered-workspace .crm-fixed-table .ant-table-body');
assert(fixedBody.nodes.some(node => node.prop === 'overflow' && node.value === 'auto'), 'Keep real horizontal/vertical table scrolling');
assert(fixedBody.nodes.some(node => node.prop === 'max-height' && node.value === 'none'), 'Percentage scroll.y must not impose a second height cap');
const fixedOuter = fixedStyles.nodes.find(rule => rule.type === 'rule' && rule.selector === '.ant-layout-content.crm-filtered-workspace');
assert(fixedOuter.nodes.some(node => node.prop === 'overflow' && node.value === 'hidden'), 'The page itself must not scroll away filters and tabs');
const fixedControls = fixedStyles.nodes.find(rule => rule.type === 'rule' && rule.selector.includes('.crm-fixed-tabs > .ant-tabs-nav') && rule.selector.includes('.ant-pagination'));
assert(fixedControls.nodes.some(node => node.prop === 'flex' && node.value === 'none'), 'Tabs, table headers and pagination cannot shrink');
for (const dataSource of [[], Array.from({ length: 60 }, (_, id) => ({ id, name: 'record ' + id }))]) {
  const markup = renderToStaticMarkup(React.createElement(req('antd').Tabs, {
    className: 'crm-fixed-tabs', activeKey: 'one', items: [
      { key: 'one', label: '工作表', children: React.createElement(req('antd').Table, {
        className: 'crm-fixed-table', columns: [{ dataIndex: 'name', title: '名称', width: 180 }], dataSource,
        rowKey: 'id', scroll: { x: 180, y: '100%' }, pagination: dataSource.length ? { pageSize: 20, total: 60 } : false,
      }) }, { key: 'two', label: '另一工作表', children: null },
    ],
  }));
  for (const wrapper of ['ant-tabs-content-holder', 'ant-tabs-tabpane-active', 'ant-spin-nested-loading', 'ant-spin-container', 'ant-table-container', 'ant-table-header', 'ant-table-body'])
    assert(markup.includes(wrapper), 'Cover real installed Ant DOM for empty/data tables: ' + wrapper);
  assert.equal(markup.includes('ant-pagination'), dataSource.length > 0, 'Keep pagination outside the data body and absent when disabled');
}
const overlaySelector = '.crm-record-workspace .semi-tabs-pane:not(.semi-tabs-pane-inactive) > .semi-tabs-pane-motion-overlay:has(.semi-contract-table-card)';
let overlayRule;
req('postcss').parse(css).walkRules(rule => {
  if (rule.selectors.includes(overlaySelector)) overlayRule = rule;
});
assert(overlayRule, 'Task tabs must constrain the Semi motion wrapper instead of letting the data card overflow');
for (const [prop, value] of Object.entries({ flex: '1', 'min-height': '0', 'min-width': '0', display: 'flex', 'flex-direction': 'column' }))
  assert(overlayRule.nodes.some(node => node.prop === prop && node.value === value), `Motion wrapper needs ${prop}: ${value}`);
for (const activeKey of ['mine', 'manage']) {
  const html = renderToStaticMarkup(React.createElement(TabsContext.Provider, {
    value: { activeKey, lazyRender: false, panes: [{ itemKey: 'mine' }, { itemKey: 'manage' }], tabPaneMotion: false },
  }, React.createElement(TabPane, { itemKey: 'mine' }, React.createElement('div', { className: 'semi-contract-table-card' }))));
  assert(html.includes('class="semi-tabs-pane-motion-overlay"'), 'Cover the installed Semi wrapper, not just a mock tab');
  assert(html.includes(`aria-hidden="${activeKey !== 'mine'}"`), 'Inactive task panes remain hidden');
}
const fixedFilter = [];
req('postcss').parse(css).walkRules('.crm-record-workspace .semi-contract-page .semi-contract-sticky-search', rule => fixedFilter.push(rule.toString()));
assert(fixedFilter.some(rule => /position: relative/.test(rule) && /top: auto/.test(rule)), 'Log headers use the same non-overlapping filter layout as contract records');
const drawerFiles = fs.readdirSync(path.join(root, 'frontend/src/pages'), { recursive: true })
  .filter(file => file.endsWith('.tsx') && /<Drawer\b/.test(read(`pages/${file}`)));
assert(drawerFiles.length > 0);
for (const file of drawerFiles) {
  const text = read(`pages/${file}`);
  const tree = ts.createSourceFile(file, text, ts.ScriptTarget.Latest, true, ts.ScriptKind.TSX);
  const drawers = [];
  visit(tree, tree, node => {
    if (ts.isJsxOpeningElement(node) && node.tagName.getText(tree) === 'Drawer') drawers.push(node);
  });
  assert.equal(drawers.length, 1, `${file}: cover every drill drawer`);
  const attributes = Object.fromEntries(drawers[0].attributes.properties.filter(ts.isJsxAttribute)
    .map(attribute => [attribute.name.getText(tree), attribute.initializer?.text]));
  assert.equal(attributes.width, '80%', `${file}: drilldown covers 80% of the viewport`);
  assert.equal(attributes.rootClassName, 'crm-drilldown-drawer', `${file}: shared height layout`);
  if (file.endsWith('BusinessLeadChanges.tsx'))
    assert.match(drawers[0].parent.getText(tree), /showHeader=\{false\}/, 'Change history uses headerless detail tables');
  else
    assert.match(drawers[0].parent.getText(tree), /scroll=\{\{[^}]*y: '100%'/, `${file}: keep headers outside vertical scrolling`);
}
for (const file of ['Patch/PatchTask', 'BusinessPromotion/Task']) {
  const tree = ts.createSourceFile(file, read(`pages/${file}.tsx`), ts.ScriptTarget.Latest, true, ts.ScriptKind.TSX);
  let detail;
  visit(tree, tree, node => {
    if (!ts.isJsxOpeningElement(node) || node.tagName.getText(tree) !== 'Modal') return;
    const attributes = Object.fromEntries(node.attributes.properties.filter(ts.isJsxAttribute)
      .map(attribute => [attribute.name.getText(tree), attribute.initializer?.text]));
    if (attributes.title === '任务详情') detail = attributes;
  });
  assert.equal(detail?.width, '80%', `${file}: task detail width`);
}
const drillRules = [];
req('postcss').parse(css).walkRules(rule => {
  if (rule.selector.startsWith('.crm-drilldown-drawer')) drillRules.push(rule);
});
const flexRule = drillRules.find(rule => rule.selector.includes('.semi-contract-table-wrap'));
assert(flexRule && /flex: 1/.test(flexRule.toString()) && /min-height: 0/.test(flexRule.toString()), 'Drill tables must grow and shrink with the remaining height');
assert(flexRule.selector.includes('.ant-table-body'), 'Both table implementations use the available height');
assert(drillRules.some(rule => rule.selector === '.crm-drilldown-drawer .ant-table-body'
  && /max-height: none/.test(rule.toString()) && /overflow: auto/.test(rule.toString())), 'Remove the Ant table height cap while preserving real overflow');
const reportCss = read('pages/AiAgent/departmentReport.html').split('<style>')[1].split('</style>')[0];
req('postcss').parse(reportCss).walkRules('dialog', rule => {
  assert(rule.nodes.some(node => node.prop === 'width' && node.value === '80%'), 'Report drilldown covers 80% in preview/download, including narrow screens');
  assert(rule.nodes.some(node => node.prop === 'left' && node.value === 'auto')
    && rule.nodes.some(node => node.prop === 'right' && node.value === '0'), 'Report drilldown stays on the right');
});
assert(/\.semi-contract-table \.react-resizable-handle\s*\{[^}]*right:\s*0/.test(css), 'Resize grip cannot create fake horizontal overflow');
assert(css.includes(':not(.mojiadi-group-header)'), 'Preserve grouped header geometry');
assert(css.includes(':not(.semi-tabs-pane-inactive):not(.ant-tabs-tabpane-hidden)'), 'Inactive tabs must stay hidden');
assert(/\.crm-goal-content\s*\{[^}]*overflow:\s*auto/.test(read('pages/ShortGoal/style.css')), 'Short goals scroll inside their content area');
console.log(`PASS: ${pages.length} target routes and all ${drawerFiles.length} drill drawers/report dialogs; 80% width, adaptive heights, original callbacks/data/pagination/freeze, grouped headers, hidden tabs, resize and bidirectional scrolling.`);

