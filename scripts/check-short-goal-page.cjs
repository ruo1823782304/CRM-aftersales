// node scripts/check-short-goal-page.cjs — execute the real draft handler without a browser/build.
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const req = require('node:module').createRequire(path.resolve(__dirname, '../frontend/package.json'));
const ts = req('typescript');
const dayjs = req('dayjs');
const source = fs.readFileSync(path.resolve(__dirname, '../frontend/src/pages/ShortGoal/index.tsx'), 'utf8');
const ast = ts.createSourceFile('index.tsx', source, ts.ScriptTarget.Latest, true, ts.ScriptKind.TSX);
const handlers = ast.statements.filter(node => ts.isFunctionDeclaration(node) && ['changeGoalDraft', 'goalType', 'carryError'].includes(node.name?.text));
assert.equal(handlers.length, 3);
const compiled = ts.transpileModule(handlers.map(node => node.getText(ast)).join('\n'), { compilerOptions: { module: ts.ModuleKind.CommonJS, target: ts.ScriptTarget.ES2020 } }).outputText;
const exportsObject = {};
new Function('exports', 'dayjs', compiled)(exportsObject, dayjs);
const change = exportsObject.changeGoalDraft;
const { goalType, carryError } = exportsObject;
const goal = { key: 'current-0', content: '完整目标\n第二行', startDate: '2026-11-30', endDate: '2026-12-06', completed: false, delayed: false, submittable: false };
const independent = { ...goal, key: 'next-0', content: '独立的下周目标' };
const original = { current: [goal], next: [independent] };
const before = JSON.stringify(original);
const postponed = change(original, 'current', 0, { delayed: true }, 'delay-1');
assert.equal(JSON.stringify(original), before, 'Editing must preserve the saved/reset snapshot');
assert.equal(postponed.next.length, 2);
assert.equal(postponed.current[0].endDate, '2026-12-06', 'The original goal keeps its dates');
assert.equal(postponed.next[1].content, goal.content);
assert.equal(postponed.next[1].startDate, '2026-12-07');
assert.equal(postponed.next[1].endDate, '2026-12-13');
assert.equal(postponed.next[1].delayKey, postponed.current[0].delayKey);
assert.equal(change(postponed, 'current', 0, { delayed: true }, 'unused').next.length, 2, 'Repeated checks must not duplicate a plan');
const adjusted = change(postponed, 'next', 1, { content: '已调整的下周内容' });
assert.equal(change(adjusted, 'current', 0, { content: '本周备注' }).next[1].content, '已调整的下周内容', 'Preserve independent edits to the generated plan');
for (const patch of [{ delayed: false }, { completed: true }]) {
  const cancelled = change(postponed, 'current', 0, patch);
  assert.equal(cancelled.next.length, 1);
  assert.equal(cancelled.next[0].content, independent.content);
  assert(!cancelled.current[0].delayed);
}
assert(!change(postponed, 'next', 1, null).current[0].delayed, 'Removing the copied plan cancels its source postponement');
const removed = change(postponed, 'current', 0, null);
assert.equal(removed.next.length, 2, 'Deleting the source must not silently delete next-week work');
assert.equal(removed.next[1].delayKey, undefined);
for (const [startDate, endDate, expectedStart, expectedEnd] of [
  ['2026-12-25', '2027-01-01', '2027-01-01', '2027-01-08'],
  ['2028-02-22', '2028-02-29', '2028-02-29', '2028-03-07'],
]) {
  const result = change({ current: [{ ...goal, startDate, endDate }], next: [] }, 'current', 0, { delayed: true }, 'boundary');
  assert.equal(result.next[0].startDate, expectedStart);
  assert.equal(result.next[0].endDate, expectedEnd);
}
for (const [days, expected] of [[0, '周目标'], [7, '周目标'], [8, '短目标'], [28, '短目标'], [29, null], [-1, null]])
  assert.equal(goalType({ ...goal, startDate: '2026-12-04', endDate: dayjs('2026-12-04').add(days, 'day').format('YYYY-MM-DD') }), expected);
