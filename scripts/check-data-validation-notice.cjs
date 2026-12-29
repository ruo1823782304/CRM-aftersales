// node scripts/check-data-validation-notice.cjs — real modules, mocked transport/DOM, no browser/build.
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const req = require('node:module').createRequire(path.resolve(__dirname, '../frontend/package.json'));
const ts = req('typescript');
const React = req('react');
function load(file, mocks = {}) {
  const source = fs.readFileSync(path.resolve(__dirname, '../frontend/src', file), 'utf8');
  const js = ts.transpileModule(source, { compilerOptions: {
    module: ts.ModuleKind.CommonJS, target: ts.ScriptTarget.ES2022, jsx: ts.JsxEmit.ReactJSX,
  } }).outputText;
  const exports = {};
  new Function('require', 'exports', js)(name => {
    if (name in mocks) return mocks[name];
    if (name.endsWith('.css')) return {};
    throw new Error(`Unexpected import in ${file}: ${name}`);
  }, exports);
  return exports;
}
global.window = new EventTarget();
window.innerWidth = 1200; window.innerHeight = 800;
global.document = { body: {} };
global.localStorage = { getItem: () => null };
const timers = new Map();
let timerId = 0, now = 0;
window.setTimeout = (fn, ms) => { timers.set(++timerId, { fn, at: now + ms }); return timerId; };
window.clearTimeout = id => timers.delete(id);
const advance = ms => {
  now += ms;
  for (const [id, timer] of [...timers]) if (timer.at <= now) { timers.delete(id); timer.fn(); }
};
global.ResizeObserver = class { observe() {} disconnect() {} };
const notice = load('utils/dataValidationNotice.ts');
const notices = [], toasts = [], submitted = [];
window.addEventListener(notice.VALIDATION_NOTICE_EVENT, event => notices.push(event.detail));
window.addEventListener('crm-weekly-submitted', event => submitted.push(event.detail));
const transport = { interceptors: {
  request: { use: fn => { transport.before = fn; } },
  response: { use: (ok, fail) => { transport.ok = ok; transport.fail = fail; } },
} };
const queue = [], requests = [];
transport.post = async (url, data, options = {}) => {
  const config = await transport.before({ url, data, method: 'post', headers: {}, ...options });
  requests.push(config);
  const response = queue.shift();
  assert(response, `No response queued for ${url}`);
  if (response.httpError) return transport.fail({ config, response: { status: 500, data: response } });
  return transport.ok({ config, data: response });
};
load('utils/request.ts', {
  axios: { default: { create: () => transport, isCancel: () => false } },
  '@douyinfe/semi-ui': { Toast: Object.fromEntries(['warning', 'error'].map(type => [type, text => toasts.push({ type, text })])) },
  './fieldRuleState': { fieldRuleRequestState: () => null }, './listFilters': { listFilterParams: value => value },
  './dataValidationNotice': notice,
});
const api = load('api/weeklyReport.ts', { '../utils/request': { default: transport }, '../utils/dataValidationNotice': notice });
const imports = load('utils/importError.ts');
const elements = node => !React.isValidElement(node) ? [] : [node, ...React.Children.toArray(node.props.children).flatMap(elements)];

