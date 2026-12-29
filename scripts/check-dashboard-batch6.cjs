// node scripts/check-dashboard-batch6.cjs — no production build or business writes.
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const Module = require('node:module');
const root = path.resolve(__dirname, '..');
const frontend = path.join(root, 'frontend');
const req = Module.createRequire(path.join(frontend, 'package.json'));
const out = path.join(root, 'tmp/dashboard-batch6-check');
fs.mkdirSync(out, { recursive: true });
require.extensions['.css'] = () => {};
const React = req('react');
const { renderToStaticMarkup } = req('react-dom/server');

const fixtureSource = `
const generatedAt = '2026-11-25 12:34:56';
export default { get: async (url, { params = {} } = {}) => {
  if (url === '/getInfo') return { permissions: ['*:*:*'] };
  if (url === '/crm/forecast/analysis/diff/detail') return {data:[]};
  if (url === '/crm/completed/latest') return {data:null};
  if (url === '/crm/dashboard/detail') {
    const columns = [
      {key:'customerName',title:'客户名称'}, {key:'invoiceDueDate',title:'应开票时间'},
      {key:'expectedInvoiceTime',title:'预计开票时间'}, {key:'expectedChangeTime',title:'预计变更时间'},
      {key:'changeReason',title:'变更原因'}, {key:'changeCount',title:'变更次数'}];
    return {data:{columns, rows:Array.from({length:55}, (_,id)=>({id,customerName:'长客户名称与产品说明'.repeat(5),invoiceDueDate:'2026-11-25 12:30:00',expectedInvoiceTime:'2026-12-01',changeReason:'<script>文本不能执行</script>',changeCount:2})),total:55}};
  }
  return {data:{generatedAt, keyMetrics:{forecastAmount:30},
    currentMonth:'2026-11', rows:[], total:[],
    forecast:[{focus:'2周',estimatedAmount:30,needChange:'无需变更',amount:30,customerCount:1,roundCount:1},{focus:'小计',needChange:'无需变更',amount:30,customerCount:1,roundCount:1}],
    statusSummary:[{status:'已解决',count:2}], byManager:[{manager:'客服甲',resolved:2}],
    periodTotals:{weekShouldPush:3}, overallStats:{},
    customerVersionStats:[{patchVersion:'V1',weekShouldPush:3}],
    patchModuleStats:[{productModule:'制度',weekPatchCount:1}], versionStats:[{productModule:'制度',patchVersion:'V1',weekPatchCount:1}],
    customerStats:[{customerName:'客户甲',weekShouldPush:3}],
    pendingChanges:[{id:1,customerName:'测试客户',changeRound:'编号01'}],
    nextWeekByCustomer:[{customerName:'测试客户',amount:30}],
    managerStats:[{manager:'客服甲',serviceManager:'客服甲',weekCount:1}],
    statusStats:[{adjustType:'本周新增',status:'已打回',projectName:'测试项目',count:1}],
    summary:[{promotionType:params.promotionType,publicationName:'测试发文',followStatus:'客服跟进',customerCount:1}],
    moduleStats:[{serviceType:'回访',expected:2}], progressByManager:[{responsible:'客服甲'}],
    analysisStats:[{statusCategory:'意向沟通',count:2}], statusCategoryStats:[{statusCategory:'意向沟通',count:2}],
    dimensionStats:[{dimension:'person',dimensionValue:'客服甲',count:2}]}};
}};`;
const plugin = { name: 'batch6-fixture', setup(build) {
  build.onResolve({ filter: /utils\/request$/ }, () => ({ path: 'request', namespace: 'fixture' }));
  build.onLoad({ filter: /.*/, namespace: 'fixture' }, () => ({ contents: fixtureSource }));
} };