assert.equal(goalType({ ...goal, startDate: null }), null);
const short = { ...goal, startDate: '2026-12-01', endDate: '2026-12-27' };
assert.equal(carryError({ ...short, delayed: true }, '2026-11-30'), '无需延期，请选择 短目标下周继续完成');
assert.equal(carryError({ ...short, endDate: '2026-12-11', delayed: true }, '2026-11-30'), '无需延期，请选择 短目标下周继续完成', 'End date equal to next Friday remains within the original deadline');
assert.equal(carryError({ ...short, endDate: '2026-12-10', delayed: true }, '2026-11-30'), null);
assert.equal(carryError({ ...short, continued: true }, '2026-11-30'), null);
assert.match(carryError({ ...goal, continued: true }, '2026-11-30'), /周目标请选择/);
assert.match(carryError({ ...goal, startDate: null, delayed: true }, '2026-11-30'), /有效的开始和结束日期/);
const continuing = change({ current: [short], next: [independent] }, 'current', 0, { continued: true }, 'continue-1');
assert.equal(continuing.next.length, 2);
assert.equal(continuing.next[1].startDate, short.startDate);
assert.equal(continuing.next[1].endDate, short.endDate);
assert.equal(continuing.current[0].continued, true);
assert.equal(continuing.current[0].delayed, false);
assert.equal(continuing.next[1].continued, false);
assert.equal(change(continuing, 'current', 0, { continued: true }).next.length, 2);
for (const patch of [{ continued: false }, { completed: true }])
  assert.equal(change(continuing, 'current', 0, patch).next.length, 1);
assert.equal(change(continuing, 'next', 1, null).current[0].continued, false);
const switched = change(continuing, 'current', 0, { delayed: true });
assert.equal(switched.next.length, 2, 'Switching modes updates the existing linked plan');
assert.equal(switched.current[0].continued, false);
assert.equal(switched.next[1].startDate, '2026-12-08');
assert.equal(switched.next[1].endDate, '2027-01-03');
const switchedBack = change(switched, 'current', 0, { continued: true });
assert.equal(switchedBack.next[1].startDate, short.startDate);
assert.equal(switchedBack.next[1].endDate, short.endDate);
const datesChanged = change(continuing, 'current', 0, { endDate: '2026-12-25' });
assert.equal(datesChanged.next[1].endDate, '2026-12-25', 'Linked dates follow source date changes');
const React = req('react');
const pageJs = ts.transpileModule(source, { compilerOptions: {
  module: ts.ModuleKind.CommonJS, target: ts.ScriptTarget.ES2020, jsx: ts.JsxEmit.ReactJSX,
} }).outputText;
const weeks = [{ week: { start: '2026-11-23', end: '2026-11-29', label: '2026年11月第4周' },
  goals: [goal, { ...independent, completed: true }] },
  { week: { start: '2026-11-16', end: '2026-11-22', label: '2026年11月第3周' }, goals: [goal] },
  { week: { start: '2025-12-29', end: '2026-01-04', label: '2026年1月第1周' }, goals: [goal] },
  { week: { start: '2025-12-22', end: '2025-12-28', label: '2025年12月第4周' }, goals: [goal] }];
