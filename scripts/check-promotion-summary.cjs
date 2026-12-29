// node scripts/check-promotion-summary.cjs — targeted check and offline UI preview, no production build.
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const Module = require('node:module');
const frontend = path.resolve(__dirname, '../frontend');
const req = Module.createRequire(path.join(frontend, 'package.json'));
require.extensions['.css'] = () => {};
const publicationName = '《关于规范无交易信息的可疑交易报告报送工作的通知》银反洗中心发[2026]13号文';
const summary = [
  { promotionType: '制度升级', publicationName, followStatus: '停止跟进', customerCount: 1, dealPrice: 0, publicationCustomerCount: 3, publicationDealPrice: 50000.25 },
  { promotionType: '制度升级', publicationName, followStatus: '商务跟进', customerCount: 1, dealPrice: 50000.25, publicationCustomerCount: 3, publicationDealPrice: 50000.25 },
  { promotionType: '制度升级', publicationName, followStatus: '客服跟进', customerCount: 2, dealPrice: 0, publicationCustomerCount: 3, publicationDealPrice: 50000.25 },
  { promotionType: '制度升级', publicationName: '1104年包', followStatus: '已签署合同', customerCount: 1, dealPrice: 70000, publicationCustomerCount: 1, publicationDealPrice: 70000 },
  { promotionType: '市场推广', publicationName, followStatus: '已签署预售', customerCount: 2, dealPrice: 30000, publicationCustomerCount: 2, publicationDealPrice: 30000 },
];
const plugin = { name: 'promotion-fixture', setup(build) {
  build.onResolve({ filter: /utils\/request$/ }, () => ({ path: 'request', namespace: 'fixture' }));
  build.onLoad({ filter: /.*/, namespace: 'fixture' }, () => ({ contents: `export default {get: async (url, {params} = {}) => ({data: {
    generatedAt: '2026-11-25 12:00:00', keyMetrics: {},
    summary: ${JSON.stringify(summary)}.filter(row => row.promotionType === params?.promotionType)
  }})};` }));
} };

(async () => {
  const bundle = await req('esbuild').build({
    entryPoints: [path.join(frontend, 'src/pages/Dashboard/components/BusinessPromotionPanel.tsx')],
    bundle: true, packages: 'external', platform: 'node', format: 'cjs', write: false, plugins: [plugin],
  });
  const loaded = new Module(path.join(frontend, '__promotion-check.cjs'), module);
  loaded.paths = Module._nodeModulePaths(frontend);
  loaded._compile(bundle.outputFiles[0].text, loaded.id);
  const { promotionSummaryRows } = loaded.exports;
  const original = JSON.stringify(summary);
  const rows = promotionSummaryRows(summary);
  assert.equal(rows.length, 3, 'Separate publications and promotion types');
  assert.equal(rows[0].customerCount, 3, 'Use distinct publication customers, not sum of status counts (4)');
  assert.equal(rows[0].dealPrice, 50000.25);
  assert.equal(rows[0].followStatus, undefined, 'Total drilldown must not filter a status');
  assert.deepEqual(rows[0].children.map(row => row.followStatus), ['已签署合同', '已签署预售', '客服跟进', '商务跟进', '停止跟进']);
  assert.equal(rows[0].children[0].customerCount, 0);
  assert.equal(rows[0].children[0].dealPrice, 0);
  assert.equal(rows[0].children[2].customerCount, 2);
  assert.equal(rows[0].children[3].dealPrice, 50000.25);
  assert.equal(rows[2].promotionType, '市场推广');
  const allRows = rows.flatMap(row => [row, ...row.children]);
  assert.equal(new Set(allRows.map(row => row.key)).size, allRows.length);
  for (const row of rows) for (const child of row.children) {
    assert.equal(child.publicationName, row.publicationName);
    assert.equal(child.promotionType, row.promotionType);
  }
  const missing = promotionSummaryRows([{ ...summary[0], followStatus: '未填写' }]);
  assert.equal(missing[0].children.at(-1).followStatus, '未填写', 'Do not hide unfilled status records');
  assert.deepEqual(promotionSummaryRows([]), []);
  assert.equal(JSON.stringify(summary), original, 'Do not mutate API data');
  if (process.argv.includes('--data-only')) {
    console.log('PASS: publication grouping, distinct totals, status order, type isolation and unchanged input data (no preview).');
    return;
  }

  const out = path.resolve(__dirname, '../tmp/promotion-summary-check');
  fs.mkdirSync(out, { recursive: true });
  const browser = await req('esbuild').build({ stdin: {
    contents: `import React,{useState} from 'react'; import {createRoot} from 'react-dom/client'; import {App,ConfigProvider} from 'antd';
      import Panel from './pages/Dashboard/components/BusinessPromotionPanel';
      import {DashboardDetailProvider} from './pages/Dashboard/components/DashboardDetailContext';
      function Preview(){const [type,setType]=useState('制度升级');const [detail,setDetail]=useState(null);return <ConfigProvider><App>
        <button onClick={()=>setType('制度升级')}>制度升级</button><button onClick={()=>setType('市场推广')}>市场推广</button>
        <div className="dashboard-glass-card"><DashboardDetailProvider value={setDetail}><Panel key={type} promotionType={type}/></DashboardDetailProvider></div>
        <pre id="detail">{JSON.stringify(detail)}</pre></App></ConfigProvider>};createRoot(document.getElementById('root')).render(<Preview/>);`,
    resolveDir: path.join(frontend, 'src'), loader: 'tsx',
  }, bundle: true, platform: 'browser', format: 'iife', write: false, plugins: [plugin] });
  const css = fs.readFileSync(path.join(frontend, 'src/global.css'), 'utf8') + fs.readFileSync(path.join(frontend, 'src/pages/Dashboard/styles/dashboard.css'), 'utf8');
  fs.writeFileSync(path.join(out, 'preview.html'), '<!doctype html><html lang="zh-CN"><meta charset="utf-8"><title>推广汇总下钻验证</title><style>'+css+'body{padding:24px;background:#f5f7fa}</style><div id="root"></div><script>'+browser.outputFiles[0].text.replace(/<\/script/gi, '<\\/script')+'</script></html>');
  console.log('PASS: publication grouping, distinct totals, five ordered statuses, zero filling, type isolation, unfilled status, unique keys and empty data. Preview: tmp/promotion-summary-check/preview.html');
})().catch(error => { console.error(error); process.exitCode = 1; });
