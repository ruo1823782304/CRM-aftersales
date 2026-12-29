// Run: node scripts/check-import-confirmation.cjs (no browser or services required)
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const ts = require('../frontend/node_modules/typescript');

function handler(file, name, bindings) {
  const source = ts.createSourceFile(file, fs.readFileSync(path.join(__dirname, '../frontend/src/pages', file), 'utf8'),
    ts.ScriptTarget.Latest, true, ts.ScriptKind.TSX);
  let expression;
  function visit(node) {
    if (ts.isVariableDeclaration(node) && node.name.getText(source) === name) expression = node.initializer.getText(source);
    ts.forEachChild(node, visit);
  }
  visit(source);
  assert.ok(expression, `${file}: missing ${name}`);
  const js = ts.transpileModule(`const handle = ${expression}; return handle;`, {
    compilerOptions: { target: ts.ScriptTarget.ES2022, module: ts.ModuleKind.None },
  }).outputText;
  return new Function(...Object.keys(bindings), js)(...Object.values(bindings));
}

async function check(file, name, account) {
  const confirmations = [];
  let uploads = 0;
  const performUpload = async () => { uploads++; return { data: {} }; };
  const run = handler(file, name, {
    ...account, permissionLoaded: true,
    modal: { confirm: options => confirmations.push(options) },
    message: { error: text => assert.fail(text) },
    performUpload, importIssues: performUpload, setImportResult() {}, fetchData() {},
  });
  const select = () => name === 'handleFileChange'
    ? run({ target: { files: [new Blob(['excel'])], value: 'selected.xlsx' } })
    : run(new Blob(['excel']));
  await select();
  const globalImport = account.currentUserId === 1 || file === 'TaskSummary/CompletedSummary.tsx' && ['admin', 'sysadmin'].includes(account.roleLevel);
  if (globalImport || account.roleLevel === 'data_entry') {
    assert.equal(uploads, 0, 'Must wait for confirmation before uploading');
    assert.equal(confirmations.length, 1);
    const content = confirmations[0].content;
    assert.ok(content.includes(`您的角色为${globalImport ? '管理员' : '部门管理员'}`));
    assert.match(content, /导入会先清空.*再导入，请您确认/);
    assert.ok(content.includes(globalImport ? '全系统' : '本部门（含下属组）'));
    // Dismissing the first confirmation must leave the file unuploaded.
    await select();
    assert.equal(uploads, 0);
    assert.equal(confirmations.length, 2);
    await confirmations[1].onOk();
    assert.equal(uploads, 1, 'Confirmation uploads exactly once');
  } else {
    assert.equal(confirmations.length, 0, 'Incremental imports must not ask for confirmation');
    assert.equal(uploads, 1, 'Incremental import starts directly');
  }
}

(async () => {
  for (const [file, name] of [['Issue/List.tsx', 'handleFileChange'], ['TaskSummary/CompletedSummary.tsx', 'handleUpload']]) {
    for (const account of [
      { currentUserId: 1, roleLevel: 'admin' },
      { currentUserId: 999, roleLevel: 'data_entry' },
      ...['admin', 'sysadmin', 'director', 'manager', 'team_lead', 'staff'].map(roleLevel => ({ currentUserId: 20, roleLevel })),
    ]) await check(file, name, account);
  }
  for (const state of [{ permissionLoaded: false, currentUserId: 1 }, { permissionLoaded: true, currentUserId: null }]) {
    const run = handler('TaskSummary/CompletedSummary.tsx', 'handleUpload', {
      ...state, roleLevel: 'admin', modal: { confirm: () => assert.fail('Permissions unavailable') },
      performUpload: () => assert.fail('Permissions unavailable'),
    });
    assert.equal(run(new Blob()), false);
  }
  console.log('PASS: completed admin/sysadmin global replacement, department replacement and cancel protection; issue import policy unchanged.');
})().catch(error => { console.error(error); process.exitCode = 1; });
