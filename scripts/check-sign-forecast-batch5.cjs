const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const Module = require('node:module');
const req = Module.createRequire(path.resolve('frontend/package.json'));
const directory = path.resolve('tmp/sign-forecast-batch5-check');
fs.mkdirSync(directory, { recursive: true });

(async () => {
  const calls = [];
  globalThis.forecastCheckRequest = {
    post: async (...args) => { calls.push(['post', ...args]); return { data: {} }; },
    get: async (...args) => { calls.push(['get', ...args]); return new Blob(['snapshot']); },
  };
  const api = await req('esbuild').build({ entryPoints: ['frontend/src/api/signForecast.ts'], bundle: true, platform: 'node', format: 'cjs', write: false,
    plugins: [{ name: 'request-check', setup(build) {
      build.onResolve({ filter: /utils\/request$/ }, () => ({ path: 'request', namespace: 'fixture' }));
      build.onLoad({ filter: /.*/, namespace: 'fixture' }, () => ({ contents: 'export default globalThis.forecastCheckRequest;' }));
    } }],
  });
  const loaded = new Module(path.resolve('frontend/__batch5.cjs'), module);
  loaded._compile(api.outputFiles[0].text, loaded.id);
  await loaded.exports.forecastCheck(); await loaded.exports.forecastCheckDownload('same-check');
  assert.deepEqual(calls, [['post', '/crm/signForecast/check', undefined, { timeout: 300000 }], ['get', '/crm/signForecast/check/export', { params: { checkId: 'same-check' }, responseType: 'blob' }]]);
  delete globalThis.forecastCheckRequest;
  const sql = fs.readFileSync('03_crm_init_data.sql', 'utf8');
  const fields = JSON.parse(Buffer.from(sql.match(/INSERT INTO crm_sign_forecast_settings[^\n]*CONVERT\(0x([0-9a-f]+) USING utf8mb4\)/i)[1], 'hex').toString('utf8'));
  const mock = `
const fields=${JSON.stringify(fields)};
window.checkCalls=[];
const problems=Array.from({length:location.search.includes('empty=1')?0:43},(_,i)=>({recordId:String(i%4+1),customerName:i===0?'<img src=x onerror="window.unsafe=true">客户甲':'测试客户'+(i%4+1),productName:'业务产品模块',serviceManager:'测试专员',fieldKey:i%2?'maintainType':'forecastStatus',field:i%2?'维护属性':'27年预计完成签署情况',originalValue:i%3?'一定不能签署':'',rule:'规则'+(i%15+1)+'：能签署时维护属性为延续性维护或新增类，预计维护金额必填且≥0',reason:'第'+(i+1)+'个问题：此行违反对应业务规则。长文本需要完整显示，不能截断或解释为HTML。'}));
const rows=Array.from({length:3},(_,i)=>({id:i+1,customerName:'测试客户'+(i+1),productName:'业务产品',serviceManager:'测试专员',signedAmount:'100.10',estimatedAmount:'100.30',difference:'0.2',canEdit:true}));
export default {
 get:async(url,config={})=>{window.checkCalls.push({method:'get',url,...config});
  if(url.endsWith('/options'))return {data:{fields,version:4,canDelete:false,originalUsageOptions:['在用','停用'],managerOptions:[{userId:10,nickName:'测试专员'}],writableManagers:[{userId:10,nickName:'测试专员'}]}};
  if(url.endsWith('/list'))return {rows:config.params.customerName?[rows[0]]:rows,total:config.params.customerName?1:600};
  if(url.endsWith('/check/export'))return new Blob(['记录ID,客户\\n1,本次结果'],{type:'text/csv;charset=utf-8'});
  return {data:{}};},
 post:async(url,data,config)=>{window.checkCalls.push({method:'post',url,data,config});return {data:{checkId:'snapshot-1',checkedAt:'2026-11-25 16:30:00',checkedRecords:600,problemRecords:problems.length?4:0,problemCount:problems.length,problems,formulaNotice:'仅检查已入库字段。历史原始Excel公式未保存，无法还原或判定其错行引用；公式引用将在导入原文件时检查。',canExport:!location.search.includes('noExport=1')}};}
};`;
  await req('esbuild').build({ stdin: { contents: `import React from 'react';import {createRoot} from 'react-dom/client';import '@douyinfe/semi-ui/react19-adapter';import SignForecast from './pages/TaskSummary/SignForecast';createRoot(document.getElementById('root')).render(<SignForecast/>);`, resolveDir: path.resolve('frontend/src'), loader: 'tsx' },
    bundle: true, outfile: path.join(directory, 'app.js'), platform: 'browser', format: 'iife', loader: { '.css': 'empty' },
    plugins: [{ name: 'fixture', setup(build) {
      build.onResolve({ filter: /utils\/request$/ }, () => ({ path: 'request', namespace: 'fixture' }));
      build.onLoad({ filter: /.*/, namespace: 'fixture' }, () => ({ contents: mock }));
    } }],
  });
  fs.writeFileSync(path.join(directory, 'index.html'), '<!doctype html><html lang="zh-CN"><meta charset="utf-8"><title>批次5隔离组件验证</title><link rel="stylesheet" href="../../frontend/node_modules/@douyinfe/semi-ui/dist/css/semi.min.css"><link rel="stylesheet" href="../../frontend/src/global.css"><body><div id="root"></div><script src="app.js"></script></body></html>');
  console.log('PASS: check API sends no filters/page/selection; download sends only the original checkId and does not rerun validation');
  console.log(`Preview: ${path.join(directory, 'index.html')}`);
})().catch(error => { console.error(error); process.exitCode = 1; });
