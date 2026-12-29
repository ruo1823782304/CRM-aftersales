// Real component callbacks and API serialization; no browser, network, build, or database.
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const req = require('node:module').createRequire(path.resolve(__dirname, '../frontend/package.json'));
const ts = req('typescript');
const jsx = req('react/jsx-runtime');
const load = (file, mocks) => {
  const source = fs.readFileSync(path.resolve(__dirname, '../frontend/src', file), 'utf8');
  const exports = {};
  new Function('require', 'exports', ts.transpileModule(source, { compilerOptions: {
    module: ts.ModuleKind.CommonJS, target: ts.ScriptTarget.ES2022, jsx: ts.JsxEmit.ReactJSX,
  } }).outputText)(name => {
    assert(name in mocks, `Unexpected dependency: ${name}`);
    return mocks[name];
  }, exports);
  return exports;
};
let userId = 10, fail = false, gate;
const requests = [];
const api = load('api/businessLead.ts', { '../utils/request': { default: { post: async (url, body) => {
  requests.push({ url, body });
  if (gate) await gate;
  if (fail) throw Error('Server rejected the receipt');
} } } });
const summary = { manager: { userId: 13, userName: '经理', modifiedAt: '2026-12-04 09:00:00', changes: [
  { field: 'followUpDescription', label: '跟进情况说明', before: '旧内容', after: '新内容' },
] } };
function mount(props = { recordId: 1, summaries: summary, read: false, version: 'v1' }) {
  const states = []; let index, tree;
  const component = load('pages/BusinessLead/LeaderSummary.tsx', {
    react: { useState: initial => { const slot = index++; if (!(slot in states)) states[slot] = initial;
      return [states[slot], value => { states[slot] = value; }]; } },
    'react/jsx-runtime': jsx, '@douyinfe/semi-ui': { Popover: 'Popover' },
    '@douyinfe/semi-icons': { IconComment: 'FilledComment', IconCommentStroked: 'OutlinedComment' },
    '../../api/businessLead': api, '../../contexts/PermissionContext': { usePermission: () => ({ currentUserId: userId }) },
  }).default;
  const host = {
    render(next = props) { props = next; index = 0; tree = component(props); return tree; },
    button: () => tree.props.children.props.children,
    popover: () => tree.props.children,
  };
  host.render(); return host;
}
const unread = host => {
  assert.match(host.button().props['aria-label'], /未读/);
  assert.equal(host.button().props.style.color, '#d92d20');
  assert.equal(host.button().props.children.type, 'FilledComment');
};
const read = host => {
  assert.match(host.button().props['aria-label'], /已读/);
  assert.equal(host.button().props.style.color, '#000');
  assert.equal(host.button().props.children.type, 'OutlinedComment');
};
(async () => {
  assert.equal(mount({ recordId: 1, summaries: {} }).render(), null);
  const entries = {
    change11: { ...summary.manager, roleLevel: 'staff', userName: '员工甲', modifiedAt: '2026-12-11 10:00:00' },
    change18: { ...summary.manager, roleLevel: 'team_lead', userName: '组长乙', modifiedAt: '2026-12-18 10:00:00' },
    change18Again: { ...summary.manager, roleLevel: 'staff', userName: '员工甲', modifiedAt: '2026-12-18 10:00:00', revision: 3 },
  };
  const allChanges = mount({ recordId: 1, summaries: entries, read: false, version: 'multi' });
  const contents = allChanges.popover().props.content.props.children;
  assert.match(contents[0].props.children, /近10天/);
  const sections = contents[1];
  assert.deepEqual(sections.map(section => section.key), ['change18Again', 'change18', 'change11'], 'All actors and repeated same-actor changes render newest first');
  assert.equal(sections[0].props.children[0].props.children.join(''), '员工甲的修改');
  assert.match(allChanges.button().props['aria-label'], /线索修改记录/);
  const host = mount(); unread(host);
  assert.equal(host.button().props.style.padding, 0);
  assert.equal(host.button().props.style.width, 20, '20px button fits inside the 44px cell with 12px padding each side');
  assert.equal(host.button().props.style.justifyContent, 'center');
  host.popover().props.onVisibleChange(true); host.render(); unread(host);
  host.render().props.onFocus(); host.render(); unread(host);
  assert.equal(requests.length, 0, 'Hover/focus previews do not mark read');
  await host.button().props.onClick(); host.render(); read(host);
  assert.deepEqual(requests, [{ url: '/crm/businessLead/1/leaderSummary/read', body: { version: 'v1' } }]);
  await host.button().props.onClick(); assert.equal(requests.length, 1, 'Already read clicks need no additional write');
  read(mount({ recordId: 1, summaries: summary, read: true, version: 'v1' }));
  const v2 = { recordId: 1, summaries: summary, read: false, version: 'v2' };
  host.render(v2); unread(host);
  let release; gate = new Promise(resolve => { release = resolve; });
  const pending = host.button().props.onClick();
  host.render({ ...v2, version: 'v3' }); unread(host);
  release(); await pending; gate = undefined;
  host.render(); unread(host);
  fail = true; await host.button().props.onClick(); host.render(); unread(host);
  fail = false; await host.button().props.onClick(); host.render(); read(host);
  userId = 11; host.render(); unread(host);
  userId = 10; host.render({ ...v2, recordId: 2, version: 'v3' }); unread(host);
  const count = requests.length;
  host.render({ ...v2, version: undefined }); await host.button().props.onClick();
  userId = null; host.render(v2); await host.button().props.onClick();
  assert.equal(requests.length, count, 'Missing session/version cannot submit a read receipt');
  const page = fs.readFileSync(path.resolve(__dirname, '../frontend/src/pages/BusinessLead/List.tsx'), 'utf8');
  const ast = ts.createSourceFile('List.tsx', page, ts.ScriptTarget.Latest, true, ts.ScriptKind.TSX);
  let checked = false;
  const visit = node => {
    if (ts.isJsxSelfClosingElement(node) && node.tagName.getText(ast) === 'LeaderSummary') {
      const attrs = Object.fromEntries(node.attributes.properties.map(attr => [attr.name.getText(ast), attr.initializer.expression.getText(ast)]));
      assert.equal(attrs.recordId, 'row.id'); assert.equal(attrs.read, 'row.leaderSummaryRead'); assert.equal(attrs.version, 'row.leaderSummaryVersion');
      checked = true;
    }
    ts.forEachChild(node, visit);
  };
  visit(ast); assert(checked);
  console.log('PASS: centered icon, red unread/black outlined read, click-only server receipts, reload, new versions, races, failure retry and account/record isolation.');
})().catch(error => { console.error(error); process.exitCode = 1; });
