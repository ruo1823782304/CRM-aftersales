import { useState } from 'react';
import { Button } from '@douyinfe/semi-ui';
import type { Evidence } from '../../api/aiAgent';
import { formatBusinessDate, isBusinessDateField } from '../../utils/businessDates';

const labels: Record<string, string> = {
  '记录 ID': '记录编号',
  uploaded_at: '填报批次上传时间', snapshot_id: '填报批次编号',
  source_rows: '本批次新签总条数', period_rows: '统计期间内的新签条数', row_count: '筛选匹配条数',
  amount: '合计金额（元）', amount_sum: '合计', latest_sign_date: '最新签署日期',
  latest_business_date: '最新业务日期', unknown_dates: '日期缺失或无效条数', unknown_amounts: '金额缺失或无效条数',
  checked_count: '已核查条数', alert_count: '待复核条数', settled_count: '已终结合同数',
  outstanding_count: '尚有余额的合同数', as_of: '数据截至', result_rows: '返回条数',
  customer_name: '客户名称', customer: '客户名称', product_module: '产品模块', product_mode: '产品模块',
  contract_no: '合同编号', contract_name: '合同名称', payment_round: '回款笔次', responsible: '负责人',
  contract_amount: '合同金额', actual_amount: '预计或实际签署金额', signed_amount: '签署金额',
  invoice_amount: '实开票金额', invoiced_amount: '累计实开票金额', paid_amount: '实回款金额',
  difference: '差额', invoice_rounds: '开票笔次数', sign_date: '预计签署时间', invoice_date: '实开票日期',
  payment_date: '实回款日期', maintain_start: '维护开始时间', maintain_end: '维护结束时间',
  after_confirm_date: '调整后确认日期', id: '记录编号', sheet_type: '填报页签', row_index: '填报表行号',
  from: '开始日期', until: '截止界限（当天不含）', person: '客户经理', year: '年份',
  maintain_start_from: '维护开始日期范围起点', maintain_start_to: '维护开始日期范围终点',
  invoice_through: '开票截止日', group: '业务类别', field: '核查字段', equal: '一致条数',
  different: '差异条数', missing: '缺值条数', offset: '已跳过条数',
  text: '附件摘录', sheet: '工作表', column: '列', from_row: '起始行', to_row: '结束行', sum: '汇总字段',
  metric: '核查业务', contract: '合同编号', category: '合同类别或款项类型', origin: '增量／存量',
  unknown_origins: '合同归属待核实条数', complete: '已完整取得本范围数据',
  header_row: '表头行', data_row: '数据起始行', date_columns: '日期字段',
};
const values: Record<string, string> = {
  xinqian_standard: '新签－标准维护', xinqian_product: '新签制度包－产品维度',
  xinqian_work_order: '新签－工单', xinqian_commerce: '新签商务明细－产品维度',
  kaipiao: '开票', huikuan: '回款', sign: '新签', invoice: '开票', payment: '回款',
};
const operators: Record<string, string> = {
  eq: '等于', ne: '不等于', gt: '大于', gte: '大于等于', lt: '小于', lte: '小于等于', contains: '包含', empty: '为空',
};
const numberFormat = new Intl.NumberFormat('zh-CN', { maximumFractionDigits: 8 });
const record = (value: unknown): Record<string, unknown> =>
  value && typeof value === 'object' && !Array.isArray(value) ? value as Record<string, unknown> : {};
const list = (value: unknown): unknown[] => Array.isArray(value) ? value : [];
const labelFor = (key: string, fieldLabels: Record<string, unknown>) => {
  const label = fieldLabels[key];
  return typeof label === 'string' && /\p{Script=Han}/u.test(label)
    ? label : labels[key] || (/\p{Script=Han}/u.test(key) ? key : '');
};
const display = (value: unknown, label = ''): string => {
  if (value == null || value === '' || value === 'null') return '—';
  if (isBusinessDateField(label) || label === '业务日期') return String(formatBusinessDate(value));
  if (typeof value === 'number') return /年份|编号|行号/.test(label) ? String(value) : numberFormat.format(value);
  if (typeof value === 'boolean') return value ? '是' : '否';
  if (typeof value === 'string') return values[value] || value;
  if (Array.isArray(value)) return value.map(item => display(item)).join('、') || '—';
  return '—';
};

function Fields({ items }: { items: [string, unknown][] }) {
  const visible = items.filter(([label, value]) => label && value != null && value !== '');
  if (!visible.length) return null;
  return <dl className="ai-agent-evidence-fields">{visible.map(([label, value], index) =>
    <div key={index}><dt>{label}</dt><dd>{display(value, label)}</dd></div>)}</dl>;
}

