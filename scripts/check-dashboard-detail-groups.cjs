// Exercise real grouping and drawer callbacks; no browser, services, builds or database.
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const { createRequire } = require('node:module');
const root = path.resolve(__dirname, '..');
const req = createRequire(path.join(root, 'frontend/package.json'));
const buildTarget = fs.readFileSync(path.join(root, 'frontend/vite.config.ts'), 'utf8').match(/target:\s*['"]([^'"]+)['"]/)?.[1];
assert(buildTarget, 'Use the actual application build target for runtime regression checks');
const React = req('react');
let state = [], cursor = 0, effects = [], csvExports = [], calls = [], opened = [];
const hooks = { ...React, useState(initial) {
  const index = cursor++;
  if (!(index in state)) state[index] = typeof initial === 'function' ? initial() : initial;
  return [state[index], next => { state[index] = typeof next === 'function' ? next(state[index]) : next; }];
}, useMemo: calculate => calculate(), useEffect: effect => effects.push(effect) };
const ui = new Proxy({ App: { useApp: () => ({ message: { error() {} } }) } }, { get: (target, key) => target[key] || key });
let response = Promise.resolve({ data: { rows: [], columns: [] } });
function load(file) {
  const source = fs.readFileSync(path.join(root, 'frontend/src/pages/Dashboard', file), 'utf8');
  const code = req('esbuild').transformSync(source, { loader: file.endsWith('tsx') ? 'tsx' : 'ts', format: 'cjs', jsx: 'transform', target: buildTarget, logLevel: 'silent' }).code;
  const mod = { exports: {} };
  new Function('require', 'module', 'exports', code)(name => {
    if (name === 'react') return hooks;
    if (['antd', '@douyinfe/semi-ui', '@ant-design/icons'].includes(name)) return ui;
    if (name.endsWith('/detailGroups')) return groups;
    if (name.endsWith('/exportTable')) return { exportTableToCsv: (...args) => csvExports.push(args) };
    if (name.endsWith('/request')) return { default: { get: (...args) => { calls.push(args); return response; } }, __esModule: true };
    if (name.endsWith('/businessDates')) return { isBusinessDateField: key => key === 'date', formatBusinessDate: value => value == null ? value : String(value).slice(0, 10) };
    if (name.endsWith('/contractWorkspace')) return { contractRangeLabel: () => '当前期间' };
    if (name.endsWith('/statistics')) return { visibleStatisticRows: rows => rows };
    if (name === './DashboardDetailContext') return { useDashboardDetail: () => detail => opened.push(detail) };
    return { __esModule: true, default: name };
  }, mod, mod.exports);
  return mod.exports;
}
function render(Component, props) { cursor = 0; effects = []; return Component(props); }
function all(node) { return !node || typeof node !== 'object' ? [] : Array.isArray(node) ? node.flatMap(all) : [node, ...all(node.props?.children)]; }
const groups = load('utils/detailGroups.ts');
const contract = { moduleType: 'contract', metricKey: 'contract_completed', title: '已完成新签', groupBy: 'customer', filters: { dashboardYear: 2026, dashboardDeptId: 304, dashboardUserId: 117, drillField: 'category', drillValue: '标准维护' } };
const rows = [
  { id: 1, customerName: '甲客户', productName: '模块一', contractNo: 'C1', amount: 0.1, date: '2026-12-01' },
  { id: 2, customerName: '甲客户', productName: '模块一', contractNo: 'C1', amount: 0.2, date: '2026-12-02' },
  { id: 3, customerName: '甲客户', productName: '模块二', contractNo: 'C1', amount: 1.2, date: '2026-12-03' },
  { id: 4, customerName: '甲客户', productName: '模块三', contractNo: 'C2', amount: 1.2 },
  { id: 5, customerName: '乙客户', productName: '模块一', contractNo: 'C3', amount: -0.00001 },
];
const schema = [{ key: 'customerName', title: '客户名称' }, { key: 'productName', title: '产品名称' }, { key: 'contractNo', title: '合同编号' }, { key: 'amount', title: '实际签署金额（元）' }, { key: 'date', title: '实际签署日期' }];
assert.equal(groups.summarizeDetails(rows, 'customer').length, 2);
const customer = groups.summarizeDetails(rows, 'customer')[0];
assert.equal(customer.moduleCount, 3); assert.equal(customer.contractCount, 2); assert.equal(customer.amount, 2.7);
const contracts = groups.summarizeDetails(rows, 'contract');
assert.equal(contracts.length, 3); assert.equal(contracts[0].amount, 1.5);
assert.equal(groups.summarizeDetails(rows.slice(0, 2), 'product')[0].amount, 0.3);
assert.equal(groups.summarizeDetails(rows.slice(-1), 'customer')[0].amount, -0.00001);
assert.equal(groups.summarizeDetails([{ customerName: '甲', amount: null }], 'customer')[0].amount, null);
assert.equal(groups.summarizeDetails([{ amount: 1e-7 }, { amount: 2e-7 }], 'customer')[0].amount, 3e-7);
assert.equal(rows[0].key, undefined, 'grouping must not mutate source data');
const cash = [{ id: 1, customerName: '甲', paymentRound: 'R1', amount: 10 }, { id: 2, customerName: '甲', paymentRound: 'R1', amount: 10 },
  { id: 3, customerName: '乙', paymentRound: 'R1', amount: 10 }, { id: 4, customerName: '甲', amount: null }, { id: 5, customerName: '甲', amount: null }];
