import assert from 'node:assert/strict';
import { fileURLToPath } from 'node:url';
import { build } from '../frontend/node_modules/esbuild/lib/main.js';

const { outputFiles } = await build({
  stdin: {
    contents: "export { computePivot, getPivotDetails } from './pivotEngine'; export { normalizeConfig, EMPTY_CONFIG, CHART_TYPE_LABELS } from './types';",
    resolveDir: fileURLToPath(new URL('../frontend/src/components/PivotTable/', import.meta.url)),
    loader: 'ts',
  },
  bundle: true,
  format: 'esm',
  write: false,
});
const { computePivot, getPivotDetails, normalizeConfig, EMPTY_CONFIG, CHART_TYPE_LABELS } = await import('data:text/javascript;base64,' + Buffer.from(outputFiles[0].contents).toString('base64'));
const data = [
  { focus: '2周', amount: 100 },
  { focus: '4周', amount: 200 },
  { focus: '6周', amount: 300 },
];
const config = {
  rows: [{ field: 'focus', title: '预测周期', type: 'string' }],
  cols: [],
  values: [{ field: 'amount', title: '金额', agg: 'sum' }],
  filters: [],
  slicers: [{ field: 'focus', title: '预测周期', multiple: true, selected: ['2周', '4周'] }],
};

for (const [selection, names, total] of [
  [['2周', '4周'], ['2周', '4周'], 300],
  [[], ['2周', '4周', '6周'], 600],
]) {
  config.slicers[0].selected = selection;
  const result = computePivot(data, config);
  const rows = result.dataSource.filter(row => !row._isGrandTotal);
  assert.deepEqual(rows.map(row => row._row_focus), names);
  assert.equal(result.dataSource.find(row => row._isGrandTotal).amount, total);
  assert.deepEqual(result.chartData.map(row => row.name), names);
}
console.log('PASS: forecast cycle selection and clearing update the pivot table, total, and chart');

for (const slicerValues of [[], ['2周'], ['2周', '4周']]) for (const filterValues of [[], ['4周'], ['2周', '4周']]) {
  const legacy = { ...config, viewMode: 'split',
    slicers: [{ field: 'focus', title: '预测周期', multiple: true, selected: slicerValues }],
    filters: [{ field: 'focus', values: filterValues }],
  };
  const original = JSON.stringify(legacy);
  const migrated = normalizeConfig(legacy, config.rows);
  assert.deepEqual(migrated.filters, []);
  assert.equal(migrated.viewMode, 'table');
  assert(migrated.slicers.every(slicer => slicer.title === '预测周期'));
  const before = computePivot(data, legacy), after = computePivot(data, migrated);
  assert.deepEqual(after.dataSource, before.dataSource, 'Moving filters into slicers preserves AND, including disjoint selections');
  assert.deepEqual(after.chartData, before.chartData);
  assert.deepEqual(normalizeConfig(migrated, config.rows), migrated, 'Repeated loads must not duplicate filters');
  assert.equal(JSON.stringify(legacy), original, 'Migration does not mutate saved config');
}
assert.equal(EMPTY_CONFIG.viewMode, 'table');
assert.equal(EMPTY_CONFIG.chartType, 'pie');
assert.deepEqual(Object.keys(CHART_TYPE_LABELS), ['pie', 'bar', 'line', 'stackedBar', 'area']);
assert.equal(normalizeConfig({ viewMode: 'chart', chartType: 'line' }).chartType, 'line', 'An explicitly saved chart type survives reload');
console.log('PASS: legacy filter migration preserves results and repeated-field constraints; split becomes data; pie defaults and chart order.');

const countConfig = normalizeConfig({
  rows: [{ field: 'replace', title: '是否有计划替换', type: 'string' }],
  values: [{ field: 'institution', title: '机构名称', agg: 'count' }],
});
const countData = Array.from({ length: 20 }, (_, i) => ({ replace: i < 3 ? '' : '否', institution: '同名机构' }));
const countResult = computePivot(countData, countConfig);
assert.deepEqual(countResult.dataSource.map(row => [row._row_replace, row.institution]), [['(空)', 3], ['否', 17], ['总计', 20]]);
assert.equal(countResult.columns[1].render(null, countResult.dataSource[2]), '20');
assert.equal(countResult.columns[1].className, 'pivot-number-cell');
const groupedResult = computePivot(countData, { ...countConfig, cols: [{ field: 'institution', title: '机构名称', type: 'string' }] });
assert.equal(groupedResult.columns[1].className, 'pivot-number-cell');
assert.equal(groupedResult.columns[1].title, '同名机构');
assert.equal(groupedResult.columns[1].children, undefined, 'Single-metric columns omit the repeated metric header');
assert.equal(groupedResult.dataSource.at(-1)['同名机构__institution'], 20);
console.log('PASS: repeated institution records retain 3/17/20 counts, empty labels and integer formatting; flat/grouped metric columns carry numeric alignment.');

const matrixData = [
  { replace: '否', manager: '甲', amount: 100 },
  { replace: '否', manager: '甲', amount: 100 },
  { replace: '', manager: '乙', amount: 200 },
];
const matrixConfig = { ...countConfig, cols: [{ field: 'manager', title: '客户经理', type: 'string' }],
  values: [{ field: 'manager', title: '客户经理', agg: 'count' }] };
