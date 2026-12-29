import { useCallback, useEffect, useMemo, useRef, useState } from 'react';
import { Button, DatePicker, Input, Select, SideSheet, Spin, Tag, Typography } from '@douyinfe/semi-ui';
import { IconDownload, IconRefresh, IconTick } from '@douyinfe/semi-icons';
import dayjs from 'dayjs';
import { dataCheck, type DataCheckFinding, type DataCheckJob, type DataCheckResult, type DataCheckRule } from '../../api/aiAgent';
import { SemiFilterGrid, SemiFilterItem, SemiStickyFilter, SemiTableCard } from '../../components/SemiDataPage';
import FreezableTable from '../../components/FreezableTable';
import ColumnFreezeControl, { useColumnFreeze } from '../../components/ColumnFreezeControl';
import ColumnVisibilityControl, { useHiddenColumns } from '../../components/ColumnVisibilityControl';
import type { ColumnsType } from '../../components/SemiAntCompat';
import { formatBusinessDate } from '../../utils/businessDates';

const { Text } = Typography;
const statuses: Record<string, string> = { queued: '等待中', running: '校验中', succeeded: '已完成', partial: '部分完成', failed: '失败',
  completed: '已完成', empty: '无适用数据', unavailable: '缺少关联表权限' };
const active = (status: string) => status === 'queued' || status === 'running';
const textCell = (value: unknown) => <span tabIndex={0} title={String(value ?? '')}>{String(value ?? '') || '—'}</span>;
const describeRule = (rule?: DataCheckRule) => rule ? rule.description || `匹配条件：${rule.matching}；核对内容：${rule.fields}；判定说明：${rule.reason}` : '';
const findingMatter = (row: DataCheckFinding) => row.field === '关联记录' ? `未找到对应的${row.left === '未匹配' ? row.source : row.target}记录` : row.field;

