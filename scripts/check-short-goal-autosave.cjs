// Exercise actual save/effect/navigation callbacks with fake timers; no browser or requests.
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const req = require('node:module').createRequire(path.resolve(__dirname, '../frontend/package.json'));
const ts = req('typescript');
const source = fs.readFileSync(path.resolve(__dirname, '../frontend/src/pages/ShortGoal/index.tsx'), 'utf8');
const ast = ts.createSourceFile('index.tsx', source, ts.ScriptTarget.Latest, true, ts.ScriptKind.TSX);
const callbacks = {};
function visit(node) {
  if (ts.isVariableDeclaration(node) && ['save', 'accept', 'confirmDiscard', 'handleExport'].includes(node.name.getText(ast))) callbacks[node.name.getText(ast)] = node.initializer.getText(ast);
  if (ts.isCallExpression(node) && node.expression.getText(ast) === 'useEffect' && node.arguments[0].getText(ast).includes('autoSaveTimer.current = setTimeout')) callbacks.effect = node.arguments[0].getText(ast);
  ts.forEachChild(node, visit);
}
visit(ast);
const evaluate = (text, bindings) => new Function(...Object.keys(bindings), ts.transpileModule(`return (${text});`, {
  compilerOptions: { target: ts.ScriptTarget.ES2020 },
}).outputText)(...Object.values(bindings));
const goal = { key: 'new-1', content: '新增目标', startDate: null, endDate: null, completed: false, delayed: false, submittable: false };
function harness(options = {}) {
  const draft = options.draft ?? { current: [goal], next: [] };
  const state = { board: { editable: true, week: { start: '2026-11-30' }, revision: 3, ...options.board },
    pending: { current: false }, draftRef: { current: draft }, requests: [], accepted: [], warnings: [], success: [], failed: false, saving: false, dirty: true };
  state.render = currentDraft => {
    state.draftRef.current = currentDraft;
    state.run = evaluate(callbacks.save, { draft: currentDraft, board: state.board, draftRef: state.draftRef, savePending: state.pending,
    setAutoSaveFailed: value => { state.failed = value; }, setSaving: value => { state.saving = value; },
    setDirty: value => { state.dirty = value; }, setBoard: value => { state.board = value; state.accepted.push(value); },
    saveShortGoalWeek: async value => { state.requests.push(value); if (options.gate) await options.gate;
      if (options.fail) throw Error('version conflict'); return { data: { ...state.board, revision: value.revision + 1, current: value.current, next: value.next } }; },
    message: { warning: text => state.warnings.push(text), success: text => state.success.push(text) },
  });
  };
  state.render(draft);
  return state;
}
(async () => {
  const auto = harness();
  assert.equal(await auto.run(true), true);
  assert.equal(auto.requests.length, 1);
  assert.equal(auto.requests[0].revision, 3);
  assert(!Object.hasOwn(auto.requests[0].current[0], 'key'));
  assert.equal(auto.accepted[0].revision, 4);
  assert.equal(auto.dirty, false);
  assert.equal(auto.draftRef.current.current[0], goal, 'Saving never replaces the live input draft or its row keys');
  assert.equal(auto.success.length, 0, 'Autosave does not repeatedly toast');
  assert.equal(auto.pending.current, false);
  const manual = harness(); await manual.run(); assert.equal(manual.success.length, 1);
  for (const draft of [{ current: [{ ...goal, content: '' }], next: [] },
    { current: [{ ...goal, startDate: '2026-12-11', endDate: '2026-12-04' }], next: [] }]) {
    const state = harness({ draft });
    assert.equal(await state.run(true), false); assert.equal(state.requests.length, 0); assert.equal(state.warnings.length, 0);
    assert.equal(await state.run(), false); assert.equal(state.warnings.length, 1);
  }
  const failed = harness({ fail: true });
  assert.equal(await failed.run(true), false);
  assert.equal(failed.failed, true); assert.equal(failed.accepted.length, 0, 'Failure must not overwrite the draft');
  assert.equal(failed.pending.current, false);
  let release; const pending = harness({ gate: new Promise(resolve => { release = resolve; }) });
  const first = pending.run(true); assert.equal(await pending.run(), false); assert.equal(pending.requests.length, 1);
  release(); await first;
  let releaseTyping;
  const typing = harness({ gate: new Promise(resolve => { releaseTyping = resolve; }) });
  const oldSave = typing.run(true);
  const latestDraft = { current: [{ ...goal, content: '保存期间继续输入的新内容' }], next: [{ ...goal, key: 'new-2', content: '保存期间新增' }] };
  typing.render(latestDraft);
  assert.equal(await typing.run(true), false, 'Do not send a second request before the first completes');
  releaseTyping();
  assert.equal(await oldSave, false, 'A stale save must not authorize navigation away from newer input');
  assert.equal(typing.draftRef.current, latestDraft, 'The old response must not overwrite newer text or added rows');
  assert.equal(typing.dirty, true, 'Edits made during a request remain dirty');
  assert.equal(typing.board.revision, 4, 'Keep the new revision for the queued save');
  typing.render(latestDraft);
  assert.equal(await typing.run(true), true);
  assert.equal(typing.requests[1].revision, 4);
  assert.equal(typing.requests[1].current[0].content, latestDraft.current[0].content);
  assert.equal(typing.requests[1].next.length, 1);
  assert.equal(typing.dirty, false);
  const timers = new Map(); let id = 0, saved = 0;
  const fakeTimers = { setTimeout: (callback, delay) => { assert.equal(delay, 30000); timers.set(++id, callback); return id; }, clearTimeout: timer => timers.delete(timer) };
  const timerRef = { current: undefined };
  const effect = overrides => evaluate(callbacks.effect, { dirty: true, board: { editable: true }, history: false, loading: false,
    saving: false, submitting: false, autoSaveFailed: false, autoSaveTimer: timerRef, save: async automatic => { assert.equal(automatic, true); saved++; }, ...fakeTimers, ...overrides })();
  const cleanup = effect(); assert.equal(timers.size, 1); cleanup(); assert.equal(timers.size, 0);
  effect(); await [...timers.values()][0](); assert.equal(saved, 1, 'Typing cancels old timers and saves once after a 30-second pause'); timers.clear();
  for (const override of [{ dirty: false }, { board: { editable: false } }, { history: true }, { loading: true }, { saving: true }, { submitting: true }, { autoSaveFailed: true }]) {
    effect(override); assert.equal(timers.size, 0, 'Read-only/unready views must not autosave');
  }
  const actions = [], confirmations = [];
  const navigate = evaluate(callbacks.confirmDiscard, { dirty: true, board: {}, savePending: { current: false }, autoSaveTimer: timerRef,
    save: async () => { actions.push('save'); return true; }, modal: { confirm: options => confirmations.push(options) }, accept() {}, ...fakeTimers });
  await navigate(() => actions.push('navigate')); assert.deepEqual(actions, ['save', 'navigate']);
  actions.length = 0;
  await navigate(() => actions.push('reset'), false);
  assert.deepEqual(actions, [], 'Reset must not persist the changes being discarded');
  assert.equal(confirmations.length, 1); confirmations[0].onOk(); assert.deepEqual(actions, ['reset']);
  const drafts = [];
  const accept = evaluate(callbacks.accept, { setBoard() {}, setDirty() {}, setAutoSaveFailed() {}, setDraft: value => drafts.push(value) });
  accept({ current: [goal], next: [] }); assert.equal(drafts[0].current[0].key, 'current-0');
  const React = req('react');
  const pageJs = ts.transpileModule(source, { compilerOptions: { module: ts.ModuleKind.CommonJS, target: ts.ScriptTarget.ES2020, jsx: ts.JsxEmit.ReactJSX } }).outputText;
  const elements = node => !React.isValidElement(node) ? [] : [node, ...React.Children.toArray(node.props.children).flatMap(elements)];
  for (const saving of [false, true]) {
    const board = { editable: true, ownerId: 2, week: { start: '2026-11-30', end: '2026-12-06' }, nextWeek: { start: '2026-12-07', end: '2026-12-13' }, current: [goal], next: [] };
    const states = [{ currentUserId: 2, currentWeekStart: '2026-11-30', weeks: [], owners: [] }, 2026, '2026-11-30', 2, false,
      board, [], { current: [goal], next: [] }, true, false, saving, false];
    let index = 0;
    const mock = {
      react: { useState: () => [states[index++], () => {}], useRef: current => ({ current }), useEffect() {} },
      'react/jsx-runtime': req('react/jsx-runtime'), antd: { App: { useApp: () => ({ modal: {}, message: {} }) } },
      dayjs: { default: req('dayjs') }, './style.css': {}, '../../api/shortGoal': {}, '../../api/weeklyReport': {}, '../../utils/dataValidationNotice': {},
    };
    mock['../../components/TableGuide'] = { default: 'TableGuide' };
    for (const name of ['@douyinfe/semi-ui', '@douyinfe/semi-icons', '../../components/SemiAntCompat', '../../components/SemiDataPage'])
      mock[name] = new Proxy({}, { get: (_, key) => key });
    const page = {};
    new Function('require', 'exports', pageJs)(name => { assert(name in mock, `Unexpected import: ${name}`); return mock[name]; }, page);
    const nodes = elements(page.default());
    for (const node of nodes.filter(node => ['TextArea', 'DatePicker', 'Checkbox', 'Dropdown', 'Select'].includes(node.type) && (node.props['aria-label'] || node.type === 'Checkbox')))
      assert.equal(node.props.disabled, false, `${node.type} must remain editable while saving=${saving}`);
    const buttons = nodes.filter(node => node.type === 'Button');
    assert(buttons.some(node => node.props.children === '新增'), 'Saving must not unmount creation controls');
    const queryIndex = buttons.findIndex(node => node.props.children === '查询');
    assert.equal(buttons[queryIndex + 1].props.children, '导出', 'Export sits immediately after query');
    assert.equal(buttons[queryIndex + 1].props.disabled, true, 'Do not export unsaved drafts');
    assert(nodes.some(node => node.type === 'article' && node.key?.includes('new-1')), 'Keep the existing input row key');
  }
  const downloads = [], requested = [], revoked = [];
  const exportBoard = { ownerId: 7, week: { start: '2026-12-07' } };
  const exportGoal = overrides => evaluate(callbacks.handleExport, { board: exportBoard, dirty: false, exporting: false,
    savePending: { current: false }, options: { owners: [{ userId: 7, nickName: '目标人员' }] }, setExporting() {},
    exportShortGoalWeek: async (...args) => { requested.push(args); return 'blob'; },
    URL: { createObjectURL: () => 'blob:export', revokeObjectURL: value => revoked.push(value) },
    document: { createElement: () => { const link = { click: () => downloads.push({ ...link }) }; return link; } }, ...overrides })();
  await exportGoal();
  assert.deepEqual(requested, [['2026-12-07', 7]], 'Export the displayed board, using the same owner/week access scope');
  assert.equal(downloads[0].download, '短目标_目标人员_2026-12-07.xlsx');
  assert.deepEqual(revoked, ['blob:export']);
  for (const override of [{ dirty: true }, { savePending: { current: true } }, { exporting: true }, { board: undefined }]) await exportGoal(override);
  assert.equal(requested.length, 1, 'Unready exports cannot download stale or duplicate data');
  console.log('PASS: background autosave keeps inputs/keys, preserves and queues concurrent edits, serializes revisions, retains failures, protects navigation, and exports the displayed saved board.');
})().catch(error => { console.error(error); process.exitCode = 1; });