const rounds = groups.summarizeDetails(cash, 'round');
assert.equal(rounds.length, 4, 'round identity includes customer; missing rounds keep source identities');
assert.equal(rounds[0].amount, 20, 'different source records with equal amounts remain additive');
assert.equal(groups.summarizeDetails(cash, 'raw').length, 5, 'different actual task IDs never merge by customer or amount');
assert.equal(groups.summarizeDetails([{ sourceKey: 'contract:1' }, { sourceKey: 'lead:1' }], 'raw').length, 2);
assert.equal(groups.summarizeDetails([{ customerName: ' ' }, { customerName: null }], 'customer').length, 1);
assert.equal(groups.summarizeDetails([{ customerName: '甲', category: '维护', date: '2026-01-01' }, { customerName: '甲', category: '维护', date: '2026-01-02' }], 'contract').length, 2);
assert.equal(groups.detailGroupForField('customerCount', contract), 'customer');
assert.equal(groups.detailGroupForField('contractCount', contract), 'contract');
assert.equal(groups.detailGroupForField('productCount', contract), 'product');
assert.equal(groups.defaultDetailGroup({ moduleType: 'payment', metricKey: 'payment_pending_approval' }), 'raw');
assert.equal(groups.defaultDetailGroup({ moduleType: 'business_lead', metricKey: 'business_lead_changes' }), 'raw');
assert.equal(groups.detailSummaryColumns('customer', cash, [{ key: 'amount', title: '实回款金额' }], { moduleType: 'payment' }).some(col => col.key === 'moduleCount'), false, 'do not invent missing finance modules');
const balanceSources = [{ sourceKey: 'forecast/1', contractNo: 'ABC', amount: 60000 },
  { sourceKey: 'forecast/2', contractNo: 'ABC', amount: 40000 }, { sourceKey: 'deduct/1', contractNo: 'ABC', amount: -50000 }];
const balance = { sourceKey: 'remaining/1', contractNo: 'ABC', amount: 50000, balanceDetails: balanceSources };
assert.equal(groups.summarizeDetails([balance], 'round')[0].amount, 50000, 'balance is not added twice with its source contributions');
assert.deepEqual(groups.summarizeDetails([balance], 'round')[0].members, balanceSources, 'expand uses authorized original sources');

