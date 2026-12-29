// Actual shared Form.Item render; no browser, service, build, or database.
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const Module = require('node:module');
const frontend = path.resolve(__dirname, '../frontend');
const req = Module.createRequire(path.join(frontend, 'package.json'));
require.extensions['.css'] = () => {};
const React = req('react');
const { renderToStaticMarkup } = req('react-dom/server');
const source = fs.readFileSync(path.join(frontend, 'src/components/SemiAntCompat.tsx'), 'utf8');
const compiled = new Module(path.join(frontend, '__field_colors_check.cjs'), module);
compiled.filename = path.join(frontend, '__field_colors_check.cjs');
compiled.paths = Module._nodeModulePaths(frontend);
compiled._compile(req('esbuild').buildSync({
  stdin: { contents: source + '\nexport { FormContext, FieldRuleContext, WeeklyRequiredContext, createFormInstance, watchWeeklyRequiredFields };\nexport { default as requestForTest } from "../utils/request";',
    resolveDir: path.join(frontend, 'src/components'), loader: 'tsx' },
  bundle: true, packages: 'external', platform: 'node', format: 'cjs', write: false,
}).outputFiles[0].text, compiled.filename);
const { Form, FormContext, FieldRuleContext, WeeklyRequiredContext, watchWeeklyRequiredFields, requestForTest, Input, InputNumber, Select, DatePicker, createFormInstance } = compiled.exports;
const form = createFormInstance();
const render = (value, { required = true, configured, readOnly, disabled, control, rules, weekly = false } = {}) => {
  form.setFieldsValue({ field: value, trigger: value });
  return renderToStaticMarkup(React.createElement(FormContext.Provider, { value: form },
    React.createElement(FieldRuleContext.Provider, { value: { fields: configured ? { field: {
      label: '字段', configured: { type: 'NONE', required: configured.required }, storage: 'TEXT',
    } } : {} } }, React.createElement(WeeklyRequiredContext.Provider, { value: new Set(weekly ? ['field'] : []) }, React.createElement(Form.Item, {
      name: 'field', label: '字段', rules: rules || [{ required }],
    }, control || React.createElement(Input, { readOnly, disabled }))))));
};
for (const blank of [undefined, null, '', '  ', []]) {
  const html = render(blank);
  assert(html.includes('data-required="true"') && html.includes('data-empty="true"'));
  assert(html.includes('class="crm-form-required"'), 'Missing required star');
}
for (const filled of ['已填', 0, false, '2026-12-04']) {
  const html = render(filled);
  assert(html.includes('data-required="true"') && !html.includes('data-empty="true"'), 'Filled required returns to gray');
  assert(html.includes('class="crm-form-required"'), 'Filled required keeps star');
}
assert(!render('', { required: false }).includes('data-required="true"'));
for (const props of [{ readOnly: true }, { disabled: true }]) {
  const html = render('', props);
  assert(html.includes('data-readonly="true"'));
  assert(!html.includes('class="crm-form-required"'), 'Read-only fields do not request input');
}
assert(!render('', { configured: { required: false } }).includes('data-required="true"'));
assert(render('', { required: false, configured: { required: true } }).includes('data-required="true"'));
assert(render('', { required: false, weekly: true }).includes('data-required="true"'), 'Week-only requirements also show a star');
assert(render('', { configured: { required: false }, weekly: true }).includes('data-required="true"'), 'Optional save rule cannot disable a weekly requirement');
assert(!render('已填', { required: false, weekly: true }).includes('data-empty="true"'), 'Completed weekly field returns to gray');
assert(render('', { readOnly: true, weekly: true }).includes('data-readonly="true"'), 'Readonly still takes precedence');
const conditional = [form => ({ required: form.getFieldValue('trigger') === '是' })];
assert(render('是', { rules: conditional }).includes('data-required="true"'));
assert(!render('否', { rules: conditional }).includes('data-required="true"'));
const legacy = render('', { control: React.createElement(Input, { readonly: true }) });
assert(legacy.includes('data-readonly="true"') && /disabled=""/i.test(legacy), 'Legacy readonly is truly noneditable');
assert(render('', { control: React.createElement(InputNumber, { readOnly: true }) }).includes('disabled=""'), 'Readonly computed number cannot be changed with arrows');
const unnamed = renderToStaticMarkup(React.createElement(Form.Item, { label: '固定信息' }, React.createElement(Input, { value: '原内容', readOnly: true })));
assert(unnamed.includes('value="原内容"') && unnamed.includes('disabled=""'), 'Unnamed readonly display keeps its value and stays locked');
const select = render('', { control: React.createElement(Select, { disabled: true, optionList: [] }) });
assert(select.includes('data-readonly="true"'));
const date = render(undefined, { control: React.createElement(DatePicker, {}) });
assert(!date.includes('data-readonly="true"'), 'Editable date picker must not turn gray due to internal input');
const css = fs.readFileSync(path.join(frontend, 'src/global.css'), 'utf8');
const ast = req('postcss').parse(css);
const rule = selector => ast.nodes.findLast(node => node.type === 'rule' && node.selector === selector);
assert(rule('.semi-compat-form-item[data-required="true"][data-empty="true"]'));
assert(!rule('.semi-compat-form-item[data-required="true"]'), 'Red requires missing and required together');
for (const selector of ['.semi-compat-form-item', '.ant-modal .ant-form-item'])
  assert(rule(selector).nodes.some(node => node.prop === '--crm-form-field-fill' && node.value === '#eef0f3'), 'Editable fields use the shared deeper gray');
