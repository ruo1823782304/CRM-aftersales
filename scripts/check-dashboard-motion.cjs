// Node-only motion checks: no browser, application build, restart or business database.
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const { createRequire } = require('node:module');
const frontend = path.resolve(__dirname, '../frontend');
const req = createRequire(path.join(frontend, 'package.json'));
const React = req('react');
const read = file => fs.readFileSync(path.join(frontend, 'src/pages/Dashboard', file), 'utf8');
function load(file, hooks = React, extra = {}) {
  const code = req('esbuild').transformSync(read(file), { loader: 'tsx', format: 'cjs', jsx: 'transform' }).code;
  const mod = { exports: {} };
  new Function('require', 'module', 'exports', code)(name => {
    if (name === 'react') return hooks;
    if (extra[name]) return extra[name];
    if (name.endsWith('/businessDates')) return { formatBusinessDate: value => value?.slice(0, 10) };
    return { __esModule: true, default: name };
  }, mod, mod.exports);
  return mod.exports;
}
function all(node) {
  return !node || typeof node !== 'object' ? [] : Array.isArray(node) ? node.flatMap(all)
    : [node, ...all(node.props?.children), ...all(node.props?.items?.map(item => item.children))];
}
function text(node) {
  return node == null || typeof node === 'boolean' ? '' : typeof node !== 'object' ? String(node)
    : Array.isArray(node) ? node.map(text).join('') : text(node.props?.children);
}

let effect, indicator = null, observer, active;
const buttons = [];
const container = { clientWidth: 400, scrollLeft: 0,
  querySelector: () => active, querySelectorAll: () => buttons };
global.ResizeObserver = class {
  constructor(callback) { this.callback = callback; this.targets = []; observer = this; }
  observe(target) { this.targets.push(target); }
  disconnect() { this.disconnected = true; }
};
const selector = load('components/ModuleSelector.tsx', { ...React,
  useRef: () => ({ current: container }), useLayoutEffect: callback => { effect = callback; },
  useState: () => [indicator, update => { indicator = typeof update === 'function' ? update(indicator) : update; }],
});
buttons.push(...selector.MODULES.map((_, i) => ({ offsetLeft: 3 + i * 98, offsetWidth: 96, offsetHeight: 36 })));
const changed = [];
function renderSelector(index) {
  active = buttons[index];
  return selector.default({ value: selector.MODULES[index].key, onChange: value => changed.push(value) });
}
renderSelector(0);
let cleanup = effect();
assert.deepEqual(indicator, { left: 3, width: 96, height: 36 });
assert.deepEqual(observer.targets, [container, ...buttons], 'Recheck sidebar/container width and every label width');
let tree = renderSelector(0);
assert.equal(tree.props['data-indicator-ready'], true);
assert.equal(all(tree).find(node => node.props?.className === 'module-selector-indicator').props.style.transform, 'translateX(3px)');
assert.equal(all(tree).filter(node => node.type === 'button' && node.props['aria-pressed']).length, 1);
all(tree).find(node => node.type === 'button' && node.props.children === '开票').props.onClick();
assert.deepEqual(changed, ['invoice'], 'Motion does not delay or change module selection');
cleanup(); assert(observer.disconnected);
renderSelector(buttons.length - 1); cleanup = effect();
assert.equal(indicator.left, buttons.at(-1).offsetLeft, 'Fast switches measure the latest selected module');
assert(container.scrollLeft > 0, 'Narrow navigation keeps the active module visible');
active.offsetWidth = 124; observer.callback();
assert.equal(indicator.width, 124, 'Label/font/viewport changes resize the selected plate');
const unchanged = indicator; observer.callback();
assert.equal(indicator, unchanged, 'Unchanged measurements do not trigger render/observer loops');
cleanup(); renderSelector(0); cleanup = effect();
assert.equal(container.scrollLeft, 0, 'Switching back reveals the first module without moving the page');
container.clientWidth = 1600; container.scrollLeft = 0; observer.callback();
assert.equal(container.scrollLeft, 0, 'Wide navigation needs no extra scrolling');
cleanup();

