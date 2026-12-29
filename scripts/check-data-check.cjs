// No browser, service, model, database, or application build: render the actual initial page in memory.
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const Module = require('node:module');
const root = path.resolve(__dirname, '..');
const frontend = path.join(root, 'frontend');
const req = Module.createRequire(path.join(frontend, 'package.json'));
const React = req('react');
const { renderToStaticMarkup } = req('react-dom/server');
require.extensions['.css'] = () => {};
global.localStorage = { getItem: () => null, setItem() {} };
const filename = path.join(frontend, '__data_check_test.cjs');
const component = new Module(filename, module);
component.filename = filename;
component.paths = Module._nodeModulePaths(frontend);
component._compile(req('esbuild').buildSync({
  stdin: { contents: "export { default } from './pages/AiAgent/DataCheck';", resolveDir: path.join(frontend, 'src'), loader: 'tsx' },
  bundle: true, packages: 'external', platform: 'node', format: 'cjs', write: false, loader: { '.css': 'empty' },
}).outputFiles[0].text, filename);
const html = renderToStaticMarkup(React.createElement(component.exports.default, { visible: false }));
for (const text of ['业务表', '业务年度', '业务月份', '核查截至日', '开始校验', '校验任务与最新结果', '全部业务表', '查看校验规则', '无需模型']) assert(html.includes(text), text);
assert(!html.includes('crm_completed_data') && !html.includes('model_id'));
const page = fs.readFileSync(path.join(frontend, 'src/pages/AiAgent/index.tsx'), 'utf8');
assert(page.indexOf('tab="数据校验"') > page.indexOf('tab="周度计划"'));
const ts = req('typescript');
const sourceText = fs.readFileSync(path.join(frontend, 'src/pages/AiAgent/DataCheck.tsx'), 'utf8');
const source = ts.createSourceFile('DataCheck.tsx', sourceText, ts.ScriptTarget.Latest, true, ts.ScriptKind.TSX);
function expression(name, bindings) {
  let found;
  function visit(node) { if (ts.isVariableDeclaration(node) && node.name.getText(source) === name) found = node.initializer; ts.forEachChild(node, visit); }
  visit(source); assert(found, name);
  const js = ts.transpileModule(`const value = ${found.getText(source)};`, { compilerOptions: { target: ts.ScriptTarget.ES2020, jsx: ts.JsxEmit.React } }).outputText;
  return new Function(...Object.keys(bindings), `${js}; return value;`)(...Object.values(bindings));
}
const describeRule = expression('describeRule', {});
const findingMatter = expression('findingMatter', {});
const savedDefinition = { matching: '客户＋产品＋维护开始日期', fields: '维护金额、合同编号、状态', reason: '精确命中后核对' };
const row = { ruleId: 'standard', rule: '标准维护核对', field: '关联记录', left: '已找到', right: '未匹配', source: '已完成标准维护', target: '新签信息', basis: '旧规则依据' };
const columns = expression('resultColumns', { React, describeRule, findingMatter, result: { rules: [{ ruleId: 'standard', definition: savedDefinition }] },
  useMemo: fn => fn(), textCell: value => React.createElement('span', { tabIndex: 0, title: String(value) }, value), Button: 'button', setExpanded() {} });
