// Run: node scripts/check-patch-statistics-tabs.cjs — no build, server or database writes.
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const Module = require('node:module');
const req = Module.createRequire(path.resolve(__dirname, '../frontend/package.json'));
const React = req('react');
const ts = req('typescript');
const source = fs.readFileSync(path.resolve(__dirname, '../frontend/src/pages/Dashboard/components/PatchPanel.tsx'), 'utf8');
const compiled = ts.transpileModule(source, {
  compilerOptions: { module: ts.ModuleKind.CommonJS, jsx: ts.JsxEmit.React, esModuleInterop: true },
}).outputText;
const data = {
  periodTotals: { weekShouldPush: 3, weekPatchCount: 1, yearShouldPush: 4, yearPushed: 3 },
  customerVersionStats: [{ patchVersion: 'V1', weekShouldPush: 3 }],
  patchModuleStats: [{ productModule: '制度', weekShouldPush: 3, weekPatchCount: 1, yearShouldPush: 3, yearPushed: 2 },
    { productModule: '报送', weekShouldPush: 0, weekPatchCount: 0, yearShouldPush: 1, yearPushed: 1 }],
  versionStats: [{ productModule: '制度', patchVersion: 'V1', weekShouldPush: 3, weekPatchCount: 1, yearShouldPush: 3, yearPushed: 2 },
    { productModule: '报送', patchVersion: 'V1', weekShouldPush: 0, weekPatchCount: 0, yearShouldPush: 1, yearPushed: 1 },
    { productModule: '报送', patchVersion: '未填写', weekShouldPush: 0, weekPatchCount: 0 }],
  customerStats: Array.from({ length: 21 }, (_, i) => ({ customerName: `客户${i + 1}`, weekShouldPush: i === 0 ? 3 : 0 })),
};
const Table = Object.assign(() => null, { Summary: Object.assign(() => null, { Row: 'SummaryRow', Cell: 'SummaryCell' }) });
const labels = ['按推送任务维度统计', '按补丁发版情况统计', '按具体客户统计'];
const dimensions = ['customer', 'patch', 'execution'];
function find(tree, type) {
  if (!React.isValidElement(tree)) return [];
  return [...(tree.type === type ? [tree] : []), ...React.Children.toArray(tree.props.children).flatMap(child => find(child, type))];
}
for (const [index, dimension] of dimensions.entries()) {
  let stateIndex = 0;
  let changed;
  let exported;
  const exports = {};
  const mocks = {
    react: { __esModule: true, default: React, useEffect() {}, useState: () => [[data, false, false, dimension][stateIndex++], value => { changed = value; }] },
    antd: { Alert: 'Alert', Button: 'Button', Segmented: 'Segmented', Spin: 'Spin' },
    './DashboardTable': Table,
    './DashboardMetricCards': 'Metrics', './DashboardDrilldown': 'Drilldown',
    './AnomalyStatsTable': 'Anomalies', './SectionHeader': 'SectionHeader',
    './DashboardLabel': 'Label',
    './DashboardDetailContext': { useDashboardDetail: () => () => {} },
    '../utils/exportTable': { exportTableToCsv: (...args) => { exported = args; } },
    '../../../api/dashboard': { getPatchStats: () => { throw new Error('Unexpected API call'); } },
  };
  new Function('require', 'exports', compiled)(name => {
    assert.ok(name in mocks, `Unexpected import: ${name}`);
    return mocks[name];
  }, exports);
  assert.match(exports.patchPeriodNote(data), /按下发通知时间（空时取创建时间）归属/);
  const tree = exports.default();
  const [header] = find(tree, 'SectionHeader');
  assert.equal(find(tree, 'SectionHeader').length, 1, 'Customer statistics share the same card');
  assert.equal(header.props.title, '补丁推送统计');
  const [switcher] = find(tree, 'Segmented');
  assert.deepEqual(switcher.props.options.map(option => option.label), labels);
  assert.deepEqual(switcher.props.options.map(option => option.value), dimensions);
  assert.equal(switcher.props.value, dimension);
  switcher.props.onChange(dimensions[(index + 1) % 3]);
  assert.equal(changed, dimensions[(index + 1) % 3]);
  const card = find(tree, 'div').find(node => node.props.className === 'chart-container');
  const children = React.Children.toArray(card.props.children);
  assert.equal(children[0].type, 'SectionHeader');
  assert.equal(children[1].type, 'div', 'The dimension switcher is on its own line');
  const tables = find(tree, Table);
  assert.equal(tables.length, 1, 'Only the selected dimension is displayed');
  const table = tables[0].props;
  assert.equal(table.columns.length, dimension === 'patch' ? 4 : dimension === 'customer' ? 8 : 10);
  assert.equal(table.columns[0].title, dimension === 'execution' ? '客户名称' : '模块大类／补丁版本号');
  assert.equal(table.dataSource[0].label, dimension === 'execution' ? '客户1' : '制度');
  const filters = table.columns[1].render(3, table.dataSource[0]).props.filters;
  assert.equal(filters.period, 'week');
  assert.equal(filters[dimension === 'execution' ? 'customerName' : 'productModule'], dimension === 'execution' ? '客户1' : '制度');
  header.props.onExport();
  assert.ok(exported[0].endsWith(labels[index]));
  assert.equal(exported[1].length, table.columns.length);
  assert.equal(exported[1][0].get(exported[2][0]), table.dataSource[0].label);
  assert.equal(exported[2].at(-1).label, dimension === 'execution' ? '合计' : '汇总');
  if (dimension === 'execution') {
    assert.equal(table.dataSource.length, 21);
    assert.equal(table.pagination.defaultPageSize, 20);
    assert.deepEqual(table.pagination.pageSizeOptions, [20, 50, 100]);
    assert.equal(find(table.summary(), 'SummaryCell').length, 10);
    assert.equal(exported[2].length, 22, 'Export includes all customers and totals');
  } else {
    assert.equal(table.pagination, false);
    assert.equal(table.expandable.defaultExpandAllRows, undefined, 'Modules start collapsed');
    assert.equal(table.dataSource[0].children[0].label, 'V1');
    assert.equal(table.dataSource[0].patchVersionCount, 1);
    assert.equal(table.dataSource[1].patchVersionCount, 1, 'Blank versions do not count');
    assert.equal(table.dataSource.at(-1).patchVersionCount, 1, 'Total versions are deduplicated across modules');
    assert.equal(table.dataSource.at(-1).isSummary, true);
    assert.equal(exported[2][1].label, '制度 / V1');
    const versionFilters = table.columns[1].render(3, table.dataSource[0].children[0]).props.filters;
    assert.equal(versionFilters.productModule, '制度');
    assert.equal(versionFilters.patchVersion, 'V1', 'Version drilldown retains its parent module');
    assert.equal(find(table.columns[0].render('制度', table.dataSource[0]), 'span').length, 1);
    if (dimension === 'customer') {
      assert.equal(table.columns[2].render(1, table.dataSource[0]).props.filters.pushStatus, 'not_pushed');
      assert.equal(table.columns.at(-1).render(null, table.dataSource[0]), '66.7%');
      assert.equal(table.columns.at(-1).render(null, table.dataSource.at(-1)), '75.0%');
      assert.equal(table.columns.at(-1).render(null, { yearShouldPush: 0, yearPushed: 0 }), '-');
      assert.equal(exported[1].at(-1).get(exported[2].at(-1)), '75.0%');
    }
  }
}
console.log('PASS: three patch dimensions, module/version hierarchy, version counts, rates, drilldown filters, customer pagination, totals and exports');
