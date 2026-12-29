// node scripts/check-unified-filters.cjs — no browser, build, or server restart.
const assert = require('node:assert/strict');
const path = require('node:path');
const Module = require('node:module');
const root = path.resolve(__dirname, '..');
const requireFrontend = Module.createRequire(path.join(root, 'frontend/package.json'));
const React = requireFrontend('react');
const { renderToStaticMarkup } = requireFrontend('react-dom/server');
require.extensions['.css'] = () => {};

(async () => {
  const result = await requireFrontend('esbuild').build({
    stdin: { contents: `export * from './utils/listFilters'; export * from './components/SemiDataPage';
      export { default as Filter } from './components/ListFilterControl';
      export { default as Manager } from './components/ManagerFilter';
      export { default as useRecordSort } from './hooks/useRecordSort';
      export { default as Freeze } from './components/ColumnFreezeControl';
      export { default as Visibility } from './components/ColumnVisibilityControl';
      export { default as Slicers } from './components/PivotTable/SlicerBar';`,
      resolveDir: path.join(root, 'frontend/src') },
    bundle: true, packages: 'external', platform: 'node', format: 'cjs', write: false,
    plugins: [{ name: 'permission-state', setup(build) {
      build.onLoad({ filter: /PermissionContext\.tsx$/ }, () => ({ contents: 'export const usePermission = () => globalThis.filterPermission;' }));
    } }],
  });
  const compiled = new Module(path.join(root, 'frontend/__unified_filters_check.cjs'), module);
  compiled.filename = path.join(root, 'frontend/__unified_filters_check.cjs');
  compiled.paths = Module._nodeModulePaths(path.join(root, 'frontend'));
  let captured;
  const select = props => { captured = props; return null; };
  compiled.require = name => name === '@douyinfe/semi-ui' ? { Select: select, AutoComplete: select, Button: () => null, Tag: () => null }
    : name === 'antd' ? {} : requireFrontend(name);
  compiled._compile(result.outputFiles[0].text, compiled.filename);
  const { Filter, Manager, Freeze, Visibility, Slicers, SemiToolbar, useRecordSort, defaultListScope, defaultManagerFilter, setListFilterRole, DEFAULT_FOCUS, DEFAULT_CHANGE_STATUS,
    filterValues, selectedFilterValues, ALL_FILTER_VALUE, listFilterParams, normalizeSemiValue } = compiled.exports;
  for (const role of ['manager', 'director', 'admin', 'sysadmin', 'data_entry']) assert.equal(defaultListScope(role), 'all');
  for (const role of ['team_lead', 'staff']) assert.equal(defaultListScope(role), 'self');
  const delegated = { roleLevel: 'team_lead', currentUserId: 108, moduleWritableUserIds: { contract: [115] } };
  assert.equal(defaultManagerFilter(delegated), '108,115', 'Delegated default uses server-issued IDs, not display names or the whole team');
  assert.equal(defaultManagerFilter({ ...delegated, roleLevel: 'manager' }), '108,115', 'The named exception takes precedence over the role default');
  setListFilterRole(delegated.roleLevel, defaultManagerFilter(delegated));
  assert.equal(listFilterParams({})['params[dataScope]'], 'user:108,115', 'First requests include both delegated owners');
  assert.equal(listFilterParams({ 'params[dataScope]': 'user:108' })['params[dataScope]'], 'user:108', 'An explicit owner narrows the default');
  assert.equal(listFilterParams({ 'params[dataScope]': 'all' })['params[dataScope]'], 'all', 'Clearing the delegated default still allows all permitted owners');
  assert.deepEqual(filterValues(''), []);
  for (const value of ['["关闭"]', '["待解决"]', '["待解决","关闭"]']) {
    const params = listFilterParams({ issueStatus: value });
    assert.equal(params.issueStatus, undefined, 'Status selections must not reach scalar SQL as a JSON string');
    assert.deepEqual(JSON.parse(params.listFilters).issueStatus, JSON.parse(value));
  }
  assert.deepEqual(filterValues('["含,逗号","另一个"]'), ['含,逗号', '另一个']);
  assert.deepEqual(selectedFilterValues(['一类', ALL_FILTER_VALUE], [
    { value: '含,逗号' }, { value: '另一个' }, { value: '另一个' }, { value: '停用', disabled: true }, { value: '' }, { value: ALL_FILTER_VALUE },
  ]), ['含,逗号', '另一个'], 'All selects actual enabled values, without duplicates or the sentinel');
  assert.deepEqual(selectedFilterValues([ALL_FILTER_VALUE], []), []);

  const columnOptions = [{ value: 'one', label: '列一' }, { value: 'two', label: '列二' }];
  for (const Component of [Freeze, Visibility]) {
    renderToStaticMarkup(React.createElement(Component, { value: ['one', 'two'], options: columnOptions, onChange() {}, onConfirm() {} }));
    assert.equal(captured.ellipsisTrigger, true);
    assert.equal(captured.maxTagCount, 2, 'Column selectors also fill available space before collapsing');
  }
  let slicerChange;
  const slicer = { field: 'status', title: '状态', multiple: true, selected: [], options: [{ value: '待处理', label: '待处理' }, { value: '处理中', label: '处理中' }] };
  renderToStaticMarkup(React.createElement(Slicers, { data: [], slicers: [slicer], onDropField() {}, onChange: value => { slicerChange = value; } }));
  assert.equal(captured.ellipsisTrigger, true);
  captured.onChange([ALL_FILTER_VALUE]);
  assert.deepEqual(slicerChange[0].selected, ['待处理', '处理中'], 'Pivot slicers select every real option');
  renderToStaticMarkup(React.createElement(Slicers, { data: [], slicers: [{ ...slicer, multiple: false }], onDropField() {}, onChange() {} }));
  assert.equal(captured.multiple, false, 'Existing single-choice slicers stay single-choice');

  let emitted;
  for (const [api, name, completed] of [
    ['/crm/contract', 'focus', '已完成'], ['/crm/contractAnomaly', 'focus', '已完成'], ['/crm/invoice', 'focus', '已完成'], ['/crm/invoiceAnomaly', 'focus', '已完成'],
    ['/crm/payment', 'focus', '已完成'], ['/crm/paymentAnomaly', 'focus', '已完成'], ['/crm/customerServiceDone', 'focus', '历史完成'],
    ['/crm/projectHandover', 'adjustType', '历史完成'], ['/crm/mojiadi', 'focusType', '历史完成'],
    ['/crm/issue', 'issueStatus', '关闭'],
  ]) {
    const options = [{ value: '本周新增', label: '本周新增' }, { value: completed, label: completed }];
    renderToStaticMarkup(React.createElement(Filter, { api, name,
      children: React.createElement('input', { value: '', optionList: options, onChange: value => { emitted = value; } }) }));
    assert.equal(captured.placeholder, `默认不含${completed}`, 'Describe the default exclusion instead of showing all');
    assert.deepEqual(captured.optionList.slice(1), options, 'Completed choices remain available');
    captured.onChange([ALL_FILTER_VALUE]);
    assert.deepEqual(JSON.parse(emitted), ['本周新增', completed], 'Explicit all includes completed choices');
    captured.onChange([completed]);
    assert.deepEqual(JSON.parse(emitted), [completed], 'Completed choices can be queried individually');
    captured.onChange([]);
    assert.equal(emitted, '', 'Clearing returns to default scope');
    renderToStaticMarkup(React.createElement(Filter, { name,
      children: React.createElement('input', { value: '', optionList: options }) }));
    assert.equal(captured.placeholder, '全部', 'Pivot and local filters do not claim a backend default');
  }
  const control = { value: '', optionList: [{ value: '含,逗号', label: '含,逗号' }, { value: '另一个', label: '另一个' }], onChange: value => { emitted = value; } };
  renderToStaticMarkup(React.createElement(Filter, { name: 'paymentType', children: React.createElement('input', control) }));
  assert.equal(captured.multiple, true);
  assert.equal(captured.optionList[0].label, '全部');
  assert.equal(captured.ellipsisTrigger, true, 'Use native width-aware tag overflow');
  assert.equal(captured.maxTagCount, 2, 'Do not cap the trigger at one tag');
  assert.equal(captured.expandRestTagsOnClick, false, 'Keep one-row filters while the dropdown is open');
  renderToStaticMarkup(React.createElement(Filter, { name: 'todoStatus', value: '["待处理","处理中"]', onChange: value => { emitted = value; },
    optionList: [{ value: '待处理', label: '待处理' }, { value: '处理中', label: '处理中' }], children: React.createElement('input') }));
  assert.deepEqual(captured.value, ['待处理', '处理中'], 'Form-controlled filters receive their outer value');
  captured.onChange([ALL_FILTER_VALUE]);
  assert.equal(emitted, '["待处理","处理中"]', 'Form-controlled all selects every option');
  captured.onChange(['待处理']);
  assert.equal(emitted, '["待处理"]', 'An individual option can be removed after select all');
  captured.onChange([]);
  assert.equal(emitted, '', 'Clear still removes the condition');
  renderToStaticMarkup(React.createElement(Filter, { name: 'focus', children: React.createElement('input', { ...control, multiple: true }) }));
  captured.onChange([ALL_FILTER_VALUE]);
  assert.deepEqual(emitted, ['含,逗号', '另一个'], 'Array-valued filters retain array state when selecting all');
  renderToStaticMarkup(React.createElement(Filter, { name: 'paymentType', children: React.createElement('input', control) }));
  captured.onChange(['含,逗号', '另一个']);
  assert.equal(emitted, '["含,逗号","另一个"]');
  const input = { paymentType: emitted, customerName: '["客户"]', columnFilters: '{"paymentType":["另一个"]}' };
  setListFilterRole('manager');
  const params = listFilterParams(input);
  assert.deepEqual(JSON.parse(params.listFilters), { paymentType: ['含,逗号', '另一个'] });
  assert.equal(params.columnFilters, input.columnFilters, 'Header and top filters remain independent AND conditions');
  assert.equal(params.customerName, input.customerName, 'Never reinterpret text input as an enum');
  assert.equal(input.paymentType, emitted, 'Do not mutate the original filter state');
  renderToStaticMarkup(React.createElement(Filter, { name: 'focus', api: '/crm/contract', text: true,
    children: React.createElement('input', { ...control, multiple: true, value: ['文字'], onChange: value => { emitted = value; } }) }));
  assert.equal(captured.value, '文字');
  captured.onChange('新文字');
  assert.deepEqual(emitted, ['新文字'], 'Configured text previews retain the original array state contract');
  assert.equal(params['params[dataScope]'], 'all');
  assert.deepEqual(JSON.parse(listFilterParams({ customerType: '["机构一","机构二"]' }, ['customerType']).listFilters), { customerType: ['机构一', '机构二'] });
  assert.equal(listFilterParams({ 'params[dataScope]': 'user:all' })['params[dataScope]'], 'all');
  assert.equal(listFilterParams({ 'params[dataScope]': 'user:2,3' })['params[dataScope]'], 'user:2,3');
  for (const role of ['admin', 'sysadmin', 'data_entry', 'director', 'manager', 'team_lead', 'staff']) {
    globalThis.filterPermission = { loaded: true, currentUserId: 9, roleLevel: role };
    const options = [{ userId: 9, nickName: '经理' }, { userId: 10, nickName: '组长' }, { userId: 11, nickName: '员工' }];
    renderToStaticMarkup(React.createElement(Manager, { value: undefined, options, onChange: value => { emitted = value; } }));
    assert.deepEqual(captured.value, ['team_lead', 'staff'].includes(role) ? ['9'] : []);
    setListFilterRole(role, defaultManagerFilter(globalThis.filterPermission));
    assert.equal(listFilterParams({})['params[dataScope]'], ['team_lead', 'staff'].includes(role) ? 'user:9' : 'all', 'First request and visible default match');
    let sorting;
    renderToStaticMarkup(React.createElement(() => { sorting = useRecordSort(() => {}); return null; }));
    assert.equal(sorting.query['params[dataScope]'], listFilterParams({})['params[dataScope]'], 'Header queries and client defaults use the same scope');
    assert.equal(captured.ellipsisTrigger, true);
    assert.equal(captured.maxTagCount, options.length);
    captured.onChange([ALL_FILTER_VALUE]);
    assert.equal(emitted, '9,10,11');
    renderToStaticMarkup(React.createElement(Manager, { value: emitted, options, onChange: value => { emitted = value; } }));
    assert.deepEqual(captured.value, ['9', '10', '11'], 'Every manager is visibly selected');
    captured.onChange(['9', '11']);
    assert.equal(emitted, '9,11');
    captured.onChange([]);
    assert.equal(emitted, 'all', 'Clearing cannot restore a manager self-default');
    renderToStaticMarkup(React.createElement(Manager, { value: emitted, options: [], onChange() {} }));
    assert.deepEqual(captured.value, [], 'Clearing the default must stay unrestricted within permissions');
  }
  globalThis.filterPermission = { ...delegated, loaded: true };
  renderToStaticMarkup(React.createElement(Manager, { options: [{ userId: 108, nickName: '颜悦' }, { userId: 115, nickName: '张瑶瑶' }], onChange() {} }));
  assert.deepEqual(captured.value, ['108', '115']);
  let delegatedSort;
  renderToStaticMarkup(React.createElement(() => { delegatedSort = useRecordSort(() => {}); return null; }));
  assert.equal(delegatedSort.query['params[dataScope]'], 'user:108,115');
  const labels = ['删除(2)', '特殊操作', '提交本周数据', '下载模板', '导出', '导入', '新增', '查询'];
  const handlers = labels.map(() => () => {});
  const toolbar = SemiToolbar({ actions: React.createElement(React.Fragment, null, labels.map((label, i) => React.createElement('button', { key: label, onClick: handlers[i] }, label))),
    freeze: React.createElement(React.Fragment, null, React.createElement(Freeze, {}), React.createElement(Visibility, {})) });
  const [actions, settings] = toolbar.props.children;
  assert.deepEqual(actions.props.children.map(node => node.props.children), labels.slice().reverse());
  actions.props.children.forEach(node => assert.equal(node.props.onClick, handlers[labels.indexOf(node.props.children)]));
  assert.equal(actions.props.children.length, labels.length, 'Preserve all buttons and handlers');
  assert.equal(settings.props.children.at(-1).type, Freeze);
  assert.equal(settings.props.children.at(-2).type, Visibility);
  const ts = requireFrontend('typescript');
  const fs = require('node:fs');
  const css = fs.readFileSync(path.join(root, 'frontend/src/global.css'), 'utf8');
  assert.match(css, /\.semi-select-multiple \.semi-select-content-wrapper:has\(> \.semi-select-content-wrapper-collapse\)\s*\{\s*flex-wrap:\s*nowrap;/, 'Responsive multi-select tags and the search input stay on one row even while open');
  assert.match(css, /\.semi-select-multiple \.semi-select-content-wrapper-collapse\s*\{\s*flex-shrink:\s*1;\s*min-width:\s*0;/, 'Native tag overflow must reserve room for the search input');
  const parsePage = file => ts.createSourceFile(file, fs.readFileSync(path.join(root, 'frontend/src/pages', file), 'utf8'), ts.ScriptTarget.Latest, true, ts.ScriptKind.TSX);
  let mojiadiSearch;
  const findMojiadiSearch = node => {
    if (ts.isVariableDeclaration(node) && node.name.getText() === 'handleSearch') mojiadiSearch = node.initializer.getText();
    ts.forEachChild(node, findMojiadiSearch);
  };
  findMojiadiSearch(parsePage('Mojiadi/List.tsx'));
  assert(mojiadiSearch);
  let previousQuery;
  for (const selected of [['历史完成'], []]) {
    let applied, page;
    renderToStaticMarkup(React.createElement(Filter, { api: '/crm/mojiadi', name: 'focusType',
      children: React.createElement('input', { value: previousQuery?.focusType, optionList: [
        { value: '本周新增', label: '本周新增' }, { value: '历史完成', label: '历史完成' },
      ], onChange: value => { emitted = normalizeSemiValue(value); } }) }));
    captured.onChange(selected);
    const run = new Function('filters', 'setPageNum', 'setSearchParams', ts.transpileModule(`return (${mojiadiSearch});`, {
      compilerOptions: { target: ts.ScriptTarget.ES2020 },
    }).outputText)({ focusType: emitted, customerName: '', productName: '', serviceManager: '108' }, value => { page = value; }, value => { applied = value; });
    run();
    const query = listFilterParams(applied);
    assert.equal(page, 1, 'Re-querying after a filter change resets pagination');
    assert.equal(query['params[dataScope]'], 'user:108', 'Clearing focus preserves the selected manager');
    assert.deepEqual(JSON.parse(query.listFilters || '{}'), selected.length ? { focusType: selected } : {}, 'Removing the last historical-completion tag removes the actual query condition');
    previousQuery = applied;
  }
  let issueExport;
  const findIssueExport = node => {
    if (ts.isVariableDeclaration(node) && node.name.getText() === 'handleExport') issueExport = node.initializer.getText();
    ts.forEachChild(node, findIssueExport);
  };
  findIssueExport(parsePage('Issue/List.tsx'));
  assert(issueExport);
  const issueSearch = { issueStatus: '["关闭"]', 'params[dataScope]': 'user:108' };
  const issueSorting = { query: { columnFilters: '{"customerName":["客户甲"]}', orderByColumn: 'closeTime', isAsc: 'desc' } };
  for (const selected of [[], [7, 8]]) {
    let sent;
    const run = new Function('exportIssues', 'searchParams', 'sorting', 'selectedRowKeys', 'triggerDownload',
      ts.transpileModule(`return (${issueExport});`, { compilerOptions: { target: ts.ScriptTarget.ES2020 } }).outputText)(
      async (query, ids) => { sent = { query, ids }; return {}; }, issueSearch, issueSorting, selected, () => {});
    await run();
    assert.deepEqual(sent.query, { ...issueSorting.query, ...issueSearch }, 'Issue export keeps applied top/header filters and ordering');
    assert.deepEqual(sent.ids, selected.length ? selected : undefined, 'Selected-row exports keep their explicit IDs');
  }
  const evaluate = node => new Function('DEFAULT_FOCUS', 'DEFAULT_CHANGE_STATUS', `return (${node.getText()});`)(DEFAULT_FOCUS, DEFAULT_CHANGE_STATUS);
  const initialFiltersOf = ast => evaluate(ast.statements.flatMap(node => node.declarationList?.declarations || []).find(node => node.name.getText() === 'initialFilters').initializer);
  for (const file of ['Contract/List.tsx', 'Invoice/List.tsx', 'Payment/List.tsx']) {
    const pageAst = parsePage(file);
    assert.deepEqual(initialFiltersOf(pageAst).focus, ['已超期', '2周', '4周', '6周', '60天内', '90天内']);
    let initialQuery;
    const findQuery = node => {
      if (ts.isVariableDeclaration(node) && node.name.getText() === '[searchParams, setSearchParams]') initialQuery = evaluate(node.initializer.arguments[0]);
      ts.forEachChild(node, findQuery);
    };
    findQuery(pageAst);
    assert.deepEqual(JSON.parse(listFilterParams(initialQuery).listFilters).focus, DEFAULT_FOCUS, `${file}: initial list/export query matches selected focus values`);
  }
  assert.deepEqual(JSON.parse(initialFiltersOf(parsePage('Contract/Anomaly.tsx')).focus), DEFAULT_FOCUS);
  for (const file of ['Invoice/Change.tsx', 'Payment/Change.tsx']) {
    const initial = initialFiltersOf(parsePage(file));
    assert.deepEqual(JSON.parse(listFilterParams(initial).listFilters).status, ['待提交', '待审批'], `${file}: pending changes use exact multiple status values`);
    assert.equal(listFilterParams({ ...initial, status: '' }).status, '', 'An explicit cleared status remains unrestricted');
  }
  const ast = ts.createSourceFile('SignForecast.tsx', fs.readFileSync(path.join(root, 'frontend/src/pages/TaskSummary/SignForecast.tsx'), 'utf8'), ts.ScriptTarget.Latest, true, ts.ScriptKind.TSX);
  let checkedQueries = 0;
  const visit = node => {
    if (ts.isCallExpression(node) && ['forecastList', 'forecastDownload'].includes(node.expression.getText(ast))) {
      const arg = node.arguments[node.expression.getText(ast) === 'forecastList' ? 0 : 1];
      const build = new Function('query', 'columnQuery', 'page', 'size', 'selected', `return ${arg.getText(ast)}`);
      for (const selectedScope of ['user:9', 'user:2,3', 'user:all']) {
        const params = listFilterParams(build({ 'params[dataScope]': selectedScope }, { 'params[dataScope]': 'self' }, 1, 20, []));
        assert.equal(params['params[dataScope]'], selectedScope === 'user:all' ? 'all' : selectedScope, 'Applied manager selections override role defaults on list and export');
      }
      checkedQueries++;
    }
    ts.forEachChild(node, visit);
  };
  visit(ast);
  assert.equal(checkedQueries, 2);
  console.log('PASS: default scopes, select all enabled options, remove/clear selections, native responsive tags, exact multi-values, independent header filters and button preservation/order.');
})().catch(error => { console.error(error); process.exitCode = 1; });
