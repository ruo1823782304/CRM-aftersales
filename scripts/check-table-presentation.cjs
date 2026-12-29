// Execute the real alignment code with deterministic text metrics; no browser/build/database.
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const { createRequire } = require('node:module');
const req = createRequire(path.resolve(__dirname, '../frontend/package.json'));
const source = fs.readFileSync(path.resolve(__dirname, '../frontend/src/components/TablePresentation.tsx'), 'utf8');
const compiled = req('esbuild').transformSync(source, { loader: 'tsx', format: 'cjs' }).code;
const loaded = { exports: {} };
new Function('require', 'module', 'exports', compiled)(name => {
  assert.equal(name, 'react');
  return { useEffect() {} };
}, loaded, loaded.exports);
const { alignTableNumbers, observeTablePresentation } = loaded.exports;

const cell = (text, options = {}) => ({ textContent: text, clientWidth: 260, colSpan: 1, rowSpan: 1,
  attrs: {}, vars: {}, nodes: [{ textContent: text, scale: 8 }],
  setAttribute(key, value) { this.attrs[key] = value; },
  removeAttribute(key) { delete this.attrs[key]; },
  hasAttribute(key) { return key in this.attrs; },
  querySelector(selector) { return this.editable || (this.badge && selector.includes('[data-crm-number-badge]')) ? {} : null; },
  ...options,
  get style() { return { setProperty: (key, value) => { this.vars[key] = value; } }; },
});
const row = (...cells) => ({ cells, clientHeight: 38 });
const table = (...rows) => ({ tBodies: [{ rows }], clientWidth: 1000, isConnected: true });
global.NodeFilter = { SHOW_TEXT: 4 };
global.getComputedStyle = () => ({ paddingLeft: '12px', paddingRight: '12px' });
let tableList = [];
let mutation, resized, fontRefresh, raf;
let disconnects = 0, unobserved = 0;
global.document = {
  body: {},
  querySelectorAll: () => tableList,
  createTreeWalker(cell) { let i = 0; return { nextNode: () => cell.nodes[i++] || null }; },
  createRange() { return {
    selectNodeContents(node) { this.node = node; this.end = node.textContent.length; },
    setEnd(node, offset) { this.end = offset; },
    getBoundingClientRect() { return { width: this.end * this.node.scale }; },
  }; },
  fonts: { addEventListener(_, fn) { fontRefresh = fn; }, removeEventListener() { fontRefresh = null; } },
};
global.requestAnimationFrame = fn => { raf = fn; return 1; };
global.cancelAnimationFrame = () => { raf = null; };
global.ResizeObserver = class {
  constructor(fn) { resized = fn; }
  observe() {}
  unobserve() { unobserved++; }
  disconnect() { disconnects++; }
};
global.MutationObserver = class {
  constructor(fn) { mutation = fn; }
  observe() {}
  disconnect() { disconnects++; }
};
global.Element = class {};
const flush = () => { const fn = raf; raf = null; fn?.(); };
const indent = cell => parseFloat(cell.vars['--crm-number-indent']);
const aligned = cell => cell.hasAttribute('data-crm-number');

const amounts = ['17,914,300', '17,084,729.73', '1,543,000', '36,542,029.73'].map(value => cell(value));
// The bold summary must participate in the width, rather than just counting characters.
amounts.at(-1).nodes[0].scale = 9;
const categories = ['非专职商务', '标准维护', '制度升级', '合计'].map(value => cell(value));
const grid = table(...amounts.map((value, i) => row(categories[i], value)));
const original = amounts.map(value => value.textContent);
alignTableNumbers(grid);
assert(amounts.every(aligned));
assert(categories.every(value => !aligned(value)));
assert(amounts.every(value => indent(value) === 59.5), 'Center the widest rendered number, left-align the whole column');
assert.deepEqual(amounts.map(value => value.textContent), original, 'Decimals, separators and values are unchanged');

