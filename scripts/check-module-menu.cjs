// Run: node scripts/check-module-menu.cjs. No browser or build required.
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const ts = require('../frontend/node_modules/typescript');
const root = path.resolve(__dirname, '..');
const read = name => fs.readFileSync(path.join(root, 'frontend/src', name), 'utf8');
const parse = (name, text) => ts.createSourceFile(name, text, ts.ScriptTarget.Latest, true, ts.ScriptKind.TSX);
const layout = read('layouts/MainLayout.tsx');
const menuSource = parse('menu.tsx', layout).statements
  .filter(node => ts.isFunctionDeclaration(node) && ['getItem', 'buildMenuItems'].includes(node.name?.text))
  .map(node => node.getText()).join('\n');
const icons = [...new Set([...menuSource.matchAll(/<([A-Z]\w*)\s*\/>/g)].map(match => match[1]))];
const javascript = ts.transpileModule(menuSource, { compilerOptions: { jsx: ts.JsxEmit.React } }).outputText;
const buildMenu = new Function('React', ...icons, `${javascript}; return buildMenuItems;`)(
  { createElement: () => null }, ...icons);
const routes = new Map();
function visit(node) {
  if (ts.isJsxSelfClosingElement(node) && node.tagName.getText() === 'Route') {
    const route = node.attributes.properties.find(attr => attr.name?.getText() === 'path')?.initializer;
    if (route && ts.isStringLiteral(route)) routes.set(route.text, node);
  }
  ts.forEachChild(node, visit);
}
visit(parse('App.tsx', read('App.tsx')));
function allowed(route, permission) {
  let allow;
  function find(node) {
    if (ts.isJsxAttribute(node) && node.name.getText() === 'allow') allow = node.initializer.expression.getText();
    ts.forEachChild(node, find);
  }
  find(routes.get(route));
  assert.ok(allow, `Missing route guard: ${route}`);
  return new Function('p', `return (${allow})(p);`)(permission);
}
const leaderRoles = ['admin', 'data_entry', 'sysadmin', 'director', 'manager', 'team_lead'];
for (const roleLevel of [...leaderRoles, 'staff', 'unknown']) {
  // Stale permission flags must not expose staff-only forbidden modules.
  const permission = { roleLevel, isLeader: leaderRoles.includes(roleLevel), canAiAgent: true,
    canDepartmentReport: true, canSystemSettings: true, loaded: true };
  const menu = buildMenu(permission);
  const keys = menu.map(item => item.key);
  assert.equal(keys.indexOf('/short-goal'), keys.indexOf('/business-promotion') + 1, '短目标紧随商务推广');
  assert.equal(allowed('short-goal', permission), true, `${roleLevel}: short goals available to everyone`);
  assert.equal(keys.includes('/department-report'), permission.isLeader, roleLevel);
  for (const key of ['/task-summary', '/data-maintenance'])
    assert.equal(keys.includes(key), true, `${roleLevel}: ${key}`);
  assert.deepEqual(menu.find(item => item.key === '/data-maintenance').children.map(item => item.key),
    ['/data-maintenance/completed', '/data-maintenance/forecast', '/data-maintenance/sign-forecast',
      ...(permission.isLeader ? ['/data-maintenance/customers'] : [])]);
  assert.deepEqual(menu.find(item => item.key === '/task-summary').children.map(item => item.key),
    ['/task-summary/weekly', '/task-summary/completed-analysis', '/task-summary/forecast-analysis',
      ...(permission.isLeader ? ['/task-summary/ai-audit'] : [])]);
  assert.equal(keys.includes('/todo'), ['admin', 'data_entry'].includes(roleLevel));
  assert.ok(!keys.includes('/task-summary/ai-audit'), 'AI must be a child menu');
  assert.ok(keys.includes('/task-dispatch'), `${roleLevel}: task processing available to everyone`);
  const tasks = menu.find(item => item.key === '/task-dispatch').children;
  assert.deepEqual(tasks.map(item => item.label), ['我的任务', '任务台账',
    ...(permission.isLeader ? ['任务下发'] : [])]);
  assert.deepEqual(tasks.map(item => item.key), ['/task-dispatch/mine', '/task-dispatch/ledger',
    ...(permission.isLeader ? ['/task-dispatch/assign'] : [])]);
  if (permission.isLeader) {
    assert.equal(keys.indexOf('/data-maintenance'), keys.indexOf('/task-summary') + 1);
    assert.equal(keys.indexOf('/contract'), keys.indexOf('/data-maintenance') + 1);
    const children = menu.find(item => item.key === '/task-summary').children.map(item => item.key);
    assert.ok(children.includes('/task-summary/ai-audit'));
    assert.ok(!children.includes('/task-summary/data-query'), 'Removed data query must not appear for any role');
  }
  for (const route of ['task-dispatch', 'task-dispatch/mine', 'task-dispatch/ledger'])
    assert.equal(allowed(route, permission), true, `${roleLevel}: route ${route}`);
  for (const route of [
    'task-summary/weekly', 'task-summary/completed-analysis', 'task-summary/forecast-analysis',
    'data-maintenance/completed', 'data-maintenance/forecast', 'data-maintenance/sign-forecast'])
    assert.equal(allowed(route, permission), true, `${roleLevel}: route ${route}`);
  for (const route of ['department-report', 'task-summary/ai-audit/:sessionId?', 'data-maintenance/customers'])
    assert.equal(allowed(route, permission), permission.isLeader, `${roleLevel}: route ${route}`);
  for (const route of ['todo'])
    assert.equal(allowed(route, permission), ['admin', 'data_entry'].includes(roleLevel));
  assert.equal(allowed('task-dispatch/assign', permission), permission.isLeader);
  assert.equal(allowed('patch/task', permission), permission.isLeader);
}
assert.ok(!routes.has('task-summary/data-query'), 'Removed data query must have no route');
// Execute just the existing page shell: inspect tab grouping without opening a browser or running effects.
const taskPage = parse('TaskDispatch.tsx', read('pages/TaskDispatch/index.tsx')).statements
  .find(node => ts.isFunctionDeclaration(node) && node.name?.text === 'TaskDispatch').getText().replace('export default ', '');