const skeleton = load('components/DashboardSkeleton.tsx').default;
for (const [moduleType, metrics, sections] of [['contract', 5, 4], ['invoice', 6, 4], ['issue', 7, 3], ['market_promotion', 4, 1]]) {
  tree = skeleton({ moduleType });
  assert.equal(tree.props.role, 'status');
  assert.equal(String(tree.props.children.props['aria-hidden']), 'true', 'Placeholder shapes cannot be read as real values');
  assert.equal(all(tree).filter(node => node.props?.className?.includes('dashboard-skeleton-metric')).length, metrics);
  assert.equal(all(tree).filter(node => node.props?.className === 'dashboard-skeleton-section').length, sections);
  assert(!all(tree).some(node => node.type === 'button'), 'Loading placeholders are not clickable business controls');
}
const opened = [];
const Cards = load('components/DashboardMetricCards.tsx', React, {
  './DashboardDetailContext': { useDashboardDetail: () => detail => opened.push(detail) },
}).default;
const values = [1234.56, 0, -12.34, null, undefined, NaN, 9];
const metrics = values.map((value, index) => ({ key: String(index), label: '指标', value, unit: '元',
  detail: { moduleType: 'contract', metricKey: String(index), title: '明细' } }));
tree = Cards({ metrics, selectedMetricKey: '2' });
const cards = all(tree).filter(node => node.props?.className?.startsWith('dashboard-metric-card '));
assert.deepEqual(cards.map(card => card.props.style.animationDelay), ['0ms', '25ms', '50ms', '75ms', '100ms', '125ms', '125ms']);
assert(text(cards[0]).includes('1,234.56元'));
assert(text(cards[1]).includes('0元'));
assert(text(cards[2]).includes('-12.34元'));
for (const card of cards.slice(3, 6)) assert(text(card).includes('—元'), 'Missing/invalid data is not animated into a fabricated zero');
const selectedButton = all(cards[2]).find(node => node.type === 'button' && node.props['aria-pressed']);
selectedButton.props.onClick({ stopPropagation() {} });
assert.equal(opened.at(-1), metrics[2].detail, 'Selected indicators still use the original detail request');

let focused = false, cleared = false;
const workspace = load('components/DashboardWorkspace.tsx', { ...React,
  useState: () => [metrics[2].detail, value => { cleared = value === null; }],
  useRef: () => ({ current: { querySelector: () => ({ focus: options => { focused = options.preventScroll; } }) } }),
}, {
  antd: { Collapse: 'collapse' },
  './DashboardQuery': { useDashboardQuery: () => ({ filters: {}, scope: '范围' }) },
  './DashboardDetailContext': { DashboardDetailProvider: 'provider', useDashboardDetail: () => () => {} },
});
tree = workspace.WorkspaceMetrics({ metrics });
all(tree).find(node => node.type === './DashboardClassification').props.onClose();
assert(focused && cleared, 'Closing classification restores focus to its metric without jumping the page');

const css = read('styles/dashboard.css');
assert.match(css, /\.module-selector\s*\{[^}]*overflow-x:\s*auto/s);
assert.match(css, /\.module-selector-indicator\s*\{[^}]*pointer-events:\s*none/s);
assert.match(css, /@keyframes dashboard-content-arrive\s*\{ from \{ opacity: 0; \} to \{ opacity: 1; \} \}/,
  'Entry fades must not transform ancestors of sticky tables');
const reducedMotion = css.slice(css.indexOf('@media (prefers-reduced-motion: reduce)'), css.indexOf('@media (max-width: 1200px)'));
assert.doesNotMatch(reducedMotion, /animation(?:-name)?:\s*none\s*!important/, 'Semi Select commits its value after the close animation; reduced motion must preserve animationend');
assert.match(reducedMotion, /animation-duration:\s*0\.01ms\s*!important/);
assert.match(reducedMotion, /animation-iteration-count:\s*1\s*!important/);
assert.match(reducedMotion, /animation-delay:\s*0s\s*!important/);
assert.match(reducedMotion, /transition-duration:\s*0\.01ms\s*!important/);
assert.match(css, /\.dashboard-inline-analysis[^}]*\.ant-collapse-header\s*\{ display: none;/);
for (const file of ['components/ContractPanel.tsx', 'components/DashboardWorkspace.tsx']) {
  const source = read(file);
  assert.match(source, /<DashboardSkeleton moduleType=/, `${file}: loading shape is actually connected`);
  assert.match(source, /className="dashboard-content-enter"/, `${file}: real data fades in`);
  assert.match(source, /<Collapse className="dashboard-inline-analysis" ghost activeKey=\{selection \? \['analysis'\] : \[\]\}/,
    `${file}: classification opens through the existing Collapse height motion`);
}
console.log('PASS: measured module navigation, resize/cleanup, narrow/wide scroll, skeletons, accurate values, original drilldown and reduced motion');
