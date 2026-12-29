// Execute the task page/form callbacks in Node; no browser, service or database.
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const req = require('node:module').createRequire(path.resolve(__dirname, '../frontend/package.json'));
const React = req('react');
const read = name => fs.readFileSync(path.resolve(__dirname, '..', name), 'utf8');
let state = [], cursor = 0, effects = [], calls = [], notices = [], marked = 0;
let permission = { currentUserId: 2, roleLevel: 'staff', writableAll: false, writableUserIds: [2], moduleWritableUserIds: {}, canDelete: false };
const hooks = { ...React, useState(initial) {
  const index = cursor++;
  if (!(index in state)) state[index] = typeof initial === 'function' ? initial() : initial;
  const values = state;
  return [values[index], value => { values[index] = typeof value === 'function' ? value(values[index]) : value; }];
}, useRef(initial) { return hooks.useState(() => ({ current: initial }))[0]; }, useCallback: fn => fn, useEffect: fn => effects.push(fn) };
const managers = [{ userId: 2, nickName: '员工甲' }, { userId: 115, nickName: '张瑶瑶' }, { userId: 116, nickName: '经理下属' }];
const fixture = { id: 9, name: '调研任务', rulesVersion: 'rules-v1', status: '进行中', fields: [
  ...[['taskName', '任务名称'], ['serviceManager', '客户经理'], ['institutionName', '机构名称'], ['f3', '反馈']].map(([id, label]) => ({ id, label, required: true, type: 'text', options: [] })),
  { id: 'f4', label: '是否有意向', required: false, type: 'text', options: ['是', '否'] },
] };
const sourceRow = { id: 6, taskId: 9, taskName: fixture.name, responsibleUserId: 2, serviceManager: '员工甲', institutionName: '潜在机构', values: { f3: '原反馈', f4: '是' } };
let taskData = [fixture], wholeTask = false, completionFailure = false, completionMissing = false, completionGate;
const api = { researchTasks: async management => { calls.push(['tasks', management]); return { data: taskData }; }, researchRows: async params => { calls.push(['list', params]); return { rows: [sourceRow], total: 1 }; },
  saveResearch: async row => calls.push(['save', structuredClone(row)]), researchPreview: async (file, taskId) => {
    calls.push(['preview', file, taskId]); return { data: { token: 'preview-token', appendTaskId: taskId, taskName: fixture.name, fields: fixture.fields, rows: [], errors: [], analysis: { completionMode: 'manual', completedValues: [], incompleteValues: [], metrics: [] } } };
  }, researchConfirm: async (token, analysis) => calls.push(['confirm', token, structuredClone(analysis)]),
  saveResearchRules: async (id, version, fields) => calls.push(['rules', id, version, structuredClone(fields)]),
  confirmResearchCompletion: async (ids, status, force) => { if (completionGate) return completionGate; if (completionFailure) throw new Error('填写错误'); calls.push(['completion', [...ids], status, force]); return { data: { updated: !completionMissing || force, count: ids.length, missing: completionMissing && !force ? ['机构A：反馈不能为空'] : [] } }; },
  researchDeletionPreview: async ids => { calls.push(['deletionPreview', [...ids]]); return { data: { wholeTask, count: ids.length } }; },
  researchExport: async () => {}, researchImport: async () => {}, deleteResearch: async ids => calls.push(['delete', [...ids]]) };
