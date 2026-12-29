const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const Module = require('node:module');
const root = path.resolve(__dirname, '..');
const ts = require(path.join(root, 'frontend/node_modules/typescript'));
const React = require(path.join(root, 'frontend/node_modules/react'));
const { renderToStaticMarkup } = require(path.join(root, 'frontend/node_modules/react-dom/server'));
const filename = path.join(root, 'frontend/src/pages/AiAgent/EvidenceDetails.tsx');
const source = ts.transpileModule(fs.readFileSync(filename, 'utf8'), {
  compilerOptions: { module: ts.ModuleKind.CommonJS, jsx: ts.JsxEmit.ReactJSX, target: ts.ScriptTarget.ES2022 },
}).outputText;
const component = new Module(filename, module);
component.filename = filename;
component.paths = Module._nodeModulePaths(path.join(root, 'frontend'));
const originalRequire = component.require.bind(component);
component.require = name => {
  if (name === '@douyinfe/semi-ui') return { Button: props => React.createElement('button', props) };
  if (name === '../../utils/businessDates') return { formatBusinessDate: value => String(value ?? ''), isBusinessDateField: () => false };
  return originalRequire(name);
};
component._compile(source, filename);
const EvidenceDetails = component.exports.default;
const result = { complete: true, row_count: 100, amount: 10001, rows: Array.from({ length: 100 }, (_, id) => ({ 客户名称: `不会默认展开的客户${id}`, 合同编号: `WH-${id}` })) };
const html = renderToStaticMarkup(React.createElement(EvidenceDetails, { evidence: {
  ref: 'E1', source: '已完成开票', coverage: '完整取得100条记录', query: { table: 'crm_completed_data', filters: [] }, result,
} }));
assert(html.includes('完整取得100条记录') && html.includes('100 条'));
assert(!html.includes('不会默认展开') && !html.includes('crm_completed_data') && !html.includes('<tbody>'));
const grouped = renderToStaticMarkup(React.createElement(EvidenceDetails, { evidence: {
  ref: 'E1', source: '已完成开票', coverage: '两个筛选范围', result: { groups: [{ coverage: '2026年', query: { year: 2026 }, result }, { coverage: '2025年', query: { year: 2025 }, result }] },
} }));
assert(grouped.includes('筛选范围 1') && grouped.includes('筛选范围 2') && grouped.includes('不能直接相加'));
console.log('PASS: business summaries, complete record counts, grouped scopes, lazy detail rendering and hidden backend names.');
