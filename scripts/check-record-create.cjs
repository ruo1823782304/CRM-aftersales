// Real contract/invoice/payment callbacks; no browser, network, or business database.
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const req = require('node:module').createRequire(path.resolve(__dirname, '../frontend/package.json'));
const ts = req('typescript');
const dayjs = req('dayjs');
const evaluate = (text, bindings) => new Function(...Object.keys(bindings), ts.transpileModule(`return (${text});`, {
  compilerOptions: { target: ts.ScriptTarget.ES2020 },
}).outputText)(...Object.values(bindings));

(async () => {
  for (const kind of ['Contract', 'Invoice', 'Payment']) {
    const file = path.resolve(__dirname, `../frontend/src/pages/${kind}/List.tsx`);
    const source = fs.readFileSync(file, 'utf8');
    const ast = ts.createSourceFile(file, source, ts.ScriptTarget.Latest, true, ts.ScriptKind.TSX);
    const handlers = {}, buttons = [], fields = [];
    function visit(node) {
      if (ts.isVariableDeclaration(node) && ['openModal', 'handleSave'].includes(node.name.getText(ast))) handlers[node.name.getText(ast)] = node.initializer.getText(ast);
      if (ts.isJsxElement(node) && node.children.some(child => ts.isJsxText(child) && child.text.trim() === '新增')) buttons.push(node);
      if (ts.isJsxElement(node) && node.openingElement.tagName.getText(ast) === 'Form.Item') fields.push(node);
      ts.forEachChild(node, visit);
    }
    visit(ast);
    assert.equal(buttons.length, 1, `${kind}: one 新增 toolbar action`);
    assert(buttons[0].openingElement.getText(ast).includes('openModal()'));
    const openState = {};
    const open = evaluate(handlers.openModal, { dayjs, currentUserId: 9, setCurrentRecord: value => { openState.record = value; },
      setModalOpen: value => { openState.open = value; }, modalForm: { resetFields: () => { openState.values = {}; }, setFieldsValue: value => { openState.values = value; } } });
    open({ id: 123, responsible: '旧责任人' }); open();
    assert.equal(openState.record, null);
    assert.equal(openState.open, true);
    assert.equal(openState.values.responsibleUserId, 9);
    assert(!Object.hasOwn(openState.values, 'id'), 'Create must clear the previous record');
    for (const name of kind === 'Contract' ? ['customerName', 'productMode'] : ['customerName', 'contractNo', 'contractAmount', 'amount']) {
      const item = fields.find(node => node.openingElement.attributes.properties.some(attr => attr.name?.text === 'name' && attr.initializer?.text === name));
      const control = item.children.find(node => ts.isJsxElement(node) || ts.isJsxSelfClosingElement(node));
      const disabled = (control.openingElement ?? control).attributes.properties.find(attr => attr.name?.text === 'disabled');
      assert(disabled?.initializer && !evaluate(disabled.initializer.expression.getText(ast), { currentRecord: null, isAdmin: false }), `${kind}: ${name} must accept initial input`);
    }
    for (const scenario of ['create-self', 'create-permitted-owner', 'edit', 'invalid', 'failed', 'double']) {
      const values = { customerName: '测试客户', responsibleUserId: scenario === 'create-permitted-owner' ? 11 : 9, maintainStart: dayjs('2026-12-04'), amount: 10 };
      const calls = [], messages = [];
      let closed = 0, refreshed = 0, release;
      const gate = new Promise(resolve => { release = resolve; });
      const savePending = { current: false };
      const api = async value => { calls.push(value); if (scenario === 'failed') throw Error('rejected'); if (scenario === 'double') await gate; };
      const save = evaluate(handlers.handleSave, { dayjs, currentRecord: scenario === 'edit' ? { id: 123 } : null,
        createOwners: [{ userId: 9, nickName: '本人' }, { userId: 11, nickName: '原权限内责任人' }], savePending, setSaving() {},
        modalForm: { validateFields: async () => { if (scenario === 'invalid') throw Error('invalid'); return values; } },
        [`add${kind}`]: api, [`update${kind}`]: api,
        message: { success: text => messages.push(text), warning: text => assert.fail(text) },
        closeModal: () => closed++, fetchData: () => refreshed++,
      });
      const pending = save();
      if (scenario === 'double') { await save(); release(); }
      await pending;
      assert.equal(savePending.current, false);
      if (scenario === 'invalid') assert.equal(calls.length, 0);
      else {
        assert.equal(calls.length, 1);
        assert.equal(calls[0].id, scenario === 'edit' ? 123 : undefined);
        if (scenario !== 'edit') assert.equal(calls[0].responsible, values.responsibleUserId === 9 ? '本人' : '原权限内责任人');
      }
      assert.equal(closed, ['failed', 'invalid'].includes(scenario) ? 0 : 1);
      assert.equal(refreshed, closed);
      assert.equal(messages.length, closed);
    }
  }
  console.log('PASS: three create buttons, editable initial fields, owner mapping, fresh forms, existing edits, validation/failure retention and duplicate-request guard.');
})().catch(error => { console.error(error); process.exitCode = 1; });
