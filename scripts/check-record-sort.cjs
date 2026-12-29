// Run: node scripts/check-record-sort.cjs [--browser-page]
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const Module = require('node:module');
const repo = path.resolve(__dirname, '..');
const frontend = path.join(repo, 'frontend');
const frontendRequire = Module.createRequire(path.join(frontend, 'package.json'));
const esbuild = frontendRequire('esbuild');
const React = frontendRequire('react');
const { renderToStaticMarkup } = frontendRequire('react-dom/server');
const ts = frontendRequire('typescript');
require.extensions['.css'] = () => {}; // Node checks render markup; the browser check loads the real styles.

const compiled = new Module(path.join(frontend, '__record_sort_check.cjs'), module);
compiled.filename = path.join(frontend, '__record_sort_check.cjs');
compiled.paths = Module._nodeModulePaths(frontend);
compiled._compile(esbuild.buildSync({ entryPoints: [path.join(frontend, 'src/hooks/useRecordSort.tsx')],
  bundle: true, packages: 'external', platform: 'node', format: 'cjs', write: false,
}).outputFiles[0].text, compiled.filename);
const { default: useRecordSort, nextSort, compareRecordValues } = compiled.exports;

let query = nextSort({}, 'cause');
assert.deepEqual(query, { orderByColumn: 'cause', isAsc: 'asc' });
query = nextSort(query, 'cause');
assert.equal(query.isAsc, 'desc');
assert.equal(nextSort(query, 'cause').isAsc, 'asc');
assert.deepEqual(nextSort(query, 'submitTime'), { orderByColumn: 'submitTime', isAsc: 'asc' });
for (const direction of ['asc', 'desc']) {
  const values = [null, 10, '', 2, 0, undefined];
  const sorted = values.slice().sort((a, b) => compareRecordValues(a, b, direction));
  assert.deepEqual(sorted.slice(0, 3), direction === 'asc' ? [0, 2, 10] : [10, 2, 0]);
  assert.ok(sorted.slice(3).every(value => value == null || value === ''));
}
assert.ok(compareRecordValues(new Date('2026-02-01'), new Date('2026-10-01'), 'asc') < 0);
assert.ok(compareRecordValues('原因甲', '原因甲', 'desc') === 0);
assert.equal(compareRecordValues('原因甲', '原因乙', 'asc'), '原因甲'.localeCompare('原因乙', 'zh-CN'));
let sorting;
renderToStaticMarkup(React.createElement(() => { sorting = useRecordSort(() => {}); return null; }));
const oldRequest = sorting.beginRequest();
assert.equal(oldRequest(), true);
const currentRequest = sorting.beginRequest();
assert.equal(oldRequest(), false, 'An older request must not commit rows or clear loading');
assert.equal(currentRequest(), true);
const header = () => ({ width: 123, onResize() {} });
const source = [{ title: '原因', dataIndex: 'cause', onHeaderCell: header },
  { title: '角色', key: 'roles' }, { title: '操作', dataIndex: 'operate' },
  { title: '序号', key: 'index' }, { title: '编辑', dataIndex: 'edit', sorter: false }];
const columns = sorting.columns(source);
assert.equal(columns[0].title.type, 'span');
const sortButton = columns[0].title.props.children[0];
assert.equal(sortButton.type, 'button');
assert.equal(sortButton.props.type, 'button');
const markup = renderToStaticMarkup(columns[0].title);
assert.ok(markup.includes('crm-column-sort-icons') && !markup.includes('↕'), 'Use compact carets, never long text arrows');
assert.equal(columns[0].onHeaderCell({}).width, 123, 'Keep resize handlers');
assert.equal(columns[0].onHeaderCell({})['aria-sort'], 'none');
assert.equal(columns[1].title.type, 'span', 'Render-only data columns are sortable');
assert.equal(nextSort({ columnFilters: '{"focus":["已超期"]}' }, 'cause').columnFilters, '{"focus":["已超期"]}', 'Sorting keeps column filters');
for (let i = 2; i < 5; i++) assert.equal(columns[i], source[i], 'Utility/edit columns stay unchanged');
assert.equal(source[0].title, '原因', 'Do not mutate shared column definitions');

