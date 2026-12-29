// Run: node scripts/check-page-render.cjs (no server, build, or database required)
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const Module = require('node:module');
const frontend = path.resolve(__dirname, '../frontend');
const req = Module.createRequire(path.join(frontend, 'package.json'));
const React = req('react');
const { renderToStaticMarkup } = req('react-dom/server');
const { MemoryRouter } = req('react-router-dom');
require.extensions['.css'] = () => {};
global.localStorage = { getItem: () => null, setItem() {}, removeItem() {} };

const app = fs.readFileSync(path.join(frontend, 'src/App.tsx'), 'utf8');
const ts = req('typescript');
const ast = ts.createSourceFile('App.tsx', app, ts.ScriptTarget.Latest, true, ts.ScriptKind.TSX);
const redirects = ast.statements.filter(ts.isFunctionDeclaration).filter(node => node.body?.statements.some(statement =>
  ts.isReturnStatement(statement) && statement.expression && ts.isJsxSelfClosingElement(statement.expression)
  && statement.expression.tagName.getText(ast) === 'Navigate')).map(node => node.name.text);
const imports = [...app.matchAll(/const (\w+) = lazy\(\(\) => import\('([^']+)'\)\)/g)];
const routes = [...app.matchAll(/<Route path="([^"]+)" element=\{([^\n]+)/g)]
  .filter(([, route, element]) => !['/', '/login'].includes(route) && !element.startsWith('<Navigate')
    && !redirects.some(name => element.includes(`<${name} `) || element.includes(`<${name}/`)));
const compiled = new Module(path.join(frontend, '__page_render_check.cjs'), module);
compiled.filename = path.join(frontend, '__page_render_check.cjs');
compiled.paths = Module._nodeModulePaths(frontend);
compiled._compile(req('esbuild').buildSync({
  stdin: { contents: imports.map(([, name, file]) => `import ${name} from '${file}';`).join('\n')
    + `\nexport const pages = {${imports.map(([, name]) => name).join(',')}};`
    + "\nexport { FieldRulesBoundary, FieldRuleContext } from './contexts/FieldRuleContext';"
    + "\nexport { usePermission } from './contexts/PermissionContext';",
  resolveDir: path.join(frontend, 'src'), loader: 'tsx' },
  bundle: true, packages: 'external', platform: 'node', format: 'cjs', write: false, loader: { '.css': 'empty', '.html': 'text' },
}).outputFiles[0].text, compiled.filename);
const { pages, FieldRulesBoundary, FieldRuleContext, usePermission } = compiled.exports;
// Exercise the privileged UI branches too, without logging in or making requests.
renderToStaticMarkup(React.createElement(() => {
  const permission = usePermission();
  for (const key of Object.keys(permission)) if (typeof permission[key] === 'boolean') permission[key] = true;
  permission.roleLevel = 'admin';
  return null;
}));
let checked = 0;
for (const [, route, element] of routes) {
  const name = imports.find(([, name]) => element.includes(`<${name} `) || element.includes(`<${name}/`))?.[1];
  assert.ok(name, `Missing page for ${route}`);
  function Probe() {
    const rules = React.useContext(FieldRuleContext);
    assert.equal(rules.version, 0, `${route}: no loaded configuration means version zero`);
    assert.deepEqual(rules.fields, {});
    return React.createElement(pages[name]);
  }
  assert.doesNotThrow(() => {
    const html = renderToStaticMarkup(React.createElement(MemoryRouter, { initialEntries: ['/' + route.replace(/^\//, '')] },
      React.createElement(FieldRulesBoundary, null, React.createElement(Probe))));
    assert.ok(html.length > 0, `${route}: page must render content`);
  }, `${route}: first render must not crash before configuration/API data arrives`);
  checked++;
}
console.log(`PASS: ${checked} routed pages render with admin permissions and unloaded field rules`);
