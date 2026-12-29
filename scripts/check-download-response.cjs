// No browser or server: exercise the real axios response interceptor with download responses.
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const Module = require('node:module');
const root = path.resolve(__dirname, '..');
const frontend = path.join(root, 'frontend');
const req = Module.createRequire(path.join(frontend, 'package.json'));
const messages = [];
global.downloadCheckMessages = messages;
global.localStorage = { getItem: () => 'test-token', removeItem: () => {} };
global.window = { location: { href: '' }, dispatchEvent() {} };
const compiled = new Module(path.join(frontend, '__download_check.cjs'), module);
compiled.filename = path.join(frontend, '__download_check.cjs');
compiled.paths = Module._nodeModulePaths(frontend);
(async () => {
  const result = await req('esbuild').build({
    entryPoints: [path.join(frontend, 'src/utils/request.ts')], bundle: true, packages: 'external', platform: 'node', format: 'cjs', write: false,
    plugins: [{ name: 'ui-fixture', setup(build) {
      build.onResolve({ filter: /^@douyinfe\/semi-ui$/ }, () => ({ path: 'toast', namespace: 'fixture' }));
      build.onResolve({ filter: /fieldRuleState$/ }, () => ({ path: 'rules', namespace: 'fixture' }));
      build.onLoad({ filter: /.*/, namespace: 'fixture' }, args => ({ contents: args.path === 'toast'
        ? 'export const Toast = { error: msg => global.downloadCheckMessages.push(msg) };'
        : 'export const fieldRuleRequestState = () => null;' }));
    } }],
  });
  compiled._compile(result.outputFiles[0].text, compiled.filename);
  const request = compiled.exports.default;
  const download = blob => request.get('/crm/businessLead/export', { responseType: 'blob', adapter: async config => ({
    data: blob, status: 200, statusText: 'OK', headers: {}, config,
  }) });
  for (const type of ['application/json', 'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet', 'application/octet-stream', '']) {
    await assert.rejects(download(new Blob([JSON.stringify({ code: 500, msg: '导出失败测试' })], { type })), /导出失败测试/);
  }
  await assert.rejects(download(new Blob([])), /空文件/);
  await assert.rejects(download(new Blob(['<!DOCTYPE html><html>Gateway error</html>'])), /网页/);
  await assert.rejects(download(new Blob(['not-json'], { type: 'application/json' })), /无效文件/);
  await assert.rejects(download(new Blob(['export interrupted'], { type: 'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet' })), /无效 Excel 文件/);
  await assert.rejects(download(new Blob(['{"code":401,"msg":"登录已失效"}'])), /登录已失效/);
  assert.equal(window.location.href, '/login');
  const good = new Blob([fs.readFileSync(path.join(root, 'tmp/lead-export-check/valid.xlsx'))], { type: 'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet' });
  assert.strictEqual(await download(good), good, 'Successful workbook bytes must pass through unchanged');
  assert.equal(messages.length, 9);
  console.log('Download response checks passed: Excel-mislabeled JSON, JSON MIME, HTML, empty files, expired login and unchanged valid XLSX.');
})().catch(error => { console.error(error); process.exitCode = 1; });
