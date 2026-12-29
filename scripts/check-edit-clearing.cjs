// node scripts/check-edit-clearing.cjs — real axios serialization, no network/browser.
const assert = require('node:assert/strict');
const path = require('node:path');
const Module = require('node:module');
const frontend = path.resolve(__dirname, '../frontend');
const req = Module.createRequire(path.join(frontend, 'package.json'));
global.localStorage = { getItem: () => null };
(async () => {
  const bundle = await req('esbuild').build({
    entryPoints: [path.join(frontend, 'src/utils/request.ts')], bundle: true,
    platform: 'node', format: 'cjs', packages: 'external', write: false,
    plugins: [{ name: 'toast', setup(build) {
      build.onResolve({ filter: /^@douyinfe\/semi-ui$/ }, () => ({ path: 'toast', namespace: 'test' }));
      build.onLoad({ filter: /.*/, namespace: 'test' }, () => ({ contents: 'export const Toast = {error: () => {}, warning: () => {}};' }));
    } }],
  });
  const loaded = new Module(path.join(frontend, '__edit_check.cjs'), module);
  loaded.paths = Module._nodeModulePaths(frontend); loaded._compile(bundle.outputFiles[0].text, loaded.id);
  const request = loaded.exports.default;
  const adapter = async config => ({ data: { code: 200, data: JSON.parse(config.data) }, status: 200, headers: {}, config });
  const original = { id: 1, currentStatus: undefined, actualAmount: null, amountChangeReason: '', task90d: '是' };
  const { data } = await request.put('/crm/contract', original, { adapter });
  assert.deepEqual(data, { id: 1, currentStatus: null, actualAmount: null, amountChangeReason: '', task90d: '是' });
  assert(!Object.hasOwn(data, 'maintainEnd'), 'Omitted fields stay omitted');
  assert.equal(original.currentStatus, undefined, 'Do not mutate the form');
  assert(!Object.hasOwn((await request.post('/crm/contract', original, { adapter })).data, 'currentStatus'));
  assert(!Object.hasOwn((await request.put('/system/user', original, { adapter })).data, 'currentStatus'));
  assert.deepEqual((await request.put('/crm/batch', [{ field: undefined }], { adapter })).data, [{}]);
  console.log('PASS: explicit clears survive axios JSON, omitted fields remain omitted, creation/system requests unchanged');
})().catch(error => { console.error(error); process.exitCode = 1; });