const matrix = computePivot(matrixData, matrixConfig);
const a = matrix.columns.find(column => column.title === '甲'), b = matrix.columns.find(column => column.title === '乙');
assert(a && b && !a.children && !b.children);
const no = matrix.dataSource.find(row => row._row_replace === '否');
const empty = matrix.dataSource.find(row => row._row_replace === '(空)');
const original = JSON.stringify(matrix.dataSource);
assert.equal(no[a.dataIndex], 2);
assert.equal(empty[b.dataIndex], 1);
assert.equal(a.onCell, undefined, 'Plain grid cells no longer apply heat backgrounds');
assert.equal(b.onCell, undefined);
assert.equal(b.render(null, no), '0', 'Zero remains visible');
assert.equal(JSON.stringify(matrix.dataSource), original, 'Cell presentation does not mutate values');

const multiple = computePivot(matrixData, { ...matrixConfig, values: [...matrixConfig.values, { field: 'amount', title: '金额', alias: '收入', agg: 'sum' }] });
assert.equal(multiple.columns[1].children.length, 2, 'Multiple metrics retain their second header row');
assert.deepEqual(multiple.columns[1].children.map(column => column.title), ['客户经理(计数)', '收入(求和)']);
const managerA = multiple.columns.find(column => column.title === '甲').children;
const noMultiple = multiple.dataSource.find(row => row._row_replace === '否');
assert.equal(managerA[0].render(null, noMultiple), '2');
assert.equal(managerA[1].render(null, noMultiple), '200.00');
assert(managerA.every(column => !column.onCell), 'Multiple metrics also retain plain cell backgrounds');
const implicit = computePivot(matrixData, { ...matrixConfig, values: [] });
assert(implicit.columns.slice(1).every(column => !column.children && column.dataIndex.endsWith('__count')));
const plain = computePivot(matrixData, { ...matrixConfig, cols: [] });
assert.equal(plain.columns[1].title, '客户经理(计数)', 'Without column groups the metric header remains');
const percentage = computePivot(matrixData, { ...matrixConfig, values: [{ ...matrixConfig.values[0], showAs: 'pctOfTotal' }] });
assert.equal(percentage.columns.find(column => column.title === '甲').render(null, percentage.dataSource.find(row => row._row_replace === '否')), '66.67%');
assert.deepEqual(percentage.chartData.map(row => row.name), matrix.chartData.map(row => row.name));
console.log('PASS: flat single/implicit metrics, grouped multiple metrics, plain cell backgrounds, zeros and percentage formatting.');

const drillData = [
  { id: 1, region: '东 | 区', customer: 'A', manager: '甲 | 乙', kind: '标', focus: '是', amount: 10 },
  { id: 2, region: '东 | 区', customer: 'B', manager: '甲 | 乙', kind: '标', focus: '是', amount: -10 },
  { id: 3, region: '东 | 区', customer: 'A', manager: '丙', kind: '增', focus: '否', amount: 200 },
  { id: 4, region: '', customer: null, manager: undefined, kind: '标', focus: '是', amount: 0 },
  { id: 5, region: '东 | 区', customer: 'C', manager: '甲 | 乙', kind: '标', focus: '否', amount: 300 },
];
const drillConfig = normalizeConfig({
  rows: [{ field: 'region', title: '区域', type: 'string' }, { field: 'customer', title: '客户', type: 'string' }],
  cols: [{ field: 'manager', title: '经理', type: 'string' }, { field: 'kind', title: '类别', type: 'string' }],
  values: [{ field: 'amount', title: '金额', agg: 'sum' }],
  filters: [{ field: 'kind', values: ['标'] }],
  slicers: [{ field: 'focus', title: '状态', multiple: true, selected: ['是'] }],
});
const ids = (path, column) => getPivotDetails(drillData, drillConfig, path, column).map(row => row.id);
assert.deepEqual(ids(['东 | 区'], '甲 | 乙 | 标'), [1, 2], 'Parent subtotals include descendants and preserve delimiters inside values');
assert.deepEqual(ids(['东 | 区', 'A'], '甲 | 乙 | 标'), [1]);
assert.deepEqual(ids([], '甲 | 乙 | 标'), [1, 2], 'Grand total retains the clicked column');
assert.deepEqual(ids([]), [1, 2, 4], 'Whole-table scope retains slicers and legacy filters');
assert.deepEqual(ids(['(空)', '(空)'], '(空) | 标'), [4]);
assert.deepEqual(ids(['不存在'], '甲 | 乙 | 标'), []);
assert.deepEqual(ids(['东 | 区', 'A', '越界']), []);
assert.equal(getPivotDetails(drillData, drillConfig, ['东 | 区'])[0], drillData[0], 'Details retain original records');
const drillResult = computePivot(drillData, drillConfig);
const zeroColumn = drillResult.columns.find(column => column.title === '甲 | 乙 | 标');
assert.equal(zeroColumn.pivotColumnKey, '甲 | 乙 | 标');
assert.equal(drillResult.dataSource.find(row => row._row_region === '东 | 区')[zeroColumn.dataIndex], 0);
assert.equal(ids(['东 | 区'], zeroColumn.pivotColumnKey).length, 2, 'Zero sums can still have matching records');
assert.deepEqual(getPivotDetails(drillData, { ...drillConfig, cols: [], slicers: [
  ...drillConfig.slicers, { field: 'focus', title: '状态', multiple: true, selected: ['否'] },
] }, []), [], 'Repeated-field criteria retain AND semantics in details');
console.log('PASS: pivot drilldown matches rows/columns, totals, nested groups, blank values, delimiters, zero sums and intersecting criteria.');