const elements = node => !React.isValidElement(node) ? [] : [node, ...React.Children.toArray(node.props.children).flatMap(elements)];
for (const [historyWeeks, year, week, expectedCount, expectedGoals] of [
  [weeks, undefined, undefined, 4, 5], [weeks, 2026, undefined, 3, 4], [weeks, 2025, undefined, 1, 1],
  [weeks, 2026, '2025-12-29', 1, 1], [weeks, undefined, '2026-11-23', 1, 2], [weeks, 2024, undefined, 0, 0],
  [[], undefined, undefined, 0, 0],
]) {
  const calls = [];
  const updates = [];
  const states = [{ currentWeekStart: '2026-11-30', currentUserId: 2, weeks: [], owners: [{ userId: 2, nickName: '本人' }] },
    2026, '2026-11-23', 2, true, undefined, historyWeeks, { current: [], next: [] }, false, false, false, false, year, week];
  let stateIndex = 0;
  const mock = {
    react: { ...React, useState: () => { const index = stateIndex++; return [states[index], value => updates.push([index, value])]; }, useEffect() {}, useRef: value => ({ current: value }) },
    'react/jsx-runtime': req('react/jsx-runtime'),
    antd: { App: { useApp: () => ({ modal: {}, message: {} }) } },
    '@douyinfe/semi-ui': { Checkbox: 'Checkbox', Dropdown: 'Dropdown', Spin: 'Spin', TextArea: 'TextArea', Tooltip: 'Tooltip' },
    '@douyinfe/semi-icons': Object.fromEntries(['IconPlus', 'IconSave', 'IconRefresh', 'IconSearch', 'IconHelpCircle', 'IconExport'].map(name => [name, name])),
    '../../components/SemiAntCompat': Object.fromEntries(['Button', 'DatePicker', 'Select', 'Tag'].map(name => [name, name])),
    '../../components/SemiDataPage': Object.fromEntries(['SemiDataPage', 'SemiFilterGrid', 'SemiFilterItem', 'SemiStickyFilter', 'SemiTableCard'].map(name => [name, name])),
    '../../components/TableGuide': { default: 'TableGuide' },
    '../../api/shortGoal': { getShortGoalHistory: owner => { calls.push(owner); return Promise.resolve({ data: historyWeeks }); },
      getShortGoalWeek: () => { throw new Error('History must not query a single week'); } },
    '../../api/weeklyReport': {}, '../../utils/dataValidationNotice': { showValidationFailure() {} },
    dayjs: { default: dayjs }, './style.css': {},
  };
  const page = {};
  new Function('require', 'exports', pageJs)(name => { assert(name in mock, `Unexpected import: ${name}`); return mock[name]; }, page);
  const nodes = elements(page.default());
  const filters = Object.fromEntries(nodes.filter(node => node.type === 'SemiFilterItem').map(node => [node.props.label, node.props.children.props]));
  assert.deepEqual(Object.keys(filters), ['年份', '目标周期', '人员（本人/下属）']);
  assert.equal(filters['年份'].allowClear, true);
  assert.equal(filters['目标周期'].allowClear, true);
  assert.deepEqual(filters['年份'].options.map(option => option.value), historyWeeks.length ? [2026, 2025] : []);
  if (year === 2026) assert(filters['目标周期'].options.some(option => option.value === '2025-12-29'), 'Cross-year weeks follow the same Thursday-based year as short goals');
  assert(!nodes.some(node => ['TextArea', 'DatePicker', 'Checkbox', 'Dropdown'].includes(node.type)), 'History is read only');
  assert(!nodes.some(node => node.type === 'h2' && String(node.props.children).includes('下周目标')));
  const titles = nodes.filter(node => node.type === 'h2');
  assert.equal(titles.length, expectedCount, 'Only matching archived weeks are shown');
  assert.equal(nodes.filter(node => node.type === 'article').length, expectedGoals);
  if (!expectedCount) assert(nodes.some(node => node.props.children === '暂无历史目标。'));
  filters['年份'].onChange(2025);
  filters['目标周期'].onChange('2025-12-22');
  filters['年份'].onChange(undefined);
  filters['目标周期'].onChange(undefined);
  assert.deepEqual(updates, [[12, 2025], [13, undefined], [13, '2025-12-22'], [12, undefined], [13, undefined], [13, undefined]], 'Year changes reset the period; both date filters can be cleared');
  const query = nodes.find(node => node.type === 'Button' && node.props.children === '查询');
  assert.equal(query.props.disabled, false);
  query.props.onClick();
  filters['人员（本人/下属）'].onChange(3);
  assert.deepEqual(calls, [2, 3], 'Queries and owner changes both load all history for the selected person');
}
let menu, manualChange, weekDropdown, carrySelect, updateDraft;
function visit(node) {
  if (ts.isVariableDeclaration(node) && node.name.getText(ast) === 'update') updateDraft = node.initializer.getText(ast);
  if (ts.isJsxSelfClosingElement(node) && node.tagName.getText(ast) === 'Select'
    && node.attributes.properties.some(attribute => attribute.name?.text === 'aria-label' && attribute.getText(ast).includes('延期情况')))
    carrySelect = node;
  if (ts.isJsxOpeningElement(node) && node.tagName.getText(ast) === 'Dropdown') {
    weekDropdown = node;
    menu = node.attributes.properties.find(attribute => attribute.name?.text === 'menu').initializer.expression.getText(ast);
  }
  if (ts.isJsxSelfClosingElement(node) && node.tagName.getText(ast) === 'DatePicker')
    manualChange = node.attributes.properties.find(attribute => attribute.name?.text === 'onChange').initializer.expression.getText(ast);
  ts.forEachChild(node, visit);
}
visit(ast);
assert(menu && manualChange);
assert.equal(weekDropdown.attributes.properties.find(attribute => attribute.name?.text === 'position')?.initializer.text, 'topLeft', 'Week presets open above the shortcut button');
const weekTrigger = weekDropdown.parent.children.find(ts.isJsxElement);
assert.equal(weekTrigger?.openingElement.tagName.getText(ast), 'span', 'Dropdown needs a native DOM anchor: Semi Button refs resolve to a component instance in React 19');
const expression = (text, args, values) => new Function(...args, ts.transpileModule(`return (${text});`, {
  compilerOptions: { target: ts.ScriptTarget.ES2020 },
}).outputText)(...values);
assert(carrySelect && updateDraft);
const carryOptions = carrySelect.attributes.properties.find(attribute => attribute.name?.text === 'options').initializer.expression.getText(ast);
assert.deepEqual(expression(carryOptions, [], []), [{ value: 'delayed', label: '未完成延期到下周' }, { value: 'continued', label: '短目标下周继续完成' }]);
const carryChange = carrySelect.attributes.properties.find(attribute => attribute.name?.text === 'onChange').initializer.expression.getText(ast);
let interactive = { current: [short], next: [] }, warnings = [], dirtyCount = 0;
const update = expression(updateDraft, ['draft', 'message', 'board', 'crypto', 'setDraft', 'setDirty', 'changeGoalDraft', 'carryError', 'setAutoSaveFailed'],
  [interactive, { warning: message => warnings.push(message) }, { week: { start: '2026-11-30' } }, { getRandomValues: values => values.fill(1) },
    changeDraft => { interactive = changeDraft(interactive); }, () => dirtyCount++, change, carryError, () => {}]);
