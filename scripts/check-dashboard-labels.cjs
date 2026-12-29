// Node-only: execute real label/date/selector code; no browser, preview, build or business writes.
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const { createRequire } = require('node:module');
const frontend = path.resolve(__dirname, '../frontend');
const req = createRequire(path.join(frontend, 'package.json'));
const React = req('react');
let scope = { moduleType: 'contract', selectedYear: 2026 };
const read = file => fs.readFileSync(path.join(frontend, 'src/pages/Dashboard', file), 'utf8');
function load(file) {
  const code = req('esbuild').transformSync(read(file), { loader: file.endsWith('.tsx') ? 'tsx' : 'ts', format: 'cjs', jsx: 'transform' }).code;
  const mod = { exports: {} };
  new Function('require', 'module', 'exports', code)(name => {
    if (name === 'react') return { ...React, useContext: () => scope };
    if (name === 'antd') return { Popover: 'Popover', Segmented: 'Segmented' };
    if (name === '../utils/timeHints') return hints;
    return req(name);
  }, mod, mod.exports);
  return mod.exports;
}
const hints = load('utils/timeHints.ts');
const { dashboardTimeHint } = hints;
const { default: Label, dashboardLabelText, DashboardSegmented } = load('components/DashboardLabel.tsx');
const now = new Date('2026-12-07T04:00:00Z');
const hint = (text, module = 'contract', year = 2026, date = now) => dashboardTimeHint(text, module, year, date);
for (const [source, expected] of [
  ['双周（2026.11.20-2026.12.3）', '双周'], ['小计(元)', '小计'],
  ['预测（口径（含历史））金额(元)', '预测金额'], ['名称（未闭合', '名称（未闭合'], ['  普通名称  ', '  普通名称  '],
]) assert.equal(dashboardLabelText(source), expected);
for (const module of ['contract', 'invoice', 'payment', 'issue', 'patch', 'handover', 'mojiadi', 'business_lead', 'bid_info', 'business_promotion', 'market_promotion']) {
  assert.match(hint('本周', module), /2026-11-27 至 2026-12-03/, module);
  assert.match(hint('本月', module, 2024), /2026-12-01 至 2026-12-31/, 'Changing annual scope leaves live month intact');
  assert.match(hint('本年', module, 2024), /2024-01-01 至 2024-12-31/, 'Annual hints follow the selected year');
  scope = { moduleType: module, selectedYear: 2024 };
  for (const text of ['本周新增', '本月金额', '本年客户数', '双周', '下周预测']) {
    const popup = Label({ children: text });
    assert.deepEqual(popup.props.trigger, ['hover', 'focus']);
    assert.match(popup.props.children.props['aria-label'], /\d{4}-\d{2}-\d{2} 至 \d{4}-\d{2}-\d{2}/);
    assert.equal(popup.props.children.type, 'span', 'Hints do not add nested buttons to cards, table sorting or radio labels');
    assert.equal(popup.props.children.props.tabIndex, 0, 'Keyboard focus can reveal the same explanation');
    assert.equal(popup.props.children.props.onClick, undefined, 'Hovering never changes card selection');
  }
}
assert.match(hint('本周任务', 'service'), /2026-11-27 至 2026-12-03.*周期首日提交/);
assert.match(hint('五个桩子本周新打情况', 'business_lead'), /2026-12-07 至 2026-12-13/);
assert.match(hint('本周线索变化', 'business_lead'), /2026-12-07 至 2026-12-13/);
assert.match(hint('本周有动作线索明细', 'business_lead'), /2026-11-27 至 2026-12-03/, 'The card table hint matches its closed-week cohort');
assert.match(hint('下周预测'), /2026-12-04 至 2026-12-10/);
assert.match(hint('下周预测', 'service'), /2026-12-14 至 2026-12-20.*预计下周完成/);
assert.match(hint('下月预测', 'service'), /2027-01-01 至 2027-01-31/);
assert.match(hint('本季任务', 'service'), /2026-10-01 至 2026-12-31/);
assert.match(hint('双周'), /2026-11-20 至 2026-12-03/);
assert.match(hint('2025年同期', 'contract'), /2025-01-01 至 2025-12-04/);
assert.match(hint('2025年同期中标金额', 'bid_info'), /2025-01-01 至 2025-12-07/);
assert.match(hint('年度同期变化'), /2026-01-01 至 2026-12-04；对比 2025-01-01 至 2025-12-04/);
assert.match(hint('本周已完成金额'), /性质统计，不按业务日期截取/);
assert.match(hint('本周关闭', 'issue'), /不限关闭日期/);
assert.match(hint('本周', 'handover'), /关注标识/);
assert.match(hint('本周', 'bid_info'), /本周中标/);
for (const [date, range] of [
  ['2026-12-10T15:59:59Z', '2026-11-27 至 2026-12-03'],
  ['2026-12-10T16:00:00Z', '2026-12-04 至 2026-12-10'],
  ['2027-01-01T00:00:00Z', '2026-12-25 至 2026-12-31'],
  ['2024-03-01T00:00:00Z', '2024-02-23 至 2024-02-29'],
]) assert(hint('本周', 'patch', 2026, new Date(date)).includes(range), `${date}: Shanghai midnight, Friday, year/leap boundaries`);
assert.match(hint('本月', 'patch', 2026, new Date('2024-02-29T00:00:00Z')), /2024-02-01 至 2024-02-29/);
assert.match(hint('2023年同期', 'bid_info', 2024, new Date('2024-02-29T00:00:00Z')), /2023-01-01 至 2023-02-28/);
assert.match(hint('年度同期变化', 'contract', 2027, new Date('2027-01-01T00:00:00Z')), /尚未进入/);
for (const [label, range] of [['2周', '2026-12-07 至 2026-12-21'], ['4周', '2026-12-22 至 2027-01-04'], ['90天内到期应签金额', '2026-12-07 至 2027-03-07']]) assert(hint(label).includes(range));
assert.equal(hint('已完成'), '');
const note = Label({ children: '本月（含归档）' });
assert.equal(note.props.children.props.children, '本月');
assert.equal(note.props.content.props.children[0].props.children, '本月（含归档）', 'Keep original explanatory notes in hover content');
let selected;
const control = DashboardSegmented({ value: 'week', onChange: value => { selected = value; }, options: [{ value: 'week', label: '本周', disabled: true }, '本月'] });
assert.equal(control.props.options[0].disabled, true);
assert.equal(control.props.options[0].label.type, Label);
assert.equal(control.props.options[1].value, '本月');
control.props.onChange('本月'); assert.equal(selected, '本月', 'Date hints preserve period selection callbacks');
scope = { moduleType: 'bid_info', selectedYear: 2024 };
assert.match(Label({ children: '本年待中标预测', live: true }).props.children.props['aria-label'], new RegExp(`${new Intl.DateTimeFormat('en', { timeZone: 'Asia/Shanghai', year: 'numeric' }).format(new Date())}-01-01`), 'Live bid forecasts ignore a historical annual filter');
assert.match(read('components/DashboardMetricCards.tsx'), /dashboard-metric-label[^\n]*<DashboardLabel/);
assert.match(read('components/DashboardTable.tsx'), /<DashboardLabel>\{originalTitle/);
assert.match(read('components/DashboardWorkspace.tsx'), /<DashboardLabel live=\{live\}>\{caption\}/);
const labelStyle = read('styles/dashboard.css').match(/\.dashboard-label-note\s*\{([^}]+)\}/)[1];
assert.match(labelStyle, /text-decoration:\s*underline dashed #bcc5d3/);
console.log('PASS: homepage hover/focus hints, all module periods, selected/live years, business-state exceptions, Shanghai Friday/midnight and leap/year boundaries; selection callbacks preserved');
