// Field controls only; no browser, server, build or database.
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const root = path.resolve(__dirname, '..');
const req = require('node:module').createRequire(path.join(root, 'frontend/package.json'));
const ts = req('typescript');
const read = file => fs.readFileSync(path.join(root, 'frontend/src', file), 'utf8');
function visit(node, tree, callback) { callback(node, tree); ts.forEachChild(node, child => visit(child, tree, callback)); }
const promotion = ts.createSourceFile('Promotion.tsx', read('pages/BusinessPromotion/List.tsx'), ts.ScriptTarget.Latest, true, ts.ScriptKind.TSX);
let adminFieldsDisabled;
const protectedFields = new Set(['serviceManager', 'notificationDate']);
visit(promotion, promotion, node => {
  if (ts.isVariableDeclaration(node) && node.name.getText(promotion) === 'adminFieldsDisabled')
    adminFieldsDisabled = node.initializer.getText(promotion);
  if (!ts.isJsxElement(node) || node.openingElement.tagName.getText(promotion) !== 'Form.Item') return;
  const name = node.openingElement.attributes.properties.find(attr => attr.name?.getText(promotion) === 'name')?.initializer?.text;
  if (!protectedFields.has(name)) return;
  const control = node.children.find(ts.isJsxSelfClosingElement);
  assert(control.attributes.properties.some(attr => attr.name?.getText(promotion) === 'disabled'
    && attr.initializer?.expression?.getText(promotion) === 'adminFieldsDisabled'), `${name}: shared edit restriction`);
  protectedFields.delete(name);
});
assert.equal(protectedFields.size, 0);
assert(adminFieldsDisabled);
const catalog = JSON.parse(fs.readFileSync(path.join(root, 'RuoYi-Vue-master/ruoyi-system/src/main/resources/crm/field-maintenance-catalog.json'), 'utf8'));
const exportFields = catalog.find(table => table.key === 'businessPromotion').fields;
for (const key of ['serviceManager', 'notificationDate']) {
  const field = exportFields.find(field => field.key === key);
  assert(field?.excelReadOnly, `${key}: protected export column must be gray`);
  assert.deepEqual(field.excelEditableRoles, ['admin', 'data_entry'], `${key}: export role exceptions must match the page`);
  for (const roleLevel of ['admin', 'data_entry', 'sysadmin', 'director', 'manager', 'team_lead', 'staff']) {
    const disabled = new Function('permission', 'editing', `return ${adminFieldsDisabled}`)({ roleLevel }, { id: 1 });
    assert.equal(field.excelReadOnly && !field.excelEditableRoles.includes(roleLevel), disabled, `${key}/${roleLevel}: page/export state differs`);
  }
}
for (const roleLevel of ['admin', 'data_entry', 'sysadmin', 'director', 'manager', 'team_lead', 'staff'])
  assert.equal(new Function('permission', 'editing', `return ${adminFieldsDisabled}`)({ roleLevel }, { id: 1 }),
    !['admin', 'data_entry'].includes(roleLevel), `${roleLevel}: promotion edit fields`);
console.log('PASS: promotion controls and export gray flags allow admin/data_entry only when editing.');
