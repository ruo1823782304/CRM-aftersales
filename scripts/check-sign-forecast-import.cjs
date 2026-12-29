// Execute the actual upload and delayed-dialog callbacks with a fake clock; no browser/service/database.
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const req = require('node:module').createRequire(path.resolve(__dirname, '../frontend/package.json'));
const ts = req('typescript');
const React = req('react');
const source = fs.readFileSync(path.resolve(__dirname, '../frontend/src/pages/TaskSummary/SignForecast.tsx'), 'utf8');
const ast = ts.createSourceFile('SignForecast.tsx', source, ts.ScriptTarget.Latest, true, ts.ScriptKind.TSX);
let effect, upload, dialog, importButton;
function visit(node) {
  if (ts.isCallExpression(node) && node.expression.getText(ast) === 'useEffect'
    && node.arguments[0]?.getText(ast).includes('setShowImportProgress')) effect = node.arguments[0].getText(ast);
  if (ts.isVariableDeclaration(node) && node.name.getText(ast) === 'upload') upload = node.initializer.getText(ast);
  if (ts.isJsxElement(node)) {
    if (node.openingElement.tagName.getText(ast) === 'Modal' && node.openingElement.getText(ast).includes('showImportProgress')) dialog = node.getText(ast);
    if (node.openingElement.tagName.getText(ast) === 'SemiButton' && node.children.some(child => ts.isJsxText(child) && child.text.trim() === '数据导入')) importButton = node.getText(ast);
  }
  ts.forEachChild(node, visit);
}
visit(ast);
assert(effect && upload && dialog && importButton, 'Upload progress is implemented on the annual sign forecast page');
const evaluate = (expression, bindings) => new Function(...Object.keys(bindings), req('esbuild').transformSync(
  `module.exports = (${expression});`, { loader: 'tsx', format: 'cjs', jsx: 'transform' }).code + '\nreturn module.exports;')(...Object.values(bindings));
const deferred = () => { let resolve, reject; const promise = new Promise((ok, fail) => { resolve = ok; reject = fail; }); return { promise, resolve, reject }; };
let now = 0, timerId = 0, timers = new Map(), cleanup, importing = false, progress = false, busy = false, calls = 0, successes = [];
const setProgress = value => { progress = value; };
function setImporting(value) {
  if (value === importing) return;
  cleanup?.(); importing = value;
  cleanup = evaluate(effect, { module: {}, importing, setShowImportProgress: setProgress,
    setTimeout(fn, delay) { const id = ++timerId; timers.set(id, { fn, at: now + delay }); return id; },
    clearTimeout(id) { timers.delete(id); },
  })();
}
function advance(ms) {
  now += ms;
  for (const [id, timer] of [...timers]) if (timer.at <= now) { timers.delete(id); timer.fn(); }
}
const render = () => evaluate(dialog, { module: {}, React, Modal: 'Modal', Spin: 'Spin', Space: 'Space', importing, showImportProgress: progress });
const button = () => evaluate(importButton, { module: {}, React, SemiButton: 'Button', IconImport: 'Icon', importing, busy, options: {}, file: { current: null } });
let request, refresh;
const start = () => evaluate(upload, { module: {}, busy, setBusy: value => { busy = value; }, setImporting,
  forecastImport: async file => { assert.equal(file.name, 'forecast.xlsx'); calls++; return request.promise; },
  message: { success: value => successes.push(value) }, load: () => refresh.promise, loadOptions: async () => {},
})({ name: 'forecast.xlsx' });
const result = { data: { inserted: 2000, updated: 4 } };
(async () => {
  for (const duration of [100, 3000, 4999, 5000, 60000]) {
    request = deferred(); refresh = deferred();
    const task = start();
    assert.equal(button().props.loading, true, 'The import button responds immediately');
    assert.equal(button().props.disabled, true);
    assert.equal(render().props.open, false, 'Fast imports do not open a dialog');
    const before = calls; await start(); assert.equal(calls, before, 'Busy uploads cannot be duplicated');
    advance(Math.min(duration, 4999));
    assert.equal(render().props.open, false, 'No progress dialog before five seconds');
    if (duration >= 5000) {
      advance(duration - 4999);
      const modal = render();
      assert.equal(modal.props.open, true);
      for (const key of ['closable', 'maskClosable', 'closeOnEsc']) assert.equal(modal.props[key], false);
      assert.equal(modal.props.footer, null);
      const [spin, status] = React.Children.toArray(modal.props.children.props.children);
      assert.equal(spin.type, 'Spin'); assert.equal(status.props.role, 'status');
      assert.equal(status.props.children, '数据正在导入中，请不要切换页面');
    }
    request.resolve(result); await new Promise(resolve => setImmediate(resolve));
    assert.equal(render().props.open, false, 'Import completion closes the dialog before a slow list refresh');
    advance(6000); assert.equal(render().props.open, false, 'Completed fast imports never produce a delayed dialog');
    refresh.resolve(); await task;
    assert.equal(busy, false); assert.equal(timers.size, 0);
    assert.equal(successes.at(-1), '导入成功：新增2000条，更新4条');
  }
  for (const duration of [100, 6000]) {
    request = deferred(); refresh = deferred(); const before = successes.length, task = start();
    advance(duration); request.reject(Error('import failed')); await task;
    assert.equal(busy, false); assert.equal(render().props.open, false);
    assert.equal(successes.length, before, 'Failed imports never claim success');
    assert.equal(timers.size, 0);
  }
  request = deferred(); refresh = deferred(); const task = start();
  advance(3000); cleanup(); advance(10000);
  assert.equal(progress, false, 'Unmount cancels the pending dialog timer');
  assert.equal(timers.size, 0);
  request.reject(Error('unmounted')); await task;
  console.log('PASS: immediate button spinner, five-second delayed modal, short/long/repeated imports, duplicate guard, success/failure, slow refresh and unmount timer cleanup.');
})().catch(error => { console.error(error); process.exitCode = 1; });