assert(rule('.semi-compat-form-item[data-required="true"][data-empty="true"]').nodes.some(node => node.prop === '--crm-form-field-fill' && node.value === '#fff2f0'));
assert(css.includes('--crm-form-field-fill: var(--semi-color-disabled-fill)'));
assert(css.includes('--crm-form-field-fill: #f5f5f5 !important'), 'Ant Design disabled appearance remains unchanged');
console.log('PASS: required empty red, filled/optional gray, persistent star, unchanged readonly appearance, zero/false, conditional/configured rules, actual controls and CSS syntax.');

(async () => {
  const draft = createFormInstance();
  draft.setFieldsValue({ anomalySituation: '无问题', date: req('dayjs')('2026-12-04'), clear: null });
  draft.__registerField('cause', { rules: [] });
  assert.equal((await draft.validateFields()).cause, undefined, 'Weekly-only missing fields must remain saveable');
  const calls = [], updates = [];
  const originalAdapter = requestForTest.defaults.adapter, originalStorage = global.localStorage;
  global.localStorage = { getItem: () => null };
  requestForTest.defaults.adapter = config => new Promise(resolve => calls.push({ options: config, resolve }));
  const tick = () => new Promise(resolve => setTimeout(resolve, 230));
  const respond = (call, fields) => call.resolve({ config: call.options, status: 200, statusText: 'OK', headers: {}, data: { code: 200, data: fields } });
  const cleanup = watchWeeklyRequiredFields('issue', draft, { id: 99, clear: '原值' }, fields => updates.push([...fields]));
  try {
    await tick();
    assert.equal(calls.length, 1);
    const body = JSON.parse(calls[0].options.data);
    assert.deepEqual(body.values, { id: 99, anomalySituation: '无问题', date: '2026-12-04', clear: null });
    draft.setFieldsValue({ anomalySituation: '异常' });
    assert(calls[0].options.signal.aborted);
    respond(calls[0], ['staleField']); await new Promise(resolve => setImmediate(resolve));
    assert(!updates.flat().includes('staleField'), 'Old response cannot overwrite current requirements');
    await tick();
    respond(calls[1], ['cause', 'followUpPlan']); await new Promise(resolve => setImmediate(resolve));
    assert.deepEqual(updates.at(-1), ['cause', 'followUpPlan']);
    assert.equal((await draft.validateFields()).cause, undefined, 'Hints do not register blocking save rules');
    cleanup(); draft.setFieldsValue({ anomalySituation: '无问题' }); await tick();
    assert.equal(calls.length, 2, 'Closed form unsubscribes and sends no more requests');
    console.log('PASS: weekly hints preserve draft saves, share backend metadata, serialize business dates, reject stale responses and stop after close.');
  } finally { cleanup(); requestForTest.defaults.adapter = originalAdapter; global.localStorage = originalStorage; }
})().catch(error => { console.error(error); process.exitCode = 1; });