// Minimal hook host: execute the real component's event handlers and effect cleanup.
function mount() {
  const hooks = []; let index, jobs, tree;
  const equal = (a, b) => a && b && a.length === b.length && a.every((value, i) => Object.is(value, b[i]));
  const react = {
    useState(initial) { const i = index++; if (!hooks[i]) hooks[i] = { value: initial }; return [hooks[i].value, value => { hooks[i].value = typeof value === 'function' ? value(hooks[i].value) : value; }]; },
    useRef(value) { const i = index++; return hooks[i] ||= { current: value }; },
    useCallback(fn, deps) { const i = index++; if (!equal(hooks[i]?.deps, deps)) hooks[i] = { value: fn, deps }; return hooks[i].value; },
    useEffect(fn, deps) { const i = index++; if (!equal(hooks[i]?.deps, deps)) jobs.push(() => { hooks[i]?.cleanup?.(); hooks[i] = { deps, cleanup: fn() }; }); },
  };
  const component = load('components/DataValidationNotice.tsx', {
    react, 'react/jsx-runtime': req('react/jsx-runtime'), 'react-dom': { createPortal: node => node },
    '@douyinfe/semi-ui': { Button: 'Button' },
    '@ant-design/icons': Object.fromEntries(['CloseOutlined', 'PushpinOutlined', 'PushpinFilled', 'DownOutlined', 'UpOutlined', 'ExclamationCircleFilled'].map(name => [name, name])),
    '../utils/dataValidationNotice': notice,
  }).default;
  const host = {
    render() {
      index = 0; jobs = []; tree = component();
      if (tree) tree.props.ref.current = { getBoundingClientRect: () => ({ left: tree.props.style?.left ?? 300,
        top: tree.props.style?.top ?? 24, width: 600, height: tree.props.className.includes('is-expanded') ? 600 : 260 }) };
      jobs.forEach(fn => fn()); return tree;
    },
    nodes: () => elements(tree), button: label => host.nodes().find(node => node.type === 'Button' && node.props['aria-label'] === label),
    unmount: () => hooks.forEach(hook => hook.cleanup?.()),
  };
  host.render(); return host;
}

