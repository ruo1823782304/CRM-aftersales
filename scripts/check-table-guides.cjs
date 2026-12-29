// Node only: render real guides and compare their keys/required fields with current backend metadata.
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const Module = require('node:module');
const root = path.resolve(__dirname, '..');
const frontend = path.join(root, 'frontend');
const req = Module.createRequire(path.join(frontend, 'package.json'));
const React = req('react');
const { renderToStaticMarkup } = req('react-dom/server');
const { MemoryRouter } = req('react-router-dom');
const read = file => fs.readFileSync(path.join(root, file), 'utf8');
require.extensions['.css'] = () => {};
const compiled = new Module(path.join(frontend, '__table_guide_check.cjs'), module);
compiled.filename = path.join(frontend, '__table_guide_check.cjs');
compiled.paths = Module._nodeModulePaths(frontend);
compiled._compile(req('esbuild').buildSync({
  stdin: { contents: `export { default as TableGuide, TableGuideText } from './components/TableGuide';
    export { FieldRuleContext, FieldRulesBoundary } from './contexts/FieldRuleContext';
    export { tableGuides, getTableGuide } from './utils/tableGuides';
    export { SemiStickyFilter, SemiToolbar } from './components/SemiDataPage';`, resolveDir: path.join(frontend, 'src'), loader: 'tsx' },
  bundle: true, packages: 'external', platform: 'node', format: 'cjs', write: false,
}).outputFiles[0].text, compiled.filename);
const { TableGuide, TableGuideText, FieldRuleContext, FieldRulesBoundary, tableGuides, getTableGuide, SemiStickyFilter, SemiToolbar } = compiled.exports;
const render = (child, fields = {}, route = '/contract/list', tableKey) => renderToStaticMarkup(
  React.createElement(MemoryRouter, { initialEntries: [route] }, React.createElement(FieldRuleContext.Provider,
    { value: { tableKey, fields } }, child)));
for (const [key, guide] of Object.entries(tableGuides)) {
  const html = render(React.createElement(TableGuideText, { guideKey: key }));
  assert.equal((html.match(/<p>/g) || []).length, 2, `${key}: exactly two explanatory paragraphs`);
  assert(html.includes(`1、${guide.importTitle || '主键及导入规则'}：`) && html.includes(`2、${guide.actionTitle || '提交本周数据条件'}：`));
  assert(guide.importNotes && guide.weekly);
  for (const sheet of guide.sheets) {
    assert(sheet.fields.length > 0);
    assert(html.includes(sheet.fields.map(([, label]) => label).join('＋')), `${key}: show every key field`);
  }
  const trigger = render(React.createElement(TableGuide, { guideKey: key }));
  assert(trigger.includes('crm-table-guide-inline') && trigger.includes('type="button"'));
  assert(trigger.includes(`aria-label="查看${guide.importTitle || '主键'}及${guide.actionTitle || '周提交'}说明"`), `${key}: keyboard and screen-reader trigger`);
}
assert.equal(getTableGuide('unknown', '/dashboard'), undefined);
assert.equal(render(React.createElement(TableGuide), {}, '/dashboard'), '');
const renamed = render(React.createElement(TableGuideText, { guideKey: 'contract' }), { customerName: { label: '客户全称' } });
assert(renamed.includes('客户全称＋产品模块＋维护开始时间'));
assert(render(React.createElement(TableGuideText, { guideKey: 'contract' }), {
  estimatedAmount: { label: '年度预测金额', excelLabels: ['预测维护金额'] },
}).includes('年度预测金额'), 'Weekly explanation follows the current renamed header too');
assert(render(React.createElement(TableGuideText, { guideKey: 'signForecast', labels: { productName: '产品模块' } }))
  .includes('客户名称＋产品模块'));
assert.equal(getTableGuide('marketPromotion', '/business-promotion/list'), tableGuides.marketPromotion, 'Nested tab overrides route');
assert(tableGuides.businessPromotion.weekly.includes('仅本次与上周成功提交均为客服跟进的记录触发进度未更新软提醒，其他状态不提示'));
assert(tableGuides.mojiadi.sheets.length === 0 && tableGuides.mojiadi.importNotes.includes('重复导入会再次新增'));