const signs = [cell('↑ 3,133,641.62'), cell('↓ -813,800.00'), cell('0.00'), cell('-')];
alignTableNumbers(table(...signs.map(value => row(value))));
assert.equal(indent(signs[0]) + 16, indent(signs[1]) + 24);
assert.equal(indent(signs[0]) + 16, indent(signs[2]), 'Arrows and minus signs precede the aligned first digit');
assert(!aligned(signs[3]), 'Placeholders stay centered');
amounts.forEach(value => { value.clientWidth = 80; });
alignTableNumbers(grid);
assert(amounts.every(value => indent(value) === 0), 'Narrow columns never get a negative indent');
amounts.forEach(value => { value.clientWidth = 360; });
alignTableNumbers(grid);
assert(amounts.every(value => indent(value) === 109.5), 'Resizing/zoom recomputes from actual cell width');

const mergedAmounts = [cell('5'), cell('100'), cell('105')];
const merged = table(row(cell('分类', { rowSpan: 2 }), cell('A'), mergedAmounts[0]),
  row(cell('B'), mergedAmounts[1]), row(cell('合计', { colSpan: 2 }), mergedAmounts[2]));
alignTableNumbers(merged);
assert(mergedAmounts.every(aligned), 'Merged categories and colspan summaries keep logical column positions');
assert(mergedAmounts.every(value => indent(value) === 106));
const footer = cell('105');
merged.tFoot = { rows: [row(cell('合计', { colSpan: 2 }), footer)] };
alignTableNumbers(merged);
assert(aligned(footer), 'Native summary footer uses the same number column');
const input = cell('100', { editable: true });
const date = cell('2026-12-10');
alignTableNumbers(table(row(input, date)));
assert(!aligned(input) && !aligned(date), 'Editors and dates retain their content semantics');
const badge = cell('1', { badge: true, attrs: { 'data-crm-number': '' } });
alignTableNumbers(table(row(badge)));
assert(!aligned(badge), 'Completion badges keep their centered box instead of a text-only indent that adds ellipsis');
const completion = { exports: {} };
new Function('require', 'module', 'exports', req('esbuild').transformSync(
  fs.readFileSync(path.resolve(__dirname, '../frontend/src/pages/CustomerCare/completionTag.tsx'), 'utf8'),
  { loader: 'tsx', format: 'cjs' }).code)(req, completion, completion.exports);
for (const [frequency, actual] of [[1, 0], [1, 1], [1, 2], [4, 1], [4, 4], [10, 12]]) {
  const tag = completion.exports.renderCompletionCountTag(frequency, actual);
  assert.equal(tag.props['data-crm-number-badge'], true, 'Both customer service lists share the badge marker');
  assert.equal(tag.props.children, actual);
  assert.equal(tag.props.style.justifyContent, 'center');
}
amounts[0].textContent = amounts[0].nodes[0].textContent = '待核实';
alignTableNumbers(grid);
assert(amounts.every(value => !aligned(value)), 'Changing a numeric column to mixed text clears stale alignment');

tableList = [merged];
const cleanup = observeTablePresentation();
flush();
mergedAmounts.forEach(value => { value.clientWidth = 300; });
resized([{ target: merged }]);
flush();
assert.equal(indent(mergedAmounts[0]), 126);
mergedAmounts[0].textContent = mergedAmounts[0].nodes[0].textContent = '10000';
const target = new global.Element();
target.closest = () => merged;
mutation([{ target, type: 'characterData' }]);
flush();
assert.equal(indent(mergedAmounts[1]), 118, 'Rendered data changes trigger remeasurement');
fontRefresh();
flush();
merged.isConnected = false;
tableList = [];
mutation([]);
assert.equal(unobserved, 1, 'Detached tables do not retain resize observers');
cleanup();
assert.equal(disconnects, 2);
assert.equal(fontRefresh, null);

const css = fs.readFileSync(path.resolve(__dirname, '../frontend/src/global.css'), 'utf8');
assert.match(css, /@layer crm-table-presentation/);
assert.match(css, /padding-inline: clamp\(6px, 0\.65vw, 12px\)/);
assert.match(css, /text-indent: var\(--crm-number-indent\)/);
assert.match(css, /\.ant-table-column-sorters, \.ant-table-filter-column, \.semi-table-operate-wrapper, \.semi-table-column-sorter-wrapper/);
console.log('PASS: centered number blocks, first digits, decimals/signs, bold totals, merged/summary cells, resize/data/font changes and observer cleanup.');