const components = ['Card', 'Tabs', 'Space', 'Text', 'Select', 'ImportTab', 'PlanTab', 'MineTab', 'LedgerTab', 'PatchTask', 'BusinessPromotionTask', 'MarketResearch'];
const createElement = (type, props, ...children) => ({ type, props: { ...props, children: children.length === 1 ? children[0] : children } });
const renderTasks = new Function('React', 'App', 'usePermission', 'useState', 'useEffect', 'dayjs', ...components,
  ts.transpileModule(taskPage, { compilerOptions: { jsx: ts.JsxEmit.React } }).outputText + '; return TaskDispatch;')(
    { createElement }, { useApp: () => ({ message: {} }) }, () => ({ roleLevel: 'admin' }), value => [value, () => {}], () => {}, () => ({ year: () => 2026 }), ...components);
for (const [view, labels] of Object.entries({ mine: ['我的任务'], ledger: ['任务台账'],
  assign: ['导入分析', '下发计划', '补丁下发', '制度升级推广任务下发', '市场调研推广任务下发'] })) {
  const tabs = renderTasks({ view }).props.children.props;
  assert.deepEqual(tabs.items.map(item => item.label), labels, view);
  assert.equal(tabs.activeKey, view === 'assign' ? 'import' : view);
  assert.ok(tabs.tabBarExtraContent, 'Keep the existing year selector');
  if (view !== 'assign') assert.equal(tabs.items[0].children.props.active, true);
}
const legacyTaskRedirect = parse('App.tsx', read('App.tsx')).statements
  .find(node => ts.isFunctionDeclaration(node) && node.name?.text === 'LegacyTaskDispatchRedirect').getText();
for (const roleLevel of [...leaderRoles, 'staff', 'unknown']) {
  const redirect = new Function('React', 'Navigate', 'usePermission', 'useLocation',
    ts.transpileModule(legacyTaskRedirect, { compilerOptions: { jsx: ts.JsxEmit.React } }).outputText + '; return LegacyTaskDispatchRedirect();')(
      { createElement }, 'Navigate', () => ({ isLeader: leaderRoles.includes(roleLevel) }), () => ({ search: '?year=2025', hash: '#task' }));
  const view = leaderRoles.includes(roleLevel) ? 'assign' : 'mine';
  assert.equal(redirect.props.to, `/task-dispatch/${view}?year=2025#task`);
  assert.equal(redirect.props.replace, true);
}
assert.ok(routes.has('ai-audit/:sessionId?'), 'Old session links must redirect');
assert.match(read('App.tsx'), /\$\{search\}\$\{hash\}/, 'Redirect must retain archive query and hash');
for (const file of ['pages/AiAgent/index.tsx', 'pages/AiAgent/Settings.tsx'])
  assert.ok(!/["'`]\/ai-audit/.test(read(file)), `Unmigrated AI link: ${file}`);
console.log('Module menus passed: task submodules/tabs, year selector, legacy redirects, role matrix, direct routes, AI nesting and module order.');
