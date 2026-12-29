import assert from 'node:assert/strict';
import { readFileSync, writeFileSync } from 'node:fs';
import { createRequire, Module } from 'node:module';
import { fileURLToPath } from 'node:url';
import { applyReportDrilldownWidth, buildReportHtml } from '../frontend/src/pages/AiAgent/departmentReportHtml.ts';

const frontend = new URL('../frontend/', import.meta.url);
const requireFrontend = createRequire(new URL('package.json', frontend));
requireFrontend.extensions['.css'] = () => {};
const { outputFiles } = await requireFrontend('esbuild').build({
  stdin: { contents: "export { DASHBOARD_CLASSIFICATION_DIMENSIONS, dashboardClassificationFields } from './pages/Dashboard/components/DashboardClassification'; export { loadDepartmentReport, collectReportDetails } from './pages/AiAgent/departmentReportData'; export { filterCompletedDrillRows, getCompletedDetailColumns, getCompletedDetailValue, BOSS_SECTIONS } from './pages/TaskSummary/completedAnalysisData';", resolveDir: fileURLToPath(new URL('src/', frontend)), loader: 'ts' },
  tsconfig: fileURLToPath(new URL('tsconfig.json', frontend)),
  bundle: true, packages: 'external', platform: 'node', format: 'cjs', write: false,
  plugins: [{
    name: 'department-report-fixtures',
    setup(build) {
      build.onResolve({ filter: /utils\/request$/ }, () => ({ path: 'request', namespace: 'fixture' }));
      build.onLoad({ filter: /.*/, namespace: 'fixture' }, () => ({ contents: 'export default { get: globalThis.getReportFixture };' }));
    },
  }],
});

const hostileText = '</script><script>globalThis.reportInjected = true</script> $&';
const year = new Date().getFullYear();
const month = '2026-11';
const reportDate = new Intl.DateTimeFormat('sv-SE', { timeZone: 'Asia/Shanghai', dateStyle: 'short' }).format(new Date());
const updateTime = '2026-11-16 11:10:17';
const calls = [];
let permissions = ['*:*:*'];
let batch2Failure = false;
let classificationFailure = false;
globalThis.getReportFixture = async (url, config) => {
  if (batch2Failure && url === '/crm/dashboard/overview' && ['issue', 'mojiadi', 'business_lead'].includes(config?.params?.moduleType)) throw new Error('批次二查询失败');
  const params = config?.params || {};
  calls.push({ url, params });
  const cash = {
    generatedAt: updateTime,
    periodDateLabels: { nextWeek: '2026-12-11 ~ 2026-12-17', month: '2026-12-01 ~ 2026-12-31' },
    periodForecast: [
      { needChange: '无需变更', focus: '下周', amount: 23, roundCount: 2, customerCount: 1 },
      { needChange: '无需变更', focus: '本月', amount: 31, roundCount: 3, customerCount: 2 },
      { needChange: '无需变更', focus: '小计', amount: 31, roundCount: 3, customerCount: 2 },
      { needChange: '合计', focus: '合计', amount: 31, roundCount: 3, customerCount: 2 },
    ],
    forecast: [
      { needChange: '无需变更', focus: '2周', amount: 11, roundCount: 2, customerCount: 1 },
      { needChange: '无需变更', focus: '小计', amount: 11, roundCount: 2, customerCount: 1 },
      { needChange: '合计', focus: '合计', amount: 11, roundCount: 2, customerCount: 1 },
    ],
  };
  const responses = {
    '/crm/completed/latest': { id: 1, createTime: updateTime, uploaderName: '上传人示例' },
    '/crm/completed/uploads': [{ id: 2, status: '历史导入-' + (year - 1) }],
    '/crm/completed/sheetData': params.sheetType === 'xinqian_standard'
      ? [{ dataJson: JSON.stringify({
        合同编号: 'CRM-01', 客户名称: '演示客户', 维护金额: params.uploadId === 1 ? '13,000' : 200,
        合同签署时间: (params.uploadId === 1 ? year : year - 1) + '-01-01 15:16:17',
        新签性质: '本周签署', 产品名称: '演示产品', 客服专员: '演示经理',
      }) }]
      : params.sheetType === 'xinqian_commerce' && params.uploadId === 1 ? [
        { 客户名称: '商务客户甲', 合同签署时间: `${year}-03-01`, 签署时间: '', 新签性质: '本周签署', 售卖金额: 1 },
        { 实际客户名称: '商务客户乙', 客户名称: '', 签署时间: `${year}-02-01`, 新签性质: '本周签署', 售卖金额: 2 },
      ].map(row => ({ dataJson: JSON.stringify(row) }))
      : ['kaipiao', 'huikuan'].includes(params.sheetType) && params.uploadId === 1 ? [
        ['标准维护', 5], ['商务款项', 11], ['文件交换', 13], ['项目尾款', -3], ['旧类别', -2],
      ].map(([category, amount]) => ({ dataJson: JSON.stringify({
        开票大类: category, 回款大类: category, 开票金额: amount, 回款金额: amount,
        实开票时间: `${year}-01-01`, 实回款时间: `${year}-01-01`, 开票性质: '本周开票', 回款性质: '本周回款',
      }) })) : [],
    '/crm/forecast/filterOptions': { currentMonth: month },
    '/crm/forecast/analysis/diff': {
      year: 2026, monthForecastLabel: '2026年11月预测', monthDiffLabel: '11月差值',
      rows: [{ category: '标准维护', monthForecast: 900, monthForecastDone: 600, monthForecastPending: 300, monthDiff: 800 }],
      total: [900, 600, 300, 100, 800, 950, 100, 850],
    },
    '/crm/forecast/analysis/diff/detail': [
      { customerName: '月度演示客户', completeStatus: '已完成', predictedAmount: 900, actualAmount: 850, amount: 900 },
      { customerName: '未完成客户', completeStatus: '预测本月完成', predictedAmount: 300, actualAmount: null, amount: 300 },
    ],
    '/crm/dashboard/contractStats': { forecast: [{ focus: '2周', estimatedAmount: 160, customerCount: 1, productCount: 3 }] },
    '/crm/dashboard/invoiceStats': cash,
    '/crm/dashboard/paymentStats': cash,
    '/crm/dashboard/issueStats': {
      keyMetrics: { totalCount: 42, weekNewCount: 5, historicalCount: 8, weekStart: '2026-11-23', weekEnd: '2026-11-29' },
      statusSummary: [{ status: '已解决', count: 9 }, { status: '挂起', count: 2 }],
      byManager: [{ manager: '客服甲', cohort: '本周新增问题', total: 5, pendingAssignment: 1, pendingResolution: 0, pendingReview: 0, pendingVerification: 0, reviewReturned: 0, verificationReturned: 0, closed: 3, legacy: 1 }], generatedAt: updateTime,
    },
    '/crm/dashboard/anomalyStats': { rows: [{ situation: '异常样例', count: 2 }] },
    '/crm/dashboard/handoverStats': { periodStats: { week: [{ status: '待处理', count: 1, anomalyCount: 1 }, { status: '已办结', count: 1, anomalyCount: 0 }], month: [], year: [{ status: '已办结', count: 10, anomalyCount: 0 }] }, statusStats: [{ adjustType: '本周新增', status: '待处理', projectName: '演示项目', count: 8 }] },
    '/crm/dashboard/mojiadiStats': { keyMetrics: { thisWeek: 999 }, adjustmentStats: [
      { maintainType: '新增数据', adjustContent: '备注说明调整', thisWeek: 5, thisMonth: 7, thisYear: 11 },
      { maintainType: '历史数据修正', adjustContent: '在用状态调整', thisWeek: 2, thisMonth: 3, thisYear: 5 },
      { maintainType: '删除数据', adjustContent: '整条删除', thisWeek: 1, thisMonth: 2, thisYear: 3 },
    ] },
    '/crm/dashboard/businessLeadStats': { overview: { totalCount: 6, weekNewCount: 2, weekActivityCount: 3, historicalActiveCount: 4 }, analysisStats: [
      { statusCategory: '意向沟通', count: 2, outputAmount: 3 },
      { statusCategory: '意向沟通', count: 4, outputAmount: 9 },
    ], conditionStats: [
      { conditionKey: 'customerHasBudget', conditionValue: '是', count: 2 },
      { conditionKey: 'customerHasBudget', conditionValue: '否', count: 1 },
      { conditionKey: 'customerHasBudget', conditionValue: '未填写', count: 3 },
      { conditionKey: 'ourCompanyIsIntendedVendor', conditionValue: '是', count: 6 },
      { conditionKey: 'projectHasHandshake', conditionValue: '未填写', count: 6 },
    ] },
    '/crm/dashboard/businessPromotionStats': {
      keyMetrics: { totalCount: 10 },
      periodStats: [{ publicationName: '测试〔2026〕01号', period: 'week', customerCount: 7, dealPrice: 1700, completedCustomerCount: 5, completedDealPrice: 800 }],
      summary: [
        { promotionType: '制度升级', publicationName: '测试〔2026〕01号', publicationCustomerCount: 7,
          publicationQuotation: 2200.25, publicationDealPrice: 1700, typeCustomerCount: 7, typeQuotation: 72200.25, typeDealPrice: 71700,
          followStatus: '客服跟进', customerCount: 3, quotation: 1200.25, dealPrice: 900 },
        { promotionType: '制度升级', publicationName: '测试〔2026〕01号', publicationCustomerCount: 7,
          publicationQuotation: 2200.25, publicationDealPrice: 1700, typeCustomerCount: 7, typeQuotation: 72200.25, typeDealPrice: 71700,
          followStatus: '已签署合同', customerCount: 5, quotation: 1000, dealPrice: 800 },
        { promotionType: '制度升级', publicationName: '1104年包', publicationCustomerCount: 1,
          publicationQuotation: 70000, publicationDealPrice: 70000, typeCustomerCount: 7, typeQuotation: 72200.25, typeDealPrice: 71700,
          followStatus: '已签署合同', customerCount: 1, quotation: 70000, dealPrice: 70000 },
        { promotionType: '市场推广', publicationName: '测试〔2026〕01号', publicationCustomerCount: 2,
          publicationQuotation: 0, publicationDealPrice: 0, typeCustomerCount: 2, typeQuotation: 0, typeDealPrice: 0,
          followStatus: '商务跟进', customerCount: 2, quotation: 0, dealPrice: 0 },
      ],
    },
    '/crm/dashboard/detail': {
      columns: [
        ...(params.moduleType === 'business_promotion' ? [{ key: 'quotation', title: '报价' }] : []),
        ...(params.moduleType === 'contract' ? [{ key: 'estimatedAmount', title: '预测维护金额' },
          { key: 'maintainStart', title: '维护开始时间' }, { key: 'maintainEnd', title: '维护结束时间' }] : []),
        { key: 'progress', title: '跟进进展' },
      ],
      rows: [{ quotation: 400.25, estimatedAmount: '160.00', progress: hostileText, id: 1,
        maintainStart: '2026-11-01 15:16:17', maintainEnd: '2026-12-31T16:00:00Z' }], total: 1,
      ...(params.moduleType === 'invoice' && params.completionGroup === 'remaining' ? {
        columns: [{ key: 'contractNo', title: '合同编号' }, { key: 'amount', title: '剩余开票金额（元）' }],
        rows: [{ contractNo: 'ABC', amount: 21, balanceDetails: [
          { contractNo: 'ABC', amount: 31 }, { contractNo: 'ABC', amount: -10 },
        ] }],
      } : {}),
    },
  };
  if (url === '/crm/completed/analysisDetail') url = '/crm/dashboard/detail';
  if (url === '/crm/dashboard/contractOverview') return { data: {
    ...responses['/crm/dashboard/contractStats'], selectedYear: year,
    categoryPeriodForecast: [{ period: 'nextWeek', category: '合计', amount: 0, customerCount: 0, productCount: 0 },
      { period: 'month', category: '商务', amount: 0, customerCount: 1, productCount: 1 },
      { period: 'month', category: '合计', amount: 0, customerCount: 1, productCount: 1 }],
    forecast: [{ focus: '2周', estimatedAmount: 160, customerCount: 1, productCount: 3 }, { focus: '合计', estimatedAmount: 160, customerCount: 1, productCount: 3 }],
    completed: { xinqian: { rows: [{ category: '标准维护', thisWeek: 13000, biWeek: 1234, thisMonth: 13000, thisYear: 13000, lastYearSamePeriod: 200, yearOverYearDiff: 12800 }],
      totalThisWeek: 13000, totalBiWeek: 1234, totalThisMonth: 13000, totalThisYear: 13000, totalLastYear: 200, totalYearOverYearDiff: 12800,
      classificationRows: [{ category: '标准维护', customerCount: 1, recordCount: 2 }], totalCustomerCount: 1, totalRecordCount: 2 } },
  } };
  if (url === '/crm/dashboard/overview') {
    const paths = { invoice: 'invoiceStats', payment: 'paymentStats', issue: 'issueStats', mojiadi: 'mojiadiStats', handover: 'handoverStats', business_lead: 'businessLeadStats' };
    if (['invoice', 'payment'].includes(params.moduleType)) return { data: {
      ...cash, completed: { [params.moduleType === 'invoice' ? 'kaipiao' : 'huikuan']: {
        classificationRows: [{ category: '标准维护', amount: 0, customerCount: 1, recordCount: 2 }, { category: '异常分类：旧类别', amount: -5, customerCount: 1, recordCount: 1 }],
        totalThisYear: -5, totalCustomerCount: 1, totalRecordCount: 3,
      } },
      categoryPeriodForecast: [{ category: '商务款', focus: '下周', amount: 23, customerCount: 1, roundCount: 2 },
        { category: '合计', focus: '下周', amount: 23, customerCount: 1, roundCount: 2 },
        { category: '项目尾款', focus: '本月', amount: 31, stockAmount: 20, newSignAmount: 11, actualAmount: 10, remainingAmount: 21, customerCount: 2, roundCount: 3 },
        { category: '合计', focus: '本月', amount: 31, stockAmount: 20, newSignAmount: 11, actualAmount: 10, remainingAmount: 21, customerCount: 2, roundCount: 3 }],
    } };
    if (params.moduleType === 'business_promotion') {
      assert.equal(params.promotionType, '制度升级');
      return { data: { periodAnalysis: ['week', 'month', 'year'].flatMap(period => [
        ...responses['/crm/dashboard/businessPromotionStats'].summary.filter(row => row.promotionType === '制度升级').map(row => ({
          ...row, period, productCount: 2, recordCount: 3, completedCustomerCount: 1, completedDealPrice: 800,
        })),
        ...['制度产品甲', '制度产品乙'].map(productName => ({ period, publicationName: '测试〔2026〕01号',
          followStatus: '客服跟进', productName, productCount: 1, customerCount: 2, dealPrice: 450 })),
        ...['测试〔2026〕01号', '1104年包'].map(publicationName => ({ period, publicationName,
          customerCount: publicationName === '1104年包' ? 1 : 7, productCount: 2, recordCount: 3, dealPrice: publicationName === '1104年包' ? 70000 : 1700,
          completedCustomerCount: 1, completedDealPrice: 800 })),
        { period, publicationCount: 2, productCount: 3, customerCount: 7, recordCount: 6, dealPrice: 71700, completedCustomerCount: 1, completedDealPrice: 800 },
      ]) } };
    }
    if (params.moduleType === 'market_promotion') return { data: {
      periodStats: ['all', 'week', 'month', 'year'].map(period => ({ period, taskCount: 1, managerCount: 1, customerCount: 1, recordCount: 2 })),
      analysisStats: ['all', 'week', 'month', 'year'].flatMap(period => [
        { period, taskName: '独立市场任务', customerCount: 1, recordCount: 2, followUpCount: 3 },
        { period, taskName: '独立市场任务', serviceManager: '调研经理', customerCount: 1, recordCount: 2, followUpCount: 3 },
        { period, taskName: '独立市场任务', serviceManager: '调研经理', customerName: '市场客户', customerCount: 1, recordCount: 2, followUpCount: 3 },
      ]),
    } };
    const data = responses['/crm/dashboard/' + paths[params.moduleType]];
    assert(data, 'Unexpected dashboard module ' + params.moduleType);
    return { data: { ...data, ...(params.moduleType === 'issue' ? { anomalies: { ...responses['/crm/dashboard/anomalyStats'], totalCount: 4 } } : {}) } };
  }
  if (url === '/crm/dashboard/detail' && params.classification === 'true') {
    const original = responses[url];
    const rows = params.moduleType === 'issue' ? [
      { customerName: '共享客户', status: '待审核', amount: 10 },
      { customerName: '共享客户', status: '关闭', amount: -3 },
      { customerName: '另一客户', status: '关闭', amount: 0 },
    ] : original.rows;
    const total = items => ({ customerCount: new Set(items.map(row => row.customerName).filter(Boolean)).size, recordCount: items.length,
      amount: items.reduce((sum, row) => sum + (row.amount || 0), 0), publicationCount: 1, productCount: 1, followUpCount: 3 });
    const classifications = {}, classificationValues = {};
    for (const [field] of DASHBOARD_CLASSIFICATION_DIMENSIONS[params.moduleType]) {
      const values = rows.map(row => String(row[field] ?? ''));
      classificationValues[field] = values;
      classifications[field] = { rows: [...new Set(values)].map(value => ({ value, label: value || '未填写', ...total(rows.filter((_, index) => values[index] === value)) })), total: total(rows), groupBy: field };
    }
    return { data: { ...original, rows, total: rows.length, classifications: classificationFailure ? undefined : classifications, classificationValues } };
  }
  if (url === '/getInfo') return { user: { dept: { deptName: '其他部门' } }, permissions };
  assert(url in responses, 'Unexpected fixture request ' + url);
  return { data: responses[url] };
};
const loadedModule = new Module(fileURLToPath(new URL('report-check.cjs', frontend)));
loadedModule.paths = Module._nodeModulePaths(fileURLToPath(frontend));
loadedModule._compile(outputFiles[0].text, loadedModule.id);
const { loadDepartmentReport, collectReportDetails, filterCompletedDrillRows, getCompletedDetailColumns, getCompletedDetailValue, BOSS_SECTIONS, DASHBOARD_CLASSIFICATION_DIMENSIONS, dashboardClassificationFields } = loadedModule.exports;