const loaded = { exports: {} };
const code = req('esbuild').transformSync(read('frontend/src/pages/BusinessPromotion/MarketResearch.tsx'), { loader: 'tsx', format: 'cjs', jsx: 'automatic' }).code;
const noOp = () => {};
new Function('require', 'module', 'exports', 'localStorage', code)(name => {
  if (name === 'react') return hooks;
  if (name === 'react/jsx-runtime') return req(name);
  if (name.endsWith('/marketResearch')) return api;
  if (name.endsWith('/ResearchRulesEditor')) return { __esModule: true, default: 'RulesEditor' };
  if (name.endsWith('/PermissionContext')) return { usePermission: () => permission };
  if (name.endsWith('/scope')) return { getVisibleManagers: async () => ({ data: managers }) };
  if (name.endsWith('/weeklyReport')) return { submitWeek: async module => { calls.push(['submit', module]); return { data: { submitted: true } }; } };
  if (name.endsWith('/useWeeklySubmitStatus')) return { __esModule: true, default: () => ({ submitted: false, refreshSubmitStatus: noOp, markSubmitted: () => marked++ }) };
  if (name.endsWith('/useRecordSort')) return { __esModule: true, default: () => ({ query: {}, reset: noOp, beginRequest: () => () => true }) };
  if (name.endsWith('/ColumnFreezeControl')) return { __esModule: true, default: 'Freeze', useColumnFreeze: () => ({ freezeOptions: [], draftFrozenColumnKeys: [], frozenColumnKeys: [], setDraftFrozenColumnKeys: noOp, confirmFrozenColumns: noOp }) };
  if (name.endsWith('/ColumnVisibilityControl')) return { __esModule: true, default: 'Visibility', useHiddenColumns: () => ({ visibilityOptions: [], hiddenColumnKeys: [], setHiddenColumnKeys: noOp }) };
  if (name.endsWith('/SemiAntCompat')) return { App: { useApp: () => ({ message: { success: noOp }, modal: { confirm: props => notices.push(props) } }) }, Modal: 'Modal' };
  if (name.endsWith('/dataValidationNotice')) return { clearValidationNotice: noOp, showValidationNotice: noOp };
  if (name.endsWith('/businessDates')) return { formatBusinessDate: value => value };
  if (name.endsWith('/FreezableTable')) return { __esModule: true, default: 'Table' };
  return new Proxy({ default: name }, { get: (target, key) => key === '__esModule' ? true : target[key] || String(key) });
}, loaded, loaded.exports, { getItem: () => null, setItem: noOp });
function render(component, props) { cursor = 0; effects = []; return component(props); }
function elements(node) { return React.Children.toArray(node).flatMap(item => React.isValidElement(item) ? [item, ...elements(item.props.children)] : []); }
const text = node => typeof node === 'string' ? node : React.isValidElement(node) ? React.Children.toArray(node.props.children).map(text).join('') : '';
function actions(tree) { return elements(tree).flatMap(element => element.props.actions ? elements(element.props.actions) : []).filter(element => element.type === 'Button'); }
const tick = () => new Promise(resolve => setImmediate(resolve));
(async () => {
  const shell = render(loaded.exports.default, {});
  const Component = shell.type;
  state = [];
  const props = { ...shell.props, management: false, task: fixture, tasks: [fixture], version: 1, loadingTasks: false, setLoadingTasks: noOp, refreshTasks: async () => {}, changeTask: noOp, canManage: false };
  let tree = render(Component, props);
  for (const effect of effects) effect();
  await tick();
  tree = render(Component, props);
  assert.equal(calls.find(call => call[0] === 'list')[1].taskId, 9);
  let buttons = actions(tree);
  assert.equal(buttons.find(button => text(button) === '新增').props.disabled, false);
  buttons.find(button => text(button) === '新增').props.onClick();
  tree = render(Component, props);
  let editor = elements(tree).find(element => element.type === 'Modal' && element.props.title === '新增市场调研推广');
  assert(editor.props.open);
  const fields = elements(editor);
  assert(fields.some(element => element.props['data-required'] === 'true' && element.props['data-empty'] === 'true'));
  assert.equal(fields.find(element => element.props.id === 'research-taskName').props.disabled, true);
  assert.deepEqual(fields.find(element => element.props.id === 'research-serviceManager').props.optionList.map(item => item.value), ['员工甲']);
  const institution = fields.find(element => element.props.id === 'research-institutionName');
  institution.props.onChange('潜在新机构');
  tree = render(Component, props);
  editor = elements(tree).find(element => element.type === 'Modal' && element.props.title === '新增市场调研推广');
  await editor.props.onOk();
  assert.equal(calls.find(call => call[0] === 'save')[1].values.f3, undefined, 'Ordinary save may stage an empty weekly-required business field');
  await tick();
  tree = render(Component, props);
  const table = elements(tree).find(element => element.type === 'Table');
  assert.equal(table.props.tableLayout, 'fixed');
  assert.equal(table.props.fillViewport, true, 'The record table starts with a bounded scrolling body before measurement');
  // Execute the installed Semi cell: ellipsis retains the complete native hover title.
  require.extensions['.css'] = () => {};
  const SemiCell = req(require('node:path').join(require('node:path').dirname(req.resolve('@douyinfe/semi-ui')), 'table/TableCell.js')).default;
  const longRow = { ...sourceRow, institutionName: '很长的机构名称'.repeat(40), values: { ...sourceRow.values, f3: '第一段反馈\n第二段反馈'.repeat(40) } };
  for (const column of table.props.columns.slice(0, -1)) {
    assert.equal(column.ellipsis, true);
    const native = new SemiCell({ ...SemiCell.defaultProps, column, record: longRow });
    native.context = { direction: 'ltr' };
    const td = native.render();
    assert.equal(td.props.title, column.render(null, longRow), 'Hover title preserves complete strings, including newlines');
    assert.match(td.props.className, /row-cell-ellipsis/);
  }
  table.props.columns.at(-1).render(null, sourceRow).props.onClick();
  tree = render(Component, props);
  editor = elements(tree).find(element => element.type === 'Modal' && element.props.title === '修改市场调研推广');
  for (const key of ['taskName', 'serviceManager', 'institutionName']) assert.equal(elements(editor).find(element => element.props.id === `research-${key}`).props.disabled, true);
  buttons = actions(tree); buttons.find(button => text(button) === '提交本周数据').props.onClick(); await tick();
  assert(calls.some(call => call[0] === 'submit' && call[1] === 'market_research')); assert.equal(marked, 1); assert.equal(notices.length, 0);
  tree = render(Component, { ...props, task: { ...fixture, status: '已结束' } });
  assert.equal(actions(tree).find(button => text(button) === '新增').props.disabled, true);
  assert.equal(elements(tree).find(element => element.type === 'Table').props.columns.at(-1).render(null, sourceRow), '只读');
  permission = { ...permission, currentUserId: 108, roleLevel: 'team_lead', moduleWritableUserIds: { market_research: [115] } };
  tree = render(Component, props);
  actions(tree).find(button => text(button) === '新增').props.onClick(); tree = render(Component, props);
  const manager = elements(tree).find(element => element.props.id === 'research-serviceManager');
  assert(manager.props.optionList.some(item => item.value === '张瑶瑶'));
  assert(!manager.props.optionList.some(item => item.value === '经理下属'));

  state = []; notices = [];
  permission = { ...permission, roleLevel: 'admin', canDelete: true, writableAll: true };
  const management = { ...props, management: true, canManage: true };
  tree = render(Component, management);
  for (const effect of effects) effect();
  await tick(); tree = render(Component, management);
  assert.equal(actions(tree).find(button => text(button) === '删除').props.disabled, true);
  elements(tree).find(element => element.type === 'Table').props.rowSelection.onChange([6]);
  tree = render(Component, management);
  const remove = actions(tree).find(button => text(button) === '删除');
  assert.equal(remove.props.disabled, false);
  await remove.props.onClick(); await tick();
  assert(!calls.some(call => call[0] === 'delete'), 'Deletion waits for the existing confirmation');
  await notices.at(-1).onOk(); await tick();
  assert.deepEqual(calls.find(call => call[0] === 'delete')[1], [6]);
  tree = render(Component, management);
  assert.deepEqual(elements(tree).find(element => element.type === 'Table').props.rowSelection.selectedRowKeys, []);
  assert(!actions(tree).some(button => ['删除任务', '结束任务', '重新开放任务', '分析配置', '确认调研完成', '标记未完成', '恢复未确认'].includes(text(button))));
  wholeTask = true;
  elements(tree).find(element => element.type === 'Table').props.rowSelection.onChange([6]); tree = render(Component, management);
  actions(tree).find(button => text(button) === '删除').props.onClick(); await tick();
  assert.match(notices.at(-1).title, /整个任务/);
  assert.match(notices.at(-1).content, /全部1条/);
  wholeTask = false;
  tree = render(Component, management);
  let fileInput = elements(tree).find(element => element.type === 'input' && element.props.type === 'file');
  let fileClicks = 0;
  fileInput.props.ref.current = { click: () => fileClicks++, value: '' };
  const upload = { name: '名单.xlsx' };
  for (const [label, taskId] of [['追加名单', 9], ['上传Excel解析', undefined]]) {
    actions(tree).find(button => text(button) === label).props.onClick();
    fileInput.props.onChange({ target: { files: [upload] } }); await tick();
    assert.deepEqual(calls.filter(call => call[0] === 'preview').at(-1), ['preview', upload, taskId]);
    tree = render(Component, management);
    const previewDialog = elements(tree).find(element => element.type === 'Modal' && element.props.title === '解析结果 · 确认下发');
    assert(!elements(previewDialog).some(element => element.type === 'AnalysisEditor'));
    await previewDialog.props.onOk();
    assert.equal(calls.filter(call => call[0] === 'confirm').at(-1)[2], undefined, 'Upload no longer sends analysis configuration');
  }
  assert.equal(fileClicks, 2, 'New-task and append both select an Excel file, with different task scopes');
  tree = render(Component, { ...management, task: { ...fixture, status: '已结束' } });
  assert.equal(actions(tree).find(button => text(button) === '删除').props.disabled, false, 'Completed records may be selected for deletion');
  assert.equal(actions(tree).find(button => text(button) === '追加名单').props.disabled, true);
  assert(!actions(render(Component, { ...management, canManage: false })).some(button => text(button) === '删除'));
  permission = { ...permission, canDelete: false };
  assert(!actions(render(Component, management)).some(button => text(button) === '删除'));

  state = [];
  const config = { version: 'v1', completionMode: 'manual', completedValues: [], incompleteValues: [], metrics: [] };
  const configured = { ...management, task: { ...fixture, analysis: config, canConfigureAnalysis: true } };
  tree = render(Component, configured); for (const effect of effects) effect(); await tick(); tree = render(Component, configured);
  actions(tree).find(button => text(button) === '维护表样').props.onClick(); tree = render(Component, configured);
  let rulesDialog = elements(tree).find(element => element.type === 'Modal' && element.props.title === '维护表样');
  assert.equal(rulesDialog.props.width, '80%');
  const changedFields = fixture.fields.map(field => field.id === 'f3' ? { ...field, label: '反馈说明', required: false } : field);
  elements(rulesDialog).find(element => element.type === 'RulesEditor').props.onChange(changedFields);
  tree = render(Component, configured);
  await elements(tree).find(element => element.type === 'Modal' && element.props.title === '维护表样').props.onOk();
  assert.deepEqual(calls.find(call => call[0] === 'rules'), ['rules', 9, 'rules-v1', changedFields]);
  assert.equal(actions(render(Component, { ...configured, task: { ...configured.task, canConfigureAnalysis: false } })).find(button => text(button) === '维护表样').props.disabled, true);
  assert.equal(actions(render(Component, { ...configured, task: { ...configured.task, status: '已结束' } })).find(button => text(button) === '维护表样').props.disabled, true);
  tree = render(Component, { ...configured, tasks: [{ ...fixture, displayName: '客服一部-调研任务' }] });
  assert(elements(tree).some(element => element.type === 'Select' && element.props.optionList?.some(item => item.label === '客服一部-调研任务' && item.value === 9)));
  tree = render(Component, configured);
  assert.equal(elements(tree).find(element => element.type === 'Table').props.columns.find(column => column.key === 'completionStatus').render(null, sourceRow), '未完成');
  assert.equal(actions(tree).find(button => text(button) === '修改调研状态').props.disabled, true);
  elements(tree).find(element => element.type === 'Table').props.rowSelection.onChange([6]); tree = render(Component, configured);
  actions(tree).find(button => text(button) === '修改调研状态').props.onClick(); tree = render(Component, configured);
  let statusDialog = elements(tree).find(element => element.type === 'Modal' && element.props.title === '修改调研状态');
  assert(statusDialog.props.open);
  const statusSelect = elements(statusDialog).find(element => element.props.id === 'research-completion-status');
  assert.deepEqual(statusSelect.props.optionList.map(option => option.value), ['completed', 'incomplete']);
  completionFailure = true;
  await assert.rejects(statusDialog.props.onOk(), /填写错误/);
  tree = render(Component, configured);
  assert(elements(tree).find(element => element.type === 'Modal' && element.props.title === '修改调研状态').props.open, 'Failed validation preserves dialog and selection');
  completionFailure = false; completionMissing = false;
  await statusDialog.props.onOk();
  assert.deepEqual(calls.filter(call => call[0] === 'completion').at(-1), ['completion', [6], 'completed', false]);
  tree = render(Component, configured);
  elements(tree).find(element => element.type === 'Table').props.rowSelection.onChange([6]); tree = render(Component, configured);
  actions(tree).find(button => text(button) === '修改调研状态').props.onClick(); tree = render(Component, configured);
  let missingDialog = elements(tree).find(element => element.type === 'Modal' && element.props.title === '修改调研状态');
  assert(!elements(missingDialog).some(element => element.type === 'Button' && text(element) === '强制更新'), 'Force is offered only after missing fields are shown');
  completionMissing = true;
  await missingDialog.props.onOk(); tree = render(Component, configured);
  missingDialog = elements(tree).find(element => element.type === 'Modal' && element.props.title === '修改调研状态');
  assert(missingDialog.props.open);
  assert(text(missingDialog).includes('机构A：反馈不能为空'));
  const beforeForce = calls.filter(call => call[0] === 'completion').length;
  elements(missingDialog).find(element => element.type === 'Button' && text(element) === '强制更新').props.onClick();
  assert.match(notices.at(-1).title, /强制更新/);
  assert.match(notices.at(-1).content, /只读/);
  assert.equal(calls.filter(call => call[0] === 'completion').length, beforeForce, 'Force waits for a second explicit confirmation');
  await notices.at(-1).onOk();
  assert.deepEqual(calls.filter(call => call[0] === 'completion').at(-1), ['completion', [6], 'completed', true]);
  completionMissing = false;

  tree = render(Component, configured);
  elements(tree).find(element => element.type === 'Table').props.rowSelection.onChange([6]); tree = render(Component, configured);
  actions(tree).find(button => text(button) === '修改调研状态').props.onClick(); tree = render(Component, configured);
  let finishLate;
  completionGate = new Promise(resolve => finishLate = resolve);
  const oldDialog = elements(tree).find(element => element.type === 'Modal' && element.props.title === '修改调研状态');
  const lateRequest = oldDialog.props.onOk();
  oldDialog.props.onCancel(); tree = render(Component, configured);
  actions(tree).find(button => text(button) === '修改调研状态').props.onClick(); tree = render(Component, configured);
  finishLate({ data: { updated: false, count: 0, missing: ['旧缺项不应进入新窗口'] } }); await lateRequest;
  tree = render(Component, configured);
  assert(!text(elements(tree).find(element => element.type === 'Modal' && element.props.title === '修改调研状态')).includes('旧缺项'));
  completionGate = undefined;
  tree = render(Component, configured);
  const completedRow = { ...sourceRow, completionStatus: '已完成' };
  assert.equal(elements(tree).find(element => element.type === 'Table').props.columns.at(-1).render(null, completedRow), '只读', 'Completed rows are read-only even in ongoing tasks');
  elements(tree).find(element => element.type === 'Table').props.rowSelection.onChange([6]); tree = render(Component, { ...configured, task: { ...configured.task, status: '已结束' } });
  assert.equal(actions(tree).find(button => text(button) === '修改调研状态').props.disabled, false, 'Ended tasks allow authorized status correction');
  actions(tree).find(button => text(button) === '修改调研状态').props.onClick(); tree = render(Component, configured);
  statusDialog = elements(tree).find(element => element.type === 'Modal' && element.props.title === '修改调研状态');
  elements(statusDialog).find(element => element.props.id === 'research-completion-status').props.onChange('incomplete'); tree = render(Component, configured);
  await elements(tree).find(element => element.type === 'Modal' && element.props.title === '修改调研状态').props.onOk();
  assert.deepEqual(calls.filter(call => call[0] === 'completion').at(-1), ['completion', [6], 'incomplete', false]);
  tree = render(Component, configured);
  elements(tree).find(element => element.type === 'Table').props.rowSelection.onChange([999]); tree = render(Component, configured);
  assert.equal(actions(tree).find(button => text(button) === '修改调研状态').props.disabled, true, 'Unknown or stale selection is not writable');

  // Exercise the real parent refresh and the reused history workspace with separate component state.
  const ended = { ...fixture, id: 10, name: '已结束任务甲', status: '已结束' };
  const otherEnded = { ...ended, id: 11, name: '已结束任务乙' };
  const otherActive = { ...fixture, id: 12, name: '进行中任务乙' };
  taskData = [ended, fixture, otherEnded, otherActive];
  state = [];
  let parent = render(loaded.exports.default, { management: true });
  for (const effect of effects) effect(); await tick();
  parent = render(loaded.exports.default, { management: true });
  const parentState = state;
  assert.deepEqual(parent.props.tasks.map(task => task.id), [9, 12], 'Main task choices contain only ongoing tasks');
  assert.equal(parent.props.task.id, 9, 'An ended task first in the server response is not auto-selected');
  assert.deepEqual(parent.props.completedTasks.map(task => task.id), [10, 11]);
  state = [];
  tree = render(Component, parent.props);
  const workspaceState = state;
  elements(tree).find(element => element.type === 'Button' && text(element) === '已完成任务').props.onClick();
  tree = render(Component, parent.props);
  let historyDialog = elements(tree).find(element => element.type === 'Modal' && element.props.title === '已完成任务');
  assert(historyDialog.props.open);
  assert.equal(historyDialog.props.width, '80%');
  let history = elements(historyDialog).find(element => element.type === Component);
  assert.equal(history.props.completedView, true);
  assert.equal(history.props.task.id, 10);
  assert.deepEqual(history.props.tasks.map(task => task.id), [10, 11]);
  history.props.changeTask(11);
  state = workspaceState; tree = render(Component, parent.props);
  historyDialog = elements(tree).find(element => element.type === 'Modal' && element.props.title === '已完成任务');
  history = elements(historyDialog).find(element => element.type === Component);
  assert.equal(history.props.task.id, 11, 'History task selection is independent of the ongoing selection');
  assert.equal(parent.props.task.id, 9);
  state = [];
  let historyTree = render(Component, history.props);
  for (const effect of effects) effect(); await tick();
  historyTree = render(Component, history.props);
  assert.equal(calls.filter(call => call[0] === 'list').at(-1)[1].taskId, 11);
  assert.equal(elements(historyTree).find(element => element.type === 'Table').props.columns.at(-1).render(null, sourceRow), '只读');
  assert(!actions(historyTree).some(button => ['上传Excel解析', '追加名单', '提交本周数据'].includes(text(button))));
  assert(actions(historyTree).some(button => text(button) === '导出'));
  assert(!elements(historyTree).some(element => element.type === 'Button' && text(element) === '已完成任务'), 'History does not nest another history entry');
  elements(historyTree).find(element => element.type === 'Table').props.rowSelection.onChange([6]); historyTree = render(Component, history.props);
  actions(historyTree).find(button => text(button) === '修改调研状态').props.onClick(); historyTree = render(Component, history.props);
  let reopenDialog = elements(historyTree).find(element => element.type === 'Modal' && element.props.title === '修改调研状态');
  elements(reopenDialog).find(element => element.props.id === 'research-completion-status').props.onChange('incomplete'); historyTree = render(Component, history.props);
  await elements(historyTree).find(element => element.type === 'Modal' && element.props.title === '修改调研状态').props.onOk();
  assert.deepEqual(calls.filter(call => call[0] === 'completion').at(-1), ['completion', [6], 'incomplete', false]);
  taskData = taskData.map(task => task.id === 11 ? { ...task, status: '进行中' } : task);
  state = parentState; await parent.props.refreshTasks(); parent = render(loaded.exports.default, { management: true });
  assert.deepEqual(parent.props.tasks.map(task => task.id), [9, 11, 12]);
  assert.deepEqual(parent.props.completedTasks.map(task => task.id), [10]);
  assert.equal(parent.props.task.id, 9);
  taskData = taskData.map(task => task.id === 9 ? { ...task, status: '已结束' } : task);
  await parent.props.refreshTasks(); parent = render(loaded.exports.default, { management: true });
  assert.equal(parent.props.task.id, 11, 'Completing all records picks the next ongoing task');
  assert(parent.props.completedTasks.some(task => task.id === 9));
  taskData = taskData.map(task => ({ ...task, status: '已结束' }));
  await parent.props.refreshTasks(); parent = render(loaded.exports.default, { management: true });
  assert.equal(parent.props.task, undefined);
  assert.deepEqual(parent.props.tasks, []);
  assert.equal(parent.props.completedTasks.length, 4, 'All-ended data still remains accessible from the history entry');
  state = [];
  let staff = render(loaded.exports.default, {});
  for (const effect of effects) effect(); await tick();
  staff = render(loaded.exports.default, {});
  assert.deepEqual(staff.props.tasks, []);
  assert.deepEqual(staff.props.completedTasks, []);
  state = []; tree = render(Component, staff.props);
  assert(!elements(tree).some(element => element.type === 'Button' && text(element) === '已完成任务'), 'The filling page does not expose management history');

  const rulesModule = { exports: {} };
  new Function('require', 'module', 'exports', req('esbuild').transformSync(read('frontend/src/pages/BusinessPromotion/ResearchRulesEditor.tsx'), { loader: 'tsx', format: 'cjs', jsx: 'automatic' }).code)(
    name => name === 'react' ? hooks : name === 'react/jsx-runtime' ? req(name) : new Proxy({}, { get: (_target, key) => String(key) }), rulesModule, rulesModule.exports);
  state = [];
  let draftFields = structuredClone(fixture.fields);
  const rulesTree = () => render(rulesModule.exports.default, { value: draftFields, analysis: { ...config, completionMode: 'field', completionField: 'f4' }, onChange: fields => draftFields = fields });
  let form = rulesTree();
  assert(!elements(form).some(element => element.props.id === 'rules-label-taskName'));
  const deletions = elements(form).filter(element => element.type === 'Button' && text(element) === '删除字段');
  assert(deletions.slice(0, 3).every(button => button.props.disabled));
  assert.equal(deletions[4].props.disabled, false, 'Obsolete analysis references do not block field maintenance');
  elements(form).find(element => element.props.id === 'rules-required-f3').props.onChange('optional');
  assert.equal(draftFields[3].required, false);
  form = rulesTree(); elements(form).find(element => element.type === 'Button' && text(element) === '新增字段').props.onClick();
  form = rulesTree(); elements(form).find(element => element.props.id === 'rules-insert-after').props.onChange('serviceManager');
  form = rulesTree(); elements(form).find(element => element.props.id === 'rules-label-').props.onChange('追加说明');
  form = rulesTree(); elements(form).find(element => element.type === 'Button' && text(element) === '加入表样').props.onClick();
  assert.equal(draftFields[2].label, '追加说明'); assert.equal(draftFields[3].id, 'institutionName'); assert.equal(draftFields[4].id, 'f3');
  form = rulesTree(); elements(form).filter(element => element.type === 'Button' && text(element) === '删除字段')[2].props.onClick();
  assert(!draftFields.some(field => field.label === '追加说明'));

  // All assignment tabs share bounded outer tabs; analysis alone scrolls its full content.
  const dispatchModule = { exports: {} };
  const dispatchCode = req('esbuild').transformSync(read('frontend/src/pages/TaskDispatch/index.tsx'), { loader: 'tsx', format: 'cjs', jsx: 'automatic' }).code;
  new Function('require', 'module', 'exports', dispatchCode)(name => name === 'react' ? hooks
    : name === 'react/jsx-runtime' ? req(name) : name === 'dayjs' ? req(name)
      : name.endsWith('/PermissionContext') ? { usePermission: () => permission }
        : new Proxy({ App: { useApp: () => ({ message: {} }) }, default: name }, { get: (target, key) => key === '__esModule' ? true : target[key] || String(key) }), dispatchModule, dispatchModule.exports);
  for (const activeTab of ['import', 'plan', 'patch', 'businessPromotion', 'marketResearch']) {
    state = [activeTab];
    const shell = render(dispatchModule.exports.default, { view: 'assign' });
    assert.equal(shell.props.className, 'crm-record-workspace crm-task-dispatch', activeTab);
    assert.equal(shell.props.children.props.className, 'crm-dispatch-tabs', activeTab);
    const child = shell.props.children.props.items.find(tab => tab.key === activeTab).children;
    if (activeTab === 'import') {
      state = [];
      assert.equal(render(child.type, child.props).props.className, 'crm-dispatch-analysis');
    }
    if (activeTab === 'plan') {
      state = [];
      const plan = render(child.type, child.props);
      const table = elements(plan).find(node => node.type === '../../components/FreezableTable');
      assert(table, 'Plan uses the shared table height measurement instead of page scrolling');
      assert.equal(table.props.fillViewport, true);
      assert.equal(table.props.pagination, false, 'Keep the summary unpaginated');
      assert.equal(table.props.rowKey({ source: '新签', node: '90D' }), '新签-90D');
      assert.equal(plan.type, 'SemiDataPage');
      assert.equal(plan.props.children[0].type, 'SemiStickyFilter');
      assert.equal(plan.props.children[1].type, 'SemiTableCard');
    }
  }
  for (const view of ['mine', 'ledger']) {
    state = [];
    const shell = render(dispatchModule.exports.default, { view });
    assert.equal(shell.props.className, 'crm-fixed-card', 'Mine/ledger now constrain their own Ant lists');
    assert.equal(shell.props.children.props.className, 'crm-fixed-tabs');
  }
  const css = req('postcss').parse(read('frontend/src/global.css'));
  const rulesWith = (selector, property, value) => {
    let found = false;
    css.walkRules(rule => { if (rule.selectors.includes(selector)) rule.walkDecls(property, decl => { if (decl.value === value) found = true; }); });
    assert(found, `${selector}: ${property}: ${value}`);
  };
  rulesWith('.ant-layout-content.crm-record-workspace', 'overflow', 'hidden');
  rulesWith('.ant-layout-content.crm-dispatch-workspace', 'display', 'flex');
  rulesWith('.ant-layout-content.crm-dispatch-workspace', 'flex-direction', 'column');
  for (const selector of ['.crm-task-dispatch', '.crm-task-dispatch > .ant-card-body', '.crm-dispatch-tabs',
    '.crm-dispatch-tabs > .ant-tabs-content-holder',
    '.crm-dispatch-tabs > .ant-tabs-content-holder > .ant-tabs-content',
    '.crm-dispatch-tabs > .ant-tabs-content-holder > .ant-tabs-content > .ant-tabs-tabpane-active']) {
    rulesWith(selector, 'flex', '1');
    rulesWith(selector, 'min-height', '0');
    rulesWith(selector, 'display', 'flex');
    rulesWith(selector, 'flex-direction', 'column');
  }
  rulesWith('.crm-task-dispatch > .ant-card-body', 'height', '0');
  rulesWith('.crm-task-dispatch .ant-tabs-nav', 'margin-bottom', '0');
  rulesWith('.crm-dispatch-analysis', 'min-height', '0');
  rulesWith('.crm-dispatch-analysis', 'overflow', 'auto');
  rulesWith('.crm-record-workspace .semi-contract-page', 'height', '100%');
  rulesWith('.semi-contract-table .semi-table-tbody > .semi-table-row > .semi-table-row-cell', 'white-space', 'nowrap');
  rulesWith('.crm-record-workspace .semi-contract-table .semi-table-tbody > .semi-table-row > .semi-table-row-cell', 'height', '38px');
  const rules = read('RuoYi-Vue-master/ruoyi-system/src/main/resources/mapper/system/CrmMarketResearchMapper.xml');
  assert(rules.includes('r.task_id=#{taskId} and r.responsible_user_id=#{responsibleUserId} and r.institution_name=#{institutionName}'));
  assert(read('frontend/src/App.tsx').includes('path="business-promotion/market-research"'));
  assert(!read('frontend/src/pages/BusinessPromotion/List.tsx').includes('<Segmented'));
  console.log('PASS: two-state validation/correction, unified deletion and no analysis configuration, task forms/scopes/weekly submit, fixed assignment tabs, ellipsis/hover titles, confirmed deletion, upload scopes, ongoing-only selectors, completed-task history/reopening and all-ended empty state.');
})().catch(error => { console.error(error); process.exitCode = 1; });
