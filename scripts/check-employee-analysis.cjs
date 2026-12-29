// Node-only checks: no browser, server, build, or database.
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const Module = require('node:module');
const frontend = path.resolve(__dirname, '../frontend');
const req = Module.createRequire(path.join(frontend, 'package.json'));
const React = req('react');
const { renderToStaticMarkup } = req('react-dom/server');
const { MemoryRouter } = req('react-router-dom');
const render = element => renderToStaticMarkup(React.createElement(MemoryRouter, null, element));
const ts = req('typescript');
global.localStorage = { getItem: () => null, setItem() {}, removeItem() {} };
require.extensions['.css'] = () => {};
const names = ['CompletedSummary', 'CompletedAnalysis', 'ForecastAnalysis', 'WeeklyReport', 'SignForecast'];
const compiled = new Module(path.join(frontend, '__employee_analysis.cjs'), module);
compiled.paths = Module._nodeModulePaths(frontend);
compiled._compile(req('esbuild').buildSync({
  stdin: { contents: names.map(name => `export { default as ${name} } from './pages/TaskSummary/${name}';`).join('\n')
    + "\nexport { usePermission } from './contexts/PermissionContext';", resolveDir: path.join(frontend, 'src'), loader: 'tsx' },
  bundle: true, packages: 'external', platform: 'node', format: 'cjs', write: false,
  loader: { '.css': 'empty', '.html': 'text' },
}).outputFiles[0].text, compiled.id);
const pages = compiled.exports;
function permission(leader) {
  renderToStaticMarkup(React.createElement(() => {
    Object.assign(pages.usePermission(), { isLeader: leader, canImportCompleted: true, roleLevel: leader ? 'admin' : 'staff', loaded: true, currentUserId: 108 });
    return null;
  }));
}
for (const leader of [false, true]) {
  permission(leader);
  for (const name of ['CompletedSummary', 'CompletedAnalysis', 'ForecastAnalysis']) {
    for (const mode of name === 'ForecastAnalysis' ? ['fill', 'analysis'] : [undefined]) {
      const html = render(React.createElement(pages[name], { mode }));
      if (!leader) assert.ok(!/>(新增|导出|下载模板|下载|导入已完成数据|上传预测数据|对齐已完成|对齐未完成|编辑)<\//.test(html), `${name}/${mode}: staff action leaked`);
      if (leader && name === 'CompletedSummary') assert.match(html, /下载模板/);
      if (name === 'CompletedSummary') assert.match(html, leader ? />对齐未完成<\// : />刷新<\//, 'Completed action label matches leader sync versus staff read');
    }
  }
  const sign = render(React.createElement(pages.SignForecast));
  for (const action of ['查询', '新增', '数据导入', '导出', '模板导出', '校验全部可见数据']) assert.ok(sign.includes(action), `Missing sign forecast action: ${action}`);
  assert.match(render(React.createElement(pages.WeeklyReport)), leader ? /下属提交/ : /仅显示本人提交进度/);
}

function source(name) { return ts.createSourceFile(name, fs.readFileSync(path.join(frontend, 'src/pages/TaskSummary', name), 'utf8'), ts.ScriptTarget.Latest, true, ts.ScriptKind.TSX); }
function declaration(file, name) {
  let found;
  function visit(node) { if (ts.isVariableDeclaration(node) && node.name.getText(file) === name) found = node; ts.forEachChild(node, visit); }
  visit(file); assert.ok(found, `Missing ${name}`); return found.initializer.getText(file);
}
function evaluate(expression, bindings) {
  const code = ts.transpileModule(`const action = ${expression};`, { compilerOptions: { jsx: ts.JsxEmit.React, target: ts.ScriptTarget.ES2020 } }).outputText;
  return new Function(...Object.keys(bindings), `${code}; return action;`)(...Object.values(bindings));
}
(async () => {
  const refresh = declaration(source('CompletedSummary.tsx'), 'handleRefresh');
  for (const isLeader of [false, true]) {
    const calls = [];
    const run = evaluate(refresh, { isLeader, uploadId: 1, activeSheet: 'kaipiao', SHEETS: [{ key: 'kaipiao' }],
      syncCompleted: async type => { calls.push(type); return { data: {} }; },
      loadLatestUpload: async () => 1, loadSheetData: async () => calls.push('read'), setSheetStates() {}, setRefreshing() {}, message: { success() {}, error() {} } });
    await run();
    assert.deepEqual(calls, isLeader ? ['contract', 'invoice', 'payment', 'read'] : ['read'], 'Employee refresh must never synchronize business data');
  }
  const columns = declaration(source('ForecastAnalysis.tsx'), 'buildColumns');
  const createElement = (type, props, ...children) => ({ type, props, children });
  for (const canManage of [false, true]) {
    const build = evaluate(columns, { React: { createElement }, canManage, Tag: 'Tag', Select: 'Select', Button: 'Button', EditOutlined: 'Edit',
      STATUS_COLOR: {}, FORECAST_STATUS: [], readOnly: !canManage, handleStatusChange() {}, openEdit() {} });
    const result = build('xinqian', []);
    assert.equal(result.some(column => column.key === '_operation'), canManage);
    assert.equal(result[0].render('已完成', {}).type, canManage ? 'Select' : 'Tag');
  }
  console.log('Employee UI passed: read-only actions, sync-free refresh, immutable status, and retained sign forecast toolbar.');
})().catch(error => { console.error(error); process.exitCode = 1; });