const signingColumns = ['新签性质', '客户名称', '产品名称', '合同编号', '维护金额', '签署时间', '客户经理'];
for (const [sheet, expected] of [
  ['xinqian', signingColumns],
  ['kaipiao', ['开票性质', '开票大类', '开票类型', '客户名称', '合同编号', '合同名称', '合同金额', '开票金额', '实开票时间', '开票责任人']],
  ['huikuan', ['回款性质', '回款大类', '回款类型', '客户名称', '合同编号', '合同名称', '合同金额', '回款金额', '实回款时间', '回款责任人']],
]) {
  const rows = [Object.fromEntries(['备注', ...expected.toReversed(), '__sheet'].map(key => [key, key])), { 扩展字段: '值' }];
  const columns = getCompletedDetailColumns(rows, sheet);
  assert.deepEqual(columns.map(column => column.title), [...expected, '备注', '扩展字段']);
  assert.deepEqual(columns.map(column => column.key), [...expected, '备注', '扩展字段']);
}
const legacySigning = { __sheet: 'xinqian_product', 实际客户名称: '客户', 产品名称: '产品', 合同编号: '合同', 合同签署时间: '2026-11-01', 客服专员: '经理', 新签性质: '本周签署', 售卖金额: 100 };
assert.deepEqual(getCompletedDetailColumns([legacySigning], 'xinqian').map(column => [column.key, column.title]), [
  ['新签性质', '新签性质'], ['实际客户名称', '客户名称'], ['产品名称', '产品名称'], ['合同编号', '合同编号'],
  ['合同签署时间', '签署时间'], ['客服专员', '客户经理'], ['售卖金额', '售卖金额'],
]);
assert.equal(getCompletedDetailColumns([{ 回款笔次: '01' }], 'kaipiao')[0].title, '开票笔次');
assert.equal(getCompletedDetailValue({ 客户名称: '', 实际客户名称: '备用客户' }, '客户名称', 'xinqian'), '备用客户');
assert.equal(getCompletedDetailValue({ 客户名称: '原客户', 实际客户名称: '备用客户' }, '实际客户名称', 'xinqian'), '备用客户');
assert.equal(getCompletedDetailValue({ 合同签署时间: '2026-03-01', 签署时间: '2026-02-01' }, '签署时间', 'xinqian'), '2026-03-01');
assert.equal(getCompletedDetailValue({ 客户名称: '', 实际客户名称: '备用客户' }, '客户名称', 'kaipiao'), '');

for (const section of BOSS_SECTIONS) {
  const dateKey = section.sheet === 'kaipiao' ? '实开票时间' : section.sheet === 'huikuan' ? '实回款时间' : '合同签署时间';
  const categoryKey = section.sheet === 'kaipiao' ? '开票大类' : '回款大类';
  const rows = [null, `${year}-01-01`, `${year}-03-01`, `${year}-02-01`].map(date => ({
    __sheet: section.sheets?.[0] || section.sheet, [dateKey]: date, [categoryKey]: '标准维护',
  }));
  assert.deepEqual(filterCompletedDrillRows(section, rows, '标准维护', 'thisYear', '', '').map(row => row[dateKey]),
    [`${year}-03-01`, `${year}-02-01`, `${year}-01-01`, null]);
  assert.equal(rows[0][dateKey], null, 'Sorting must not mutate shared source rows');
}

