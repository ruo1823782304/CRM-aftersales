// Run: node scripts/check-dashboard-completed-comparison.cjs
const assert = require('node:assert/strict');
const path = require('node:path');
const Module = require('node:module');

const frontend = path.resolve(__dirname, '../frontend');
const requireFrontend = Module.createRequire(path.join(frontend, 'package.json'));
const compiled = new Module(path.join(frontend, '__completed_comparison_check.cjs'), module);
compiled.paths = Module._nodeModulePaths(frontend);
compiled._compile(requireFrontend('esbuild').buildSync({
  stdin: { contents: "export { default } from './CompletedSectionTable'; export { DashboardDetailProvider } from './DashboardDetailContext';",
    resolveDir: path.join(frontend, 'src/pages/Dashboard/components'), loader: 'tsx' },
  tsconfig: path.join(frontend, 'tsconfig.json'),
  bundle: true, packages: 'external', platform: 'node', format: 'cjs', write: false,
}).outputFiles[0].text, compiled.id);

const { createElement } = requireFrontend('react');
const { renderToStaticMarkup } = requireFrontend('react-dom/server');
const table = compiled.exports.default({
  title: '已完成新签',
  thisWeekLabel: '本周签署',
  moduleType: 'contract',
  order: ['标准维护', '制度升级', '非专职商务', '持平', '缺少同期'],
  section: {
    rows: [
      { category: '标准维护', thisMonth: 100, thisYear: 16097929.73, monthYearOverYearDiff: -1, yearOverYearDiff: 3309541.62 },
      { category: '制度升级', thisYear: 1405000, yearOverYearDiff: -951800 },
      { category: '非专职商务', thisYear: 14348100, yearOverYearDiff: 296349.02 },
      { category: '持平', yearOverYearDiff: 0 },
    ],
    totalThisYear: 31851029.73,
    totalYearOverYearDiff: 2654090.64,
  },
});

const html = renderToStaticMarkup(createElement(compiled.exports.DashboardDetailProvider, { value: () => {} }, table));
const headers = [...html.matchAll(/<th\b[^>]*>(.*?)<\/th>/g)].map((match) => match[1].replace(/<[^>]+>/g, ''));
const changeIndex = headers.indexOf('年度同期变化');
assert.match(headers[changeIndex - 1], /年同期/);
assert.equal(headers[changeIndex + 1], '本年客户数');
const rows = [...html.matchAll(/<tr\b[^>]*>(<td\b.*?)<\/tr>/g)]
  .map((match) => [...match[1].matchAll(/<td\b[^>]*>(.*?)<\/td>/g)].map((cell) => cell[1]));
const plain = (html) => html.replace(/<[^>]+>/g, '');
assert.deepEqual(rows.map((row) => plain(row[changeIndex])), [
  '↑ 3,309,541.62', '↓ -951,800.00', '↑ 296,349.02', '0.00', '-', '↑ 2,654,090.64',
]);
assert.match(rows[0][changeIndex], /color:#237804/);
assert.match(rows[1][changeIndex], /color:#a8071a/);
assert.equal(plain(rows[0][changeIndex - 2]), '16,097,929.73');
assert.equal(plain(rows.at(-1)[changeIndex - 2]), '31,851,029.73');
assert.doesNotMatch(rows[0][changeIndex - 3], /[↑↓]/);
assert.match(rows[0][changeIndex - 3], /dashboard-drilldown/);
assert.equal(plain(rows[0][changeIndex - 3]), '100');
console.log('PASS: completed contracts show green increases, red decreases, and monthly drilldown without arrows');
