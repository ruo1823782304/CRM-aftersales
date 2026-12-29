// Run: node scripts/check-completed-upload.cjs — inspect the real badge and import confirmation without a browser.
const assert = require('node:assert/strict');
const fs = require('node:fs');
const ts = require('../frontend/node_modules/typescript');
const source = ts.createSourceFile('CompletedSummary.tsx', fs.readFileSync(
  `${__dirname}/../frontend/src/pages/TaskSummary/CompletedSummary.tsx`, 'utf8'), ts.ScriptTarget.Latest, true, ts.ScriptKind.TSX);
let upload, badge, historyUpload, historyDialog, reset, historyYears;
function visit(node) {
  if (ts.isVariableDeclaration(node) && node.name.getText(source) === 'historyYearOptions') historyYears = node.initializer.getText(source);
  if (ts.isVariableDeclaration(node) && node.name.getText(source) === 'handleUpload') upload = node.initializer.getText(source);
  if (ts.isVariableDeclaration(node) && node.name.getText(source) === 'handleHistoryUpload') historyUpload = node.initializer.getText(source);
  if (ts.isJsxElement(node) && node.openingElement.tagName.getText(source) === 'Tag' && node.getText(source).includes('最近上传')) badge = node.getText(source);
  if (ts.isJsxElement(node) && node.openingElement.tagName.getText(source) === 'Modal' && node.getText(source).includes('导入历史已完成')) historyDialog = node.getText(source);
  if (ts.isJsxElement(node) && node.openingElement.tagName.getText(source) === 'Button' && node.getText(source).includes('>重置</Button>')) {
    reset = node.openingElement.attributes.properties.find(attribute => attribute.name?.text === 'onClick').initializer.expression.getText(source);
  }
  ts.forEachChild(node, visit);
}
visit(source);
assert.ok(upload && badge);
require('./check-import-confirmation.cjs');
const render = new Function('React', 'Tag', 'uploadInfo', ts.transpileModule(`return (${badge});`, {
  compilerOptions: { jsx: ts.JsxEmit.React }, fileName: 'badge.tsx',
}).outputText);
const info = { createTime: '2020-01-01', latestImport: { fileName: '已完成.xlsx', uploadTime: '2026-11-27 10:30:00', uploader: '2admin' } };
const text = render({ createElement: (_type, _props, ...children) => children.join('') }, 'Tag', info);
assert.match(text, /最近上传：已完成.xlsx \(2026-11-27 10:30:00\) by 2admin/);
assert.ok(!text.includes('2020-01-01'));
console.log('Completed upload badge checks passed: scoped upload account and time.');

assert.ok(historyUpload && historyDialog && reset);
assert.ok(!source.text.includes('<Card title="历史数据导入"'), 'History import no longer occupies a page card');
assert.ok(source.text.indexOf('导入历史已完成') < source.text.indexOf('导入已完成数据'), 'History action precedes current import');
assert.match(historyDialog, /open=\{historyOpen\}/);
assert.match(historyDialog, /onChange=\{setHistoryYear\}/);
assert.match(historyDialog, /onClick=\{handleDownloadTemplate\}/, 'History uses the existing six-sheet template');
assert.match(historyDialog, /beforeUpload=\{\(file\) => \{ handleHistoryUpload\(file\); return false; \}\}/);
const evaluate = (code, bindings) => new Function(...Object.keys(bindings), ts.transpileModule(`return (${code});`, {
  compilerOptions: { target: ts.ScriptTarget.ES2020 },
}).outputText)(...Object.values(bindings));
assert.ok(historyYears);
for (const currentYear of [2026, 2027, 2028]) {
  assert.deepEqual(evaluate(historyYears, { currentYear }), Array.from({ length: 6 }, (_, index) => {
    const year = currentYear - 1 - index;
    return { label: `${year}年`, value: year };
  }), 'History import offers the six years before the current year, including 2026 in 2027');
}
let cleared;
evaluate(reset, { setFilters: value => { cleared = value; }, emptyFilters: () => ({ customerName: '', manager: 'all', groups: [], nature: [] }) })();
assert.deepEqual(cleared, { customerName: '', manager: 'all', groups: [], nature: [] }, 'Reset clears all four shared conditions');

(async () => {
  for (const failure of [false, true]) {
    const calls = [];
    const file = new File(['test workbook'], '历史.xlsx');
    const handler = evaluate(historyUpload, {
      historyYear: 2025, FormData,
      setHistoryUploading: value => calls.push(['loading', value]),
      importCompletedHistory: async (body, year) => {
        assert.equal(year, 2025, 'The selected year reaches the original history API');
        assert.equal(await body.get('file').text(), await file.text());
        calls.push(['import', year]);
        if (failure) throw new Error('invalid workbook');
        return { data: { ignoredSheetNames: ['说明'] } };
      },
      message: { success: value => calls.push(['success', value]), error() {} },
      showIgnoredSheetWarning: data => calls.push(['warnings', data.ignoredSheetNames]),
      loadLatestUpload: async () => calls.push(['read']),
      showImportError: error => calls.push(['error', error.message]),
      setHistoryOpen: value => calls.push(['open', value]),
    });
    assert.equal(await handler(file), false, 'Prevent Upload from issuing another request');
    assert.deepEqual(calls.at(-1), ['loading', false]);
    assert.equal(calls.some(call => call[0] === 'open'), !failure, 'Failure keeps the dialog and year available for retry');
    assert.equal(calls.some(call => call[0] === 'read'), !failure);
    if (!failure) assert.ok(calls.some(call => call[0] === 'success' && call[1].includes('2025')));
  }
  console.log('PASS: history dialog, template reuse, 2025 upload destination, success/failure handling and shared filter reset');
})().catch(error => { console.error(error); process.exitCode = 1; });