const { report, drills } = await loadDepartmentReport();
assert.equal(report.department, '客服二部');
assert.equal(report.date, reportDate);
assert.deepEqual(report.sections.map(section => section.title), ['其他', '经营数据', '客服日常', '市场工作']);
assert.equal(report.sections[0].mindMap, true);
const [, business, daily, market] = report.sections;
const [completedGroup, forecastGroup] = business.groups;
const completed = completedGroup.tables[0];
assert.deepEqual(business.groups.map(group => group.title), ['已完成', '预测数']);
assert.equal(completed.columns[1], '本周签署');
assert.equal(completed.columns[6], '同比变化（元）');
assert.equal(completed.columns.length, 7);
for (const table of completedGroup.tables) {
  assert(!table.columns.some(column => column.startsWith('本年同期')));
  assert(table.rows.every(row => row.cells.length === table.columns.length));
  assert(table.rows.every(row => row.cells.every(cell => !cell.analysis)), 'Completed table numbers open details directly');
}
assert.equal(completed.rows[0].cells[1].value, 13000);
assert.equal(completed.rows[0].cells[6].value, 12800);
assert.equal(completed.rows[0].cells[6].tone, 'increase');
const click = cell => drills.get(cell.drill).load();
const paramsOf = ({ params }) => { const { classification, ...rest } = params; return rest; };
const completedDetail = await click(completed.rows[0].cells[1]);
assert.deepEqual(paramsOf(calls.at(-1)), { moduleType: 'contract', metricKey: 'contract_completed', includeTotal: true, category: '标准维护', period: 'thisWeek', completedAnalysis: 'true' });
assert.equal(calls.at(-1).params.classification, undefined, 'Completed details do not request an intermediate classification');
assert.deepEqual(completedDetail.columns, ['预测维护金额', '维护开始时间', '维护结束时间', '跟进进展']);
assert(!('queriedAt' in completedDetail));
assert.equal(completed.rows[0].cells[2].value, 0, 'Use completed analysis rows, never homepage aggregate');
assert.equal(completed.rows.at(-1).cells[1].value, 13003, 'Include all four signing sheets');
for (const table of completedGroup.tables.slice(1)) {
  assert.equal(table.columns.length, completed.columns.length);
  assert.deepEqual(table.rows.map(row => row.cells[0].value), ['标准维护', '制度升级', '非专职商务', '项目尾款', '旧类别', '总计(元)']);
  assert.equal(table.rows[2].cells[4].value, 24, 'Combine file exchange and business payment as analysis does');
  assert.equal(table.rows.at(-1).cells[4].value, 24, 'Keep negative adjustments and old nonblank categories');
  assert.equal(table.rows.at(-1).cells[5].value, '缺同期数据');
}
assert(calls.some(({ url }) => url === '/crm/completed/sheetData'), 'Report must reuse completed analysis source');
assert.equal(calls.filter(({ url }) => url === '/crm/dashboard/contractOverview').length, 1, 'Reuse one overview response for completed and forecasts');
assert.equal(calls.filter(({ url, params }) => url === '/crm/dashboard/overview' && params.moduleType === 'issue').length, 1, 'Reuse one response for metrics and anomalies');

const [monthly, contract, invoice, payment] = forecastGroup.tables;
assert.deepEqual(forecastGroup.tableTabs, ['月度预测比对', '246新签预测', '开票预测', '回款预测']);
assert.equal(monthly.heading, '月度预测比对');
assert.deepEqual(monthly.columns.slice(1, 4), ['2026年11月预测', '2026年11月预测已完成数据', '2026年11月预测未完成数据']);
assert.deepEqual(monthly.columnKeys.slice(1, 4), ['monthForecast', 'monthForecastDone', 'monthForecastPending']);
assert.deepEqual(monthly.rows[0].cells.slice(1, 4).map(cell => cell.value), [900, 600, 300]);
assert.deepEqual(monthly.rows.at(-1).cells.slice(1, 4).map(cell => cell.value), [900, 600, 300]);
assert.equal(monthly.columns[5], '11月差值');
for (const [index, metricKey] of [[2, 'monthForecastDone'], [3, 'monthForecastPending']]) {
  for (const row of [monthly.rows[0], monthly.rows.at(-1)]) {
    await click(row.cells[index]);
    assert.deepEqual(calls.at(-1).params, { month, category: row.summary ? undefined : '标准维护', metricKey });
  }
}
assert.equal(monthly.rows.at(-1).cells.at(-1).value, 850);
const monthlyDetail = await click(monthly.rows.at(-1).cells.at(-1));
assert(!monthlyDetail.columns.includes('来源'));
assert(!monthlyDetail.columns.includes('计入当前值'));
assert(!monthlyDetail.columns.includes('预计/实际签署金额'));
assert.equal(monthlyDetail.rows[0].at(-1), 850);
assert.equal(monthlyDetail.rows[1].at(-1), null);
assert.deepEqual(calls.at(-1), { url: '/crm/forecast/analysis/diff/detail', params: { month, category: undefined, metricKey: 'diff' } });
for (const index of [1, 2, 3, 4, 6, 7]) {
  const detail = await click(monthly.rows[0].cells[index]);
  assert.equal(detail.columns.includes('预测维护金额'), [1, 2, 3, 6].includes(index));
  assert.equal(detail.columns.at(-1), '实际签署金额');
  assert(!detail.columns.includes('计入当前值'));
  if ([1, 2, 3, 6].includes(index)) assert.equal(detail.rows[1].at(-2), 300);
}
assert.equal(contract.rows[0].cells[3].value, 3);
assert.deepEqual(contract.views[2].rows.map(row => row.cells[0].value), ['总计'], 'Keep empty period total exactly as homepage');
assert.deepEqual(contract.views[1].rows.map(row => row.cells[0].value), ['商务', '总计'], 'Keep zero amount with real business records');
assert.deepEqual(contract.views.map(view => view.label), ['新签维护 2、4、6 预测', '本月预测', '下周预测']);
const contractDetail = await click(contract.rows[0].cells[1]);
assert.deepEqual(contractDetail.rows[0].slice(1, 3), ['2026-11-01', '2027-01-01']);
for (const [table, module] of [[invoice, 'invoice'], [payment, 'payment']]) {
  assert.equal(table.rows[0].cells[1].value, 11);
  await click(table.rows[0].children[0].cells[3]);
  assert.deepEqual(paramsOf(calls.at(-1)), { moduleType: module, metricKey: module + '_forecast', includeTotal: true, focus: '2周', needChange: '无需变更' });
}
for (const [item, module] of [[invoice, 'invoice'], [payment, 'payment']]) {
  assert.deepEqual(item.views.map(view => view.label), ['维护关注档位预测', '本月预测', '下周预测']);
  assert.deepEqual(item.views[1].columns, module === 'invoice'
    ? ['预测分类', '存量预测开票金额', '新签预测开票金额', '预计开票总额', '实际开票金额', '剩余开票金额', '客户数', '开票笔次']
    : ['预测分类', '预计回款金额', '实际回款金额', '剩余回款金额', '客户数', '回款笔次']);
  assert.equal(item.views[2].note, '按预计时间统计；下周为最近周五至下周四（2026-12-11 ~ 2026-12-17）；总计仅包含当前期间。');
  assert.equal(item.views[1].note, module === 'invoice' ? '取预测填报当月数据：存量取应付金额，新签取预计开票金额，按四类款项合并汇总，金额单位为元。实际开票金额＝预测存量开票中已完成的应付金额＋与预测新签合同编号一致的已完成填报开票应付金额（按开票类型分类，空缺或无法识别时沿用开票大类；同一开票记录不因多条产品预测重复计入）；剩余开票金额＝预计开票总额－实际开票金额。'
    : '取预测填报当月预测存量回款的应付金额，按款项类型分类，金额单位为元。实际金额取完成情况为“已完成”的上述预测金额，剩余金额取其余全部状态（含空白）的上述预测金额；预计金额＝实际金额＋剩余金额。');
  assert.equal(item.views[0].note, undefined);
  assert.deepEqual(item.views[2].rows.map(row => row.cells[0].value), ['商务款', '总计']);
  assert.equal(item.views[2].rows.at(-1).cells[1].value, 23, 'Each period uses its own total, never union totals');
  assert.equal(item.views[1].rows.at(-1).cells[module === 'invoice' ? 3 : 1].value, 31);
  const actualIndex = module === 'invoice' ? 4 : 2;
  assert.equal(item.views[1].rows.at(-1).cells[actualIndex].value,10);
  assert.equal(item.views[1].rows.at(-1).cells[actualIndex+1].value,21);
  for (const row of [item.views[1].rows[0],item.views[1].rows.at(-1)]) {
    for (const [index,group] of [[actualIndex,'done'],[actualIndex+1,'remaining']]) {
      await click(row.cells[index]); assert.equal(paramsOf(calls.at(-1)).completionGroup,group);
      assert.equal(paramsOf(calls.at(-1)).category,row.summary ? undefined : '项目尾款');
    }
  }
  if (module === 'invoice') {
    assert.deepEqual(item.views[1].rows.at(-1).cells.slice(1,3).map(cell => cell.value), [20,11]);
    await click(item.views[1].rows[0].cells[1]); assert.equal(paramsOf(calls.at(-1)).forecastSource,'stock');
    await click(item.views[1].rows[0].cells[2]); assert.equal(paramsOf(calls.at(-1)).forecastSource,'newSign');
    const remaining = await click(item.views[1].rows[0].cells[5]);
    assert.deepEqual(remaining.rows, [['ABC', 21]]);
    assert.deepEqual(remaining.balanceDetails[0].rows, [['ABC', 31], ['ABC', -10]], 'offline report retains balance sources without fetching live data');
    assert.equal(remaining.balanceDetails[0].columns[1], '计入剩余开票金额（元）');
  }
  await click(item.views[2].rows[0].cells[1]);
  assert.deepEqual(paramsOf(calls.at(-1)), { moduleType: module, metricKey: `${module}_period_forecast`, includeTotal: true, period: 'nextWeek', category: '商务款' });
  await click(item.views[1].rows[0].cells[1]);
  assert.equal(paramsOf(calls.at(-1)).period, 'month');
  await click(item.views[2].rows.at(-1).cells[1]);
  assert.equal(paramsOf(calls.at(-1)).category, undefined);
}

