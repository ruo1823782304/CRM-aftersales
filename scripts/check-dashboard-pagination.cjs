// Real Semi pagination + shared adapter + dashboard state. No browser/server/build/database.
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const { createRequire } = require('node:module');
const root = path.resolve(__dirname, '..');
const req = createRequire(path.join(root, 'frontend/package.json'));
const esbuild = req('esbuild');
const ts = req('typescript');
const React = req('react');
require.extensions['.css'] = () => {};
const SemiTable = req(path.join(path.dirname(req.resolve('@douyinfe/semi-ui')), 'table/Table.js')).default;
const read = name => fs.readFileSync(path.join(root, 'frontend/src', name), 'utf8');
const adapter = read('components/FreezableTable.tsx');
const ast = ts.createSourceFile('adapter.tsx', adapter, ts.ScriptTarget.Latest, true, ts.ScriptKind.TSX);
let initializer;
function visit(node) {
  if (ts.isVariableDeclaration(node) && node.name.getText(ast) === 'mapPaginationForSemi') initializer = node.initializer.getText(ast);
  ts.forEachChild(node, visit);
}
visit(ast);
assert(initializer);
const js = esbuild.transformSync(`module.exports = ${initializer}`, { loader: 'ts', format: 'cjs' }).code;
const mapping = { exports: {} };
new Function('module', 'exports', js)(mapping, mapping.exports);
const mapPagination = mapping.exports;
let state = [], cursor = 0, effects = [], freezableElement;
const viewport = { clientWidth: 1000 };
let measureWidth, disconnected = false;
global.ResizeObserver = class {
  constructor(callback) { measureWidth = callback; }
  observe(element) { assert.equal(element, viewport); }
  disconnect() { disconnected = true; }
};
const hooks = { ...React, useRef: () => ({ current: { querySelector: () => viewport } }), useMemo: calculate => calculate(),
  useEffect: effect => effects.push(effect), useState(initial) {
    const index = cursor++;
    if (!(index in state)) state[index] = typeof initial === 'function' ? initial() : initial;
    return [state[index], next => { state[index] = typeof next === 'function' ? next(state[index]) : next; }];
  } };
const compiled = esbuild.transformSync(read('pages/Dashboard/components/ContractDataTable.tsx'), { loader: 'tsx', format: 'cjs', jsx: 'transform' }).code;
const loaded = { exports: {} };
new Function('require', 'module', 'exports', compiled)(name => name === 'react' ? hooks
  : name.endsWith('/SemiDataPage') ? { SemiDataPage: 'page', SemiTableCard: 'card' }
  : { __esModule: true, default: 'FreezableTable' }, loaded, loaded.exports);
const rows = Array.from({ length: 87 }, (_, index) => ({ key: String(index + 1), value: index + 1 }));
let currentRows = rows;
const all = node => !node || typeof node !== 'object' ? [] : Array.isArray(node) ? node.flatMap(all) : [node, ...all(node.props?.children)];
function render() {
  cursor = 0; effects = [];
  const tree = loaded.exports.default({ tableKey: 'pagination-check', columns: [{ key: 'value', dataIndex: 'value', title: '记录', width: 150, sorter: (a, b) => a.value - b.value }], rows: currentRows });
  freezableElement = all(tree).find(node => node.type === 'FreezableTable');
  const props = freezableElement.props;
  return new SemiTable({ ...SemiTable.defaultProps, ...props, pagination: mapPagination(props.pagination) });
}
let table = render();
assert.equal(table.state.dataSource[0].value, 1);
for (const page of [2, 3, 4, 5, 4, 3, 2, 1]) {
  const pager = table.mergePagination(table.props.pagination);
  assert.equal(typeof pager.onChange, 'function', 'An absent adapter callback must not erase the Semi built-in handler');
  pager.onChange(page, 20);
  table = render();
  assert.equal(table.props.pagination.currentPage, page, 'Controlled page state follows the actual Semi click');
  assert.equal(table.state.dataSource[0].value, (page - 1) * 20 + 1);
  assert.equal(table.state.dataSource.length, page === 5 ? 7 : 20);
}
for (const size of [50, 100, 20]) {
  table.mergePagination(table.props.pagination).onChange(1, size);
  table = render();
  assert.equal(table.props.pagination.pageSize, size);
  assert.equal(table.state.dataSource.length, Math.min(size, 87));
}
table.mergePagination(table.props.pagination).onChange(5, 20);
table = render();
table.foundation._notifyChange(null, null, { dataIndex: 'value', sorter: (a, b) => a.value - b.value, sortOrder: 'descend' }, { changeType: 'sorter' });
table = render();
assert.equal(table.state.dataSource[0].value, 7, 'Sorting applies before selecting page five');
currentRows = rows.slice(0, 3);
render(); effects.forEach(effect => effect());
table = render();
assert.equal(table.props.pagination.currentPage, 1, 'A smaller search result clamps the previous page');
const explicit = () => {};
assert.equal(mapPagination({ current: 2, pageSize: 20, onChange: explicit }).onChange, explicit, 'Keep existing business-page callbacks');
assert.equal(mapPagination(false), false);

// A body-width change must not remount FreezableTable and reset its measured height.
currentRows = rows;
table = render();
table.mergePagination(table.props.pagination).onChange(3, 20);
render();
const cleanup = effects[0]();
render();
const stableKey = freezableElement.key;
const layoutKey = freezableElement.props.columnLayoutKey;
assert.notEqual(layoutKey, undefined, 'Only the inner Semi table reinitializes cached column widths');
for (const width of [1001, 1000, 1001, 1000]) {
  viewport.clientWidth = width; measureWidth(); render();
  assert.equal(freezableElement.props.columnLayoutKey, layoutKey, 'Ignore 1px zoom-rounding jitter');
}
for (const width of [994, 700, 1600]) {
  viewport.clientWidth = width; measureWidth(); render();
  assert.equal(freezableElement.key, stableKey, 'Scrollbar/viewport changes retain the height-owning component');
  assert.equal(freezableElement.props.columnLayoutKey, width, 'Reinitialize Semi cached widths for real viewport changes');
  assert(Math.abs(freezableElement.props.scrollX - width) < 0.01, 'Columns fill the actual body viewport');
  assert.equal(freezableElement.props.pagination.current, 3, 'Width changes preserve the current page');
  assert.equal(freezableElement.props.columns[0].sortOrder, 'descend');
}
viewport.clientWidth = 0; measureWidth(); render();
assert.equal(freezableElement.props.columnLayoutKey, 1600, 'Hidden drawers retain their previous width');
cleanup(); assert(disconnected);
console.log('PASS: real Semi pagination/sorting, search bounds, zoom-rounding stability and width reinitialization without resetting outer table height/page state');