(async () => {
  const bundle = await req('esbuild').build({ stdin: {
    contents: `export {default as Table} from './pages/Dashboard/components/DashboardTable';
      export {default as Metrics} from './pages/Dashboard/components/DashboardMetricCards';
      export {loadDepartmentReport} from './pages/AiAgent/departmentReportData';
      export {buildReportHtml} from './pages/AiAgent/departmentReportHtml';`,
    resolveDir: path.join(frontend, 'src'), loader: 'ts',
  }, bundle: true, packages: 'external', platform: 'node', format: 'cjs', write: false, plugins: [plugin] });
  const loaded = new Module(path.join(frontend, '__batch6.cjs'), module);
  loaded.paths = Module._nodeModulePaths(frontend);
  loaded._compile(bundle.outputFiles[0].text, loaded.id);
  const { Table, Metrics, loadDepartmentReport, buildReportHtml } = loaded.exports;
  const saved = new Map([
    ['crm_dashboard_widths:grouped', JSON.stringify({ name: 321, amount: 222, removed: 999, new: -1, text: '400' })],
    ['crm_dashboard_widths:other', JSON.stringify({ name: 444 })],
  ]);
  global.localStorage = { getItem: key => saved.get(key) };
  const columns = [{ title: '名称', dataIndex: 'name', key: 'name', fixed: 'left' },
    { title: '分组', children: [{ title: '金额', dataIndex: 'amount', key: 'amount' }, { title: '新增列', dataIndex: 'new' }] }];
  const render = (tableKey, columns) => renderToStaticMarkup(React.createElement(Table, { tableKey, columns, pagination: false, dataSource: [{ key: 1, name: '长文本', amount: 1 }] }));
  const html = render('grouped', columns);
  assert.equal((html.match(/role="separator"/g) || []).length, 3, 'Only leaf headers resize');
  assert.match(html, /width:321px/); assert.match(html, /width:222px/); assert.match(html, /width:160px/);
  assert.doesNotMatch(html, /width:999px/);
  assert.match(render('other', columns), /width:444px/);
  assert.match(render('grouped', [columns[1], {...columns[0], title:'改名'}]), /width:321px/);
  for (const invalid of ['{', 'null', '[]', '"text"', '{"name":-1,"amount":"400"}']) {
    saved.set('crm_dashboard_widths:bad', invalid);
    const html = render('bad', columns);
    assert.match(html, /width:160px/);
    assert.doesNotMatch(html, /width:-1px|width:400px/);
  }
  const metric = stamp => renderToStaticMarkup(React.createElement(Metrics, { generatedAt: stamp, metrics: [{ key:'a',label:'测试',value:1 }] }));
  assert.match(metric('2026-11-24T17:30:15Z'), /统计生成日期：2026-11-25/);
  assert.doesNotMatch(metric('2026-11-24 10:20:30'), /10:20:30/);
  assert.match(metric(undefined), /统计生成日期：-/);
  const snapshot = await loadDepartmentReport();
  const tables = snapshot.report.sections.flatMap(section => section.groups.flatMap(group => group.tables));
  assert.equal(new Set(tables.map(table => table.id)).size, tables.length);
  for (const table of tables.filter(table => table.columns)) {
    assert.equal(table.columnKeys.length, table.columns.length, table.id);
    assert.equal(new Set(table.columnKeys).size, table.columns.length, table.id);
  }
  const details = Object.fromEntries(await Promise.all([...snapshot.drills].map(async ([id, drill]) => [id, await drill.load()])));
  for (const detail of Object.values(details)) assert.equal(detail.columnKeys.length, detail.columns.length);
  const template = fs.readFileSync(path.join(frontend, 'src/pages/AiAgent/departmentReport.html'), 'utf8');
  const report = {...snapshot.report, date:'2026-11-24', generatedAt:'2026-11-24T09:00:00Z', columnWidths:{'forecast/invoice':{label:310}}};
  const reportHtml = buildReportHtml(template, report, details);
  assert.doesNotThrow(() => new Function(/<script>(.*?)<\/script>/s.exec(reportHtml)[1]));
  assert(!reportHtml.includes('<script>文本不能执行</script>'));
  assert.match(reportHtml, /"date":"2026-11-24"/);
  fs.writeFileSync(path.join(out, 'report.html'), reportHtml);
  const componentDir = path.join(frontend, 'src/pages/Dashboard/components');
  let callers = 0;
  for (const file of fs.readdirSync(componentDir).filter(file => file.endsWith('.tsx') && file !== 'DashboardTable.tsx')) {
    const source = fs.readFileSync(path.join(componentDir, file), 'utf8');
    if (/<Table(?:<[^>]+>)?\s/.test(source)) {
      assert(source.includes("import Table from './DashboardTable'"), file);
      assert.equal((source.match(/<Table(?:<[^>]+>)?\s/g) || []).length, (source.match(/<Table(?:<[^>]+>)? tableKey=/g) || []).length, file);
      callers++;
    }
  }
  const browser = await req('esbuild').build({ stdin: {
    contents: `import React,{useState} from 'react'; import {createRoot} from 'react-dom/client'; import {MemoryRouter} from 'react-router-dom'; import {App} from 'antd';
      import Table from './pages/Dashboard/components/DashboardTable';
      import ModuleStatsCard from './pages/Dashboard/components/ModuleStatsCard';
      import {DashboardDetailDrawer} from './pages/Dashboard/components/DashboardDetailDrawer';
      import DepartmentReport from './pages/AiAgent/DepartmentReport';
      const columns=${JSON.stringify(columns)};
      function Preview(){const [detail,setDetail]=useState(null);const [report,setReport]=useState(false);return <App><MemoryRouter>
        <button id="toggle-report" onClick={()=>setReport(!report)}>部门汇报</button>
        {report?<DepartmentReport/>:<><Table tableKey="grouped" columns={columns} dataSource={[{key:1,name:'长文本'.repeat(50),amount:12,children:[{key:2,name:'展开行',amount:3}]}]} defaultExpandAllRows pagination={false}/>
        <ModuleStatsCard onOpenDetail={setDetail}/><DashboardDetailDrawer request={detail} onClose={()=>setDetail(null)}/></>}
      </MemoryRouter></App>};createRoot(document.getElementById('root')).render(<Preview/>);`,
    resolveDir: path.join(frontend, 'src'), loader: 'tsx',
  }, bundle: true, platform: 'browser', format: 'iife', write: false, outfile: path.join(out, 'preview.js'), plugins: [plugin], loader: { '.html':'text' } });
  const css = fs.readFileSync(path.join(frontend, 'src/global.css'), 'utf8') + fs.readFileSync(path.join(frontend, 'src/pages/Dashboard/styles/dashboard.css'), 'utf8');
  fs.writeFileSync(path.join(out, 'preview.html'), '<!doctype html><meta charset="utf-8"><style>'+(browser.outputFiles.find(file => file.path.endsWith('.css'))?.text || '')+css+'body{padding:20px;background:#f5f7fa}.ai-agent-department-report iframe{width:98vw;height:92vh;border:0}</style><div id="root"></div><script>'+browser.outputFiles.find(file => file.path.endsWith('.js')).text.replace(/<\/script/gi, '<\\/script')+'</script>');
  console.log(`PASS: ${callers} table callers; grouped leaf widths, isolation, schema changes, invalid storage, Shanghai dates, report metadata and offline snapshot. Preview: tmp/dashboard-batch6-check/preview.html`);
})().catch(error => { console.error(error); process.exitCode = 1; });