assert.deepEqual(daily.groups.map(group => group.title), ['问题', '结项转售后', '摸家底']);
const [issue, anomalies] = daily.groups[0].tables;
const [handover] = daily.groups[1].tables;
const [mojiadi] = daily.groups[2].tables;
assert.deepEqual(issue.metrics.map(metric => metric.label), ['问题总数', '本周新增问题数', '历史问题数', '本周关闭', '进行中问题数量', '异常问题数量', '已标星问题数量']);
assert.equal(issue.metrics[0].value, 42);
assert.equal(issue.rows, undefined, 'Metrics remain separate from status tables');
assert.deepEqual(daily.groups[0].tables.map(table => table.id), ['issue/status', 'issue/anomaly', 'issue/summary', 'issue/managers']);
for (const table of daily.groups[0].tables.slice(2)) assert.deepEqual(table.views.map(view => view.label), ['全部', '本周新增问题', '历史问题', '其他留存性质']);
const issueSummary = daily.groups[0].tables[2];
assert.deepEqual(issueSummary.views[0].rows.map(row => row.cells[0].value), ['已解决', '挂起', '总计']);
assert.equal(issueSummary.views[0].rows.at(-1).cells[1].value, 11);
await click(issueSummary.views[0].rows[0].cells[1]);
assert.equal(paramsOf(calls.at(-1)).status, '已解决', 'Preserve old statuses exactly as dashboard');
await click(issueSummary.views[1].rows.at(-1).cells[1]);
assert.equal(paramsOf(calls.at(-1)).cohort, '本周新增问题');
const managerTable = daily.groups[0].tables[3];
assert.deepEqual(managerTable.columns, ['客户经理', '问题来源', '问题数量', '待分配', '待解决', '待审核', '待验证', '审核打回到分配人', '验证打回到分配人', '关闭', '存量旧状态/未填写']);
assert.equal(managerTable.views[0].rows[0].cells[2].value, 5);
assert.equal(managerTable.views[2].rows.length, 1);
assert.deepEqual(managerTable.views[2].rows[0].cells.map(cell => cell.value), ['总计', '历史问题', ...Array(9).fill(0)]);
await click(managerTable.views[0].rows[0].cells.at(-1));
assert.deepEqual(paramsOf(calls.at(-1)), { moduleType: 'issue', metricKey: 'issue_total', includeTotal: true, manager: '客服甲', cohort: '本周新增问题', showCounts: 1, legacyStatus: 'true' });
assert.equal(anomalies.rows.at(-1).cells[1].value, 4);
assert.deepEqual(handover.metrics.map(metric => metric.value), [2, 0, 10]);
assert.deepEqual(handover.views.map(view => view.label), ['本周', '本月', '本年']);
assert.deepEqual(handover.columns, ['流程状态', '项目数', '异常数']);
await click(handover.views[0].rows[0].cells[2]);
assert.equal(paramsOf(calls.at(-1)).metricKey, 'handover_anomaly');
assert.equal(paramsOf(calls.at(-1)).status, '待处理');
for (const view of managerTable.views) {
  const total = view.rows.at(-1);
  assert.equal(total.summary, true);
  assert.equal(total.cells[0].value, '总计');
  for (let index = 2; index < total.cells.length; index++) {
    assert.equal(total.cells[index].value, view.rows.slice(0, -1).reduce((sum, row) => sum + row.cells[index].value, 0));
    await click(total.cells[index]);
    const params = paramsOf(calls.at(-1));
    assert.equal(params.manager, undefined, 'Total drill must not filter by the synthetic manager label');
    assert.equal(params.cohort, view.label === '全部' ? undefined : view.label);
    if (index > 2) assert.equal(params[index === total.cells.length - 1 ? 'legacyStatus' : 'status'], index === total.cells.length - 1 ? 'true' : managerTable.columns[index]);
  }
}
for (const [index, view] of handover.views.entries()) {
  const total = view.rows.at(-1);
  assert.equal(total.summary, true);
  assert.equal(total.cells[0].value, '总计');
  assert.deepEqual(total.cells.slice(1).map(cell => cell.value), [[2, 1], [0, 0], [10, 0]][index]);
  for (const [position, cell] of total.cells.slice(1).entries()) {
    await click(cell);
    const params = paramsOf(calls.at(-1));
    assert.equal(params.period, ['week', 'month', 'year'][index]);
    assert.equal(params.status, undefined, 'Total drill includes every flow status in the selected period');
    assert.equal(params.metricKey, position ? 'handover_anomaly' : 'handover_total');
  }
}
await click(handover.views[0].actions[0]);
assert.equal(paramsOf(calls.at(-1)).historicalOverdue, 'true');
assert.deepEqual(mojiadi.metrics.map(metric => metric.label), ['本周修改', '本月修改', '本年修改']);
assert.deepEqual(mojiadi.metrics.map(metric => metric.value), [8, 12, 19]);
assert.equal(mojiadi.metrics[0].note, '本周修改-新增 5 条\n本周修改-修改 2 条\n本周修改-删除 1 条');
await click(mojiadi.metrics[0]);
assert.equal(paramsOf(calls.at(-1)).metricKey, 'mojiadi_period');
assert.equal(paramsOf(calls.at(-1)).period, 'week');
assert.equal(paramsOf(calls.at(-1)).maintainType, undefined);
assert.deepEqual(mojiadi.views.map(view => view.label), ['本周', '本月', '本年']);
assert.deepEqual(mojiadi.views.map(view => view.rows.at(-1).cells[2].value), [8, 12, 19]);
assert(!mojiadi.views.some(view => ['新增数据', '修改/删除'].includes(view.label)));
await click(mojiadi.views[0].rows[1].cells[2]);
assert.equal(paramsOf(calls.at(-1)).metricKey, 'mojiadi_adjustments');
assert(!calls.some(call => call.url === '/crm/dashboard/patchStats'), 'Removed patches must not be fetched');
assert(![...drills.keys()].some(key => key.startsWith('patch/')));
const [[leads], publications, marketPublications] = market.groups.map(group => group.tables);
assert.deepEqual(market.groups.map(group => group.title), ['全量线索', '制度升级', '市场调研推广']);
assert.equal(market.groups[0].tables.length, 1);
assert.deepEqual(leads.metrics.map(metric => metric.value), [6, 2, 3, 4]);
assert.deepEqual(leads.views.map(view => view.label), ['按跟进状态统计', '当前累计五桩', '按线索条件统计']);
assert.deepEqual(leads.columns, ['状态分类', '产出（万元）', '数量']);
assert.equal(leads.rows[0].cells[1].value, 12);
assert.equal(leads.rows.at(-1).cells[2].value, 6);
await click(leads.rows[0].cells[2]);
assert.equal(paramsOf(calls.at(-1)).statusCategory, '意向沟通');
assert.deepEqual(publications.map(item => item.title), ['制度升级期间统计'], 'Publication names share one table instead of separate cards');
const [stats] = publications;
const [publication, annualPackage] = stats.views[0].rows;
assert.deepEqual(stats.columns, ['发文名称 / 跟进状态', '客户数', '产品数', '成交价（元）', '已完成客户数', '已完成成交价（元）']);
assert.equal(stats.columnKeys[0], 'publicationFollowStatus', 'The two-level label does not reuse an old narrow saved column');
assert.equal(stats.collapsible, undefined, 'Publication table is visible immediately');
assert.deepEqual(stats.views.map(view => view.label), ['本周', '本月', '本年']);
assert.deepEqual(publication.cells.slice(0, 4).map(cell => cell.value), ['测试〔2026〕01号', 7, 2, 1700]);
assert.equal(annualPackage.cells[3].value, 70000);
for (const view of stats.views) {
  assert.equal(view.rows.at(-1).cells[0].value, '总计');
  assert(view.rows.filter(row => !row.summary).every(row => row.cells[0].value !== '总计'), 'Publication names remain business data');
}
for (const section of report.sections) for (const group of section.groups) for (const table of group.tables) {
  const check = rows => { for (const row of rows || []) {
    if (row.summary) assert.doesNotMatch(String(row.cells[0].value), /^(汇总|小计|合计)(?:$|[（(])/);
    check(row.children);
  } };
  check(table.rows); for (const view of table.views || []) check(view.rows);
}
assert(stats.views.every(view => view.rows.filter(row => !row.summary).every(row => row.expanded === false)), 'Publication follow-up rows start collapsed in every period');
for (const view of stats.views) {
  for (const row of view.rows.filter(row => !row.summary)) {
    assert(row.children.length > 0, 'Keep follow-up status rows');
    assert(row.children.every(child => !child.children?.length), 'Never include a third product level in reports');
  }
}
await click(publication.children.find(row => row.cells[0].value === '客服跟进中').cells[3]);
assert.deepEqual(paramsOf(calls.at(-1)), {
  moduleType: 'business_promotion', metricKey: 'business_promotion_period', includeTotal: true,
  promotionType: '制度升级', period: 'week', publicationName: '测试〔2026〕01号', followStatus: '客服跟进',
});
assert.equal(stats.metrics.length, 3);
assert.equal(stats.id, 'promotion-period/制度升级');
assert.equal(stats.views[0].rows.at(-1).cells[1].value, 7, 'Use backend distinct total, not publication sum');
await click(stats.views[1].rows.at(-1).cells[4]);
assert.equal(paramsOf(calls.at(-1)).completed, 'true');
assert.equal(paramsOf(calls.at(-1)).period, 'month');
const marketTable = marketPublications[0];
assert.equal(marketTable.id, 'market/analysis');
assert.deepEqual(marketTable.views.map(view => view.label), ['全部', '本周', '本月', '本年']);
assert.equal(marketTable.views[0].rows[0].cells[0].value, '独立市场任务');
assert.equal(marketTable.metrics[0].value, 1);
await click(marketTable.views[1].rows[0].children[0].children[0].cells[3]);
assert.deepEqual(paramsOf(calls.at(-1)), { moduleType: 'market_promotion', metricKey: 'market_promotion_followup', includeTotal: true,
  period: 'week', taskName: '独立市场任务', serviceManager: '调研经理', customerName: '市场客户' });

const template = readFileSync(new URL('src/pages/AiAgent/departmentReport.html', frontend), 'utf8');
assert.match(template, /th, td \{[^}]*text-align: center;[^}]*vertical-align: middle;/);
assert.match(template, /td\.number, th\.number \{ text-align: center;/);
assert.match(template, /style\.paddingInline =/);
assert(!template.includes('style.paddingLeft ='), 'Nested row padding must preserve centered labels');
const details = Object.fromEntries(await Promise.all([...drills].map(async ([id, drill]) => [id, await drill.load()])));
const html = buildReportHtml(template, report, details);
const legacy = html.replace('width: 80%', 'width: 100%').replace('</style>', '@media (max-width: 760px) { dialog { width: 100vw; } }</style>');
const adapted = applyReportDrilldownWidth(legacy);
assert(adapted.includes('#drawer { width: 80%; top: 0; left: auto; right: 0; }'), 'Historical previews/downloads use a right-aligned 80% drawer, including mobile');
assert.match(adapted, /th, td, th\.number, td\.number, \.publication-label \.drill \{ text-align: center; vertical-align: middle; \}/);
assert.match(adapted, /\.drill \{ text-decoration: none; \}/, 'Historical previews/downloads also remove drill underlines');
assert.equal(adapted.split('</style>')[1], legacy.split('</style>')[1], 'Historical data, markup and scripts remain unchanged');
assert.equal(applyReportDrilldownWidth(''), '', 'Empty history remains empty');
// The drawer must constrain every flex ancestor, leaving scrolling to the table
// and preserving the pager even when the table contains a full 50/100-row page.
const reportCss = requireFrontend('postcss');
for (const source of [template, adapted]) {
  const css = reportCss.parse(/<style>([\s\S]*?)<\/style>/i.exec(source)[1]);
  const declaration = (selector, property) => {
    let value;
    css.walkRules(rule => {
      if (rule.selector.split(',').map(item => item.trim()).includes(selector))
        rule.walkDecls(property, decl => { value = decl.value; });
    });
    return value;
  };
  assert.equal(declaration(source === template ? '.drawer' : '#drawer .drawer', 'height'), '100dvh');
  for (const selector of ['#detail', '#detail .table-shell', '#detail .scroll']) {
    assert.equal(declaration(selector, 'flex'), '1 1 0px');
    assert.equal(declaration(selector, 'min-height'), '0');
    assert.equal(declaration(selector, 'overflow'), selector.endsWith('.scroll') ? 'auto' : 'hidden');
  }
  assert.equal(declaration('#detail > .pager', 'flex-shrink'), '0');
  assert.equal(declaration('#detail .table-top-scroll', 'flex-shrink'), '0');
}

const reportPage = readFileSync(new URL('../frontend/src/pages/AiAgent/DepartmentReport.tsx', import.meta.url), 'utf8');
// Execute the page hooks and toolbar callbacks without a browser or live APIs.
const React = requireFrontend('react');
let pageHooks = [], pageCursor = 0, pageEffects = [], pageTree, failGeneration = false;
let pageToken = 'report-session-1', pagePermissions = ['*:*:*'], pageDepartments = [200, 201];
let holdGeneration = false, releaseGeneration;
const pageStorage = new Map();
const pageCalls = { generate: [], summary: 0, details: 0, history: 0, content: 0 };
const pageReact = { ...React,
  useState(initial) {
    const index = pageCursor++;
    pageHooks[index] ??= { value: initial };
    return [pageHooks[index].value, next => { pageHooks[index].value = typeof next === 'function' ? next(pageHooks[index].value) : next; }];
  },
  useRef(initial) { return pageHooks[pageCursor++] ??= { current: initial }; },
  useMemo: calculate => calculate(),
  useEffect(effect, deps) {
    const index = pageCursor++, previous = pageHooks[index];
    if (!previous || deps.some((value, i) => !Object.is(value, previous.deps[i]))) {
      pageHooks[index] = { deps, cleanup: previous?.cleanup };
      pageEffects.push(() => { previous?.cleanup?.(); pageHooks[index].cleanup = effect(); });
    }
  },
};
const pageModule = { exports: {} };
const pageCode = requireFrontend('esbuild').transformSync(reportPage, { loader: 'tsx', format: 'cjs', jsx: 'automatic' }).code;
new Function('require', 'module', 'exports', 'localStorage', 'window', pageCode)(name => {
  if (name === 'react') return pageReact;
  if (name === 'react/jsx-runtime') return requireFrontend(name);
  if (name === '@douyinfe/semi-ui') return Object.fromEntries(['Button', 'Input', 'Modal', 'Select', 'Spin'].map(key => [key, key]));
  if (name === '@douyinfe/semi-icons') return { IconDownload: 'icon', IconRefresh: 'icon' };
  if (name.endsWith('/auth')) return { getInfo: async () => ({ permissions: pagePermissions }) };
  if (name.endsWith('/departmentReport')) return {
    reportDepartments: async () => ({ data: pageDepartments.map(id => ({ id, name: `部门${id}`, canArchive: true })) }),
    startReport: async deptId => {
      pageCalls.generate.push(deptId);
      if (holdGeneration) await new Promise(resolve => { releaseGeneration = resolve; });
      if (failGeneration) throw Error('生成失败');
      return { data: { id: `manual-${pageCalls.generate.length}`, deptId, date: '2026-12-14', generatedAt: `2026-12-14T02:03:${String(pageCalls.generate.length).padStart(2, '0')}Z` } };
    },
    reportReader: () => () => {},
    reportHistory: async () => { pageCalls.history++; return { data: [{ archiveDate: '2026-12-14' }] }; },
    reportContent: async () => { pageCalls.content++; return { data: { html: '<p>历史材料</p>' } }; },
  };
  if (name === './departmentReportData') return {
    loadDepartmentReport: async generation => { pageCalls.summary++; return { report: { generatedAt: generation.generatedAt }, drills: new Map() }; },
    collectReportDetails: async () => { pageCalls.details++; return {}; }, reportError: error => error.message,
  };
  if (name === './departmentReportHtml') return { buildReportHtml: (_, report) => JSON.stringify(report), applyReportDrilldownWidth: value => value };
  return { __esModule: true, default: '' };
}, pageModule, pageModule.exports, { getItem: key => key === 'token' ? pageToken : pageStorage.get(key) ?? null, setItem: (key, value) => pageStorage.set(key, value) }, { addEventListener() {}, removeEventListener() {} });
const pageNodes = node => !node || typeof node !== 'object' ? [] : Array.isArray(node) ? node.flatMap(pageNodes) : [node, ...pageNodes(node.props?.children)];
const pageButton = text => pageNodes(pageTree).find(node => node.type === 'Button' && node.props.children === text);
const pageSelect = label => pageNodes(pageTree).find(node => node.props?.['aria-label'] === label);
const pagePreview = () => pageNodes(pageTree).find(node => node.type === 'iframe')?.props.srcDoc;
const pageTime = () => pageNodes(pageTree).find(node => node.type === 'time')?.props.children;
async function reenterPage() {
  pageHooks.forEach(hook => hook?.cleanup?.()); pageHooks = [];
  await settlePage();
}
async function settlePage() {
  for (let i = 0; i < 12; i++) {
    pageCursor = 0; pageEffects = [];
    pageTree = pageModule.exports.default();
    pageEffects.forEach(effect => effect());
    await new Promise(resolve => setImmediate(resolve));
  }
}
await settlePage();
assert.deepEqual(pageCalls.generate, [], 'Entering the page must not generate a report');
assert.equal(pageCalls.summary + pageCalls.details, 0, 'Idle entry must not read report business data');
assert(pageNodes(pageTree).some(node => node.props?.children === '点击生成，开始生成'));
assert(pageButton('留档当天材料').props.disabled && pageButton('下载 HTML').props.disabled);
pageButton('生成').props.onClick();
await settlePage();
assert.deepEqual(pageCalls.generate, [200]);
assert.equal(pageCalls.summary, 1); assert.equal(pageCalls.details, 1);
assert(!pageButton('留档当天材料').props.disabled && !pageButton('下载 HTML').props.disabled);
assert.equal(pageTime(), '2026-12-14 10:03:01', 'Show server generation time to the second in Shanghai time');
assert(pageNodes(pageTree).some(node => node.props?.children?.includes?.('（数据为此刻系统日期）')));
pageNodes(pageTree).find(node => node.props?.['aria-label'] === '汇报目标文字').props.onChange('保留本次汇报目标'); await settlePage();
const firstPreview = pagePreview();
await reenterPage();
assert.equal(pagePreview(), firstPreview, 'Navigating away and back restores the report and edits');
assert.equal(pageTime(), '2026-12-14 10:03:01', 'Restoring a report does not reset its generation time');
assert.equal(pageCalls.summary, 1); assert.equal(pageCalls.details, 1);
assert.deepEqual(pageCalls.generate, [200], 'Returning to the report never regenerates automatically');
pageButton('重新生成').props.onClick(); await settlePage();
assert.deepEqual(pageCalls.generate, [200, 200]);
assert.equal(pageTime(), '2026-12-14 10:03:02');
assert.notEqual(pagePreview(), firstPreview, 'Regeneration replaces data and timestamp together');
pageSelect('汇报业务部门').props.onChange(201); await settlePage();
assert.equal(pageCalls.generate.length, 2, 'Changing departments returns to manual generation');
assert(pageButton('生成')); assert(pageButton('下载 HTML').props.disabled);
failGeneration = true;
pageButton('生成').props.onClick(); await settlePage();
assert(pageNodes(pageTree).some(node => node.props?.role === 'alert' && node.props.children === '生成失败'));
assert(!pageButton('生成').props.disabled, 'Generation failure can be retried');
failGeneration = false;
pageButton('生成').props.onClick(); await settlePage();
assert.deepEqual(pageCalls.generate, [200, 200, 201, 201]);
pageSelect('汇报数据模式').props.onChange('history'); await settlePage();
assert.equal(pageCalls.history, 1); assert.equal(pageCalls.content, 1);
pageSelect('汇报数据模式').props.onChange('today'); await settlePage();
assert.equal(pageCalls.generate.length, 4, 'Returning from history reuses the last successful report');
assert(pageButton('重新生成')); assert(!pageButton('下载 HTML').props.disabled);
const latestPreview = pagePreview(), latestTime = pageTime();
await reenterPage();
assert.equal(pageSelect('汇报业务部门').props.value, 201, 'Restore the department of the retained report');
assert.equal(pageCalls.generate.length, 4);
assert.equal(pagePreview(), latestPreview); assert.equal(pageTime(), latestTime);
holdGeneration = true;
pageButton('重新生成').props.onClick(); await settlePage();
assert.equal(pagePreview(), latestPreview, 'Keep the successful HTML visible while regenerating');
assert.equal(pageTime(), latestTime);
failGeneration = true; holdGeneration = false; releaseGeneration(); await settlePage();
assert.equal(pagePreview(), latestPreview, 'A failed regeneration preserves the old HTML');
assert.equal(pageTime(), latestTime, 'A failed regeneration preserves the old timestamp');
failGeneration = false;
await reenterPage();
assert.equal(pagePreview(), latestPreview, 'Failed attempts do not overwrite the retained report');
pageToken = 'report-session-2'; await reenterPage();
assert.equal(pagePreview(), undefined, 'A different login session cannot restore the previous session report');
assert.equal(pageTime(), undefined); assert(pageButton('生成'));
pageButton('生成').props.onClick(); await settlePage();
pageDepartments = [201]; await reenterPage();
assert.equal(pagePreview(), undefined, 'Removed department access invalidates the retained report');
pageButton('生成').props.onClick(); await settlePage();
pagePermissions = ['system:departmentReport:view']; await reenterPage();
assert.equal(pagePreview(), undefined, 'Changed permissions invalidate the retained report');
pageHooks.forEach(hook => hook?.cleanup?.());
console.log('PASS: manual generation, timestamp, route restoration, edits, regeneration/failure retention and session/department/permission isolation');
assert.match(reportPage, /mode === 'history' \? applyReportDrilldownWidth\(historicalHtml\)/);
assert.match(reportPage, /applyReportDrilldownWidth\(await \(await downloadReportArchive\(deptId, date\)\)\.text\(\)\)/);
const data = /id="report-data">(.*?)<\/script>/s.exec(html)?.[1];
assert.deepEqual(JSON.parse(data), JSON.parse(JSON.stringify({ report, details })));
assert(!html.includes(hostileText));
assert(!html.includes('<!-- REPORT_DATA -->'));
assert.match(html, /<time id="report-date"><\/time>/);
assert.equal((html.match(/统计生成日期：/g) || []).length, 1, 'Only the report header shows the generation date');
assert.match(html, /reportDate\.textContent = `统计生成日期：\$\{report\.date\}`/);
assert.match(html, / · 生成时间：/);
assert.doesNotMatch(html, /数据来源|数据更新时间|首页实时业务数据|明细查询|上传人示例|2026-11-16 11:10:17/);
assert.match(html, /default-src 'none'/);
assert.match(html, /--blue: #1f4eec/);
assert.match(html, /td.increase \{ color: #237804; \}/);
assert.match(html, /td.decrease \{ color: #a8071a; \}/);
assert.match(template, /\.drill \{ border: 0; padding: 0 2px; background: transparent; color: var\(--blue\); font-weight: 650; text-decoration: none; \}/, 'Only remove drill underlines while retaining the same color, weight and spacing');
assert.match(html, /.metric.warning { border-top-color: #d46b08; color: #9d4e06/);
assert.match(html, /.metric.danger { border-top-color: #cf1322; color: #a8071a/);
assert.match(html, /'#0b7264', '#895319'/);
assert.doesNotThrow(() => new Function(/<script>(.*?)<\/script>/s.exec(html)[1]));
// Run the actual section renderer against a minimal DOM stand-in; no browser preview.
function element(tag, text, className = '') {
  const item = {
    tag, text, className, children: [], attributes: {}, dataset: {}, events: {}, hidden: false,
    style: { setProperty() {} },
    classList: { toggle(name, enabled) { const names = new Set(item.className.split(' ').filter(Boolean)); if (enabled) names.add(name); else names.delete(name); item.className = [...names].join(' '); },
      add(name) { this.toggle(name, true); } },
    get firstChild() { return this.children[0]; }, get lastChild() { return this.children.at(-1); },
    get textContent() { return (this.text ?? '') + this.children.map(child => child.textContent ?? '').join(''); },
    set textContent(value) { this.text = String(value); this.children = []; },
    append(...items) { for (const child of items) { child?.remove?.(); if (child && typeof child === 'object') child.parent = this; this.children.push(child); } },
    prepend(...items) { for (const child of items.toReversed()) { child?.remove?.(); child.parent = this; this.children.unshift(child); } },
    remove() { if (this.parent) { this.parent.children.splice(this.parent.children.indexOf(this), 1); this.parent = undefined; } },
    replaceChildren(...items) { this.children.forEach(child => { child.parent = undefined; }); this.children = []; this.append(...items); },
    setAttribute(key, value) { this.attributes[key] = String(value); }, removeAttribute(key) { delete this.attributes[key]; },
    addEventListener(name, fn) { this.events[name] = fn; },
    focus() { this.focused = true; },
    showPopover() { this.popoverOpen = true; },
    offsetWidth: 220, offsetHeight: 40,
    matches(selector) { return selector.startsWith('.') ? this.className.split(' ').includes(selector.slice(1)) : selector === '[data-analysis-drill]' ? Boolean(this.dataset.analysisDrill) : selector === this.tag; },
    querySelectorAll(selector) { return this.children.flatMap(child => [ ...(child.matches?.(selector) ? [child] : []), ...(child.querySelectorAll?.(selector) || []) ]); },
    querySelector(selector) { return this.querySelectorAll(selector)[0] || null; },
    closest(selector) { return this.matches(selector) ? this : this.parent?.closest(selector); },
  };
  return item;
}
const fakeButton = (label, action, className) => { const control = element('button', label, className); control.click = () => action({ currentTarget: control }); return control; };
const hintSource = template.slice(template.indexOf('  function labelHint('), template.indexOf('  const centeredColumn'));
const hintDocument = { events: {}, addEventListener(name, fn) { this.events[name] = fn; }, removeEventListener(name) { delete this.events[name]; } };
const hintWindow = { events: {}, addEventListener(name, fn) { this.events[name] = fn; }, removeEventListener(name) { delete this.events[name]; } };
const labelHint = new Function('node', 'document', 'window', 'innerWidth', 'innerHeight', `${hintSource}; return labelHint;`)(element, hintDocument, hintWindow, 800, 600);
for (const [original, visible, title] of [
  ['双周（2026.11.27-2026.12.10）', '双周', '2026.11.27-2026.12.10'],
  ['本月（12.1-12.31）', '本月', '12.1-12.31'],
  ['本年 (2026年)', '本年', '2026年'],
  ['2025年同期（2025.1.1-12.11）', '2025年同期', '2025.1.1-12.11'],
  ['同比变化（元）', '同比变化', '元'],
  ['差值（本月预测-上年同月完成）', '差值', '本月预测-上年同月完成'],
  ['金额（元）(含税)', '金额', '元；含税'],
  ['类别', '类别', undefined],
]) {
  const label = labelHint(element('th', original), original);
  assert.equal(label.textContent, visible); assert.equal(label.dataset.labelHint, title);
  assert.equal(label.title, undefined, 'Do not rely on browser-native title tooltips');
  assert.equal(label.className, '', 'Hover hints add no visible marker or underline class');
  if (title) {
    assert.equal(label.attributes['aria-label'], original, 'Assistive technology retains the full label');
    label.getBoundingClientRect = () => ({ left: 300, top: 100, bottom: 130, width: 144 });
    label.events.mouseenter();
    const hint = label.querySelector('.label-hint');
    assert.equal(hint.textContent, title); assert.equal(hint.popoverOpen, true);
    assert.equal(hint.popover, 'auto', 'Use the top layer to avoid clipping by scroll containers');
    assert.equal(hint.attributes.role, 'tooltip');
    assert.equal(hint.style.top, '136px'); assert.equal(hint.style.left, '262px');
    label.events.mouseleave(); assert.equal(label.querySelector('.label-hint'), null);
    assert.equal(label.textContent, visible);
    label.events.focusin(); assert(label.querySelector('.label-hint'));
    label.events.keydown({ key: 'Escape' }); assert.equal(label.querySelector('.label-hint'), null);
    label.events.focusin(); label.events.focusout(); assert.equal(label.querySelector('.label-hint'), null);
    label.getBoundingClientRect = () => ({ left: 760, top: 550, bottom: 580, width: 40 });
    label.events.mouseenter();
    assert.equal(label.querySelector('.label-hint').style.left, '572px');
    assert.equal(label.querySelector('.label-hint').style.top, '504px', 'Place hints above labels near the bottom edge');
    hintDocument.events.scroll(); assert.equal(label.querySelector('.label-hint'), null);
    label.events.mouseenter(); hintWindow.events.resize(); assert.equal(label.querySelector('.label-hint'), null);
    assert.deepEqual(hintDocument.events, {}); assert.deepEqual(hintWindow.events, {});
  }
}
assert.match(template, /const th = labelHint\(node\('th', label/);
const fakeTable = (columns, render, numeric, key) => {
  const shell = element('div', undefined, 'table-shell'); shell.fitColumns = () => {};
  const grid = element('table'); grid.tHead = { rows: [{ cells: columns.map(label => element('th', label)) }] };
  const body = element('tbody');
  body.insertRow = () => { const tr = element('tr'); tr.cells = []; tr.insertCell = () => { const td = element('td'); tr.cells.push(td); tr.append(td); return td; }; body.append(tr); return tr; };
  render(body); grid.append(body); shell.append(grid); shell.tableKey = key; return shell;
};
const renderPublicationRows = new Function('node', 'button', 'format', 'centeredColumn', 'openCell', 'openDrill', `
  ${template.slice(template.indexOf('  function renderRows('), template.indexOf('  function openCell('))}
  return renderRows;
`)(element, fakeButton, value => String(value), label => /金额/.test(label), () => {}, () => {});
const publicationGrid = fakeTable(stats.columns, body => renderPublicationRows(body, stats, stats.views[0].rows, stats.columns.map((_, i) => i > 0)), () => false, stats.id);
const publicationBody = publicationGrid.querySelector('tbody');
const publicationRow = publicationBody.children[0];
const publicationName = publicationRow.cells[0].querySelector('.drill');
const publicationToggle = publicationRow.cells[0].querySelector('.expand');
assert.equal(publicationName.textContent, '测试〔2026〕01号');
assert.deepEqual(publicationName.parent.children, [publicationToggle, publicationName], 'Keep the expand icon beside the centered title');
assert.equal(publicationName.parent.className, 'publication-label');
assert.equal(publicationBody.children[1].cells[0].querySelector('.expand'), null, 'Follow-up status is a leaf without a product toggle');
assert.equal(publicationName.attributes['aria-expanded'], 'false');
assert.equal(publicationBody.children[1].hidden, true);
const beforePublicationExpand = calls.length;
publicationName.click();
assert.equal(publicationBody.children[1].hidden, false, 'Clicking a publication name reveals its original follow-up statistics');
assert.equal(publicationToggle.textContent, '−');
publicationToggle.click();
assert.equal(publicationBody.children[1].hidden, true); assert.equal(publicationName.attributes['aria-expanded'], 'false');
assert.equal(publicationBody.children.at(-1).hidden, false, 'Overall total remains visible');
assert.equal(calls.length, beforePublicationExpand, 'Publication expansion uses only the frozen report data');
const detailTarget = element('div'), filterHeading = element('h2');
const filterData = { columns: ['客户名称', '金额', '日期', '责任人'], total: 123,
  rows: Array.from({ length: 123 }, (_, i) => [`客户${String(i).padStart(3, '0')}`, i ? 1000 : 0, '2026-12-14', i % 2 ? '乙' : '甲']) };
const beforeFilters = calls.length;
const detailUI = new Function('get', 'node', 'table', 'button', 'format', 'centeredColumn', 'details', 'drawer', `
  let activeDrill;
  ${template.slice(template.indexOf('  function showDetail('), template.indexOf('  function hasNumericColumn('))}
  return { showDetail, openDrill };
`)(id => id === 'detail' ? detailTarget : filterHeading, element, fakeTable, fakeButton,
  value => value == null ? '—' : typeof value === 'number' ? new Intl.NumberFormat('zh-CN').format(value) : value,
  label => /金额/.test(label), { sample: filterData }, { showModal() {} });
detailUI.openDrill('sample', '已完成明细');
assert.equal(filterHeading.textContent, '已完成明细');
const filterInputs = () => detailTarget.querySelector('table').tHead.rows[0].cells.map(th => th.querySelector('input'));
const filterRows = () => detailTarget.querySelector('tbody').children;
const filterNote = () => detailTarget.firstChild.textContent;
function setDetailFilter(index, value) { const input = filterInputs()[index]; input.value = value; input.events.input(); }
assert.equal(filterInputs().length, 4);
assert.equal(filterInputs()[0].attributes['aria-label'], '筛选客户名称');
assert.equal(filterRows().length, 50);
detailTarget.querySelector('.pager').children[3].click();
assert.equal(filterRows()[0].cells[0].textContent, '客户050');
const focusedFilter = filterInputs()[0];
setDetailFilter(0, ' 客户12 ');
assert.equal(filterRows().length, 3, 'Filter all loaded rows before pagination and return to the first page');
assert.match(filterNote(), /共 3 条 · 原始 123 条/);
assert.equal(filterInputs()[0], focusedFilter, 'Typing preserves the input node and focus');
setDetailFilter(3, '甲'); assert.equal(filterRows().length, 2, 'Column filters combine with AND');
setDetailFilter(1, '1,000'); assert.equal(filterRows().length, 2, 'Formatted amounts can be searched');
setDetailFilter(0, '不存在');
assert.match(filterNote(), /共 0 条/); assert.equal(filterRows()[0].cells[0].textContent, '暂无符合条件的记录。');
setDetailFilter(0, ''); setDetailFilter(1, '');
assert.match(filterNote(), /共 62 条/);
detailTarget.querySelector('.pager').children[3].click();
assert.equal(filterRows()[0].cells[0].textContent, '客户100', 'Paging preserves active column filters');
const sizeSelect = detailTarget.querySelector('.pager').querySelector('select'); sizeSelect.value = 20; sizeSelect.events.change();
assert.equal(filterRows().length, 20); assert.equal(filterRows()[0].cells[0].textContent, '客户000');
setDetailFilter(3, ''); setDetailFilter(0, '客户000'); setDetailFilter(1, '0');
assert.equal(filterRows().length, 1); assert.equal(filterRows()[0].cells[1].textContent, '0', 'Zero remains searchable');
detailUI.openDrill('sample', '重新打开'); assert.match(filterNote(), /^共 123 条$/);
const largeDetail = { columns: ['编号'], total: 375, rows: Array.from({ length: 375 }, (_, index) => [index + 1]) };
detailUI.showDetail(largeDetail);
const reached = [];
for (let page = 0; page < 8; page++) {
  const pager = detailTarget.querySelector('.pager');
  assert.equal(pager.hidden, false);
  assert.equal(pager.children[2].textContent, `${page + 1} / 8`);
  reached.push(...filterRows().map(row => Number(row.cells[0].textContent)));
  if (page < 7) { assert.equal(pager.children[3].disabled, false); pager.children[3].click(); }
  else assert.equal(pager.children[3].disabled, true);
}
assert.deepEqual(reached, largeDetail.rows.map(row => row[0]), 'All 375 records are reachable exactly once across eight pages');
const largeSize = detailTarget.querySelector('.pager').querySelector('select');
largeSize.value = 100; largeSize.events.change();
assert.equal(filterRows().length, 100);
assert.equal(detailTarget.querySelector('.pager').children[2].textContent, '1 / 4');

detailUI.showDetail({ columns: ['空列'], rows: [], total: 0 });
assert(filterInputs()[0]); assert.equal(filterRows()[0].cells[0].textContent, '暂无符合条件的记录。');
detailUI.showDetail({ error: '明细读取失败' }); assert.equal(detailTarget.textContent, '明细读取失败');
const remainingReport = details[invoice.views[1].rows[0].cells[5].drill];
detailUI.showDetail(remainingReport);
assert.equal(filterRows()[0].cells[1].textContent, '21', 'report starts with the net balance');
filterRows()[0].cells[0].children.find(child => child.textContent === '查看构成').click();
assert.deepEqual(filterRows().map(row => row.cells[1].textContent), ['31', '-10'], 'offline balance expands its frozen positive and negative contributions');
detailTarget.children.find(child => child.textContent === '返回余额明细').click();
assert.equal(filterRows()[0].cells[1].textContent, '21', 'return restores the balance row');
assert.equal(calls.length, beforeFilters, 'Offline detail filtering and balance expansion never request business data');
console.log('PASS: detail header filters, combined conditions, full-result filtering, paging, focus, zero, empty and offline behavior');
const shownDetails = [], detailHeading = element('h2');
const directDrills = [];
const renderer = new Function('report', 'details', 'node', 'button', 'table', 'format', 'document', 'get', 'drawer', 'showDetail', 'openDrill', `
  ${hintSource}
  let activeDrill, analysisSequence = 0;
  ${template.slice(template.indexOf('  function openCell('), template.indexOf('  function renderMetrics('))}
  return { openCell, renderClassification };
`)(report, details, element, fakeButton, fakeTable, value => value == null ? '—' : String(value),
  { createElementNS: (_, tag) => element(tag) }, () => detailHeading, { showModal() {} }, data => shownDetails.push(data), (id, title) => directDrills.push({ id, title }));
const article = element('article', undefined, 'report-card');
const trigger = element('button'); article.append(trigger);
const openDirectDrill = (id, title) => directDrills.push({ id, title });
const renderReportRows = new Function('node', 'button', 'format', 'centeredColumn', 'openCell', 'openDrill', `
  ${template.slice(template.indexOf('  function renderRows('), template.indexOf('  function openCell('))}
  return renderRows;
`)(element, fakeButton, value => String(value), () => false, renderer.openCell, openDirectDrill);
const beforeTableClicks = calls.length;
let tableClickCount = 0;
for (const item of report.sections.flatMap(section => section.groups.flatMap(group => group.tables))) {
  for (const variant of item.views || [item]) {
    if (!variant.rows) continue;
    const current = { ...item, columns: variant.columns || item.columns };
    const grid = fakeTable(current.columns, body => renderReportRows(body, current, variant.rows, current.columns.map(() => true)));
    article.append(grid);
    const flatten = rows => rows.flatMap(row => [row, ...flatten(row.children || [])]);
    flatten(variant.rows).forEach((row, index) => row.cells.forEach((entry, position) => {
      if (!entry.drill) return;
      const control = grid.querySelector('tbody').children[index].cells[position].querySelector('.drill');
      const before = directDrills.length;
      control.click();
      assert.equal(directDrills.length, before + 1, `${item.id}: every table number opens details immediately`);
      assert.equal(directDrills.at(-1).id, entry.drill);
      assert.match(control.attributes['aria-label'], /查看明细$/);
      assert.equal(article.querySelector('.inline-analysis'), null, 'Table numbers never insert classification charts');
      tableClickCount++;
    }));
    grid.remove();
  }
}
assert(tableClickCount > 0, 'Exercise actual table drill buttons');
assert.equal(calls.length, beforeTableClicks, 'Table clicks reuse frozen detail data');
console.log(`PASS: ${tableClickCount} table numbers open details directly across all chapters, periods, totals and nested rows`);
const renderMetricCards = new Function('report', 'node', 'button', 'format', 'openCell', `
  ${hintSource}
  ${template.slice(template.indexOf('  function renderMetrics('), template.indexOf('  function renderMindMap('))}
  return renderMetrics;
`)(report, element, fakeButton, value => String(value), renderer.openCell);
for (const table of report.sections.flatMap(section => section.groups.flatMap(group => group.tables))) {
  if (!table.metrics) continue;
  const metricsCard = element('article', undefined, 'report-card');
  const metrics = renderMetricCards(table); metricsCard.append(metrics);
  assert(!metrics.textContent.includes('统计生成日期'), 'All report metric cards omit the duplicate generation date');
  assert.equal(metricsCard.querySelector('.inline-analysis'), null, 'Metric card classifications stay closed initially');
  for (const entry of table.metrics || []) if (entry.drill) assert(entry.analysis, 'Metric cards retain classification drilldown');
  table.metrics.forEach((entry, index) => {
    if (!entry.drill) return;
    assert.equal(metrics.children[index].attributes['aria-pressed'], 'false');
    const before = directDrills.length;
    metrics.children[index].click();
    assert.equal(directDrills.length, before, 'Metric cards still open classifications first');
    assert.equal(metricsCard.querySelector('.inline-analysis').hidden, false);
    metrics.children[index].click();
    assert.equal(metricsCard.querySelector('.inline-analysis').hidden, true);
  });
}
const metric = issue.metrics[0];
const beforeInteraction = calls.length;
renderer.openCell(metric, '问题总数', trigger);
let analysis = article.querySelector('.inline-analysis');
assert.equal(analysis.hidden, false);
assert.equal(trigger.attributes['aria-pressed'], 'true');
assert(!analysis.textContent.includes('整体去重'));
assert(!analysis.textContent.includes('与选中指标同一期间和业务范围'));
assert.equal(analysis.querySelector('.ring-center').querySelector('span').textContent, '客户数');
assert.equal(analysis.querySelector('.classification-chart').querySelector('p'), null, 'All charts omit explanatory footnotes');
assert.equal(analysis.querySelector('.ring-center').querySelector('strong').textContent, '2', 'Ring center uses distinct overall customers, not sum of overlapping groups');
assert.equal(analysis.querySelector('svg').children.length, 2, 'Real SVG sectors render both issue status groups');
let legend = analysis.querySelector('.ring-legend');
legend.children[1].click();
let rows = analysis.querySelector('tbody').children;
assert.equal(rows.length, 1, 'Legend filters current classification table');
rows[0].cells[1].children[0].click();
assert.equal(shownDetails.at(-1).rows.length, 2, 'Blue numbers open exactly the selected class members');
analysis.querySelector('.analysis-controls').children[1].click();
assert.equal(analysis.querySelector('tbody').children.length, 3, 'Return to all classes restores the real total');
const dimensionSelect = analysis.querySelector('select'); dimensionSelect.value = 'customerName'; dimensionSelect.events.change();
assert.equal(analysis.querySelector('tbody').children.length, 3, 'Dimension changes use the preloaded server classification');
analysis.querySelector('.analysis-header').children[1].click();
assert.equal(analysis.hidden, true); assert.equal(trigger.attributes['aria-pressed'], 'false');
renderer.openCell(metric, '问题总数', trigger); assert.equal(analysis.hidden, false);
renderer.openCell(metric, '问题总数', trigger); assert.equal(analysis.hidden, true, 'Click the selected card again to collapse');
assert.equal(calls.length, beforeInteraction, 'Offline charts, category filtering and further drilldown never fetch business data');
const signedPanel = element('section');
renderer.renderClassification(signedPanel, metric, '含负数的金额', details[metric.drill], {
  dimensions: [['status', '问题状态']], fields: [{ key: 'amount', title: '金额（元）' }, { key: 'customerCount', title: '客户数' }],
}, () => {});
assert.deepEqual(signedPanel.querySelector('svg').children.map(circle => circle.attributes.r), ['68', '102'], 'Positive and negative amounts use separate rings');
assert.equal(signedPanel.querySelector('.ring-center').querySelector('strong').textContent, '7', 'Center displays the signed net amount');
assert.equal(signedPanel.querySelector('.classification-chart').querySelector('p'), null, 'Signed amount charts also omit explanatory footnotes');
assert.doesNotMatch(template, /整体去重|分组客户可能重叠|分类可能重叠|与选中指标同一期间和业务范围/);

const navigation = element('nav');
navigation.append(...Array.from({ length: report.sections.length + 1 }, () => element('button')));
const view = element('div');
const showSection = new Function('report', 'node', 'button', 'document', 'navigation', 'view', 'get', 'table', 'renderMetrics', 'hasNumericColumn', 'openCell', 'openDrill', `
  ${hintSource}
  const activeGroups = {};
  const activeTables = {};
  ${template.slice(template.indexOf('  function showSection('), template.indexOf('  const activeGroups = {};'))}
  return showSection;
`)(report, element, fakeButton,
  { body: element('body') }, navigation, view, () => element('div'), () => element('table'), () => element('div', undefined, 'metrics'), () => false, renderer.openCell, openDirectDrill);
for (const index of [1, 2, 3]) {
  showSection(index);
  let [heading, switcher, ...panels] = view.children[0].children;
  assert.equal(heading.text, report.sections[index].title);
  assert.deepEqual(switcher.children.map(control => control.text), report.sections[index].groups.map(group => group.title));
  for (let selected = 0; selected < panels.length; selected++) {
    switcher.children[selected].click();
    assert.deepEqual(panels.map(panel => panel.hidden), panels.map((_, position) => position !== selected));
    assert.deepEqual(switcher.children.map(control => control.attributes['aria-pressed']), panels.map((_, position) => String(position === selected)));
  }
  showSection(index);
  panels = view.children[0].children.slice(2);
  assert.equal(panels.at(-1).hidden, false, 'Chapter switch must preserve selected category');
}
for (const index of [2, 3]) {
  showSection(index);
  for (const [position, panel] of view.children[0].children.slice(2).entries()) {
    const tables = report.sections[index].groups[position].tables;
    const splitTables = tables.filter(item => item.metrics && (item.rows || item.views));
    assert.equal(panel.children.length, tables.length + splitTables.length, 'Each metrics/statistics pair must render as two sibling cards');
    for (const card of panel.children) {
      const header = card.children.find(child => child.className === 'report-title-row');
      if (!header) continue;
      assert.equal(card.querySelector('.metrics'), null, 'Expandable statistics cannot share the metrics card');
      const statistics = card.lastChild, toggle = header.children[1];
      const metricsCard = panel.children[panel.children.indexOf(card) - 1];
      const metrics = metricsCard?.querySelector('.metrics');
      const titleToggle = header.children[0].querySelector('.report-title-toggle');
      assert(titleToggle, 'Every collapsible statistics title is a native button');
      assert.equal(titleToggle.attributes['aria-controls'], statistics.id);
      assert.equal(statistics.hidden, false, 'Every statistics table starts expanded');
      assert.equal(toggle.textContent, '收起');
      assert.equal(toggle.attributes['aria-expanded'], 'true');
      assert.equal(titleToggle.attributes['aria-expanded'], 'true');
      titleToggle.click(); assert.equal(statistics.hidden, true); assert.equal(toggle.textContent, '展开');
      assert.equal(titleToggle.attributes['aria-expanded'], 'false');
      titleToggle.click(); assert.equal(statistics.hidden, false); assert.equal(toggle.textContent, '收起');
      assert.equal(toggle.attributes['aria-expanded'], 'true'); assert.equal(titleToggle.attributes['aria-expanded'], 'true');
      titleToggle.click(); assert.equal(statistics.hidden, true); assert.equal(toggle.textContent, '展开');
      toggle.click(); assert.equal(statistics.hidden, false); assert.equal(titleToggle.attributes['aria-expanded'], 'true');
      toggle.click(); assert.equal(statistics.hidden, true); assert.equal(toggle.attributes['aria-expanded'], 'false');
      assert.equal(titleToggle.attributes['aria-expanded'], 'false');
      for (const action of statistics.querySelectorAll('.drill')) {
        const before = directDrills.length;
        action.click();
        assert.equal(directDrills.length, before + 1, 'Historical overdue links also open details directly');
        assert.equal(card.querySelector('.inline-analysis'), null);
      }
      if (metrics) assert.equal(metricsCard.hidden, false, 'Collapsing statistics must leave the separate metrics card visible');
    }
  }
}
showSection(1);
let forecastPanel = view.children[0].children[3];
let [forecastSwitcher, ...forecastPanels] = forecastPanel.children;
assert.deepEqual(forecastSwitcher.children.map(control => control.text), forecastGroup.tableTabs);
assert.deepEqual(forecastPanels.map(panel => panel.hidden), [false, true, true, true], 'Default to monthly forecast');
for (let selected = 0; selected < forecastPanels.length; selected++) {
  forecastSwitcher.children[selected].click();
  assert.deepEqual(forecastPanels.map(panel => panel.hidden), forecastPanels.map((_, index) => index !== selected));
  assert.deepEqual(forecastSwitcher.children.map(control => control.attributes['aria-pressed']), forecastPanels.map((_, index) => String(index === selected)));
  assert.equal(forecastSwitcher.children[selected].attributes['aria-controls'], forecastPanels[selected].id);
  const title = forecastPanels[selected].children[0].children[0];
  assert.equal(title.attributes['aria-label'] || title.text, forecastGroup.tables[selected].title, 'Keep full titles accessible while moving parentheses into hover hints');
  assert(!/[（(]/.test(title.text), 'Supplementary title text is shown only on hover');
}
view.children[0].children[1].children[0].click();
view.children[0].children[1].children[1].click();
assert.equal(forecastPanels[3].hidden, false, 'Switching completed/forecast preserves forecast category');
showSection(2);
showSection(1);
forecastPanel = view.children[0].children[3];
[forecastSwitcher, ...forecastPanels] = forecastPanel.children;
assert.deepEqual(forecastPanels.map(panel => panel.hidden), [true, true, true, false], 'Chapter switch preserves forecast category');
for (const position of [2, 3]) {
  const card = forecastPanels[position].children[0];
  const [heading, statistics] = card.children;
  const [controls, ...panels] = statistics.children;
  assert.deepEqual(controls.children.map(control => control.text), ['维护关注档位预测', '本月预测', '下周预测']);
  controls.children[1].click();
  assert.deepEqual(panels.map(panel => panel.hidden), [true, false, true]);
  assert.deepEqual(controls.children.map(control => control.attributes['aria-pressed']), ['false', 'true', 'false']);
  controls.children[0].click();
  assert.deepEqual(panels.map(panel => panel.hidden), [false, true, true]);
}
assert.match(template, /top.hidden = wrap.scrollWidth <= wrap.clientWidth \+ 1/);
assert.match(template, /\.report-card th.number \{ white-space: normal; \}/);
if (process.argv[2]) writeFileSync(process.argv[2], html);
if (process.argv[3]) {
  const preview = buildReportHtml(template, report);
  const payload = JSON.stringify({ preview, details }).replace(/</g, '\\u003c');
  writeFileSync(process.argv[3], '<meta charset="utf-8"><iframe title="预览" sandbox="allow-scripts" style="width:98vw;height:95vh"></iframe>'
    + '<script>const { preview, details } = ' + payload + ';const frame = document.querySelector("iframe");'
    + 'window.onmessage = ({ source, data }) => { if (source === frame.contentWindow && data.type === "crm-report-drill")'
    + ' source.postMessage({ type: "crm-report-detail", id: data.id, detail: details[data.id] }, "*"); };'
    + 'frame.srcdoc = preview;<\/script>');
}

batch2Failure = true;
const failedBatch2 = (await loadDepartmentReport()).report;
assert.equal(failedBatch2.sections[2].groups[0].tables[0].note, '数据加载失败，请重试。');
assert.equal(failedBatch2.sections[2].groups[2].tables[0].note, '数据加载失败，请重试。');
assert(failedBatch2.sections[3].groups[0].tables.every(table => table.note === '数据加载失败，请重试。'));
assert(!failedBatch2.sections[2].groups[0].tables[0].metrics, 'Failure must not turn into zero metrics');
batch2Failure = false;
permissions = ['system:completed:list'];
calls.length = 0;
const restricted = await loadDepartmentReport();
assert(restricted.canExport);
assert.equal(restricted.report.sections[1].groups[1].tables[0].note, '当前账号无权查看这项数据。');
assert(!calls.some(({ url }) => url.startsWith('/crm/dashboard') || url.startsWith('/crm/forecast')));
assert([...restricted.drills.keys()].every(key => key.includes('_completed/') && key.includes('completedAnalysis')));
console.log('Department report data and HTML checks passed');

permissions = ['*:*:*'];
const generation = { id: 'batch7-check', deptId: 200, department: '客服一部', date: reportDate, generatedAt: new Date().toISOString() };
const generated = await loadDepartmentReport(generation, (url, params) => globalThis.getReportFixture(url, { params }));
assert.equal(generated.report.department, '客服一部');
assert.equal(generated.report.generatedAt, generation.generatedAt);
assert(!('focusRanges' in generated.report));
assert(calls.filter(call => call.url === '/crm/dashboard/contractOverview').every(call => call.params.focusRanges === '2周,4周,6周,已超期'));
const complete = await collectReportDetails(generated.drills, new AbortController().signal, () => {});
assert.equal(Object.keys(complete).length, generated.drills.size);
const manyRows = Array.from({ length: 6001 }, (_, id) => [id]);
const completeMany = await collectReportDetails(new Map([['large', { load: async () => ({ columns: ['编号'], rows: manyRows, total: 6001 }) }]]), new AbortController().signal, () => {});
assert.equal(completeMany.large.rows.length, 6001);
await assert.rejects(() => collectReportDetails(new Map([['short', { load: async () => ({ columns: [], rows: [], total: 1 }) }]]), new AbortController().signal, () => {}), /明细未收齐/);
await assert.rejects(() => collectReportDetails(new Map([['failed', { load: async () => { throw Error('读取失败'); } }]]), new AbortController().signal, () => {}), /读取失败/);
const cancelled = new AbortController(); cancelled.abort();
await assert.rejects(() => collectReportDetails(generated.drills, cancelled.signal, () => {}), /已取消/);
const frozenHtml = buildReportHtml(template, { ...generated.report, readOnly: true, objective: hostileText, mindMap: '固定提纲' }, complete);
if (process.env.CRM_REPORT_ARCHIVE_CHECK_FIXTURE) {
  const reads = {};
  for (const { url, params } of [...calls]) {
    if (url === '/getInfo') continue;
    const sorted = Object.fromEntries(Object.entries(params).filter(([, value]) => value != null).sort(([a], [b]) => a < b ? -1 : a > b ? 1 : 0).map(([key, value]) => [key, String(value)]));
    reads[url + JSON.stringify(sorted)] = (await globalThis.getReportFixture(url, { params })).data;
  }
  writeFileSync(process.env.CRM_REPORT_ARCHIVE_CHECK_FIXTURE, JSON.stringify({ payload: JSON.parse(/id="report-data">(.*?)<\/script>/s.exec(frozenHtml)[1]), reads }));
}
assert(!frozenHtml.includes(hostileText));
assert.match(frozenHtml, /connect-src 'none'/);
const originalCalls = calls.length;
assert(frozenHtml.includes('固定提纲'));
buildReportHtml(template, generated.report, complete);
assert.equal(calls.length, originalCalls, 'Download of current generated material must not re-read business data');
batch2Failure = true;
await assert.rejects(() => loadDepartmentReport(generation, (url, params) => globalThis.getReportFixture(url, { params })), /部门汇报数据读取失败/);
batch2Failure = false;
console.log('Batch 7 generation, complete details, failure, cancellation and frozen download checks passed');


classificationFailure = true;
await assert.rejects(() => click(issue.metrics[0]), /分类图表未收齐/);
classificationFailure = false;
console.log('PASS: missing classification results prevent incomplete report generation');