// Main record tables; modal/detail/statistical tables deliberately do not opt in.
const coverage = {
  'BusinessLead/List': 1, 'BusinessLead/SigningChange': 1, 'BusinessPromotion/List': 1, 'BusinessPromotion/BidInfo': 1, 'BusinessPromotion/Task': 2,
  'Contract/List': 1, 'Contract/Anomaly': 1, 'Invoice/List': 1, 'Invoice/Anomaly': 1, 'Invoice/Change': 1,
  'Payment/List': 1, 'Payment/Anomaly': 1, 'Payment/Change': 1, 'Issue/List': 1, 'Issue/Anomaly': 1,
  'Patch/List': 1, 'Patch/Anomaly': 1, 'Patch/PatchTask': 2, 'CustomerCare/ServiceList': 1,
  'CustomerCare/ServiceAnomaly': 1, 'CustomerCare/ServiceDone': 1, 'ProjectHandover/List': 1, 'ProjectHandover/Anomaly': 1,
  'Mojiadi/List': 1, 'Todo/index': 1, 'TaskDispatch/index': 2, 'TaskSummary/ProjectForecastTracking': 1,
  'TaskSummary/SignForecast': 1, 'TaskSummary/CompletedSummary': 1, 'Settings/UserManagement': 1, 'Settings/RoleManagement': 1,
  'Settings/CustomerManagement': 1, 'Settings/OperationLog': 1,
};
let tables = 0;
for (const [name, expected] of Object.entries(coverage)) {
  const file = path.join(frontend, 'src/pages', name + '.tsx');
  const text = fs.readFileSync(file, 'utf8');
  const ast = ts.createSourceFile(file, text, ts.ScriptTarget.Latest, true, ts.ScriptKind.TSX);
  let count = 0;
  function visit(node) {
    if (ts.isJsxOpeningElement(node) || ts.isJsxSelfClosingElement(node)) {
      const attrs = node.attributes.properties;
      const enabled = attrs.some(attr => attr.name?.getText(ast) === 'recordSort')
        || attrs.some(attr => attr.name?.getText(ast) === 'columns' && attr.initializer?.getText(ast).includes('sorting.columns('));
      if (enabled) count++;
    }
    ts.forEachChild(node, visit);
  }
  visit(ast);
  assert.equal(count, expected, name + ' must cover main tables only');
  tables += count;
}
console.log(`Record sort checks passed: direction cycle, types, stale responses, keyboard headers, ${tables} main tables in ${Object.keys(coverage).length} files`);

if (process.argv.includes('--browser-page')) {
  const out = path.join(repo, 'tmp/record-sort-browser');
  fs.mkdirSync(out, { recursive: true });
  esbuild.buildSync({ stdin: { resolveDir: frontend, sourcefile: 'record-sort-browser.tsx', loader: 'tsx', contents: `
    import React, {useEffect, useState} from 'react';
    import {createRoot} from 'react-dom/client';
    import '@douyinfe/semi-ui/react19-adapter';
    import {Table} from 'antd';
    import './src/global.css';
    import {FieldRuleContext} from './src/contexts/FieldRuleContext';
    import FreezableTable from './src/components/FreezableTable';
    import useRecordSort from './src/hooks/useRecordSort';
    const data = Array.from({length:65}, (_,i) => ({id:i+1,cause:i%7?'原因'+String(65-i).padStart(2,'0'):null,submitTime:new Date(Date.UTC(2026,0,1,0,65-i)).toISOString(),retainDays:65-i}));
    const base = [{title:'原因',dataIndex:'cause',width:150},{title:'提出时间',dataIndex:'submitTime',width:240},{title:'问题留存时间',dataIndex:'retainDays',width:150},{title:'操作',key:'action',render:()=>'-',width:80}];
    function Demo({kind}) {
      const [page,setPage]=useState(2), [rows,setRows]=useState(data.slice(20,40)), [loading,setLoading]=useState(false);
      const [hidden,setHidden]=useState(false), [frozen,setFrozen]=useState(false), [selected,setSelected]=useState([]);
      const sorting=useRecordSort(()=>setPage(1));
      const columns=hidden?base.filter(c=>c.dataIndex!=='cause'):base;
      useEffect(()=>{sorting.ensureVisible(columns)},[hidden]);
      useEffect(()=>{const current=sorting.beginRequest();setLoading(true);setTimeout(()=>{if(!current())return;setRows(sorting.sortRows(data).slice((page-1)*20,page*20));setLoading(false)},sorting.query.orderByColumn==='cause'?150:5)},[page,sorting.query]);
      return <section id={kind}><h2>{kind}</h2><output>{JSON.stringify({...sorting.query,page,selected})}</output>
        <button onClick={()=>setHidden(!hidden)}>隐藏/显示原因</button><button onClick={()=>setFrozen(!frozen)}>切换冻结</button><button onClick={sorting.reset}>重置</button>
        {kind==='semi'?<FreezableTable recordSort={sorting} columns={columns} freezeOptions={[{label:'原因',value:'cause'}]} frozenColumnKeys={frozen?['cause']:[]} scrollX={700} topOffset={0} dataSource={rows} rowKey="id" loading={loading} rowSelection={{selectedRowKeys:selected,onChange:setSelected}} pagination={{current:page,pageSize:20,total:65,onChange:setPage}}/>
        :<Table columns={sorting.columns(columns)} dataSource={rows} rowKey="id" loading={loading} rowSelection={{selectedRowKeys:selected,onChange:setSelected}} pagination={{current:page,pageSize:20,total:65,onChange:setPage}}/>}</section>
    }
    createRoot(document.getElementById('root')).render(<FieldRuleContext.Provider value={{fields:{},refresh:async()=>{},filterOptions:{cause:['原因01','原因02','原因03','原因04']}}}><Demo kind="semi"/><Demo kind="antd"/></FieldRuleContext.Provider>);
  ` }, bundle: true, outfile: path.join(out, 'browser.js'), format: 'iife', platform: 'browser', minify: true });
  fs.writeFileSync(path.join(out, 'index.html'), '<!doctype html><html lang="zh-CN"><meta charset="utf-8"><title>记录列表排序检查</title><link rel="stylesheet" href="browser.css"><style>body{font:14px "Microsoft YaHei",sans-serif;padding:24px}section{margin-bottom:30px}output{display:block}</style><div id="root"></div><script src="browser.js"></script></html>');
  console.log('Isolated browser check: ' + path.join(out, 'index.html'));
}
