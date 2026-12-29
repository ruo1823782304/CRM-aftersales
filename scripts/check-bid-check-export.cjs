// node scripts/check-bid-check-export.cjs — no browser, server or build.
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const { createRequire } = require('node:module');
const repo = path.resolve(__dirname, '..');
const ts = createRequire(path.join(repo, 'frontend/package.json'))('typescript');
const page = fs.readFileSync(path.join(repo, 'frontend/src/pages/BusinessPromotion/BidInfo.tsx'), 'utf8');
const ast = ts.createSourceFile('BidInfo.tsx', page, ts.ScriptTarget.Latest, true, ts.ScriptKind.TSX);
const names = new Set(['moneyText', 'RECONCILIATION_COLUMNS', 'SIGNED_RECONCILIATION_COLUMNS', 'exportCheckResults']);
const declarations = [];
const buttons = [];
function visit(node) {
  if (ts.isVariableDeclaration(node) && names.has(node.name.getText(ast))) declarations.push('const ' + node.getText(ast) + ';');
  if (ts.isFunctionDeclaration(node) && names.has(node.name?.text)) declarations.push(node.getText(ast));
  if (ts.isJsxElement(node) && node.children.some(child => ts.isJsxText(child) && child.text === '导出全部结果')) buttons.push(node.getText(ast));
  ts.forEachChild(node, visit);
}
visit(ast);
for (const filename of ['ContractPanel.tsx', 'ServicePanel.tsx']) {
  const panel = ts.createSourceFile(filename, fs.readFileSync(path.join(repo, 'frontend/src/pages/Dashboard/components', filename), 'utf8'), ts.ScriptTarget.Latest, true, ts.ScriptKind.TSX);
  let percentages = 0;
  function checkPercent(node) {
    if (ts.isObjectLiteralExpression(node)) {
      const props = new Map(node.properties.filter(ts.isPropertyAssignment).map(property => [property.name.getText(panel), property.initializer]));
      if (props.has('get') && ['完成率', '占比'].includes(props.get('title')?.text)) {
        assert.equal(props.get('type')?.text, 'percent', filename + ' exports native percentage values');
        percentages++;
      }
    }
    ts.forEachChild(node, checkPercent);
  }
  checkPercent(panel);
  assert(percentages > 0, filename + ' percentage export was inspected');
}
assert.equal(buttons.length, 2);
for (const [index, state] of ['reconciliation', 'signedReconciliation'].entries()) {
  assert(buttons[index].includes('disabled={!'+ state + '?.length}'), 'Empty results disable export');
  assert(buttons[index].includes(state + ' ?? []'), 'Export the entire result state');
  assert(!buttons[index].includes('.slice('), 'Export must not use the current page');
}
const compile = source => ts.transpileModule(source, {
  compilerOptions: { target: ts.ScriptTarget.ES2020, module: ts.ModuleKind.CommonJS, jsx: ts.JsxEmit.React },
}).outputText;
const downloads = [];
let pending;
const link = { click() { downloads.push({ blob: pending, filename: this.download }); } };
const url = { createObjectURL(blob) { pending = blob; return 'blob:check'; }, revokeObjectURL() {} };
const dom = { createElement: () => link, body: { appendChild() {}, removeChild() {} } };
const csvModule = {};
const requests = [];
let fail = false;
const request = { post: async (...args) => {
  requests.push(args);
  if (fail) throw new Error('export failed');
  return new Blob(['PK\x03\x04'], { type: 'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet' });
} };
new Function('exports', 'require', 'document', 'URL', compile(fs.readFileSync(path.join(repo, 'frontend/src/pages/Dashboard/utils/exportTable.ts'), 'utf8')))(csvModule, () => ({ default: request }), dom, url);
const helpers = new Function('exportTableToCsv', 'dayjs', compile(declarations.join('\n') +
  '\nreturn { RECONCILIATION_COLUMNS, SIGNED_RECONCILIATION_COLUMNS, exportCheckResults };'))(
  csvModule.exportTableToCsv, () => ({ format: () => '20261201_120000' }));

(async () => {
  for (const [index, columns] of [helpers.RECONCILIATION_COLUMNS, helpers.SIGNED_RECONCILIATION_COLUMNS].entries()) {
    const rows = Array.from({ length: 53 }, (_, i) => ({
      leadNumber: '0123' + i, leadNumbers: '0123' + i, contractNo: 'HT-' + i,
      leadCustomerName: '=SUM(1+1)', bidCustomerName: '客户公司',
      leadAmount: 12345.6, bidAmount: null, completedAmount: 12345.59, difference: -0.01, completedCount: 2,
      reason: '客户"有,差异\n需核实', status: '合同签署金额不一致', suggestion: '请核实两边原始资料',
    }));
    await helpers.exportCheckResults('核查结果', columns, rows);
    const download = downloads.at(-1);
    assert.equal(download.filename, '核查结果_20261201_120000.xlsx');
    const [endpoint, data, options] = requests.at(-1);
    assert.equal(endpoint, '/crm/dashboard/table/export');
    assert.equal(options.responseType, 'blob');
    assert.deepEqual(data.headers, columns.map(column => column.title));
    assert.equal(data.rows.length, 53, 'Export every record beyond the current page');
    for (const [c, column] of columns.entries()) for (const [r, row] of rows.entries()) {
      assert.equal(data.rows[r][c], row[column.dataIndex] ?? null, 'Keep raw numbers, exact text and empty values');
      assert.equal(data.types[c], ['leadAmount', 'bidAmount', 'completedAmount', 'difference', 'completedCount'].includes(column.dataIndex) ? 'number' : 'text');
    }
    if (index === 0) {
      assert.equal(data.rows[0][0], '01230', 'Leading zero is never parsed as a number');
      assert.equal(data.rows[0][2], '=SUM(1+1)', 'Literal text is protected by the xlsx string cell type');
      assert.equal(data.rows[0][5], null, 'Missing money remains blank');
    } else assert.equal(data.rows[0][5], -0.01, 'Negative difference stays numeric');
  }
  await csvModule.exportTableToCsv('日期.csv', [{ title: '日期', type: 'date', get: row => row.date }, { title: '数字', get: row => row.number }], [{ date: '2026-12-14', number: NaN }]);
  assert.deepEqual(requests.at(-1)[1], { headers: ['日期', '数字'], types: ['date', 'auto'], rows: [['2026-12-14', null]] });
  assert.equal(downloads.at(-1).filename, '日期.xlsx');
  const count = downloads.length; fail = true;
  await csvModule.exportTableToCsv('失败', [{ title: '值', get: row => row }], [1]);
  assert.equal(downloads.length, count, 'Failed export must not save an error as xlsx');
  console.log('PASS: full-result xlsx requests, numeric money/difference/count, exact text/leading zeros, explicit dates, blank values and failed-download protection.');
})().catch(error => { console.error(error); process.exitCode = 1; });