const selectCarry = expression(carryChange, ['update', 'side', 'index'], [update, 'current', 0]);
selectCarry('delayed');
assert.deepEqual(warnings, ['无需延期，请选择 短目标下周继续完成']);
assert.equal(interactive.next.length, 0, 'Rejected postponement does not add a plan');
assert.equal(dirtyCount, 0, 'Rejected postponement does not change the draft');
selectCarry('continued');
assert.equal(interactive.next.length, 1);
assert.equal(interactive.next[0].endDate, short.endDate);
assert.equal(dirtyCount, 1);
selectCarry(undefined);
assert.equal(interactive.next.length, 0, 'Clearing the select removes only its linked plan');
assert(source.includes('<span>延期情况</span>'));
assert(source.includes('无需延期</div>'));
assert(!source.includes('是否延期到下周'));
for (const side of ['current', 'next']) {
  for (const [weekStart, expected] of [
    ['2026-11-30', [['2026-12-04', '2026-12-11'], ['2026-12-04', '2026-12-18'], ['2026-12-04', '2026-12-25'], ['2026-12-04', '2027-01-01']]],
    ['2026-12-28', [['2027-01-01', '2027-01-08'], ['2027-01-01', '2027-01-15'], ['2027-01-01', '2027-01-22'], ['2027-01-01', '2027-01-29']]],
    ['2028-02-21', [['2028-02-25', '2028-03-03'], ['2028-02-25', '2028-03-10'], ['2028-02-25', '2028-03-17'], ['2028-02-25', '2028-03-24']]],
  ]) {
    let draft = { current: [{ ...goal }], next: [{ ...independent }] };
    const update = (target, index, patch) => { draft = change(draft, target, index, patch); };
    const presets = expression(menu, ['dayjs', 'board', 'side', 'index', 'editable', 'update'], [dayjs, { week: { start: weekStart } }, side, 0, true, update]);
    assert.deepEqual(presets.map(item => item.name), ['一周', '两周', '三周', '四周']);
    presets.forEach((item, offset) => {
      item.onClick();
      assert.deepEqual([draft[side][0].startDate, draft[side][0].endDate], expected[offset], `${side}: ${item.name} starts on the viewed week's Friday and extends its deadline`);
      assert.equal(goalType(draft[side][0]), offset === 0 ? '周目标' : '短目标');
      assert.equal(draft[side][0].content, side === 'current' ? goal.content : independent.content);
    });
    for (const field of ['startDate', 'endDate']) {
      const onChange = expression(manualChange, ['side', 'index', 'field', 'update'], [side, 0, field, update]);
      onChange(dayjs('2028-02-29'));
      assert.equal(draft[side][0][field], '2028-02-29', 'Manual editing remains available after presets');
      onChange(null);
      assert.equal(draft[side][0][field], null, 'Dates can still be cleared');
    }
  }
}
console.log('PASS: goal type boundaries, postponement/continuation options and warning callbacks, date shifts, completion/cancellation, week presets, read-only history and filters');