(async () => {
  const message = '代提交人：本周数据存在37条错误，无法提交：\n' + Array.from({ length: 37 }, (_, i) => `${i + 1}.问题[WT-${i}/客户；2.产品]：缺少类型、缺少进度`).join('\n');
  queue.push({ code: 500, msg: message });
  await assert.rejects(api.submitWeek('issue'), error => error.dataNoticeHandled === true);
  assert.equal(toasts.length, 0, 'Business failures must not also show a plain toast');
  assert.equal(notices.at(-1).rows.length, 37, 'Never cut off the returned rows');
  assert.match(notices.at(-1).rows[0].label, /^代提交人：问题/);
  assert.equal(notices.at(-1).rows[0].issues[0], '缺少类型、缺少进度');
  assert.equal(notice.validationRows('本周数据存在2条错误，无法提交：1.问题[A]：缺少类型；2.问题[B]：缺少进度').length, 2);
  for (const msg of ['SQL syntax error 缺少字段', 'NullPointerException', '缺少配置，请联系管理员', '程序异常，无法校验', 'NoSuchMethodError: 校验失败']) {
    const count = notices.length;
    queue.push({ code: 500, msg });
    await assert.rejects(api.submitWeek('contract'), error => !error.dataNoticeHandled);
    assert.equal(notices.length, count, 'System failures must keep the original error presentation');
  }
  const details = [{ row: 4, sheet: '问题', msg: '缺少名称' }, { row: 4, sheet: '问题', msg: '缺少类型' },
    { row: 4, sheet: '其他', msg: '日期无效' }, { row: 5, sheet: '问题', msg: '<script>仅作为文字</script>' }];
  queue.push({ code: 200, data: { successCount: 2, failCount: 4, failDetails: details, skipCount: 1, skipDetails: ['WT-9'] } });
  const imported = await transport.post('/crm/issue/importData', {});
  assert.equal(imported.data.dataNoticeHandled, true);
  assert.equal(notices.at(-1).rows.length, 3, 'Group by sheet and actual Excel row, never by row alone');
  assert.deepEqual(notices.at(-1).rows[0].issues, ['缺少名称', '缺少类型']);
  assert.match(notices.at(-1).description, /WT-9/);
  queue.push({ code: 500, msg: '全量导入校验失败，未清空历史数据', data: details, httpError: true });
  await assert.rejects(transport.post('/crm/issue/importData', {}), error => error.dataNoticeHandled);
  let duplicate = 0;
  imports.showImportError({ dataNoticeHandled: true }, () => duplicate++);
  assert.equal(duplicate, 0);
  imports.showImportError(new Error('请联系管理员'), () => duplicate++);
  assert.equal(duplicate, 1);
  for (const url of ['/crm/invoiceChange/importData', '/crm/paymentChange/importData', '/crm/signingChange/importData', '/crm/dispatch/importContract']) {
    const msg = '客户名称或简称未在客户管理中登记：未登记客户甲';
    const count = toasts.length;
    queue.push({ code: 500, msg });
    await assert.rejects(transport.post(url, {}), error => error.dataNoticeHandled && error.message === msg);
    assert.equal(toasts.length, count, 'Missing customer errors must use the visible validation panel without a second format toast');
    assert.deepEqual(notices.at(-1).rows[0].issues, [msg]);
  }
  for (const [page, api] of [['Invoice/Change', 'importInvoiceChanges'], ['Payment/Change', 'importPaymentChanges'], ['BusinessLead/SigningChange', 'importSigningChanges']]) {
    const source = fs.readFileSync(path.resolve(__dirname, `../frontend/src/pages/${page}.tsx`), 'utf8');
    const ast = ts.createSourceFile(page, source, ts.ScriptTarget.Latest, true, ts.ScriptKind.TSX);
    let expression;
    function visit(node) {
      if (ts.isVariableDeclaration(node) && node.name.getText(ast) === 'handleFileChange') expression = node.initializer.getText(ast);
      ts.forEachChild(node, visit);
    }
    visit(ast); assert(expression, `${page}: import handler missing`);
    const js = ts.transpileModule(`return ${expression}`, { compilerOptions: { target: ts.ScriptTarget.ES2022 } }).outputText;
    for (const handled of [false, true]) {
      const shown = [], reason = '未找到线索：XS-123';
      const run = new Function(api, 'message', 'fetchData', 'showImportError', js)(
        async () => { throw Object.assign(new Error(reason), { dataNoticeHandled: handled }); },
        { error: text => shown.push(text), success: () => assert.fail('Failed import cannot show success') },
        () => assert.fail('Failed import cannot refresh as success'), imports.showImportError);
      await run({ target: { files: [new Blob(['excel'])], value: 'selected.xlsx' } });
      assert.deepEqual(shown, handled ? [] : [reason], `${page}: keep the actual reason and suppress duplicate notices`);
    }
  }
  assert.equal(notice.showImportValidationResult('/crm/issue/importData', { failDetails: [{ row: 2, msg: 'SQL Exception' }] }), false);
  const beforeSuccess = notices.length;
  queue.push({ code: 200, data: { successCount: 3, failCount: 0, failDetails: [] } });
  await transport.post('/crm/issue/importData', {});
  assert.equal(notices.length, beforeSuccess, 'Successful imports retain their existing result dialog');
  queue.push({ code: 200, data: { formulaErrorCount: 2, formulaErrors: [
    { sheetName: 'Sheet1', cell: 'B4', columnName: '金额', errorValue: '#VALUE!' },
    { sheetName: 'Sheet1', cell: 'C4', columnName: '预算', errorValue: '#N/A' },
  ] } });
  await transport.post('/crm/completed/importHistory', {});
  assert.equal(notices.at(-1).rows.length, 1, 'Formula errors on the same Excel row are grouped together');
  assert.equal(notices.at(-1).rows[0].issues.length, 2);

  const warning = token => ({ submitted: false, needsConfirmation: true, confirmationToken: token, message: '进度很久没更新了，请确认跟进情况',
    reminders: [{ id: 1, publicationName: '发文', customerName: '客户', productName: '产品', followStatus: '客服跟进' }] });
  queue.push({ code: 200, data: warning('first') });
  await api.submitWeek('business_promotion');
  assert.equal(notices.at(-1).title, '进度很久没更新了，请确认跟进情况');
  assert.deepEqual(notices.at(-1).rows[0].issues, ['客服跟进：进度很久没更新了，请确认跟进情况']);
  assert.equal(submitted.length, 0);
  const retry = notices.at(-1).confirm;
  queue.push({ code: 200, data: warning('changed') });
  await retry();
  assert.equal(requests.at(-1).params.confirmationToken, 'first');
  assert.equal(submitted.length, 0, 'Changed data must be confirmed again');
  queue.push({ code: 200, data: { submitted: true } });
  await notices.at(-1).confirm();
  assert.equal(requests.at(-1).params.confirmationToken, 'changed');
  assert.deepEqual(submitted, ['business_promotion']);
  assert.equal(notices.at(-1), null, 'Successful submission dismisses the old validation notice');

  queue.push({ code: 200, data: { submitted: false, needsConfirmation: true, confirmationToken: 'market-lead',
    reminders: [{ id: 7, publicationName: '市场推广', customerName: '测试机构', productName: '测试产品', message: '线索编号【XS-1】在线索跟进中不存在，请核对' }] } });
  await api.submitWeek('business_promotion');
  assert.deepEqual(notices.at(-1).rows, [{ label: '市场推广 / 测试机构 / 测试产品', issues: ['线索编号【XS-1】在线索跟进中不存在，请核对'] }]);
  queue.push({ code: 200, data: { submitted: true } });
  await notices.at(-1).confirm();
  assert.equal(requests.at(-1).params.confirmationToken, 'market-lead', 'Missing lead warnings can be explicitly confirmed');
  assert.equal(notices.at(-1), null);

  const host = mount();
  const importDetails = Array.from({ length: 37 }, (_, i) => ({ sheet: i === 0 ? '=工作表' : '新签预测', row: i + 2,
    msg: i === 0 ? '=HYPERLINK("https://example.invalid")' : `第${i + 1}项SQL账号、金额、日期问题` }));
  queue.push({ code: 500, msg: '发现37行数据有问题；本次导入全部未保存', data: { validationFailure: true, failDetails: importDetails } });
  const beforeImportToasts = toasts.length;
  await assert.rejects(transport.post('/crm/signForecast/importData', {}), error => error.dataNoticeHandled);
  assert.equal(toasts.length, beforeImportToasts, 'Structured validation values containing SQL remain business data');
  const fullImport = notices.at(-1);
  assert.equal(fullImport.rows.length, 37);
  assert.equal(fullImport.exportName, '新签预测导入错误明细.csv');
  host.render();
  assert.equal(host.nodes().filter(node => node.type === 'li').length, 3);
  let savedBlob, downloaded;
  const createUrl = URL.createObjectURL, revokeUrl = URL.revokeObjectURL;
  URL.createObjectURL = blob => { savedBlob = blob; return 'blob:validation-export'; };
  URL.revokeObjectURL = url => assert.equal(url, 'blob:validation-export');
  document.createElement = name => { assert.equal(name, 'a'); const link = { click() { downloaded = { name: link.download, href: link.href }; } }; return link; };
  try {
    host.nodes().find(node => node.type === 'Button' && node.props.children === '导出错误明细').props.onClick();
    assert.equal(downloaded.name, '新签预测导入错误明细.csv');
    const csv = await savedBlob.text();
    assert(csv.includes('第37项SQL账号、金额、日期问题'), 'Collapsed export must include the final hidden error');
    assert(csv.includes('第 38 行'));
    assert(csv.includes('"\'=工作表') && csv.includes('"\'=HYPERLINK(""'), 'Formula-like spreadsheet content is exported as safe text');
  } finally { URL.createObjectURL = createUrl; URL.revokeObjectURL = revokeUrl; }
  const escaped = notice.validationNoticeCsv([{ label: '客户,"甲"', issues: ['首行\r\n次行', '\t+SUM(1,1)'] }]);
  assert(escaped.startsWith('\uFEFF'));
  assert(escaped.includes('"客户,""甲"""'));
  assert(escaped.includes('"首行\r\n次行"'));
  assert(escaped.includes('"\'\t+SUM(1,1)"'));
  const large = { title: '数据有问题', rows: Array.from({ length: 37 }, (_, i) => ({ label: `数据${i}`, issues: ['缺少名称', '缺少进度'] })) };
  for (const count of [0, 1, 2, 3, 4, 23, 37]) {
    notice.showValidationNotice({ ...large, rows: large.rows.slice(0, count) }); host.render();
    assert.equal(host.nodes().filter(node => node.type === 'li').length, Math.min(count, 3));
    const expand = host.nodes().find(node => node.type === 'Button' && node.props['aria-expanded'] === false);
    if (count <= 3) {
      assert.equal(expand, undefined, 'Fully visible notices must not offer expansion');
    } else {
      assert.equal(expand.props.children, `展开（剩余${count - 3}条）`, 'Count only rows hidden by the preview');
      expand.props.onClick(); host.render();
      assert.equal(host.nodes().filter(node => node.type === 'li').length, count);
      const collapse = host.nodes().find(node => node.type === 'Button' && node.props['aria-expanded'] === true);
      assert.equal(collapse.props.children, '收起');
      collapse.props.onClick(); host.render();
      assert.equal(host.nodes().filter(node => node.type === 'li').length, 3);
      assert.equal(host.nodes().find(node => node.type === 'Button' && node.props['aria-expanded'] === false).props.children, `展开（剩余${count - 3}条）`);
    }
  }
  notice.showValidationNotice(large); host.render();
  assert.equal(host.nodes().filter(node => node.type === 'li').length, 3);
  advance(2999); assert(host.render());
  host.render().props.onMouseEnter(); host.render(); advance(6000); assert(host.render(), 'Hover pauses dismissal');
  host.render().props.onMouseLeave(); host.render(); advance(2999); assert(host.render()); advance(1); assert.equal(host.render(), null);
  notice.showValidationNotice(large); host.render();
  host.button('固定提示').props.onClick(); host.render();
  advance(10000); assert(host.render(), 'Pinned notices must remain visible');
  assert.equal(host.render().type, 'section', 'A pinned notice has no modal or backdrop');
  host.nodes().find(node => node.type === 'Button' && node.props['aria-expanded'] === false).props.onClick(); host.render();
  assert.equal(host.nodes().filter(node => node.type === 'li').length, 37, 'Expanded view retains all errors');
  const header = host.nodes().find(node => node.type === 'header');
  header.props.onPointerDown({ button: 0, pointerId: 1, clientX: 310, clientY: 30, target: { closest: () => null },
    currentTarget: { setPointerCapture() {} }, preventDefault() {} });
  header.props.onPointerMove({ pointerId: 1, clientX: 9999, clientY: 9999 }); host.render();
  assert.deepEqual(host.render().props.style, { left: 592, top: 192, transform: 'none' }, 'Dragging stays within the viewport');
  header.props.onPointerUp();
  window.innerWidth = 800; window.innerHeight = 700; window.dispatchEvent(new Event('resize')); host.render();
  assert.equal(host.render().props.style.left, 192);
  notice.showValidationNotice({ ...large, title: '重新校验' }); host.render();
  assert(host.button('取消固定提示'), 'Rechecking updates the pinned panel instead of creating another');
  host.button('取消固定提示').props.onClick(); host.render(); advance(3000); assert.equal(host.render(), null);
  notice.showValidationNotice(large); host.render(); host.button('固定提示').props.onClick(); host.render();
  host.button('关闭提示').props.onClick(); host.render(); notice.showValidationNotice(large); host.render();
  assert(host.button('固定提示'), 'Closing a pinned notice resets pin state');
  const oldPage = notice.validationNoticePage();
  host.unmount();
  const nextPage = mount();
  notice.showValidationNotice(large, oldPage); assert.equal(nextPage.render(), null, 'Late requests must not leak onto the next page');
  nextPage.unmount();
  console.log('PASS: submission/import grouping, all details, shared confirmation, legacy system errors, timer/hover, pin/unpin, expansion, drag/resize, and page cleanup');
})().catch(error => { console.error(error); process.exitCode = 1; });
