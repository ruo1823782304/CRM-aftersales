// node scripts/check-department-default-filters.cjs — runs source expressions without a browser.
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const ts = require('node:module').createRequire(path.resolve(__dirname, '../frontend/package.json'))('typescript');
const read = file => ts.createSourceFile(file, fs.readFileSync(path.resolve(__dirname, '../frontend/src/pages', file), 'utf8'), ts.ScriptTarget.Latest, true, ts.ScriptKind.TSX);
for (const file of ['Invoice/Change.tsx', 'Payment/Change.tsx', 'BusinessLead/SigningChange.tsx']) {
  const ast = read(file);
  let expression;
  const visit = node => {
    if (ts.isVariableDeclaration(node) && node.name.getText(ast) === 'status') expression = node.initializer.getText(ast);
    ts.forEachChild(node, visit);
  };
  visit(ast);
  assert.ok(expression, file);
  const status = new Function('filters', 'roleLevel', `return ${expression}`);
  for (const role of ['admin', 'data_entry', 'staff']) {
    assert.equal(status({ customerName: '' }, role), '');
    assert.equal(status({ customerName: '客户' }, role), '');
    for (const selected of ['', '待提交', '待审批', '已完结']) assert.equal(status({ status: selected }, role), selected);
  }
}
for (const file of ['BusinessLead/List.tsx', 'BusinessPromotion/BidInfo.tsx']) {
  const ast = read(file);
  let callback;
  const visit = node => {
    if (ts.isCallExpression(node) && node.expression.getText(ast) === 'useEffect' && node.arguments[0]?.getText(ast).includes('setSearchParams({})')) callback = node.arguments[0].getText(ast);
    ts.forEachChild(node, visit);
  };
  visit(ast);
  assert.ok(callback, file);
  const run = new Function('permission', 'loaded', 'roleLevel', 'setFilters', 'setSearchParams', `return (${callback})();`);
  for (const loaded of [false, true]) for (const roleLevel of ['staff', 'admin', 'data_entry']) {
    const changes = [];
    run({ loaded, roleLevel }, loaded, roleLevel, value => changes.push(value), value => changes.push(value));
    assert.deepEqual(changes, loaded && ['admin', 'sysadmin', 'data_entry'].includes(roleLevel) ? [{}, {}] : []);
  }
}
console.log('PASS: unrestricted default statuses and administrator filters, with explicit selections preserved.');