const Drawer = load('components/DashboardDetailDrawer.tsx').DashboardDetailDrawer;
const table = tree => all(tree).find(node => node.type === './ContractDataTable');
const props = { request: contract, onClose() {} };
const balanceSchema = [{ key: 'contractNo', title: '合同编号' }, { key: 'amount', title: '剩余开票金额（元）' }];
const balanceProps = { request: { moduleType: 'invoice', metricKey: 'invoice_period_forecast', title: '剩余开票', groupBy: 'round', filters: { period: 'month', completionGroup: 'remaining' } }, onClose() {} };
state = [[balance], balanceSchema, '', false, false, null];
let balanceTree = render(Drawer, balanceProps);
assert.equal(table(balanceTree).props.rows[0].amount, 50000);
table(balanceTree).props.columns.at(-1).render(null, table(balanceTree).props.rows[0]).props.onClick();
assert.equal(state[5].label, 'ABC', 'contract balances expand with their contract label rather than an empty invoice round');
balanceTree = render(Drawer, balanceProps);
assert.deepEqual(table(balanceTree).props.rows.map(row => row.amount), [60000, 40000, -50000]);
assert.equal(table(balanceTree).props.columns.find(column => column.key === 'amount').title, '计入剩余开票金额（元）');
balanceTree.props.extra.props.onClick();
assert.deepEqual(csvExports.at(-1)[2].map(row => row.amount), [60000, 40000, -50000]);
state = [rows, schema, '', false, false, null];
let tree = render(Drawer, props);
assert.equal(table(tree).props.rows.length, 2);
assert.deepEqual(table(tree).props.columns.slice(0, schema.length).map(col => col.key), schema.map(col => col.key), 'merged tables preserve all original fields and column order');
const single = table(tree).props.rows[1];
assert.equal(table(tree).props.columns.at(-1).render(null, single), null, 'a singleton in a mixed table has no drill action');
assert.equal(table(tree).props.columns[0].render(single.customerName, single), single.customerName, 'a singleton name is plain original content');
assert.equal(table(tree).props.columns.find(col => col.key === 'date').render(single.date, single), '-', 'original empty date renderer remains active');
assert.equal(table(tree).props.rows[0].date, '多项，展开查看', 'different dates cannot be presented as one source date');
tree.props.extra.props.onClick();
assert.equal(csvExports.at(-1)[2][0].amount, 2.7);
assert.deepEqual(csvExports.at(-1)[1].slice(0, schema.length).map(col => col.title), schema.map(col => col.title));
table(tree).props.columns[0].render('甲客户', table(tree).props.rows[0]).props.onClick();
tree = render(Drawer, props);
assert.equal(table(tree).props.rows.length, 4, 'customer expands directly to the original records without forced module or contract summary layers');
assert.deepEqual(table(tree).props.columns.map(col => col.key), schema.map(col => col.key));
assert.equal(table(tree).props.rows[0].contractNo, 'C1');
assert.equal(table(tree).props.rows[0].amount, 0.1);
tree.props.extra.props.onClick();
assert.equal(csvExports.at(-1)[2].length, 4, 'export contains all original selected customer records');
assert(!csvExports.at(-1)[1].some(col => col.title === 'members'), 'internal grouping metadata is not exported');
all(tree).find(node => node.type === 'Button' && node.props.children === '返回上一级').props.onClick();
tree = render(Drawer, props);
assert.equal(table(tree).props.rows[0].amount, 2.7, 'back restores the original customer scope');
assert.equal(table(tree).props.rows.length, 2);
assert.equal(calls.length, 0, 'nested drilldown reuses authorized sources rather than making a broader request');
all(tree).find(node => node.type === 'Input').props.onChange({ target: { value: '甲客户,C2' } });
tree = render(Drawer, props);
assert.equal(table(tree).props.rows[0].amount, 1.2, 'search precedes grouping and export');
assert.deepEqual(table(tree).props.columns.map(col => col.key), schema.map(col => col.key), 'one matching record uses the full original detail view');
assert(!all(tree).some(node => node.type === 'Button' && node.props.children === '返回上一级'));

