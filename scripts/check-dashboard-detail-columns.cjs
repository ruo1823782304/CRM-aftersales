// Run: node scripts/check-dashboard-detail-columns.cjs
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const { createRequire } = require('node:module');
const repo = path.resolve(__dirname, '..');
const ts = createRequire(path.join(repo, 'frontend/package.json'))('typescript');
const file = path.join(repo, 'frontend/src/pages/Dashboard/components/DashboardDetailDrawer.tsx');
const ast = ts.createSourceFile(file, fs.readFileSync(file, 'utf8'), ts.ScriptTarget.Latest, true, ts.ScriptKind.TSX);
const initializers = {};
let drawer;
function visit(node) {
  if (ts.isVariableDeclaration(node)) initializers[node.name.getText(ast)] = node.initializer;
  if (ts.isJsxOpeningElement(node) && node.tagName.getText(ast) === 'Drawer') drawer = node;
  ts.forEachChild(node, visit);
}
visit(ast);
assert.equal(drawer.attributes.properties.find(attr => attr.name?.getText(ast) === 'width')?.initializer?.text, '80%',
  'Drilldown must leave 20% of the viewport visible on the left');
const js = source => ts.transpileModule(source, { fileName: 'columns.tsx', compilerOptions: { target: ts.ScriptTarget.ES2020, jsx: ts.JsxEmit.React } }).outputText;
const columns = new Function('filteredRows', 'request', 'detailColumns', js(`
  const expanded = false;
  const LABELS = ${initializers.LABELS.getText(ast)};
  const BUSINESS_PROMOTION_COLUMNS = ${initializers.BUSINESS_PROMOTION_COLUMNS.getText(ast)};
  return (${initializers.columns.arguments[0].getText(ast)})();
`));
const expected = ['focus', 'responsible', 'customerName', 'paymentRound', 'amount', 'invoiceDueDate', 'expectedInvoiceTime'];
const invoiceSchema = expected.map(key => ({ key, title: key === 'invoiceDueDate' ? '应开票时间' : key }));
for (const rows of [[{ id: 1, amount: 100 }], [{ focus: '已超期', amount: 100, invoiceDueDate: '2026-10-30' }]]) {
  const result = columns(rows, { moduleType: 'invoice', metricKey: 'invoice_need_change' }, invoiceSchema);
  assert.deepEqual(result.map(column => column.key), expected, 'Column order must not depend on response keys or missing values');
  assert.equal(result[5].title, '应开票时间');
  assert.equal(result[5].render(undefined), '-', 'Keep the date column when all values are empty');
}
for (const request of [{ moduleType: 'payment', metricKey: 'payment_need_change' },
  { moduleType: 'invoice', metricKey: 'invoice_overdue' }]) {
  assert.deepEqual(columns([{ id: 1, amount: 100, focus: '已超期' }], request, []).map(column => column.key), ['amount', 'focus']);
}
const bidSchema = [{ key: 'productName', title: '产品名称' }, { key: 'phaseStatus', title: '前后期状态' }];
assert.deepEqual(columns([{ id: 1 }], { moduleType: 'bid_info' }, bidSchema).map(column => column.key), ['productName', 'phaseStatus']);
console.log('PASS: server-defined detail columns, empty dates, bid product/phase columns and legacy fallback');
