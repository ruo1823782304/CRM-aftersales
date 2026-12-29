// Run: node scripts/check-market-promotion-dashboard.cjs. Actual component helpers, no browser/server.
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const { createRequire } = require('node:module');
const req = createRequire(path.resolve(__dirname, '../frontend/package.json'));
const React = req('react');
const read = file => fs.readFileSync(path.resolve(__dirname, '..', file), 'utf8');
const loaded = { exports: {} };
const compiled = req('esbuild').transformSync(read('frontend/src/pages/Dashboard/components/MarketPromotionPanel.tsx'), { loader: 'tsx', format: 'cjs', jsx: 'automatic' }).code;
new Function('require', 'module', 'exports', compiled)(name => {
  if (name === 'react') return { ...React, useState: value => [value, () => {}] };
  if (name === 'react/jsx-runtime') return req(name);
  if (name === './MarketResearchPivot') return { __esModule: true, default: 'MarketResearchPivot' };
  return new Proxy({}, { get: (_target, key) => key === '__esModule' ? true : String(key) });
}, loaded, loaded.exports);
const { marketPromotionRows, marketPromotionMetrics } = loaded.exports;
const rows = marketPromotionRows([
  { taskName: '产品A', customerCount: 2, recordCount: 3 },
  { taskName: '产品A', serviceManager: '有意向', customerCount: 1 },
  { taskName: '产品A', serviceManager: '有意向', customerName: '客户甲', recordCount: 1 },
  { taskName: '产品A', serviceManager: '未填写', customerCount: 1 },
  { taskName: '产品B', customerCount: 1 },
]);
assert.equal(rows.length, 2);
assert.equal(rows[0].children.length, 2);
assert.equal(rows[0].children[0].children[0].label, '客户甲');
assert.equal(rows[0].customerCount, 2, 'Use independently deduplicated parent totals');
assert.deepEqual(marketPromotionRows([]), []);
const metrics = marketPromotionMetrics([
  { period: 'all', taskCount: 2, managerCount: 5, customerCount: 3, recordCount: 4 },
  { period: 'week', customerCount: 1, followUpCount: 2, recordCount: 1 },
  { period: 'month', customerCount: 2, followUpCount: 4, recordCount: 3 },
]);
assert.deepEqual(metrics.map(item => item.value), [2, 5, 3, 4]);
assert(metrics.every(item => item.detail.moduleType === 'market_promotion'));
assert.deepEqual(metrics.map(item => item.detail.filters.period), ['all', 'all', 'all', 'all']);
const stats = read('frontend/src/pages/Dashboard/components/ModuleStatsCard.tsx');
assert.match(stats, /marketPromotion: MarketPromotionPanel/);
assert.match(stats, /marketPromotion: 'market_promotion'/);
const content = loaded.exports.default().props.children({
  keyMetrics: { customerCount: 3, recordCount: 4 }, generatedAt: '2026-12-03',
  periodStats: [{ period: 'all', taskCount: 2, managerCount: 5, customerCount: 3, recordCount: 4, followUpCount: 5 }], analysisStats: [],
});
assert.equal(content.type.name, 'MarketPromotionContent');
const tree = content.type(content.props);
function elements(node) {
  return React.Children.toArray(node).flatMap(item => React.isValidElement(item) ? [item, ...elements(item.props.children)] : []);
}
const all = elements(tree);
const table = all.find(item => item.props.tableKey === 'crm_market_promotion_dashboard:all');
assert(table);
assert.equal(table.props.rows.at(-1).isSummary, true);
const cell = table.props.columns[1].render(3, { taskName: '产品A', serviceManager: '有意向', customerName: '客户甲' });
assert.equal(cell.props.moduleType, 'market_promotion');
assert.deepEqual(cell.props.filters, { period: 'all', taskName: '产品A', serviceManager: '有意向', customerName: '客户甲' });
console.log('PASS: market panel routing, task/manager/institution tree, independent totals, period cards and exact drilldown filters.');

const taskContent = content.type({ ...content.props, data: { ...content.props.data,
  taskAnalysis: [{ taskId: 8, period: 'all', name: 'AI需求调研', status: '进行中', recordCount: 3 },
    { taskId: 9, period: 'month', name: '其他期间', status: '进行中', recordCount: 2 }],
} });
const pivots = elements(taskContent).filter(node => node.type === 'MarketResearchPivot');
assert.equal(pivots.length, 1);
assert.deepEqual(pivots[0].props, { taskId: 8, period: 'all', generatedAt: '2026-12-03' });
assert(elements(taskContent).some(node => node.props.title === '市场调研推广任务统计'));
const taskSection = elements(taskContent).find(node => node.props.title === 'AI需求调研');
assert.equal(taskSection.props.compact, true);
assert.equal(taskSection.props.caption, '进行中 · 名单记录');
assert.equal(taskSection.props.summary, '3 条');
assert.equal(taskSection.props.dimension, '任务透视分析');
const workspace = { exports: {} };
new Function('require', 'module', 'exports', req('esbuild').transformSync(
  read('frontend/src/pages/Dashboard/components/DashboardWorkspace.tsx'), { loader: 'tsx', format: 'cjs', jsx: 'automatic' }).code)(name => {
  if (name === 'react' || name === 'react/jsx-runtime') return req(name);
  return new Proxy({}, { get: (_target, key) => key === '__esModule' ? true : String(key) });
}, workspace, workspace.exports);
const compactHeader = workspace.exports.DashboardSection(taskSection.props);
assert.match(compactHeader.props.className, /contract-analysis-compact/);
assert(!elements(compactHeader.props.items[0].label).some(node => node.props.className === 'contract-section-icon'));
assert.equal(elements(compactHeader.props.items[0].label).find(node => node.type === 'small').props.children.join(''), '任务透视分析');
assert.equal(compactHeader.props.items[0].children, taskSection.props.children, 'Task pivot and collapse contents are retained');
const standardHeader = workspace.exports.DashboardSection({ ...taskSection.props, compact: false });
assert.equal(standardHeader.props.className, 'contract-analysis-sections');
assert(elements(standardHeader.props.items[0].label).some(node => node.props.className === 'contract-section-icon'), 'Other dashboard sections retain their standard heading');
console.log('PASS: existing task summary retained; each selected-period task uses its own pivot.');
