// Run: node scripts/check-contract-ui.cjs (no browser, production build or server restart).
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const { createRequire } = require('node:module');
const root = path.resolve(__dirname, '..');
const req = createRequire(path.join(root, 'frontend/package.json'));
const ts = req('typescript');
const source = fs.readFileSync(path.join(root, 'frontend/src/pages/Contract/List.tsx'), 'utf8');
const css = fs.readFileSync(path.join(root, 'frontend/src/global.css'), 'utf8');
const ast = ts.createSourceFile('List.tsx', source, ts.ScriptTarget.Latest, true, ts.ScriptKind.TSX);
let effect;
let completedEffect;
const completedControls = [];
const buttons = new Map();
let table;
function visit(node) {
  if (ts.isCallExpression(node) && node.expression.getText(ast) === 'useEffect'
      && node.arguments[0]?.getText(ast).includes('if (contractCompleted)')) completedEffect = node.arguments[0].getText(ast);
  if (ts.isJsxElement(node) && node.openingElement.tagName.getText(ast) === 'Form.Item'
      && /name="task(?:90|60|30|0)d"/.test(node.openingElement.getText(ast))) completedControls.push(node.getText(ast));
  if (ts.isCallExpression(node) && node.expression.getText(ast) === 'useEffect'
      && node.arguments[0]?.getText(ast).includes('topScrollRef.current')) effect = node.arguments[0].getText(ast);
  if (ts.isJsxOpeningElement(node) || ts.isJsxSelfClosingElement(node)) {
    const props = Object.fromEntries(node.attributes.properties.filter(p => ts.isJsxAttribute(p))
      .map(p => [p.name.getText(ast), p.initializer?.getText(ast)]));
    if (node.tagName.getText(ast) === 'Button' && props.onClick) buttons.set(props.onClick, props);
    if (node.tagName.getText(ast) === 'Table') table = props;
  }
  ts.forEachChild(node, visit);
}
visit(ast);
assert.equal(completedControls.length, 4);
assert(completedControls.every(control => control.includes('disabled={contractCompleted}')));
assert(source.includes("React.useSyncExternalStore(modalForm.__subscribe, () => modalForm.getFieldValue('focus') === '已完成'"));
assert(completedEffect);
for (const completed of [true, false]) {
  const values = { task90d: undefined, task60d: '否', task30d: '', task0d: '是' };
  const run = new Function('contractCompleted', 'modalForm', 'return (' + completedEffect + ')();');
  run(completed, { setFieldsValue: next => Object.assign(values, next) });
  assert.deepEqual(values, completed ? { task90d: '是', task60d: '是', task30d: '是', task0d: '是' }
    : { task90d: undefined, task60d: '否', task30d: '', task0d: '是' });
}
assert(effect && table);
for (const name of ['handleSearch', 'handleReset', 'handleSubmitWeek', 'handleExport', 'handleTemplateExport', 'handleImport', 'handleDelete'])
  assert(buttons.has('{' + name + '}'), 'Missing action: ' + name);
for (const name of ['handleExport', 'handleTemplateExport', 'handleImport'])
  assert.equal(buttons.get('{' + name + '}').icon, undefined, 'Import/export buttons have text only');
