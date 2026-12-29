// Node-only: execute actual defaults and focus-change handler, without a browser or services.
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const { createRequire } = require('node:module');
const req = createRequire(path.resolve(__dirname, '../frontend/package.json'));
const ts = req('typescript');
const dayjs = req('dayjs');
const source = fs.readFileSync(path.resolve(__dirname, '../frontend/src/pages/CustomerCare/ServiceDone.tsx'), 'utf8');
const ast = ts.createSourceFile('ServiceDone.tsx', source, ts.ScriptTarget.Latest, true, ts.ScriptKind.TSX);
const declaration = ast.statements.find(node => ts.isFunctionDeclaration(node) && node.name?.text === 'expectedServiceCompletionTime');
const compile = code => ts.transpileModule(code, { compilerOptions: { target: ts.ScriptTarget.ES2020 } }).outputText;
const today = dayjs('2026-12-08');
const expectedServiceCompletionTime = new Function('dayjs', 'shanghaiToday', compile(declaration.getText(ast).replace('export ', '') + '\nreturn expectedServiceCompletionTime;'))(dayjs, () => today);
for (const [focus, expected] of [
  ['预计下周完成', '2026-12-18'], ['预计本月完成', '2026-12-31'],
  ['预计下月完成', '2027-01-31'], ['预计本季完成', '2026-12-31'],
]) assert.equal(expectedServiceCompletionTime(focus, today).format('YYYY-MM-DD'), expected);
assert.equal(expectedServiceCompletionTime('预计下月完成', dayjs('2028-01-08')).format('YYYY-MM-DD'), '2028-02-29');
assert.equal(expectedServiceCompletionTime('预计下周完成', dayjs('2026-12-27')).format('YYYY-MM-DD'), '2027-01-01');
for (const focus of ['本周新增', '历史完成', '']) assert.equal(expectedServiceCompletionTime(focus, today), null);
let callback;
function visit(node) {
  if (ts.isJsxElement(node) && node.openingElement.tagName.getText(ast) === 'Form.Item'
    && node.openingElement.attributes.properties.some(attr => attr.name?.getText(ast) === 'name' && attr.initializer?.text === 'focus')) {
    const select = node.children.find(child => ts.isJsxElement(child) && child.openingElement.tagName.getText(ast) === 'Select');
    callback = select.openingElement.attributes.properties.find(attr => attr.name?.getText(ast) === 'onChange').initializer.expression;
  }
  ts.forEachChild(node, visit);
}
visit(ast);
const form = { values: {}, setFieldsValue(values) { Object.assign(this.values, values); } };
const onFocusChange = new Function('setEditedFocus', 'modalForm', 'expectedServiceCompletionTime', compile('return ' + callback.getText(ast)))(() => {}, form, expectedServiceCompletionTime);
onFocusChange('预计下周完成');
assert.equal(form.values.expectedCompletionTime.format('YYYY-MM-DD'), '2026-12-18');
form.setFieldsValue({ expectedCompletionTime: dayjs('2026-12-20') });
onFocusChange('本周新增');
assert.equal(form.values.expectedCompletionTime.format('YYYY-MM-DD'), '2026-12-20', 'Completing a task preserves a manually edited plan');
assert.match(source, /name="expectedCompletionTime"[\s\S]*?<DatePicker/);
assert.doesNotMatch(source, /expectedCompletionMonth|预计完成月份/);
assert.doesNotMatch(source, /name="expectedCompletionTime"[^>]*rules=/, 'Weekly requirement remains a draft hint, not a save restriction');
console.log('PASS: customer service date defaults, special next Friday, leap/year boundaries, editable plans and draft clearing.');
