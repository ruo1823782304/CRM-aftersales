// node scripts/check-dashboard-card-updates.cjs — isolated component checks, no browser/build.
const assert = require('node:assert/strict');
const path = require('node:path');
const Module = require('node:module');
const frontend = path.resolve(__dirname, '../frontend');
const req = Module.createRequire(path.join(frontend, 'package.json'));
globalThis.cardCheckReact = req('react');
globalThis.cardCheckStates = [];
globalThis.cardCheckExports = [];
globalThis.cardCheckDrills = [];
const elements = node => !node || typeof node !== 'object' ? [] : Array.isArray(node)
  ? node.flatMap(elements) : [node, ...elements(node.props?.children)];

(async () => {
  const bundle = await req('esbuild').build({
    stdin: { contents: "export {default as Contract} from './pages/Dashboard/components/ContractPanel'; export {default as Invoice} from './pages/Dashboard/components/InvoicePanel'; export {default as Payment} from './pages/Dashboard/components/PaymentPanel'; export {default as Bid} from './pages/Dashboard/components/BidInfoPanel'; export {default as Promotion} from './pages/Dashboard/components/BusinessPromotionPanel'; export {default as Anomalies, anomalyDisplayRows} from './pages/Dashboard/components/AnomalyStatsTable';", resolveDir: path.join(frontend, 'src'), loader: 'ts' },
    bundle: true, packages: 'external', platform: 'node', format: 'cjs', write: false,
    plugins: [{ name: 'isolated-components', setup(build) {
      build.onResolve({ filter: /^(react|react-router-dom)$|\/api\/dashboard$|DashboardDetailContext$|\/exportTable$|\/(DashboardTable|DashboardMetricCards|DashboardDrilldown|DashboardLabel|SectionHeader|CompletedSectionTable|CompletedCategoryTable|ChangeForecastTable)$/ }, args => ({ path: args.path, namespace: 'fixture' }));
      build.onLoad({ filter: /.*/, namespace: 'fixture' }, ({ path: name }) => ({ contents:
        name === 'react' ? 'module.exports = {...globalThis.cardCheckReact, useState: () => [globalThis.cardCheckStates.shift(), value => { globalThis.cardCheckChanged = value; }], useEffect: () => {}, useMemo: fn => fn()};'
        : name === 'react-router-dom' ? 'export const useNavigate = () => () => {};'
        : name.endsWith('/api/dashboard') ? 'export const getBidInfoStats = () => {}; export const getBusinessPromotionStats = () => {}; export const getContractStats = () => {}; export const getInvoiceStats = () => {}; export const getPaymentStats = () => {}; export const getCompletedStats = () => {}; export const getAnomalyStats = () => {};'
        : name.endsWith('DashboardDetailContext') ? 'export const useDashboardDetail = () => value => globalThis.cardCheckDrills.push(value);'
        : name.endsWith('/exportTable') ? 'export const exportTableToCsv = (...args) => globalThis.cardCheckExports.push(args);'
        : `export default ${JSON.stringify(name.split('/').pop())};`,
      }));
    } }],
  });
  const loaded = new Module(path.join(frontend, '__card_check.cjs'), module);
  loaded.paths = Module._nodeModulePaths(frontend); loaded._compile(bundle.outputFiles[0].text, loaded.id);
  const { Contract, Invoice, Payment, Bid, Promotion, Anomalies, anomalyDisplayRows } = loaded.exports;
  for (const [dimension, label] of [['customer', '客户名称'], ['product', '产品名称'], ['phase', '前后期状态']]) {
    globalThis.cardCheckStates = [{ yearAmount: 100, yearCount: 1, dimensionStats: { [dimension]: [{ dimensionValue: '测试', yearAmount: 100, yearCount: 1 }] } }, false, dimension];
    const nodes = elements(Bid({}));
    const table = nodes.find(node => node.type === 'DashboardTable');
    assert.equal(table.props.columns[0].title, label);
    assert.equal(table.props.dataSource.at(-1).yearAmount, 100);
    const cell = table.props.columns[6].render(100, table.props.dataSource[0]);
    assert.deepEqual(cell.props.filters, { dimension, dimensionValue: '测试' });
    assert(!nodes.some(node => String(node.props?.title).includes('42 个自然日')));
  }
  const publication = { promotionType: '制度升级', publicationName: '13号文', followStatus: '客服跟进', customerCount: 2 };
  for (const promotionType of ['制度升级', '市场推广']) for (const expanded of [false, true]) for (const [index, period] of ['week', 'month', 'year'].entries()) {
    const periodLabel = ['本周', '本月', '本年'][index];
    const periodStats = ['week', 'month', 'year'].map((period, i) => ({
      publicationName: publication.publicationName, period, customerCount: i + 3, dealPrice: (i + 3) * 100,
      completedCustomerCount: i + 1, completedDealPrice: (i + 1) * 100,
    }));
    globalThis.cardCheckStates = [{ summary: [{ ...publication, promotionType }], periodStats }, false, false,
      expanded ? [JSON.stringify([promotionType, '13号文'])] : [], period];
    const nodes = elements(Promotion({ promotionType }));
    const switcher = nodes.find(node => node.props?.['aria-label'] === `${promotionType}统计期间`);
    assert.deepEqual(switcher.props.options, ['week', 'month', 'year'].map((value, i) => ({ value, label: ['本周', '本月', '本年'][i] })));
    assert.equal(switcher.props.value, period);
    switcher.props.onChange('month');
    assert.equal(globalThis.cardCheckChanged, 'month');
    const periodTable = nodes.find(node => node.props?.tableKey === `promotion/period/${promotionType}/${period}`).props;
    assert.equal(nodes.filter(node => node.props?.tableKey?.startsWith('promotion/period/')).length, 1);
    assert.deepEqual(periodTable.columns.slice(1).map(col => col.title), [`${periodLabel}应推广`, `${periodLabel}已完成`]);
    const columns = periodTable.columns.slice(1).flatMap(group => group.children);
    assert.equal(columns.length, 4, 'Only four metric columns are visible');
    assert(columns.every(col => col.dataIndex.startsWith(`${period}_`)));
    const periodRow = periodTable.dataSource[0];
    assert.deepEqual(columns.map(col => periodRow[col.dataIndex]), [index + 3, (index + 3) * 100, index + 1, (index + 1) * 100]);
    for (const [i, col] of columns.entries()) {
      const drill = col.render(periodRow[col.dataIndex], periodRow).props;
      assert.equal(drill.metricKey, 'business_promotion_period');
      assert.deepEqual(drill.filters, { promotionType, publicationName: '13号文', period, completed: String(i >= 2) });
    }
    nodes.find(node => node.type === 'SectionHeader' && node.props.title === `${promotionType}期间统计`).props.onExport();
    const [filename, exportedColumns, exportedRows] = globalThis.cardCheckExports.at(-1);
    assert.equal(filename, `${promotionType}期间统计_${periodLabel}`);
    assert.deepEqual(exportedColumns.map(col => col.title), ['发文名称', ...periodTable.columns.slice(1).flatMap(group => group.children.map(col => `${group.title}-${col.title}`))]);
    assert.deepEqual(exportedColumns.map(col => col.get(exportedRows[0])), ['13号文', ...columns.map(col => periodRow[col.dataIndex])]);
    const table = nodes.find(node => node.props?.tableKey === `promotion/summary/${promotionType}`);
    const row = table.props.dataSource[0];
    assert.deepEqual(table.props.columns[0].onCell(row), { rowSpan: expanded ? 6 : 1, style: { verticalAlign: 'middle', textAlign: 'center' } });
    assert.equal(table.props.columns[0].onCell(row.children[0]).rowSpan, 0);
    assert.equal(table.props.rowClassName(row), expanded ? 'subtotal-row promotion-expanded-row' : 'subtotal-row');
    assert(row.children.every(child => table.props.rowClassName(child) === 'promotion-expanded-row'));
  }
  const periodForecast = [
    { focus: '下周', estimatedAmount: 30, customerCount: 1, productCount: 2 },
    { focus: '本月', estimatedAmount: 120, customerCount: 2, productCount: 3 },
    { focus: '合计', estimatedAmount: 140, customerCount: 2, productCount: 4 },
  ];
  for (const view of ['246', 'period']) {
    globalThis.cardCheckStates = [{ forecast: [], periodForecast }, {}, false, ['2周'], view];
    const nodes = elements(Contract({}));
    const metrics = nodes.find(node => node.type === 'DashboardMetricCards').props.metrics;
    assert.deepEqual(metrics.map(row => row.key), ['completed', 'within90', 'overdue', 'nextWeek', 'month']);
    assert.equal(metrics.at(-1).value, 120);
    assert.deepEqual(metrics.at(-1).detail.filters, { period: 'month' });
    assert(!nodes.some(node => node.props?.tableKey === 'contract/next-week'));
    const header = nodes.find(node => node.type === 'SectionHeader' && node.props.title?.props?.['aria-label'] === '新签预测切换');
    assert.equal(header.props.title.props.options.length, 2);
    const table = nodes.find(node => node.props?.tableKey?.startsWith('contract/focus-forecast'));
    assert.equal(table.props.columns[0].filters?.length, view === '246' ? 6 : undefined);
    if (view === 'period') {
      assert.deepEqual(table.props.dataSource.map(row => row.focus), ['下周', '本月', '合计']);
      assert.equal(table.props.dataSource.at(-1).customerCount, 2);
      for (const [index, expected] of [[0, { period: 'nextWeek' }], [1, { period: 'month' }], [2, {}]]) {
        const row = table.props.dataSource[index];
        const drill = table.props.columns[1].render(row.estimatedAmount, row);
        assert.equal(drill.props.metricKey, 'contract_period_forecast');
        assert.deepEqual(drill.props.filters, expected);
      }
      header.props.onExport();
      assert.deepEqual(globalThis.cardCheckExports.at(-1)[1].map(col => col.title), table.props.columns.map(col => col.title));
    }
  }
  globalThis.cardCheckStates = [{}, {}, false];
  const invoice = elements(Invoice({}));
  assert.deepEqual(invoice.find(node => node.type === 'DashboardMetricCards').props.metrics.map(row => row.key), ['completed', 'forecast', 'nextWeek', 'month', 'change', 'approval']);
  assert(!invoice.some(node => node.props?.tableKey === 'invoice/next-week'));
  globalThis.cardCheckStates = [{ nextWeekByCustomer: [{ customerName: '客户甲', amount: 50 }] }, {}, false];
  const payment = elements(Payment({}));
  assert(!payment.some(node => node.props?.tableKey === 'payment/next-week'));
  assert(!payment.some(node => node.type === 'SectionHeader' && node.props.title === '下周预计回款'));
  assert(payment.some(node => node.props?.tableKey === 'payment/pending-changes'));
  const anomalies = [
    { category: '一类', detail: '不能应签尽签', productCount: 2, customerCount: 1, totalCustomerCount: 2 },
    { category: '二类', detail: '已超期但未超过2个月', productCount: 2, customerCount: 2, totalCustomerCount: 2 },
  ];
  assert.equal(anomalyDisplayRows('contract', anomalies).at(-1).customerCount, 2);
  assert.equal(anomalyDisplayRows('contract', []).at(-1).customerCount, 0);
  for (const type of ['contract', 'invoice', 'payment', 'issue', 'patch', 'service', 'handover']) {
    const hasCustomers = ['contract', 'invoice', 'payment'].includes(type);
    const input = type === 'contract' ? anomalies : hasCustomers ? [
      { category: '一类', detail: '变更次数≥3次', count: 3, amount: 80, customerCount: 1, totalCustomerCount: 2 },
      { category: '二类', detail: '已超期但实际是系统问题导致', count: 3, amount: 130, customerCount: 2, totalCustomerCount: 2 },
    ] : [];
    globalThis.cardCheckStates = [input, false];
    const nodes = elements(Anomalies({ module: type }));
    const table = nodes.find(node => node.type === 'DashboardTable');
    assert.equal(!!table.props.columns.find(col => col.dataIndex === 'customerCount'), hasCustomers);
    if (hasCustomers) {
      const summary = table.props.dataSource.at(-1);
      assert.equal(summary.customerCount, 2, 'Summary must use overall distinct customers, not sum the groups');
      assert.equal(anomalyDisplayRows(type, []).at(-1).customerCount, 0);
      for (const raw of input) {
        const row = table.props.dataSource.find(row => row.group === raw.category && row.sub === raw.detail);
        assert.equal(row.customerCount, raw.customerCount);
        table.props.columns.find(col => col.dataIndex === 'customerCount').render(row.customerCount, row).props.onClick();
        assert.deepEqual(globalThis.cardCheckDrills.at(-1).filters, { anomalyCategory: raw.category, anomalyDetail: raw.detail });
      }
      table.props.columns.find(col => col.dataIndex === 'customerCount').render(summary.customerCount, summary).props.onClick();
      assert.deepEqual(globalThis.cardCheckDrills.at(-1).filters, {});
      nodes.find(node => node.props?.children === '导出').props.onClick();
      assert.deepEqual(globalThis.cardCheckExports.at(-1)[1].map(col => col.title), table.props.columns.map(col => col.title));
    }
  }
  console.log('PASS: forecast tabs, metric order/removals, drill filters, deduplicated customers and matching export headers');
})().catch(error => { console.error(error); process.exitCode = 1; });
