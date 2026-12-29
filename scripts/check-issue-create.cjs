// node scripts/check-current.cjs check-issue-create.cjs — real page callbacks, no browser/network/database.
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const { createRequire } = require('node:module');
const root = path.resolve(__dirname, '..');
const req = createRequire(path.join(root, 'frontend/package.json'));
const React = req('react');
const source = fs.readFileSync(path.join(root, 'frontend/src/pages/Issue/List.tsx'), 'utf8');
const code = req('esbuild').transformSync(source, { loader: 'tsx', format: 'cjs', jsx: 'transform' }).code;
global.localStorage = { getItem: () => null };

function page(roleLevel) {
  const states = []; let cursor = 0, values = {}, failure, invalid = false;
  const calls = [], messages = [];
  const form = {
    resetFields: () => { values = {}; }, setFieldsValue: next => { values = { ...next }; },
    validateFields: async () => { if (invalid) throw Error('validation'); return { ...values }; },
  };
  const hookReact = { ...React, useEffect() {}, useRef: () => ({ current: null }), useCallback: fn => fn,
    useState: initial => {
      const index = cursor++;
      if (!(index in states)) states[index] = typeof initial === 'function' ? initial() : initial;
      return [states[index], next => { states[index] = typeof next === 'function' ? next(states[index]) : next; }];
    },
  };
  const loaded = { exports: {} };
  new Function('require', 'module', 'exports', code)(name => {
    if (name === 'react') return hookReact;
    if (name.endsWith('/SemiAntCompat')) return {
      App: { useApp: () => ({ modal: {}, message: { success: value => messages.push(value) } }) },
      Form: Object.assign(() => null, { useForm: () => [form], Item: 'FormItem' }),
      Input: Object.assign(() => null, { TextArea: 'TextArea' }), Select: Object.assign(() => null, { Option: 'Option' }),
      Modal: 'Modal', Space: 'Space', Button: 'Button', Tag: 'Tag',
    };
    if (name.endsWith('/api/issue')) return {
      addIssue: async value => { calls.push(['add', value]); if (failure) throw failure; },
      updateIssue: async value => { calls.push(['edit', value]); if (failure) throw failure; },
      listIssues: async () => ({ rows: [], total: 0 }),
    };
    if (name.endsWith('/PermissionContext')) return { usePermission: () => ({ roleLevel, currentUserId: 99, loaded: true, writableUserIds: [99] }) };
    if (name.endsWith('/useRecordSort')) return { __esModule: true, default: () => ({ query: {}, beginRequest: () => () => true }) };
    if (name.endsWith('/useWeeklySubmitStatus')) return { __esModule: true, default: () => ({ refreshSubmitStatus() {} }) };
    if (name.endsWith('/ColumnFreezeControl')) return { __esModule: true, default: 'ColumnFreezeControl', useColumnFreeze: () => ({ frozenColumnKeys: [] }) };
    if (name.endsWith('/anomalyOptions')) return { ISSUE_ANOMALY_OPTIONS: [], ISSUE_ANOMALY_OPTIONS_WITH_NONE: [], ISSUE_ANOMALY_COLOR_MAP: {} };
    return new Proxy({}, { get: (_, key) => key === '__esModule' ? true : String(key) });
  }, loaded, loaded.exports);
  return {
    calls, messages, setValues: next => { values = next; }, fail: next => { failure = next; }, invalid: next => { invalid = next; },
    render: () => { cursor = 0; return loaded.exports.default(); },
  };
}
function find(tree, predicate) {
  if (Array.isArray(tree)) return tree.flatMap(item => find(item, predicate));
  if (!React.isValidElement(tree)) return [];
  return [...(predicate(tree) ? [tree] : []), ...['children', 'actions', 'footer'].flatMap(key => find(tree.props[key], predicate))];
}
const button = (tree, label) => find(tree, node => node.props.children === label && node.props.onClick)[0];
const modal = tree => find(tree, node => node.type === 'Modal' && /问题信息/.test(node.props.title))[0];

(async () => {
  for (const role of ['admin', 'sysadmin', 'data_entry', 'director', 'manager', 'team_lead', 'staff', 'custom-role']) {
    const app = page(role);
    assert(button(app.render(), '新增'), `${role}: 新增 must be visible`);
    button(app.render(), '新增').props.onClick();
    let tree = app.render();
    assert.equal(modal(tree).props.open, true);
    assert.equal(modal(tree).props.title, '新增问题信息');
    for (const name of ['issueNo', 'title', 'customerName'])
      assert.equal(find(tree, node => node.type === 'FormItem' && node.props.name === name)[0].props.rules[0].required, true);
    const values = { issueNo: 'NEW', title: '新问题', customerName: '测试客户', currentProgress: '初步排查' };
    app.setValues(values); app.invalid(true);
    await button(tree, '保存').props.onClick();
    assert.equal(app.calls.length, 0, 'Invalid forms must not send a request');
    app.invalid(false); app.fail(Error('server rejected'));
    await button(app.render(), '保存').props.onClick();
    assert.equal(modal(app.render()).props.open, true, 'Failed saves preserve the form');
    assert.equal(app.messages.length, 0);
    app.fail(null);
    await button(app.render(), '保存').props.onClick();
    assert.deepEqual(app.calls, [['add', values], ['add', values]]);
    assert.equal(modal(app.render()).props.open, false);
    assert.deepEqual(app.messages, ['新增成功']);
    // Reuse the actual table row action to ensure editing still targets PUT with the original ID.
    tree = app.render();
    const table = find(tree, node => Array.isArray(node.props.columns))[0];
    const row = { id: 7, primaryResponsibleUserId: 99, customerName: '原客户', title: '原问题', currentProgress: '原进度' };
    button(table.props.columns.at(-1).render(null, row), '修改').props.onClick();
    tree = app.render();
    assert.equal(modal(tree).props.title, '修改问题信息');
    assert.equal(find(tree, node => node.type === 'FormItem' && node.props.name === 'issueNo').length, 0);
    app.setValues({ currentProgress: '更新进度' });
    await button(tree, '保存').props.onClick();
    assert.deepEqual(app.calls.at(-1), ['edit', { id: 7, currentProgress: '更新进度' }]);
  }
  console.log('PASS: all roles can create; validation/failure retains form; success closes/refreshes; editing still uses the existing record.');
})().catch(error => { console.error(error); process.exitCode = 1; });