// All currently routed CRM Excel import pages must have a guide through the shared boundary or explicit mount.
const catalog = JSON.parse(read('RuoYi-Vue-master/ruoyi-system/src/main/resources/crm/field-maintenance-catalog.json'));
const routes = ['contract/list', 'invoice/list', 'invoice/change', 'payment/list', 'payment/change', 'issue/list',
  'patch/list', 'care/service', 'care/done', 'handover/list', 'mojiadi/list', 'business-promotion/list', 'business-promotion/market-research',
  'business-promotion/lead-follow-up', 'business-promotion/signing-change', 'business-promotion/bid-info',
  'business-promotion/project-forecast', 'data-maintenance/customers', 'data-maintenance/sign-forecast', 'short-goal'];
for (const route of routes) {
  const html = renderToStaticMarkup(React.createElement(MemoryRouter, { initialEntries: ['/' + route] },
    React.createElement(FieldRulesBoundary, null, React.createElement(SemiStickyFilter, null,
      React.createElement(SemiToolbar, { actions: React.createElement('button', null, '删除') })))));
  assert(html.includes('class="crm-table-guide-trigger"'), `${route}: visible guide without configuration/API data`);
  assert.match(html, /class="semi-contract-action-group">[\s\S]*删除[\s\S]*crm-table-guide-inline[\s\S]*?<\/div>/, `${route}: guide follows action buttons`);
  assert(!html.includes('crm-table-guide-corner'), `${route}: no separate guide row`);
}
for (const [file, key] of [['TaskSummary/CompletedSummary', 'completed'], ['TaskSummary/ForecastAnalysis', 'forecast'],
  ['Settings/UserManagement', 'user'], ['TaskDispatch/index', 'dispatchImport']]) {
  assert(read(`frontend/src/pages/${file}.tsx`).includes(`guideKey="${key}"`));
}
assert(!read('frontend/src/components/SemiDataPage.tsx').split('SemiStickyFilter.displayName')[0].includes('<TableGuide'), 'Filter card must not add a separate guide row');
assert.match(read('frontend/src/pages/TaskSummary/CompletedSummary.tsx'), /<Space>\s*<TableGuide guideKey="completed" \/>\s*\{\['admin', 'sysadmin', 'data_entry'\]\.includes\(roleLevel\) && <Button/, 'Completed guide precedes the existing history import action');
assert(read('frontend/src/pages/ShortGoal/index.tsx').includes('<TableGuide guideKey="shortGoal" />'));
assert(!render(React.createElement(SemiToolbar, { actions: '下载本次问题清单', showGuide: false }), {}, '/data-maintenance/sign-forecast').includes('crm-table-guide-trigger'), 'Nested validation toolbar does not duplicate the guide');
for (const table of catalog) if (tableGuides[table.key]) {
  const domain = read(`RuoYi-Vue-master/ruoyi-system/src/main/java/com/ruoyi/system/domain/Crm${table.key[0].toUpperCase() + table.key.slice(1)}.java`);
  for (const sheet of tableGuides[table.key].sheets) for (const [key] of sheet.fields)
    assert(table.fields.some(field => field.key === key) || domain.includes(`get${key[0].toUpperCase() + key.slice(1)}(`),
      `${table.key}: key ${key} exists in current field catalog/domain`);
}
assert.deepEqual(tableGuides.marketResearch.sheets[0].fields.map(([key]) => key), ['taskName', 'serviceManager', 'institutionName']);
const researchKey = read('RuoYi-Vue-master/ruoyi-system/src/main/resources/mapper/system/CrmMarketResearchMapper.xml').match(/<select id="byKey"[\s\S]*?<\/select>/)[0];
assert.deepEqual([...researchKey.matchAll(/#\{(\w+)\}/g)].map(match => match[1]), ['taskId', 'responsibleUserId', 'institutionName']);
assert(read('02_crm_schema.sql').includes('uk_market_research_business(task_id,responsible_user_id,institution_name)'));
assert(tableGuides.marketResearch.weekly.includes('全部未完成记录'));
assert(tableGuides.marketResearch.weekly.includes('强制更新并再次弹窗确认'));
assert(tableGuides.marketResearch.weekly.includes('只有选中整个任务全部记录')); 
assert(tableGuides.marketResearch.importNotes.includes('整次拒绝'));
assert(tableGuides.marketResearch.importNotes.includes('按三项主键跳过已有记录'));
assert(tableGuides.marketResearch.importNotes.includes('机构名称允许不在客户管理中'));
assert(tableGuides.marketResearch.importNotes.includes('Excel任务名称与所选任务不同'));
assert(tableGuides.marketResearch.importNotes.includes('维护表样'));
assert(tableGuides.marketResearch.importNotes.includes('不同部门可建立同名独立任务'));
assert(read('02_crm_schema.sql').includes('uk_market_research_dept_name(dept_id,name)'));
const mapperDir = 'RuoYi-Vue-master/ruoyi-system/src/main/resources/mapper/system/';
for (const [key, mapper] of [['contract', 'CrmContractMapper'], ['invoice', 'CrmInvoiceMapper'],
  ['payment', 'CrmPaymentMapper'], ['customerServiceDone', 'CrmCustomerServiceDoneMapper']]) {
  const query = read(`${mapperDir}${mapper}.xml`).match(/<select id="selectByBusinessKey"[\s\S]*?<\/select>/)[0];
  const actualKeys = [...query.matchAll(/#\{(\w+)\}/g)].map(match => match[1]).filter(key => key !== 'id');
  for (const sheet of tableGuides[key].sheets) assert.deepEqual(sheet.fields.map(([key]) => key), actualKeys);
}
const config = read('RuoYi-Vue-master/ruoyi-system/src/main/java/com/ruoyi/system/utils/CrmCompletedTemplateConfig.java');
for (const sheet of tableGuides.completed.sheets) {
  const constant = [...config.matchAll(/SHEET_NAMES\.put\((\w+), "([^"]+)"\)/g)].find(match => match[2] === sheet.name)?.[1];
  assert(constant, `Known completed sheet ${sheet.name}`);
  const keys = config.match(new RegExp(`PRIMARY_KEY_FIELDS\\.put\\(${constant}, new String\\[\\]\\{([^}]+)\\}`))[1];
  assert.deepEqual(sheet.fields.map(([, label]) => label), [...keys.matchAll(/"([^"]+)"/g)].map(match => match[1]));
}
const validator = read('RuoYi-Vue-master/ruoyi-system/src/main/java/com/ruoyi/system/utils/CrmWeeklyDataValidator.java');
assert(tableGuides.customerServiceDone.weekly.includes('关注标识为本周新增时，回访录音上传时间必填'));
assert.match(validator, /if \("本周新增"\.equals\(focus\)\)\s+missing\(issues, "visitEmailFeedbackTime", "回访录音上传时间"/);
const contractWeeklyFocuses = validator.match(/CONTRACT_WEEKLY_FOCUSES = Set\.of\(([^;]+)\)/)[1];
assert.deepEqual([...contractWeeklyFocuses.matchAll(/"([^"]+)"/g)].map(match => match[1]), ['已超期', '2周', '4周', '6周']);
assert.match(validator, /validateContract\(CrmContract row, Set<String> requiredFields\)\s*\{\s*if \(!CONTRACT_WEEKLY_FOCUSES\.contains\(trim\(row\.getFocus\(\)\)\)\) return null;/);
assert(tableGuides.contract.weekly.includes('仅关注标识为已超期、2周、4周、6周的记录参与周提交校验，其他标识和空值不校验'));
assert(!read('frontend/src/pages/Contract/List.tsx').includes('签署金额不为0时，周提交前必填'), 'Contract hints must not imply that all focus values require an invoice amount');
for (const [method, key] of [['Contract', 'contract'], ['Invoice', 'invoice'], ['Payment', 'payment'],
  ['Issue', 'issue'], ['Patch', 'patch'], ['CustomerServiceDone', 'customerServiceDone'], ['Handover', 'projectHandover'],
  ['Mojiadi', 'mojiadi'], ['BusinessPromotion', 'businessPromotion'], ['BusinessLead', 'businessLead'], ['BidInfo', 'bidInfo']]) {
  const body = validator.split(`private static String validate${method}(`)[1].split('\n    private static ')[0];
  const fields = catalog.find(table => table.key === key)?.fields || [];
  for (const [, fieldKey, sourceLabel] of body.matchAll(/missing\(issues, "([^"]+)", "([^"]+)"/g)) {
    const label = fields.find(field => field.key === fieldKey)?.label || sourceLabel.replace('（必填）', '');
    assert(tableGuides[key].weekly.includes(label) || tableGuides[key].weekly.includes(sourceLabel.replace('（必填）', '')),
      `${key}: weekly description must mention ${fieldKey}/${label}`);
  }
}
for (const key of ['invoice', 'payment']) for (const label of ['款项类型', '是否需要变更', '预计变更时间', '变更原因', '本次变更次数'])
  assert(tableGuides[key].weekly.includes(label));
assert(tableGuides.forecast.sheets[0].fields.map(([, label]) => label).join('＋') === '客户名称＋产品模块＋合同类型＋预测维护金额');
assert(tableGuides.forecast.importNotes.includes('预测填报时间可选月初预测或月中预测，可留空，不参与主键'));
assert(tableGuides.forecast.importNotes.includes('合同类型仅可选择维护合同、制度合同、商务合同'));
assert(tableGuides.forecast.importNotes.includes('款项类型，仅可选择项目尾款、维护、制度包、商务'));
assert(tableGuides.forecast.importNotes.includes('导入时上述类型不能为空，非法或空类型会拒绝整次导入，不替换原数据'));
const forecastGuide = render(React.createElement(TableGuideText, { guideKey: 'forecast' }));
assert(forecastGuide.includes('2、维护期限与对齐已完成：'));
assert(!forecastGuide.includes('周提交') && !forecastGuide.includes('提交本周数据'));
for (const detail of ['当月可改，上月可在次月1—5日（含5日）修改，6日起上月只读', '导入仍仅限当月',
  '最新当前批次', '不限当前筛选、勾选或分页', '合同类型对应类别＋客户名称＋产品模块',
  '产品编码＋产品名称', '合同签署时间', '合同编号、预测维护金额不参与此次匹配',
  '本表回款笔次＝已完成“开票”表回款笔次', 'ERP登记日期非空、月份不同于所选月份',
  '本表合同编号＋回款笔次＝已完成“回款”表合同编号＋回款笔次', '实回款时间',
  '包括“本月不可完成”', '未匹配记录不回退状态', '新记录默认“预测本月完成”', '已有记录保留当前状态']) assert(forecastGuide.includes(detail), detail);
const forecastService = read('RuoYi-Vue-master/ruoyi-system/src/main/java/com/ruoyi/system/service/impl/CrmForecastServiceImpl.java');
const sync = forecastService.split('public Map<String, Object> syncCompleted(')[1].split('// ============================ 概览')[0];
for (const actual of ['completedService.getLatestCurrentUpload()', 'completedService.getSheetData(completed.getId(), sheet)',
  'xinqianSyncKey(completedXinqianSyncCategory(sheet), customer, product)',
  'xinqianSyncKey(category, row.getCustomerName(), row.getProductModule())',
  'invoice ? "实开票时间" : "实回款时间"', 'erpDate == null || YearMonth.from(erpDate).equals(targetMonth)',
  'invoice ? matchIdentity(round) : key(contractNo, round)',
  'matchIdentity(row.getPaymentRound()) : key(row.getContractNo(), row.getPaymentRound())',
  'if (STATUS_DONE.equals(row.getCompleteStatus())) continue;', 'row.setCompleteStatus(STATUS_DONE)'])
  assert(sync.includes(actual), `Forecast guide must track actual sync rule: ${actual}`);
assert(!sync.includes('if (!STATUS_PREDICT.equals(row.getCompleteStatus())'), 'Actual completion also overrides cannot status');
assert(!sync.includes('json.put("关注标识"'), 'Forecast sync must not recreate obsolete focus status');
assert(!tableGuides.forecast.weekly.includes('更新关注标识'), 'Forecast guide describes the single completion status');
for (const key of ['invoiceChange', 'paymentChange', 'signingChange', 'customerService', 'customer', 'user',
  'signForecast', 'completed', 'dispatchImport', 'forecast']) {
  const html = render(React.createElement(TableGuideText, { guideKey: key }));
  assert(tableGuides[key].actionTitle, `${key}: actual operation title is required`);
  assert(!html.includes('周提交') && !html.includes('提交本周数据'), `${key}: no unrelated weekly instructions`);
}
for (const [key, file, buttons] of [
  ['invoiceChange', 'Invoice/Change', ['保存', '提交', '处理', '审批并下发', '自审办结']],
  ['paymentChange', 'Payment/Change', ['保存', '提交', '处理', '审批并下发', '自审办结']],
  ['signingChange', 'BusinessLead/SigningChange', ['保存', '提交', '处理', '审批并下发', '自审办结']],
  ['customerService', 'CustomerCare/ServiceList', ['任务预览', '正式生成任务', '正式生成', '数据导入']],
  ['customer', 'Settings/CustomerManagement', ['新增', '修改', '导入', '下载导入模板', '选择文件并导入', '导出', '查询', '重置']],
  ['user', 'Settings/UserManagement', ['新增', '修改', '修改资料', '导入', '下载导入模板', '选择文件并导入', '导出']],
  ['signForecast', 'TaskSummary/SignForecast', ['校验全部可见数据', '查看校验结果', '下载本次问题清单', '数据导入', '模板导出', '表头及下拉设置']],
  ['dispatchImport', 'TaskDispatch/index', ['重新分析', '确认并进入下发计划', '生成/刷新计划', '一键下发']],
  ['shortGoal', 'ShortGoal/index', ['保存', '导出', '提交本周数据']],
]) for (const button of buttons) {
  assert(read(`frontend/src/pages/${file}.tsx`).includes(button), `${key}: current page button ${button}`);
  assert((tableGuides[key].importNotes + tableGuides[key].weekly).includes(`“${button}”`), `${key}: explain actual button ${button}`);
}
for (const detail of ['待审批', '已完结', '不通过不回写'])
  for (const key of ['invoiceChange', 'paymentChange', 'signingChange']) assert(tableGuides[key].weekly.includes(detail));
for (const detail of ['对齐未完成', '最新当前批次', '客户名称＋产品模块＋维护开始时间', '客户名称＋产品模块＋合同编号', '仅按回款笔次',
  '预计/实际签署金额、预计签署时间', '新签匹配到的台账无论原完成状态均会回写', '未匹配不新增、不回退状态', '普通员工按钮仍为“刷新”'])
  assert(tableGuides.completed.weekly.includes(detail), detail);
for (const detail of ['客户名称不与客户经理匹配', '合同编号不参与匹配', '维护金额回填预计/实际签署金额',
  '非空合同编号回填合同编号', '不修改预计签署时间', '制度包、工单、商务三表没有维护开始日期', '不回写金额、日期或其他标记'])
  assert(tableGuides.completed.weekly.includes(detail), detail);
for (const [mapper, method, expected] of [
  ['CrmContractMapper', 'markCompletedByMaintenanceKey', ['customerName', 'productMode', 'maintainStart']],
  ['CrmContractMapper', 'markCompletedByContractKey', ['customerName', 'productMode', 'contractNo']],
  ['CrmInvoiceMapper', 'markCompletedByPaymentRoundsAndScope', ['paymentRound']],
  ['CrmPaymentMapper', 'markCompletedByPaymentRoundsAndScope', ['paymentRound']],
]) {
  const sql = read(`${mapperDir}${mapper}.xml`).split(`<update id="${method}">`)[1].split('</update>')[0];
  assert.deepEqual([...sql.split('where')[1].matchAll(/#\{(\w+)\}/g)].map(m => m[1]).filter(key => key !== '_uid'), expected);
  assert(sql.includes("focus = '已完成'"));
  if (mapper === 'CrmContractMapper') for (const node of ['90', '60', '30', '0'])
    assert(sql.includes(`task${node}d = '是'`), 'Contract completion sets every task node');
  assert.equal(/focus\s*(?:!=|&lt;&gt;)/.test(sql), mapper !== 'CrmContractMapper', 'Only invoice/payment skip completed rows');
}
const completedService = read('RuoYi-Vue-master/ruoyi-system/src/main/java/com/ruoyi/system/service/impl/CrmCompletedServiceImpl.java');
assert(tableGuides.contract.weekly.includes('90D、60D、30D、0D任务是否完成自动设为是'));
assert(tableGuides.completed.weekly.includes('90D、60D、30D、0D任务是否完成全部设为是'));
const contractSync = completedService.split('private Map<String, Object> syncContract(')[1].split('private Map<String, Object> syncInvoiceOrPayment(')[0];
assert(contractSync.includes('if ("xinqian_standard".equals(sheetType))'));
assert(contractSync.includes('data.get("维护开始日期")') && contractSync.includes('data.get("维护金额")'));
assert(contractSync.includes('markCompletedByMaintenanceKey(') && contractSync.includes('markCompletedByContractKey('));
assert(tableGuides.signForecast.weekly.includes('下载不重新校验'));
assert(tableGuides.signForecast.weekly.includes('默认显示3条问题记录'));
assert(tableGuides.signForecast.weekly.includes('“导出错误明细”下载完整CSV'));
assert(tableGuides.customerService.weekly.includes('不写入任务'));
assert(tableGuides.dispatchImport.weekly.includes('未来节点仍待下发'));
assert(render(React.createElement(TableGuideText, { guideKey: 'shortGoal' })).includes('1、保存周期与草稿：'));
assert(read('frontend/src/components/TableSettings.tsx').includes('主键字段'));
const css = req('postcss').parse(read('frontend/src/global.css'));
assert(css.nodes.some(rule => rule.selector === '.crm-table-guide-trigger:focus-visible'));
assert(css.nodes.some(rule => rule.selector === '.crm-table-guide-popover' && rule.nodes.some(node => node.prop === 'max-height')));
console.log('PASS: table guides, all import/weekly routes, nested tabs, renamed keys, accessible triggers, multi-sheet backend keys and weekly required-field coverage.');