assert.equal(findingMatter(row), '未找到对应的新签信息记录');
const ruleColumn = columns.find(c => c.dataIndex === 'rule');
const matterColumn = columns.find(c => c.dataIndex === 'field');
assert.equal(ruleColumn.title, '校验规则说明');
assert.equal(matterColumn.title, '核对事项');
const headers = ['类型', '校验规则说明', '业务表', '关联业务表', '客户', '业务匹配键', '核对事项', '本表字段名', '本表原值', '关联表字段名', '关联表原值/规则值', '关联值减本表值', '规则依据', '建议', '为什么需要核对'];
assert.deepEqual(columns.filter(c => c.key !== 'action').map(c => c.title), headers);
const backend = fs.readFileSync(path.join(root, 'RuoYi-Vue-master/ruoyi-admin/src/main/java/com/ruoyi/agent/CrmDataCheckService.java'), 'utf8');
const exportHeaders = backend.match(/write\(detail, heading, List\.of\(([^)]+)\)/)[1];
assert.deepEqual([...exportHeaders.matchAll(/"([^"]+)"/g)].map(m => m[1]), headers);
assert(ruleColumn.ellipsis && matterColumn.ellipsis);
assert(renderToStaticMarkup(ruleColumn.render(null, row)).includes('维护开始日期'));
assert(!renderToStaticMarkup(matterColumn.render(null, row)).includes('校验条件'));
row.ruleDescription = '保存时的完整规则说明';
assert(renderToStaticMarkup(ruleColumn.render(null, row)).includes(row.ruleDescription), 'Use the saved rule description, not a later rule version');
for (const kind of ['待对齐', '疑似同一业务']) assert(sourceText.includes(`'${kind}'`));
assert(html.includes('不重复表单、导入或周提交的必填与枚举检查'));
assert(!sourceText.includes('周提交准备沿用现行条件') && !sourceText.includes("'周提交准备'"));
assert(sourceText.includes('...result.findings.map(f => f.kind)'), 'Historical categories remain filterable');
const jobs = [{ id: 3, source_code: 'invoice', status: 'succeeded' }, { id: 2, source_code: 'contract', status: 'running' },
  ...Array.from({ length: 8 }, (_, i) => ({ id: i + 4, source_code: `completed_${i}`, status: 'succeeded' }))];
assert.deepEqual(expression('filteredJobs', { jobs, sourceFilter: '__all__' }), jobs);
assert.deepEqual(expression('filteredJobs', { jobs, sourceFilter: 'contract' }), [jobs[1]]);
const active = expression('active', {});
for (const status of ['queued', 'running', 'succeeded', 'failed', 'partial']) {
  assert.equal(expression('checking', { starting: false, jobs: [{ status }], active }), ['queued', 'running'].includes(status));
}
assert.equal(expression('checking', { starting: true, jobs: [], active }), true);
assert(sourceText.includes('<IconRefresh spin={checking || loading} />'));
assert(!sourceText.includes('加载更早记录'));
// Execute the actual submit handler: one or several tables both stay in the task list and reset the table filter.
let startNode;
function findStart(node) { if (ts.isFunctionDeclaration(node) && node.name?.text === 'start') startNode = node; ts.forEachChild(node, findStart); }
findStart(source);
const startJs = ts.transpileModule(startNode.getText(source), { compilerOptions: { target: ts.ScriptTarget.ES2020 } }).outputText;
async function submissionChecks() {
  for (const selected of [['contract'], ['contract', 'invoice']]) {
    let selection, filter, page, starting, reloaded = 0, busy = [];
    const bindings = { selected, year: 2026, month: 12, asOf: '2026-12-22',
      dataCheck: { start: async input => { assert.deepEqual(input.tables, selected); return selected.map((_, i) => i + 1); } },
      setStarting: v => { starting = v; }, setBusy: fn => { busy = fn(busy); }, setSelected: v => { selection = v; },
      setSourceFilter: v => { filter = v; }, setJobPage: v => { page = v; }, reload: async () => { reloaded++; },
      showResult: () => assert.fail('Do not automatically open results after submission') };
    await new Function(...Object.keys(bindings), `${startJs}; return start();`)(...Object.values(bindings));
    assert.deepEqual(selection, []); assert.equal(filter, '__all__'); assert.equal(page, 1); assert.equal(reloaded, 1); assert.equal(starting, false);
  }
  console.log('PASS: result/export columns match; all-table filter, task state spinner and submission without automatic drawer; readable saved rules and full text.');
}
submissionChecks().catch(error => { console.error(error); process.exitCode = 1; });
