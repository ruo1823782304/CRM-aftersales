// Run: node scripts/check-lead-change-editors.cjs — no build or browser needed.
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const req = require('node:module').createRequire(path.resolve(__dirname, '../frontend/package.json'));
const ts = req('typescript');
const React = req('react');
const file = path.resolve(__dirname, '../frontend/src/pages/BusinessLead/List.tsx');
const ast = ts.createSourceFile(file, fs.readFileSync(file, 'utf8'), ts.ScriptTarget.Latest, true, ts.ScriptKind.TSX);
let editor, deleteGuard, calculatedFields;
function visit(node) {
  if (ts.isVariableDeclaration(node) && node.name.getText(ast) === 'editorFor') editor = node.initializer.getText(ast);
  if (ts.isCallExpression(node) && node.expression.getText(ast) === 'useEffect' && node.arguments[0]?.getText(ast).includes('form.setFieldsValue({ cycleDays')) calculatedFields = node.arguments[0].getText(ast);
  if (ts.isBinaryExpression(node) && node.operatorToken.kind === ts.SyntaxKind.AmpersandAmpersandToken
    && node.right.getText(ast).includes('onClick={remove}')) deleteGuard = node.left.getText(ast);
  ts.forEachChild(node, visit);
}
visit(ast);
assert.equal(deleteGuard, 'permission.isLeader', 'Lead deletion uses the leader flag instead of global admin deletion');
for (const isLeader of [true, false])
  assert.equal(new Function('permission', `return ${deleteGuard}`)({ isLeader }), isLeader);
assert.ok(editor, 'Test the shared add/edit field renderer');
const createEditor = new Function('React', 'form', ts.transpileModule(`
  let currentStage;
  let followUpStatus = '跟进中';
  const setCurrentStage = value => { currentStage = value; };
  const setFollowUpStatus = value => { followUpStatus = value; };
  const DATE_FIELDS = new Set(['expectedSignDate', 'expectedCompletionDate']), NUMBER_FIELDS = new Set();
  const Select = 'select', Input = 'input', DatePicker = 'date', YES_NO = ['是', '否'], LEAD_STATUSES = [];
  const selectOptions = values => values;
  const EDITOR_OPTIONS = { currentStage: [], generateChange: YES_NO, customerNature: [], statusCategory: [] };
  return (${editor});
`, { compilerOptions: { jsx: ts.JsxEmit.React, target: ts.ScriptTarget.ES2020 } }).outputText);
const values = { needChange: '是', generateChange: '是' };
const editorFor = createEditor(React, { setFieldsValue: next => Object.assign(values, next) });
// Switch allowed → disallowed → allowed within the same form, including a cleared node.
for (const [stage, disabled] of [
  ['投标', false], ['立项', true], ['交流', true], ['预算', true], ['报价', true],
  ['投果-败标', true], [undefined, true], ['投果-中标', false], ['报价', true], ['投标', false],
]) {
  editorFor('currentStage').props.onChange(stage);
  for (const key of ['needChange', 'generateChange'])
    assert.equal(Boolean(editorFor(key).props.disabled), disabled, `${stage}: ${key}`);
  assert.equal(editorFor('changeType').props.disabled, true, 'Change type stays automatic');
  assert.equal(Boolean(editorFor('customerNature').props.disabled), false, 'Other selectors stay editable');
  assert.deepEqual(values, { needChange: '是', generateChange: '是' }, 'Disabling preserves existing data');
}
editorFor('needChange').props.onChange('否');
assert.equal(values.generateChange, '否', 'Keep the existing no-change linkage');
for (const status of ['中标未签署合同', '中标已签署合同', '跟进中', '线索放弃']) {
  editorFor('followUpStatus').props.onChange(status);
  const signed = status === '中标已签署合同';
  assert.equal(editorFor('expectedSignDate').props.disabled, signed, `${status}: expected signing date`);
  assert.equal(editorFor('statusCategory').props.disabled, signed, `${status}: automatic signed category`);
  const next = {};
  new Function('form', 'followUpStatus', 'const formOpen = true, cycleDays = 28, expectedCompletionDate = null, currentStage = "立项"; (' + calculatedFields + ')();')({ setFieldsValue: fields => Object.assign(next, fields) }, status);
  assert.equal(next.statusCategory, signed ? '合同签署' : undefined);
}
console.log('PASS: change editors follow the current node; automatic type, stored values and no-change linkage preserved.');