export default function DataCheck({ visible }: { visible: boolean }) {
  const [options, setOptions] = useState<{ tables: { code: string; name: string }[]; rules: DataCheckRule[]; version: string }>();
  const [selected, setSelected] = useState<string[]>([]);
  const [year, setYear] = useState(dayjs().year());
  const [month, setMonth] = useState(0);
  const [asOf, setAsOf] = useState(dayjs().format('YYYY-MM-DD'));
  const [jobs, setJobs] = useState<DataCheckJob[]>([]);
  const [busy, setBusy] = useState<string[]>([]);
  const [starting, setStarting] = useState(false);
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState('');
  const [sourceFilter, setSourceFilter] = useState('__all__');
  const [open, setOpen] = useState<number>();
  const [result, setResult] = useState<DataCheckResult>();
  const [resultError, setResultError] = useState('');
  const [rulesOpen, setRulesOpen] = useState(false);
  const [kind, setKind] = useState<string>();
  const [rule, setRule] = useState<string>();
  const [keyword, setKeyword] = useState('');
  const [page, setPage] = useState(1);
  const [pageSize, setPageSize] = useState(20);
  const [jobPage, setJobPage] = useState(1);
  const [jobPageSize, setJobPageSize] = useState(20);
  const [expanded, setExpanded] = useState<DataCheckFinding>();
  const mounted = useRef(false);
  const jobRequest = useRef(0), resultRequest = useRef(0);
  const exporting = useRef(false);
  const [downloading, setDownloading] = useState(false);
  const [widths, setWidths] = useState<Record<string, number>>(() => {
    try { return JSON.parse(localStorage.getItem('crm_data_check_column_widths') || '{}'); } catch { return {}; }
  });
  function resizeColumns<T extends object>(columns: ColumnsType<T>, prefix: string): ColumnsType<T> {
    return columns.map(column => {
      const key = `${prefix}.${String(column.dataIndex ?? column.key)}`;
      return { ...column, width: widths[key] ?? column.width, onHeaderCell: () => ({
        onResize: (_: unknown, data: { size: { width: number } }) => setWidths(previous => {
          const next = { ...previous, [key]: Math.max(80, data.size.width) };
          localStorage.setItem('crm_data_check_column_widths', JSON.stringify(next)); return next;
        }),
      }) };
    });
  }

  const reload = useCallback(async () => {
    const version = ++jobRequest.current;
    const data = await dataCheck.jobs();
    if (!mounted.current || version !== jobRequest.current) return;
    setBusy(data.busy);
    setJobs(data.jobs);
    setError('');
  }, []);
  useEffect(() => {
    if (!visible) return;
    mounted.current = true;
    let disposed = false;
    setLoading(true);
    void Promise.all([dataCheck.options().then(data => { if (!disposed) setOptions(data); }), reload()])
      .catch(() => { if (!disposed) setError('暂时无法读取校验任务，请刷新重试'); })
      .finally(() => { if (!disposed) setLoading(false); });
    let timer: ReturnType<typeof setTimeout>;
    const poll = async () => {
      try { await reload(); } catch { if (!disposed) setError('进度读取失败，正在重试；已有结果保留'); }
      if (!disposed) timer = setTimeout(poll, 4000);
    };
    timer = setTimeout(poll, 4000);
    return () => { disposed = true; mounted.current = false; jobRequest.current++; clearTimeout(timer); };
  }, [visible, reload]);
  useEffect(() => {
    if (!open || !visible) return;
    let disposed = false;
    let timer: ReturnType<typeof setTimeout>;
    const load = async () => {
      const version = ++resultRequest.current;
      try {
        const data = await dataCheck.result(open);
        if (disposed || version !== resultRequest.current) return;
        setResult(data); setResultError('');
        if (active(data.status)) timer = setTimeout(load, 3000);
      } catch {
        if (!disposed) { setResult(undefined); setResultError('无法查看该结果，可能权限、证据归属已变化或请求失败。请重试或重新校验。'); }
      }
    };
    void load();
    return () => { disposed = true; resultRequest.current++; clearTimeout(timer); };
  }, [open, visible]);
  async function start() {
    setStarting(true);
    try {
      await dataCheck.start({ tables: selected, year, month, asOf });
      setBusy(current => [...new Set([...current, ...selected])]);
      setSelected([]); setSourceFilter('__all__'); setJobPage(1); await reload();
    } catch { /* 请求拦截器保留服务端业务原因。 */ }
    finally { setStarting(false); }
  }
  function showResult(id: number) { setResult(undefined); setResultError(''); setOpen(id); setKind(undefined); setRule(undefined); setKeyword(''); setExpanded(undefined); setPage(1); }
  async function download(id: number) {
    if (exporting.current) return;
    exporting.current = true; setDownloading(true);
    try { await dataCheck.export(id); } catch { /* 统一下载错误处理。 */ }
    finally { exporting.current = false; setDownloading(false); }
  }
  const resultColumns = useMemo<ColumnsType<DataCheckFinding>>(() => ([
    { title: '类型', dataIndex: 'kind', width: 125 }, { title: '校验规则说明', dataIndex: 'rule', width: 340,
      render: (_, row) => textCell(row.ruleDescription || describeRule(result?.rules.find(r => r.ruleId === row.ruleId)?.definition) || row.basis) },
    { title: '业务表', dataIndex: 'source', width: 175 }, { title: '关联业务表', dataIndex: 'target', width: 175 },
    { title: '客户', dataIndex: 'customer', width: 180 }, { title: '业务匹配键', dataIndex: 'businessKey', width: 220 },
    { title: '核对事项', dataIndex: 'field', width: 250, ellipsis: true, render: (_, row) => textCell(findingMatter(row)) },
    { title: '本表字段名', dataIndex: 'leftField', width: 180 }, { title: '本表原值', dataIndex: 'left', width: 250 },
    { title: '关联表字段名', dataIndex: 'rightField', width: 180 }, { title: '关联表原值/规则值', dataIndex: 'right', width: 190 },
    { title: '关联值减本表值', dataIndex: 'difference', width: 150 },
    { title: '规则依据', dataIndex: 'basis', width: 300 }, { title: '建议', dataIndex: 'suggestion', width: 300 },
    { title: '为什么需要核对', dataIndex: 'reason', width: 300 },
    { title: '操作', key: 'action', width: 90, fixed: 'right', render: (_, row) => <Button theme="borderless" onClick={() => setExpanded(row)}>详情</Button> },
  ] as ColumnsType<DataCheckFinding>).map(c => ({ ...c, ellipsis: c.key !== 'action', render: c.render || textCell })), [result?.rules]);
  const freeze = useColumnFreeze('crm-data-check-result-freeze', resultColumns);
  const hidden = useHiddenColumns('crm-data-check-result-hidden', resultColumns);
  const visibleColumns = resizeColumns(resultColumns.filter(c => !hidden.hiddenColumnKeys.includes(String(c.dataIndex ?? c.key))), 'result');
  const findings = useMemo(() => (result?.findings ?? []).filter(f => (!kind || f.kind === kind) && (!rule || f.ruleId === rule)
    && (!keyword || [f.customer, f.businessKey, findingMatter(f), f.reason, f.left, f.right, f.rule, f.ruleDescription || describeRule(result?.rules.find(r => r.ruleId === f.ruleId)?.definition)].some(v => v.toLowerCase().includes(keyword.toLowerCase())))), [result, kind, rule, keyword]);
  const filteredJobs = jobs.filter(j => sourceFilter === '__all__' || j.source_code === sourceFilter);
  const checking = starting || jobs.some(j => active(j.status));
  const jobsColumns: ColumnsType<DataCheckJob> = [
    { title: '业务表', dataIndex: 'source', width: 190, ellipsis: true, render: textCell },
    { title: '校验范围', key: 'period', width: 170, render: (_, j) => `${j.check_year}年${j.check_month ? `${j.check_month}月` : '全年'}` },
    { title: '截至日', dataIndex: 'as_of', width: 125, render: value => formatBusinessDate(value) },
    { title: '状态', key: 'status', width: 120, render: (_, j) => <Tag color={active(j.status) ? 'blue' : j.status === 'succeeded' ? 'green' : j.status === 'failed' ? 'red' : 'orange'}>{statuses[j.status]}</Tag> },
    { title: '规则进度', key: 'progress', width: 125, render: (_, j) => `${j.rule_done}/${j.rule_total}` },
    { title: '已检查业务项', dataIndex: 'checked_count', width: 130 },
    { title: '问题/提醒项', dataIndex: 'finding_count', width: 125 },
    { title: '发起时间', dataIndex: 'created_at', width: 180, render: value => dayjs(value).format('YYYY-MM-DD HH:mm:ss') },
    { title: '未完成原因', dataIndex: 'error', width: 240, ellipsis: true, render: textCell },
    { title: '操作', key: 'action', fixed: 'right', width: 180, render: (_, j) => <>
      <Button theme="borderless" disabled={!j.readable} onClick={() => showResult(j.id)}>查看结果</Button>
      <Button theme="borderless" disabled={!j.readable || !j.rule_done || active(j.status)} onClick={() => void download(j.id)}>导出</Button>
    </> },
  ];

  const resizedJobsColumns = resizeColumns(jobsColumns, 'jobs');
  const tableOptions = options?.tables ?? [];
  return <div className="data-check-panel crm-record-workspace"><div className="semi-contract-page">
    <SemiStickyFilter>
      <SemiFilterGrid>
        <SemiFilterItem label="业务表"><Select multiple filter showClear maxTagCount={2} value={selected}
          placeholder="选择业务表，可多选或全选" optionList={[
            { label: '全部空闲业务表', value: '__all__' }, { label: '已完成填报（全部空闲工作表）', value: '__completed__' },
            { label: '月度预测（全部空闲工作表）', value: '__forecast__' },
            ...tableOptions.map(t => ({ label: `${t.name}${busy.includes(t.code) ? '（正在校验）' : ''}`, value: t.code, disabled: busy.includes(t.code) })),
          ]} onChange={v => {
            const choices = Array.isArray(v) ? v.map(String) : [];
            const expanded = choices.flatMap(code => code.startsWith('__') ? tableOptions.filter(t => !busy.includes(t.code)
              && (code === '__all__' || t.code.startsWith(code === '__completed__' ? 'completed_' : 'forecast_'))).map(t => t.code) : [code]);
            setSelected([...new Set(expanded)]);
          }} /></SemiFilterItem>
        <SemiFilterItem label="业务年度"><Select filter value={year} optionList={Array.from({ length: 101 }, (_, i) => ({ label: `${2000 + i}年`, value: 2000 + i }))} onChange={v => setYear(Number(v))} /></SemiFilterItem>
        <SemiFilterItem label="业务月份"><Select value={month} optionList={[{ label: '全年', value: 0 }, ...Array.from({ length: 12 }, (_, i) => ({ label: `${i + 1}月`, value: i + 1 }))]} onChange={v => setMonth(Number(v))} /></SemiFilterItem>
        <SemiFilterItem label="核查截至日"><DatePicker type="date" value={asOf} format="yyyy-MM-dd" showClear={false}
          disabledDate={date => dayjs(date).isAfter(dayjs(), 'day')} onChange={v => { if (typeof v === 'string') setAsOf(v); }} /></SemiFilterItem>
      </SemiFilterGrid>
      <div className="semi-contract-toolbar">
        <div className="semi-contract-action-group">
          <Button theme="solid" icon={<IconTick />} loading={starting} disabled={!selected.length || selected.some(c => busy.includes(c))} onClick={() => void start()}>开始校验</Button>
          <Button onClick={() => setSelected(options?.tables.filter(t => !busy.includes(t.code)).map(t => t.code) ?? [])}>全选空闲业务表</Button>
          <Button icon={<IconRefresh spin={checking || loading} />} aria-busy={checking || loading} onClick={() => void reload().catch(() => setError('刷新失败，请重试'))}>刷新进度</Button>
          <Button onClick={() => setRulesOpen(true)}>查看校验规则</Button>
          <Text type="tertiary">已选{selected.length}张表 · 无需模型 · 只读校验</Text>
        </div>
      </div>
      <Text type="tertiary">检查不同表的金额、日期等是否一致，业务是否超期，以及是否可能重复登记。不重复表单、导入或周提交的必填与枚举检查。已完成表按实际发生月份、月度预测按填报月份检查，累计开票和回款算到核查截至日。每张表只保留最新一次校验，修改数据后可重新校验。</Text>
      {error && <p role="alert"><Text type="danger">{error}</Text></p>}
    </SemiStickyFilter>
    <SemiTableCard>
      <div className="semi-contract-toolbar"><div className="semi-contract-action-group">
        <Text strong>校验任务与最新结果</Text>
        <Select aria-label="按业务表查看校验任务" placeholder="全部业务表" value={sourceFilter} optionList={[{ value: '__all__', label: '全部业务表' }, ...Array.from(new Map([...tableOptions.map(t => [t.code, t.name] as const), ...jobs.map(j => [j.source_code, j.source] as const)]).entries()).map(([value, label]) => ({ label, value }))]} onChange={v => { setSourceFilter(String(v)); setJobPage(1); }} />
      </div></div>
      <FreezableTable rowKey="id" columns={resizedJobsColumns} dataSource={filteredJobs} loading={loading} freezeOptions={[]} frozenColumnKeys={[]}
        scrollX={resizedJobsColumns.reduce((sum, c) => sum + Number(c.width ?? 150), 0)} topOffset={0} bodyHeight="100%" columnLayoutKey="crm-data-check-jobs"
        pagination={{ current: jobPage, pageSize: jobPageSize, total: filteredJobs.length, showSizeChanger: true, pageSizeOptions: [20, 50, 100], onChange: (p, size) => { setJobPage(p); setJobPageSize(size); } }} />
    </SemiTableCard>

    <SideSheet className="crm-drilldown-drawer" title={result ? `${result.source} · 校验结果 #${result.id}` : '校验结果'} visible={open !== undefined} width="80%" onCancel={() => { setOpen(undefined); setExpanded(undefined); }}>
      {resultError ? <p role="alert">{resultError}</p> : !result ? <Spin tip="正在读取已保存结果" /> : <div className="data-check-detail">
        <p><Tag>{statuses[result.status]}</Tag> 取数时间：{result.readAt ? dayjs(result.readAt).format('YYYY-MM-DD HH:mm:ss') : '尚未取数'} · 规则版本：{result.ruleVersion ?? options?.version}</p>
        <p>范围：{result.year}年{result.month ? `${result.month}月` : '全年'}，截至{result.asOf}；发现{result.findingCount ?? 0}项问题/提醒（正常状态不计入）。</p>
        <p>{Array.from(new Set(result.findings.map(f => f.kind))).filter(k => k !== '正常状态').map(k => <Tag key={k}>{k}：{result.findings.filter(f => f.kind === k).length}</Tag>)}</p>
        {result.error && <p role="alert"><Text type="danger">{result.error}</Text></p>}
        <details><summary>规则执行情况与取数批次</summary><div className="data-check-rule-log">
          {result.rules.map(r => <div key={r.ruleId}><p><strong>{r.name}</strong>：{statuses[r.status]} · 检查{r.checked}项 · 问题{r.findingCount}项{r.error && `；${r.error}`}</p><p>{describeRule(r.definition)}</p></div>)}
          {result.batches?.map(b => <p key={b.source}>{b.source}：取数{b.count}条 · 批次{b.batches.join('、') || '无上传批次'}；{b.note}</p>)}
          <p>不同规则可能检查同一业务项；无适用数据、缺少权限或失败不代表校验通过。业务修改后请重新校验。</p>
        </div></details>
        <SemiFilterGrid>
          <SemiFilterItem label="问题类型"><Select showClear placeholder="全部类型" value={kind} optionList={Array.from(new Set(['字段差异', '待核实', '待对齐', '疑似同一业务', '业务提醒', '预测偏差', '正常状态', ...result.findings.map(f => f.kind)])).map(v => ({ label: v, value: v }))} onChange={v => { setKind(v ? String(v) : undefined); setPage(1); }} /></SemiFilterItem>
          <SemiFilterItem label="校验规则"><Select showClear value={rule} placeholder="全部规则" optionList={result.rules.map(r => ({ label: r.name, value: r.ruleId }))} onChange={v => { setRule(v ? String(v) : undefined); setPage(1); }} /></SemiFilterItem>
          <SemiFilterItem label="客户/编号/字段"><Input showClear value={keyword} onChange={v => { setKeyword(v); setPage(1); }} placeholder="筛选已保存结果" /></SemiFilterItem>
        </SemiFilterGrid>
        <div className="semi-contract-toolbar"><div className="semi-contract-action-group">
          <Button icon={<IconDownload />} loading={downloading} disabled={active(result.status) || !result.rules.length} onClick={() => void download(result.id)}>导出本次完整结果</Button>
          <ColumnVisibilityControl options={hidden.visibilityOptions} value={hidden.hiddenColumnKeys} onChange={hidden.setHiddenColumnKeys} />
          <ColumnFreezeControl options={freeze.freezeOptions} value={freeze.draftFrozenColumnKeys} appliedCount={freeze.frozenColumnKeys.length} onChange={freeze.setDraftFrozenColumnKeys} onConfirm={freeze.confirmFrozenColumns} />
        </div></div>
        {expanded && <div className="data-check-expanded" tabIndex={0}>
          <Button theme="borderless" onClick={() => setExpanded(undefined)}>收起详情</Button>
          <p><strong>{expanded.source} ↔ {expanded.target}：{findingMatter(expanded)}</strong></p>
          <p>校验规则说明：{expanded.ruleDescription || describeRule(result.rules.find(r => r.ruleId === expanded.ruleId)?.definition) || expanded.basis}</p>
          <p>客户：{expanded.customer || '—'}；业务键：{expanded.businessKey}；记录：{expanded.sourceId || '未匹配'} / {expanded.targetId || '未匹配'}</p>
          <p>本表原值{expanded.leftField && expanded.leftField !== expanded.field && expanded.leftField !== '关联记录' ? `（${expanded.leftField}）` : ''}：{expanded.left || '未填写'}</p>
          <p>关联表原值/规则要求{expanded.rightField && expanded.rightField !== expanded.field && expanded.rightField !== '校验条件' ? `（${expanded.rightField}）` : ''}：{expanded.right || '未填写'}</p>
          {expanded.difference && <p>关联值减本表值：{expanded.difference}</p>}
          <p>原因：{expanded.reason}</p><p>规则依据：{expanded.basis}</p><p>{expanded.suggestion}</p>
        </div>}
        <div className="data-check-result-table"><FreezableTable rowKey="fingerprint" columns={visibleColumns} dataSource={findings}
          freezeOptions={freeze.freezeOptions} frozenColumnKeys={freeze.frozenColumnKeys} scrollX={visibleColumns.reduce((sum, c) => sum + Number(c.width ?? 150), 0)} topOffset={0} bodyHeight="100%" columnLayoutKey="crm-data-check-findings"
          pagination={{ current: page, pageSize, total: findings.length, showSizeChanger: true, pageSizeOptions: [20, 50, 100], onChange: (p, size) => { setPage(p); setPageSize(size); } }} /></div>
      </div>}
    </SideSheet>
    <SideSheet title="现行校验规则" visible={rulesOpen} width="80%" onCancel={() => setRulesOpen(false)}>
      <p>规则版本：{options?.version}。从两张表分别查找对应记录，避免漏掉只登记在一边的业务。每个需要核对的字段单独列出，校验不会自动修改数据。</p>
      <div className="data-check-rules">{options?.rules.filter(r => !selected.length || selected.includes(r.sourceCode)).map(r => <article key={r.id}>
        <h3>{r.source} → {r.target} · {r.name}</h3><p>{describeRule(r)}</p>
      </article>)}</div>
    </SideSheet>
  </div></div>;
}