function DetailTable({ title, entries, fieldLabels = {} }: {
  title: string; entries: unknown[]; fieldLabels?: Record<string, unknown>;
}) {
  const [open, setOpen] = useState(false);
  const [page, setPage] = useState(0);
  const rows = (open ? entries : []).map(value => {
    const row = record(value);
    return { ...row, ...record(row.data_json) };
  });
  const columns = [...new Set(rows.flatMap(row => Object.keys(row)))]
    .filter(key => labelFor(key, fieldLabels) && rows.some(row => key in row && (typeof row[key] !== 'object' || row[key] === null)));
  if (!entries.length) return null;
  const pages = Math.ceil(entries.length / 20);
  const current = Math.min(page, pages - 1);
  return <details className="ai-agent-evidence" onToggle={event => setOpen(event.currentTarget.open)}>
    <summary>{title}（{entries.length} 条）</summary>
    {open && <><div className="ai-agent-audit-table ai-agent-evidence-table"><table className="ai-agent-report-table">
      <thead><tr>{columns.map(key => <th key={key} scope="col">{labelFor(key, fieldLabels)}</th>)}</tr></thead>
      <tbody>{rows.slice(current * 20, (current + 1) * 20).map((row, index) => <tr key={index}>{columns.map(key =>
        <td key={key}>{display(row[key], labelFor(key, fieldLabels))}</td>)}</tr>)}</tbody>
    </table></div>
    {pages > 1 && <div className="ai-agent-actions" aria-label={`${title}分页`}>
      <Button size="small" disabled={current === 0} onClick={() => setPage(current - 1)}>上一页</Button>
      <span>第 {current + 1} / {pages} 页 · 共 {entries.length} 条 · 属于同一份证据</span>
      <Button size="small" disabled={current + 1 >= pages} onClick={() => setPage(current + 1)}>下一页</Button>
    </div>}</>}
  </details>;
}

export default function EvidenceDetails({ evidence }: { evidence: Evidence }) {
  const query = evidence.query || {};
  const result = evidence.result || {};
  const groups = list(result.groups).map(record);
  const fieldLabels = record(result.field_labels);
  const sign = '签署年份' in query && 'row_count' in result;
  const readFields = (data: Record<string, unknown>, hidden: string[] = []): [string, unknown][] =>
    Object.entries(data).filter(([key, value]) => !hidden.includes(key)
      && (typeof value !== 'object' || (Array.isArray(value) && value.every(item => typeof item !== 'object'))))
      .map(([key, value]) => [labelFor(key, fieldLabels), value]);
  const filters = list(query.filters).map(record).map(item => {
    const field = labelFor(String(item.column ?? ''), fieldLabels);
    if (!field) return '';
    const op = String(item.op ?? 'eq');
    return op === 'empty' ? `${field}为空` : `${field} ${operators[op] || '符合'} ${display(item.value, field)}`;
  }).filter(Boolean);
  const range: [string, unknown][] = [
    ...readFields(query, ['sum']),
    ['筛选条件', filters.join('，')],
    ['分组字段', labelFor(String(query.group_by ?? ''), fieldLabels)],
    ['汇总字段', labelFor(String(query.sum ?? ''), fieldLabels)],
  ];
  const summary: [string, unknown][] = sign ? [
    ['填报批次上传时间', result.uploaded_at],
    ['填报批次编号', result.uploaded_at ? null : result.snapshot_id],
    ['本批次新签总条数', result.source_rows],
    ['统计期间内的新签条数', result.period_rows],
    [`筛选「${display(query['客服专员'])}」后匹配`, result.row_count],
    ['新签金额合计（元）', typeof result.row_count === 'number' && result.row_count > Number(result.unknown_amounts || 0) ? result.amount : '暂无可汇总金额'],
    ['最新签署日期', result.latest_sign_date],
    ['签署日期待核对条数', result.unknown_dates],
    ['签署金额待核对条数', result.unknown_amounts],
  ] : readFields(result, ['text', 'sum']);
  const details = list(result.details);
  return <>
    <p>{evidence.coverage}</p>
    {groups.length > 0 && <>
      <p>以下是同一业务来源的不同筛选范围。范围可能重叠，数量和金额不能直接相加。</p>
      {groups.map((group, index) => <details className="ai-agent-evidence" key={index}>
        <summary>筛选范围 {index + 1} · {String(group.coverage || '')}</summary>
        <EvidenceDetails evidence={{ ...evidence, coverage: String(group.coverage || ''), query: record(group.query), result: record(group.result) }} />
      </details>)}
    </>}
    {range.some(([label, value]) => label && value != null && value !== '') &&
      <section><strong>查询范围与计算口径</strong><Fields items={range} /></section>}
    {summary.some(([label, value]) => label && value != null && value !== '') &&
      <section><strong>汇总结果</strong><Fields items={summary} /></section>}
    <DetailTable title="合同类别与计算口径" entries={list(result.contract_categories)} />
    <DetailTable title={sign ? '筛选后的新签明细' : '业务明细'} entries={details} />
    {sign && Number(result.row_count) > details.length && <p>
      {details.length ? `证据中保存前 ${details.length} 条明细，汇总按全部匹配记录计算。` : '这条历史证据保存了汇总。'}
    </p>}
    {!result.contract_categories && result.breakdown && !Array.isArray(result.breakdown) && <Fields items={Object.entries(record(result.breakdown)).map(
      ([key, value]) => [labelFor(key, fieldLabels), value])} />}
    <DetailTable title="查询明细" entries={list(result.rows)} fieldLabels={fieldLabels} />
    <DetailTable title={result.complete ? '完整命中记录' : '需核对的记录与样本'} entries={list(result.samples)} fieldLabels={fieldLabels} />
    <DetailTable title="分类数量与金额" entries={list(result.breakdown)} />
    {result['差异分类'] && !Array.isArray(result['差异分类']) && <Fields items={Object.entries(record(result['差异分类']))} />}
    <DetailTable title="全部差异分类概况" entries={list(result['差异分类'])} />
    <DetailTable title="附件工作表" entries={list(result.sheets)} />
    <DetailTable title="字段比对结果" entries={list(result['字段统计'])} />
    {typeof result.text === 'string' && <details className="ai-agent-evidence">
      <summary>附件摘录</summary><p className="ai-agent-text">{result.text}</p>
    </details>}
  </>;
}