// Cover every affected module, including unique records inside an otherwise merged result.
for (const moduleType of ['contract', 'invoice', 'payment', 'issue', 'patch', 'service', 'handover', 'mojiadi', 'business_lead', 'bid_info', 'business_promotion', 'market_promotion']) {
  const fullSchema = ['customerName', 'productName', 'issueNo', 'title', 'description', 'currentProgress', 'status', 'date'].map(key => ({ key, title: key }));
  const uniqueRows = [1, 2].map(id => ({ id, customerName: `客户${id}`, productName: `模块${id}`, paymentRound: `R${id}`, contractNo: `C${id}`,
    issueNo: `Q${id}`, title: `标题${id}`, description: `描述${id}`, currentProgress: `进度${id}`, status: '待解决', date: '2026-12-01' }));
  const request = { moduleType, metricKey: `${moduleType}_total`, title: '明细', groupBy: 'customer' };
  for (const source of [uniqueRows.slice(0, 1), uniqueRows]) {
    state = [source, fullSchema, '', false, false, null];
    const view = render(Drawer, { request, onClose() {} });
    const grid = table(view)?.props ?? all(view).find(node => node.type === './DashboardTable').props;
    assert.deepEqual(grid.columns.map(col => col.key), fullSchema.map(col => col.key), `${moduleType}: original columns must remain complete for single records`);
    assert.equal((grid.rows ?? grid.dataSource).length, source.length);
    assert(!grid.columns.some(col => col.key === 'drill'), `${moduleType}: no extra drill action for single records`);
  }
  if (!['contract', 'invoice', 'payment'].includes(moduleType)) assert.equal(groups.defaultDetailGroup(request), 'raw', `${moduleType}: ordinary detail opens in its original form`);
}
const issueRows = [
  { id: 1, customerName: '甲', productName: '模块一', issueNo: 'Q1', description: '说明一', currentProgress: '进度一', status: '关闭' },
  { id: 2, customerName: '甲', productName: '模块二', issueNo: 'Q2', description: '说明二', currentProgress: '进度二', status: '关闭' },
  { id: 3, customerName: '乙', productName: '模块三', issueNo: 'Q3', description: '完整说明', currentProgress: '完整进度', status: '待验证' },
];
const issueSchema = ['customerName', 'productName', 'issueNo', 'description', 'currentProgress', 'status'].map(key => ({ key, title: key }));
state = [issueRows, issueSchema, '', false, false, null];
tree = render(Drawer, { request: { moduleType: 'issue', title: '客户问题', groupBy: 'customer' }, onClose() {} });
assert.equal(table(tree).props.rows[1].description, '完整说明');
assert.equal(table(tree).props.rows[1].currentProgress, '完整进度');
assert.equal(table(tree).props.rows[0].description, '多项，展开查看');
assert.equal(table(tree).props.columns.at(-1).render(null, table(tree).props.rows[1]), null);

for (const [file, moduleType, contractCount] of [['ContractClassification', 'contract', true], ['DashboardClassification', 'invoice', false]]) {
  const Component = load(`components/${file}.tsx`).default;
  const data = { rows: [{ value: '标准维护', label: '标准维护', amount: 100, customerCount: 1, contractCount: 1, recordCount: 1 }], total: {} };
  state = file === 'ContractClassification' ? ['category', data, false, false, 0, null] : ['category', null, data, false, false, 0];
  const selection = { ...contract, moduleType, groupBy: undefined, metricKey: `${moduleType}_completed` };
  const classification = render(Component, { selection, scope: '授权范围', onOpenDetail: detail => opened.push(detail), onClose() {} });
  const grid = table(classification), row = grid.props.rows[0];
  for (const [field, expected] of [['customerCount', 'customer'], [contractCount ? 'contractCount' : 'recordCount', contractCount ? 'contract' : 'round']]) {
    grid.props.columns.find(col => col.key === field).render(1, row).props.onClick();
    assert.equal(opened.at(-1).groupBy, expected);
    assert.equal(opened.at(-1).filters.dashboardDeptId, 304);
    assert.equal(opened.at(-1).filters.dashboardUserId, 117);
    assert.equal(opened.at(-1).filters.drillValue, '标准维护');
  }
}

async function checkRequest() {
  let resolve;
  response = new Promise(done => { resolve = done; });
  state = [rows, schema, '旧搜索', false, false, { members: rows, label: '旧路径' }];
  render(Drawer, props);
  const cleanup = effects[0]();
  assert.equal(calls.at(-1)[1].params.dashboardDeptId, 304);
  assert.equal(calls.at(-1)[1].params.drillValue, '标准维护');
  assert.equal(state[5], null, 'new selection clears its previous expanded row');
  cleanup(); resolve({ data: { rows, columns: schema } });
  await new Promise(setImmediate);
  assert.deepEqual(state[0], [], 'late responses after closing cannot restore stale detail');
  console.log('PASS: all twelve modules retain original single-record columns; merged rows alone expand; original values, decimal amounts, scoped exports and stale-response cleanup');
}
checkRequest().catch(error => { console.error(error); process.exitCode = 1; });
