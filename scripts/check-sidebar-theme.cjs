// Run: node scripts/check-current.cjs check-sidebar-theme.cjs (no browser/network/build).
const assert = require('node:assert/strict');
const fs = require('node:fs');
const ts = require('../frontend/node_modules/typescript');
const source = fs.readFileSync('frontend/src/layouts/MainLayout.tsx', 'utf8');
const javascript = ts.transpileModule(source, { compilerOptions: { jsx: ts.JsxEmit.React, module: ts.ModuleKind.CommonJS, target: ts.ScriptTarget.ES2020 } }).outputText;
const createElement = (type, props, ...children) => ({ type, props: { ...props, children } });
const find = (node, type) => !node || typeof node !== 'object' ? undefined : node.type === type ? node
  : (Array.isArray(node) ? node : node.props?.children || []).map(child => find(child, type)).find(Boolean);
const tick = async () => { for (let i = 0; i < 6; i++) await Promise.resolve(); };
function harness(roleLevel, serverTheme = 'original') {
  const states = [], deps = [], cleanups = [], effects = [], reads = [], saves = [], navigation = [];
  const windowEvents = new Map(), documentEvents = new Map();
  const location = { pathname: '/contract/list', key: 'start' };
  const permission = { roleLevel, currentUserId: 20, loaded: true };
  const document = { hidden: false, addEventListener: (key, fn) => documentEvents.set(key, fn), removeEventListener: key => documentEvents.delete(key) };
  const window = { addEventListener: (key, fn) => windowEvents.set(key, fn), removeEventListener: key => windowEvents.delete(key) };
  let cursor = 0, holdRead = false, failedSave = false, heldSave;
  const React = {
    createElement,
    useState: initial => { const index = cursor++; if (!(index in states)) states[index] = initial; return [states[index], value => states[index] = typeof value === 'function' ? value(states[index]) : value]; },
    useRef: value => { const index = cursor++; return states[index] ||= { current: value }; },
    useMemo: fn => { cursor++; return fn(); },
    useEffect: (fn, next = []) => { const index = cursor++; if (!deps[index] || next.some((value, i) => deps[index][i] !== value)) { cleanups[index]?.(); deps[index] = next; effects.push(() => cleanups[index] = fn()); } },
  };
  const modules = {
    react: React,
    'react-router-dom': { Outlet: 'Outlet', useLocation: () => location, useNavigate: () => key => navigation.push(key) },
    antd: { Layout: { Header: 'Header', Sider: 'Sider', Content: 'Content' }, Menu: 'Menu', Badge: 'Badge', Avatar: 'Avatar', Dropdown: 'Dropdown', Space: 'Space', Typography: { Text: 'Text' }, App: { useApp: () => ({ message: {} }) }, ConfigProvider: 'ConfigProvider' },
    '@ant-design/icons': new Proxy({}, { get: (_, key) => key }),
    '../contexts/PermissionContext': { usePermission: () => permission },
    '../api/auth': { getInfo: () => Promise.resolve({ user: {} }) },
    '../api/todo': { listTodos: () => Promise.resolve({ total: 0 }) },
    '../api/appearance': {
      getSidebarTheme: () => new Promise(resolve => { reads.push({ resolve }); if (!holdRead) resolve({ data: serverTheme }); }),
      saveSidebarTheme: theme => { saves.push(theme); return failedSave ? Promise.reject(new Error('save failed')) : heldSave || Promise.resolve(); },
    },
  };
  const exports = {};
  new Function('require', 'exports', 'window', 'document', 'React', javascript + '; exports.renderLayout = MainLayoutContent;')(
    name => modules[name] || new Proxy({}, { get: (_, key) => key }), exports, window, document, React);
  const render = () => { cursor = 0; const tree = exports.renderLayout(); while (effects.length) effects.shift()(); return tree; };
  return { render, reads, saves, windowEvents, documentEvents, document, location, navigation,
    holdReads: () => holdRead = true, failSave: () => failedSave = true,
    holdSave: () => { let resolve; heldSave = new Promise(done => resolve = done); return resolve; },
    cleanup: () => cleanups.forEach(fn => typeof fn === 'function' && fn()) };
}
const picker = tree => find(find(tree, 'Sider'), 'Dropdown');
const theme = tree => find(tree, 'Sider').props['data-sidebar-theme'];
(async () => {
  for (const role of ['admin', 'staff', 'sysadmin', 'data_entry', 'director', 'manager', 'team_lead']) {
    const app = harness(role, 'graphite'); app.render(); await tick(); let tree = app.render();
    assert.equal(theme(tree), 'graphite', `${role}: all users read the global theme`);
    assert.equal(Boolean(picker(tree)), role === 'admin', `${role}: admin-only picker`);
    assert(!find(find(tree, 'ConfigProvider'), 'Header'), '局部主题不能包裹顶部栏');
    assert(find(tree, 'Header') && find(tree, 'Content'), '原工作区保留');
    const before = app.reads.length; app.windowEvents.get('focus')(); app.documentEvents.get('visibilitychange')(); await tick();
    assert.equal(app.reads.length, before + 1, '窗口切回与可见事件合并读取');
    app.document.hidden = true; app.windowEvents.get('focus')(); assert.equal(app.reads.length, before + 1, '隐藏窗口不读');
    app.document.hidden = false; app.location.pathname = '/issue/list'; app.render(); await tick();
    assert.equal(app.reads.length, before + 2, '切页读取全局配色'); app.cleanup();
    assert.equal(app.windowEvents.size + app.documentEvents.size, 0, '离开后清理事件');
  }
  const app = harness('admin'); let tree = app.render(); await tick(); tree = app.render();
  assert.equal(theme(tree), 'original');
  assert.equal(find(tree, 'ConfigProvider').props.theme, undefined, '原版不覆盖任何主题 token');
  assert.equal(find(tree, 'Sider').props.style.background, 'linear-gradient(180deg, #001529 0%, #002140 100%)');
  assert.deepEqual(picker(tree).props.menu.items.map(item => item.key), ['original', 'blue', 'graphite']);
  app.holdReads(); app.windowEvents.get('focus')(); const stale = app.reads.at(-1);
  await picker(tree).props.menu.onClick({ key: 'blue' }); tree = app.render(); assert.equal(theme(tree), 'blue');
  assert.equal(find(tree, 'Sider').props.style.background, '#ffffff', '浅雾蓝使用表单白底');
  assert.deepEqual(find(tree, 'ConfigProvider').props.theme.components.Menu, {
    darkItemBg: '#ffffff', darkSubMenuItemBg: 'transparent', darkPopupBg: '#ffffff',
    darkItemColor: '#4b5563', darkItemHoverColor: '#4b5563', darkItemHoverBg: '#f5f7fa',
    darkItemSelectedColor: '#1890ff', darkItemSelectedBg: '#edf5ff',
  }, '浅雾蓝沿用白灰表单配色，仅选中项强调蓝色');
  assert.equal(find(find(tree, 'Sider'), 'Text').props.style.color, '#1f2933', '系统标题使用深灰');
  assert.equal(find(picker(tree), 'button').props.style.color, '#667085', '配色入口使用次要文字色');
  stale.resolve({ data: 'graphite' }); await tick(); tree = app.render(); assert.equal(theme(tree), 'blue', '旧读响应不覆盖新保存');
  await picker(tree).props.menu.onClick({ key: 'mint' }); assert.deepEqual(app.saves, ['blue'], '只允许三种配色');
  await picker(tree).props.menu.onClick({ key: 'original' }); tree = app.render();
  assert.equal(theme(tree), 'original'); assert.equal(find(tree, 'ConfigProvider').props.theme, undefined);
  await picker(tree).props.menu.onClick({ key: 'graphite' }); tree = app.render(); app.failSave();
  assert.deepEqual(find(tree, 'ConfigProvider').props.theme.components.Menu, {
    darkItemBg: '#232b39', darkSubMenuItemBg: 'transparent', darkPopupBg: '#232b39',
    darkItemColor: '#d4dce9', darkItemHoverColor: '#b4d2ff', darkItemHoverBg: '#303b4e',
    darkItemSelectedColor: '#b4d2ff', darkItemSelectedBg: '#344862',
  }, '石墨灰所有菜单配色保持不变');
  assert.equal(find(find(tree, 'Sider'), 'Text').props.style.color, '#d4dce9');
  assert.equal(find(picker(tree), 'button').props.style.color, '#d4dce9');
  await picker(tree).props.menu.onClick({ key: 'blue' }); assert.equal(theme(app.render()), 'graphite', '保存失败保留已保存配色');
  const menu = find(tree, 'Menu'); menu.props.onClick({ key: '/payment/list' }); assert.deepEqual(app.navigation, ['/payment/list']);
  const moving = harness('admin'); moving.render(); await tick(); const resolveSave = moving.holdSave();
  const saving = picker(moving.render()).props.menu.onClick({ key: 'blue' });
  moving.location.pathname = '/issue/list'; moving.render(); resolveSave(); await saving;
  assert.equal(theme(moving.render()), 'blue', '保存过程中切页仍应用已保存配色'); moving.cleanup();
  assert(!/setInterval|setTimeout|crm-sidebar-theme:/.test(source), '无轮询、延时请求或个人配色存储');
  const css = fs.readFileSync('frontend/src/global.css', 'utf8');
  const addition = css.slice(css.indexOf('/* ---------- 仅侧栏的新配色'), css.indexOf('/* ---------- 顶部导航栏', css.indexOf('/* ---------- 仅侧栏的新配色')));
  for (const selector of addition.replace(/\/\*[\s\S]*?\*\//g, '').matchAll(/([^{}]+)\{/g)) assert(selector[1].trim().startsWith('.crm-sidebar'), '新增CSS仅作用于侧栏');
  const blueRules = require('../frontend/node_modules/postcss').parse(addition).nodes.filter(node => node.type === 'rule' && node.selector.startsWith(".crm-sidebar[data-sidebar-theme='blue']"));
  for (const rule of blueRules) {
    assert(rule.selectors.every(selector => selector.startsWith(".crm-sidebar[data-sidebar-theme='blue']")), '文字层级覆盖仅限浅雾蓝');
    assert(rule.nodes.every(node => node.type === 'decl' && ['--crm-sidebar-line', '--crm-sidebar-accent', 'color', 'font-weight'].includes(node.prop)), '浅雾蓝CSS只调整颜色和文字层级');
  }
  assert(blueRules.some(rule => rule.selector.includes('.ant-menu-submenu-selected > .ant-menu-submenu-title') && rule.nodes.some(node => node.prop === 'color' && node.value === '#344054')), '当前父菜单使用深灰而非选中蓝');
  app.cleanup();
  console.log('PASS: global theme/role matrix, admin picker, three palettes, original fallback, no polling, focus/page sync, stale reads, failed saves and unchanged navigation.');
})().catch(error => { console.error(error); process.exitCode = 1; });