assert.equal(table.resizable, '{resizable}', 'Keep column resize callbacks');
assert.match(table.columns, /sorting\.columns\(/, 'Keep header sorting and filtering');
assert.match(table.rowSelection, /selectedRowKeys/);
assert.match(table.scroll, /y: tableBodyHeight/);
assert.match(table.pagination, /pageSizeOpts: \[20, 50, 100\]/);
assert.match(source, /saveColumnWidth\(key, width\)/);
assert.match(source, /fixed: 'right'/);
for (const key of ['crm_contract_col_widths', 'crm_contract_freeze_columns', 'crm_contract_hidden_columns'])
  assert(source.includes(key), 'Keep saved preferences: ' + key);
assert.match(source, /<ColumnVisibilityControl[\s\S]*?onChange=\{setHiddenColumnKeys\}/);
assert.match(source, /<ColumnFreezeControl[\s\S]*?onConfirm=\{confirmFrozenColumns\}/);
assert.match(css, /\.crm-record-workspace \.semi-contract-page\s*\{[^}]*height:\s*100%/);
assert.match(css, /\.crm-record-workspace \.semi-contract-page \.semi-contract-table-wrap\s*\{[^}]*min-height:\s*0/);
assert.match(css, /\.semi-contract-table \.react-resizable-handle\s*\{[^}]*right:\s*0/);
const styles = req('postcss').parse(css);
assert(styles.nodes.some(rule => rule.type === 'rule' && rule.selectors.includes('.ant-layout-content.crm-record-workspace')
  && rule.nodes.some(node => node.prop === 'overflow' && node.value === 'hidden')), 'Fixed workspaces keep the outer page from scrolling, including grouped selectors');
const topScrollRules = [];
styles.walkRules('.semi-contract-top-scroll', rule => topScrollRules.push(rule));
assert(topScrollRules.some(rule => rule.nodes.some(node => node.prop === 'overflow-x' && ['auto', 'scroll'].includes(node.value))),
  'The optional top track uses native overflow; fixed-height workspaces can hide the duplicate track');

// Execute the actual page effect against measured DOM values, including scrollbar width.
const element = () => ({ style: {}, scrollLeft: 0, events: {},
  addEventListener(name, fn) { this.events[name] = fn; },
  removeEventListener(name) { delete this.events[name]; },
});
const track = element();
const top = { ...element(), hidden: true, firstElementChild: track };
const body = { ...element(), clientWidth: 1000, scrollWidth: 1000 };
const header = { offsetHeight: 42 };
const pagination = { offsetHeight: 44 };
let available = 800, height, resize, disconnected = false;
const observed = [];
const wrap = {
  get clientHeight() { return available - (top.hidden ? 0 : 8); },
  querySelector(selector) { return { '.semi-table-body': body, '.semi-table-header': header,
    '.semi-table-pagination-outer': pagination }[selector]; },
};
const compiled = req('esbuild').transformSync('const effect = ' + effect, { loader: 'ts', format: 'cjs' }).code;
const cleanup = new Function('topScrollRef', 'tableWrapRef', 'setTableBodyHeight', 'ResizeObserver',
  compiled + '\nreturn effect();')({ current: top }, { current: wrap }, value => { height = value; },
  class {
    constructor(fn) { resize = fn; }
    observe(value) { observed.push(value); }
    disconnect() { disconnected = true; }
  });
assert.deepEqual(observed, [wrap, body, header, pagination]);
for (const [viewport, content, hidden] of [[1000, 1000, true], [1000, 1001, true],
  [700, 1000, false], [1000, 1400, false], [1600, 1400, true]]) {
  body.clientWidth = viewport;
  body.scrollWidth = content;
  resize();
  assert.equal(top.hidden, hidden, 'fit / 1px tolerance / narrow / dragged wider / restored width');
  assert.equal(top.style.width, viewport + 'px', 'Top track must match the actual body viewport');
  assert.equal(track.style.width, content + 'px');
  assert.equal(height, available - (hidden ? 0 : 8) - header.offsetHeight - pagination.offsetHeight);
}
for (const newAvailable of [500, 440, 800]) {
  available = newAvailable; // toolbar wrapping, dashboard drill-down, restored viewport
  resize();
  assert.equal(height, available - 86);
}
body.clientWidth = 700; body.scrollWidth = 1400; resize();
top.scrollLeft = 120; top.events.scroll(); assert.equal(body.scrollLeft, 120);
body.scrollLeft = 240; body.events.scroll(); assert.equal(top.scrollLeft, 240);
cleanup();
assert(disconnected);
assert.deepEqual(top.events, {}); assert.deepEqual(body.events, {});
console.log('PASS: contract UI keeps actions, resize, sort/filter, selection, freeze/visibility and 20/50/100 pagination; measured heights, overflow visibility and scroll sync pass.');

