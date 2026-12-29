// Run: node scripts/check-mojiadi-grouped-header.cjs
const assert = require('node:assert/strict');
const path = require('node:path');
const Module = require('node:module');
const fs = require('node:fs');
const frontend = path.resolve(__dirname, '../frontend');
const requireFrontend = Module.createRequire(path.join(frontend, 'package.json'));
const esbuild = requireFrontend('esbuild');
const React = requireFrontend('react');
const { renderToStaticMarkup } = requireFrontend('react-dom/server');
const { MemoryRouter } = requireFrontend('react-router-dom');
require.extensions['.css'] = () => {}; // Styles are checked in a browser.

const mojiadi = new Module(path.join(frontend, '__mojiadi_header_check.cjs'), module);
mojiadi.paths = Module._nodeModulePaths(frontend);
mojiadi._compile(esbuild.buildSync({ stdin: {
  contents: "export { default } from './pages/Mojiadi/List'; export { FieldRuleContext } from './contexts/FieldRuleContext'; export { default as Table } from './components/FreezableTable';",
  resolveDir: path.join(frontend, 'src'), loader: 'tsx',
},
  bundle: true, packages: 'external', platform: 'node', format: 'cjs', write: false,
}).outputFiles[0].text, mojiadi.id);
const catalog = JSON.parse(fs.readFileSync(path.join(frontend, '../RuoYi-Vue-master/ruoyi-system/src/main/resources/crm/field-maintenance-catalog.json'), 'utf8'));
const fields = Object.fromEntries(catalog.find(table => table.key === 'mojiadi').fields.map(field => [field.key, field]));
const snapshot = JSON.stringify(fields);
for (const effectiveFields of [{}, fields]) {
  const mojiadiMarkup = renderToStaticMarkup(React.createElement(MemoryRouter, null,
    React.createElement(mojiadi.exports.FieldRuleContext.Provider, {
      value: { version: 0, fields: effectiveFields, refresh: async () => {} },
    }, React.createElement(mojiadi.exports.default))));
  for (const [title, span] of [['调整前', 9], ['调整后', 11]]) {
    assert.match(mojiadiMarkup, new RegExp(`<th\\b(?=[^>]*scope="colgroup")(?=[^>]*colSpan="${span}")[^>]*><span class="mojiadi-group-label">${title}</span></th>`, 'i'));
  }
  const header = mojiadiMarkup.match(/<thead\b[^>]*>([\s\S]*?)<\/thead>/i)[1];
  const titles = [...header.matchAll(/<th\b[^>]*>([\s\S]*?)<\/th>/gi)].map(match => match[1].replace(/<[^>]*>/g, '').trim());
  for (const title of ['客户名称', '产品名称', '大版本', '小版本', '在用状态', '确认日期', '我方确认人', '客户方确认人', '备注说明']) {
    assert.equal(titles.filter(value => value === title).length, 2, title);
  }
  assert(!titles.some(title => /^调整[前后]_/.test(title)), 'Grouped headers must not repeat their parent prefix');
}
assert.equal(fields.beforeCustomerName.label, '调整前_客户名称');
assert.equal(fields.afterCustomerName.label, '调整后_客户名称');
assert.equal(new Set(Object.values(fields).map(field => field.label)).size, Object.keys(fields).length);
assert.equal(JSON.stringify(fields), snapshot, 'Display shortening must not mutate field metadata');
const standalone = renderToStaticMarkup(React.createElement(mojiadi.exports.FieldRuleContext.Provider, {
  value: { version: 0, fields, refresh: async () => {} },
}, React.createElement(mojiadi.exports.Table, {
  columns: [{ title: '客户名称', key: 'beforeCustomerName', dataIndex: 'beforeCustomerName', width: 160 }],
  dataSource: [], freezeOptions: [], frozenColumnKeys: [], scrollX: 160, topOffset: 0, pagination: false,
})));
assert(standalone.includes('调整前_客户名称'), 'Standalone headers retain the full identifying label');
console.log('Mojiadi grouped header check passed: short child labels with real metadata, unique full field identities and unchanged standalone headers.');
