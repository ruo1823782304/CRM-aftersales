import ManagerFilter from '../../components/ManagerFilter';
import { useCallback, useEffect, useMemo, useRef, useState } from 'react';
import { App, Form, Input, Select, Button, Modal, DatePicker, Space } from '../../components/SemiAntCompat';
import { Button as SemiButton, Input as SemiInput, Select as SemiSelect, Spin } from '@douyinfe/semi-ui';
import { IconSearch, IconExport, IconImport, IconDownload, IconDelete, IconPlus, IconSetting } from '@douyinfe/semi-icons';
import dayjs from 'dayjs';
import type { ColumnsType } from '../../components/SemiAntCompat';
import ColumnFreezeControl, { useColumnFreeze } from '../../components/ColumnFreezeControl';
import ColumnVisibilityControl, { useHiddenColumns } from '../../components/ColumnVisibilityControl';
import FreezableTable from '../../components/FreezableTable';
import useRecordSort from '../../hooks/useRecordSort';
import { SemiDataPage, SemiStickyFilter, SemiFilterGrid, SemiFilterItem, SemiToolbar, SemiTableCard, normalizeSemiValue } from '../../components/SemiDataPage';
import { TableGuideText } from '../../components/TableGuide';
import { forecastOptions, forecastList, forecastSave, forecastDelete, forecastSettings, forecastDownload, forecastImport, forecastCheck, forecastCheckDownload, type ForecastCheck, type ForecastProblem, type ForecastOptions, type ForecastRow, type ForecastField } from '../../api/signForecast';

const unitsPerCent = BigInt('1' + '0'.repeat(28));
const decimalAmount = /^[+-]?(?:\d+(?:\.\d*)?|\.\d+)$/;

function amountUnits(value: string): bigint {
  const [whole, fraction = ''] = value.split('.');
  return BigInt(whole + fraction.padEnd(30, '0').slice(0, 30));
}

function displayAmount(units: bigint): string {
  const zero = BigInt(0), hundred = BigInt(100);
  const cents = ((units < zero ? -units : units) + unitsPerCent / BigInt(2)) / unitsPerCent;
  return `${units < zero && cents !== zero ? '-' : ''}${cents / hundred}.${String(cents % hundred).padStart(2, '0')}`;
}

function ForecastAmountInput({ value, onChange, disabled }: {
  value?: string | null;
  onChange?: (event: React.ChangeEvent<HTMLInputElement>) => void;
  disabled: boolean;
}) {
  const [focused, setFocused] = useState(false);
  const text = String(value ?? '');
  return <Input inputMode="decimal" disabled={disabled}
    value={!focused && decimalAmount.test(text) ? displayAmount(amountUnits(text)) : text}
    onFocus={() => setFocused(true)} onBlur={() => setFocused(false)} onChange={onChange} />;
}

export default function SignForecast() {
  const { modal, message } = App.useApp();
  const [form] = Form.useForm();
  const [options, setOptions] = useState<ForecastOptions>();
  const [filters, setFilters] = useState<Record<string, string | undefined>>({});
  const [query, setQuery] = useState<Record<string, string | undefined>>({});
  const [rows, setRows] = useState<ForecastRow[]>([]), [total, setTotal] = useState(0);
  const [page, setPage] = useState(1), [size, setSize] = useState(20);
  const [loading, setLoading] = useState(false), [busy, setBusy] = useState(false);
  const [importing, setImporting] = useState(false), [showImportProgress, setShowImportProgress] = useState(false);
  useEffect(() => {
    setShowImportProgress(false);
    if (!importing) return;
    const timer = setTimeout(() => setShowImportProgress(true), 5000);
    return () => clearTimeout(timer);
  }, [importing]);
  const [selected, setSelected] = useState<React.Key[]>([]);
  const [editing, setEditing] = useState<ForecastRow | null | undefined>();
  const [settings, setSettings] = useState<ForecastField[]>();
  const [checkResult, setCheckResult] = useState<ForecastCheck>();
  const [checkOpen, setCheckOpen] = useState(false), [checking, setChecking] = useState(false);
  const [problemPage, setProblemPage] = useState(1), [problemSize, setProblemSize] = useState(20);
  const [problemWidths, setProblemWidths] = useState<Record<string, number>>(() => {
    try { return JSON.parse(localStorage.getItem('crm_sign_forecast_check_widths') || '{}'); } catch { return {}; }
  });
  const problemColumns = useMemo<ColumnsType<ForecastProblem>>(() => (
    [['recordId', '记录ID', 100], ['customerName', '客户', 200], ['productName', '产品', 180], ['serviceManager', '客服专员', 110],
      ['field', '字段', 200], ['originalValue', '原值', 200], ['rule', '规则', 240], ['reason', '原因', 360]] as const
  ).map(([key, title, width]) => ({
    key, dataIndex: key, title, width: problemWidths[key] || width,
    render: (value: string) => <span style={{ whiteSpace: 'pre-wrap', overflowWrap: 'anywhere' }}>{value === '' ? '（空）' : value}</span>,
    onHeaderCell: () => ({ onResize: (_: unknown, data: { size: { width: number } }) => setProblemWidths(old => {
      const next = { ...old, [key]: Math.max(80, data.size.width) }; localStorage.setItem('crm_sign_forecast_check_widths', JSON.stringify(next)); return next;
    }) }),
  })), [problemWidths]);
  const problemFreeze = useColumnFreeze('crm_sign_forecast_check_frozen', problemColumns);
  const file = useRef<HTMLInputElement>(null), search = useRef<HTMLDivElement>(null);
  const [height, setHeight] = useState(128);
  const columnFilterOptions = useMemo<Record<string, string[]> | undefined>(() => options ? {
    ...Object.fromEntries(options.fields.filter(f => f.type === 'enum').map(f => [f.key, f.options])),
    originalUsage: options.originalUsageOptions,
  } : undefined, [options]);
  const sorting = useRecordSort(() => setPage(1), columnFilterOptions);
  const { query: columnQuery, beginRequest } = sorting;
  const [widths, setWidths] = useState<Record<string, number>>(() => {
    try { return JSON.parse(localStorage.getItem('crm_sign_forecast_widths') || '{}'); } catch { return {}; }
  });
  const loadOptions = useCallback(async () => { const res = await forecastOptions(); setOptions(res.data); }, []);
  useEffect(() => { void loadOptions(); }, [loadOptions]);
  useEffect(() => {
    const el = search.current; if (!el) return;
    const observer = new ResizeObserver(() => setHeight(el.offsetHeight)); observer.observe(el);
    return () => observer.disconnect();
  }, []);
  const load = useCallback(async () => {
    const isCurrent = beginRequest(); setLoading(true);
    try { const res = await forecastList({ ...columnQuery, ...query, pageNum: page, pageSize: size }); if (isCurrent()) { setRows(res.rows); setTotal(res.total); setSelected([]); } }
    finally { if (isCurrent()) setLoading(false); }
  }, [beginRequest, columnQuery, query, page, size]);
  useEffect(() => { void load(); }, [load]);
  const open = useCallback((row: ForecastRow | null) => {
    form.resetFields();
    const values = { ...row };
    options?.fields.forEach(f => { if (f.type === 'date') values[f.key] = row?.[f.key] ? dayjs(row[f.key]) : null; });
    if (!row && options?.writableManagers.length === 1) values.serviceManager = options.writableManagers[0].nickName;
    form.setFieldsValue(values); setEditing(row);
  }, [form, options]);
  const columns = useMemo<ColumnsType<ForecastRow>>(() => [
    ...(options?.fields || []).map(f => ({
      key: f.key, dataIndex: f.key, title: f.label, width: widths[f.key] || (f.key === 'customerName' || f.key === 'productName' ? 220 : 180),
      render: (value: any) => value == null || value === '' ? '-' : f.type === 'amount' ? displayAmount(amountUnits(String(value))) : value,
      onHeaderCell: () => ({ onResize: (_: unknown, data: { size: { width: number } }) => setWidths(old => {
        const next = { ...old, [f.key]: Math.max(80, data.size.width) }; localStorage.setItem('crm_sign_forecast_widths', JSON.stringify(next)); return next;
      }) }),
    })),
    { key: 'action', title: '操作', fixed: 'right', width: 90, render: (_: unknown, row: ForecastRow) => <Button type="link" disabled={!row.canEdit} onClick={() => open(row)}>编辑</Button> },
  ], [options, widths, open]);
  const visibility = useHiddenColumns('crm_sign_forecast_hidden', columns);
  const visibleColumns = useMemo(() => columns.filter((c: any) => !visibility.hiddenColumnKeys.includes(String(c.key))), [columns, visibility.hiddenColumnKeys]);
  const freeze = useColumnFreeze('crm_sign_forecast_frozen', visibleColumns);
  const download = async (template: boolean) => {
    setBusy(true);
    try {
      const data = await forecastDownload(template, { ...columnQuery, ...query, ids: selected.length ? selected.join(',') : undefined });
      const url = URL.createObjectURL(data instanceof Blob ? data : new Blob([data as unknown as BlobPart]));
      const a = document.createElement('a'); a.href = url; a.download = template ? '新签预测导入模板.xlsx' : '新签预测.xlsx'; a.click(); URL.revokeObjectURL(url);
    } finally { setBusy(false); }
  };
  const save = async () => {
    const values = await form.validateFields();
    options?.fields.forEach(f => { if (f.type === 'date') values[f.key] = values[f.key] ? dayjs(values[f.key]).format('YYYY-MM-DD') : null; });
    setBusy(true);
    try { await forecastSave(values, editing?.id); setEditing(undefined); message.success('保存成功'); await Promise.all([load(), loadOptions()]); }
    finally { setBusy(false); }
  };
  const updateDifference = () => {
    const a = String(form.getFieldValue('estimatedAmount') ?? ''), b = String(form.getFieldValue('signedAmount') ?? '');
    form.setFieldValue('difference', decimalAmount.test(a) && decimalAmount.test(b)
      ? displayAmount(amountUnits(a) - amountUnits(b)) : null);
  };
  const upload = async (selectedFile: File) => {
    if (busy) return;
    setBusy(true); setImporting(true);
    try { const res = await forecastImport(selectedFile); setImporting(false); message.success(`导入成功：新增${res.data.inserted}条，更新${res.data.updated}条`); await Promise.all([load(), loadOptions()]); }
    catch { /* 统一拦截器展示导入或刷新失败原因。 */ }
    finally { setImporting(false); setBusy(false); }
  };
  const runCheck = async () => {
    setChecking(true);
    try { const res = await forecastCheck(); setCheckResult(res.data); setProblemPage(1); setCheckOpen(true); }
    finally { setChecking(false); }
  };
  const downloadProblems = async () => {
    if (!checkResult) return;
    setBusy(true);
    try {
      const data = await forecastCheckDownload(checkResult.checkId);
      const url = URL.createObjectURL(data instanceof Blob ? data : new Blob([data as unknown as BlobPart]));
      const a = document.createElement('a'); a.href = url; a.download = '新签预测问题清单.xlsx'; a.click(); URL.revokeObjectURL(url);
    } finally { setBusy(false); }
  };
  return <SemiDataPage>
    <SemiStickyFilter ref={search}>
      <SemiFilterGrid>
        {([['customerName', '客户名称'], ['productName', '产品模块'], ['serviceManager', '客户经理'], ['originalUsage', '在用状态'], ['signedLastYear', '是否签署']] as const).map(([key, label]) => <SemiFilterItem key={key} label={label} name={key}>
          {key === 'serviceManager' ? <ManagerFilter options={options?.managerOptions} value={filters['params[dataScope]']?.replace(/^user:/, '')} onChange={value => setFilters(old => ({ ...old, 'params[dataScope]': value ? `user:${value}` : undefined }))} /> : key === 'customerName' || key === 'productName' ? <SemiInput value={filters[key] || ''} showClear placeholder={`请输入${label}`} onChange={value => setFilters(old => ({ ...old, [key]: value }))} /> : <SemiSelect value={filters[key]} showClear filter placeholder={`请选择${label}`} optionList={(columnFilterOptions?.[key] ?? []).map(v => ({ label: v, value: v }))} onChange={value => setFilters(old => ({ ...old, [key]: normalizeSemiValue(value) }))} />}
        </SemiFilterItem>)}
      </SemiFilterGrid>
      <SemiToolbar guideLabels={Object.fromEntries(options?.fields.map(f => [f.key, f.label]) || [])} actions={<>
        <SemiButton theme="solid" icon={<IconSearch />} onClick={() => { setPage(1); setQuery({ ...filters }); }}>查询</SemiButton>
        <SemiButton loading={checking} disabled={busy || !options} onClick={() => void runCheck()}>校验全部可见数据</SemiButton>
        {checkResult && <SemiButton onClick={() => setCheckOpen(true)}>查看校验结果</SemiButton>}
        <SemiButton icon={<IconExport />} disabled={busy || !options} onClick={() => void download(false)}>导出</SemiButton>
        <SemiButton icon={<IconDownload />} disabled={busy || !options} onClick={() => void download(true)}>模板导出</SemiButton>
        <SemiButton icon={<IconImport />} loading={importing} disabled={busy || !options} onClick={() => file.current?.click()}>数据导入</SemiButton>
        <SemiButton icon={<IconPlus />} disabled={!options} onClick={() => open(null)}>新增</SemiButton>
        {options?.canDelete && <SemiButton type="danger" icon={<IconDelete />} disabled={!selected.length} onClick={() => modal.confirm({ title: `确认删除选中的${selected.length}条预测？`, onOk: async () => { await forecastDelete(selected); message.success('已删除'); await Promise.all([load(), loadOptions()]); } })}>删除</SemiButton>}
        {options?.canDelete && <SemiButton icon={<IconSetting />} onClick={() => setSettings(structuredClone(options.fields))}>表头及下拉设置</SemiButton>}
        <ColumnVisibilityControl options={visibility.visibilityOptions} value={visibility.hiddenColumnKeys} onChange={visibility.setHiddenColumnKeys} />
      </>} freeze={<ColumnFreezeControl options={freeze.freezeOptions} value={freeze.draftFrozenColumnKeys} appliedCount={freeze.frozenColumnKeys.length} onChange={freeze.setDraftFrozenColumnKeys} onConfirm={freeze.confirmFrozenColumns} />} />
    </SemiStickyFilter>
    <SemiTableCard><FreezableTable recordSort={sorting}
      rowKey="id" size="small" columns={visibleColumns} dataSource={rows} loading={loading}
      freezeOptions={freeze.freezeOptions} frozenColumnKeys={freeze.frozenColumnKeys}
      scrollX={visibleColumns.reduce((sum, c: any) => sum + Number(c.width || 180), 48)}
      topOffset={height} fillViewport compactBottomArea
      rowSelection={{ selectedRowKeys: selected, onChange: setSelected }}
      pagination={{ current: page, pageSize: size, total, showSizeChanger: true, pageSizeOptions: ['20', '50', '100', '200', '500'], showTotal: n => `共 ${n} 条`, onChange: (p, s) => { setPage(p); setSize(s); } }}
    /></SemiTableCard>
    <input ref={file} type="file" accept=".xlsx,.xls" style={{ display: 'none' }} onChange={e => { const chosen = e.target.files?.[0]; e.target.value = ''; if (chosen) void upload(chosen); }} />
    <Modal title="数据导入" open={importing && showImportProgress} footer={null} closable={false} maskClosable={false} closeOnEsc={false} width={420}>
      <Space><Spin /><span role="status" aria-live="polite">数据正在导入中，请不要切换页面</span></Space>
    </Modal>
    <Modal title="新签预测校验结果" open={checkOpen} width="94vw" style={{ margin: '16px auto' }} bodyStyle={{ maxHeight: 'calc(100vh - 120px)', overflowY: 'auto' }} footer={null} onCancel={() => setCheckOpen(false)}>
      {checkResult && <>
        <p>检查记录数：{checkResult.checkedRecords} · 问题记录数：{checkResult.problemRecords} · 问题总数：{checkResult.problemCount}</p>
        <p>检查范围为当前账号可见的全部记录，不受页面筛选、分页和勾选影响。校验时间：{checkResult.checkedAt}（上海时间）。</p>
        <p>{checkResult.formulaNotice}</p>
        <p>清单保留最近一次校验结果，60分钟内可下载；下载不重新校验。业务数据修改后需手动重新校验。</p>
        <SemiToolbar showGuide={false} actions={<SemiButton icon={<IconDownload />} disabled={busy || !checkResult.canExport} onClick={() => void downloadProblems()}>下载本次问题清单</SemiButton>}
          freeze={<ColumnFreezeControl options={problemFreeze.freezeOptions} value={problemFreeze.draftFrozenColumnKeys} appliedCount={problemFreeze.frozenColumnKeys.length} onChange={problemFreeze.setDraftFrozenColumnKeys} onConfirm={problemFreeze.confirmFrozenColumns} />} />
        <SemiTableCard><FreezableTable columns={problemColumns} dataSource={checkResult.problems.slice((problemPage - 1) * problemSize, problemPage * problemSize)}
          rowKey={row => `${row.recordId}:${row.fieldKey}:${row.rule}:${row.reason}`} size="small"
          freezeOptions={problemFreeze.freezeOptions} frozenColumnKeys={problemFreeze.frozenColumnKeys}
          scrollX={problemColumns.reduce((sum, c) => sum + Number(c.width || 180), 0)} topOffset={0} bodyHeight="max(160px, min(480px, calc(100vh - 480px)))"
          pagination={{ current: problemPage, pageSize: problemSize, total: checkResult.problemCount, showSizeChanger: true, pageSizeOptions: ['20', '50', '100'], showTotal: n => `共 ${n} 个问题`, onChange: (p, s) => { setProblemPage(p); setProblemSize(s); } }}
        /></SemiTableCard>
      </>}
    </Modal>
    <Modal title={editing ? '编辑新签预测' : '新增新签预测'} open={editing !== undefined} width={1000} destroyOnHidden confirmLoading={busy} onCancel={() => setEditing(undefined)} onOk={save}>
      <Form form={form} layout="vertical"><div style={{ display: 'grid', gridTemplateColumns: 'repeat(3, minmax(0, 1fr))', gap: '0 16px' }}>
        {options?.fields.map(f => {
          const identity = ['customerName', 'productName', 'serviceManager'].includes(f.key);
          const disabled = f.key === 'difference' || (!options.canDelete && !f.editable && !(editing === null && identity));
          return <Form.Item key={f.key} name={f.key} label={f.label} rules={identity ? [{ required: true, message: '请填写此项' }] : []}>
            {f.key === 'serviceManager' ? <Select disabled={disabled} options={options.writableManagers.map(m => ({ label: m.nickName, value: m.nickName }))} /> : f.type === 'enum' ? <Select disabled={disabled} allowClear options={f.options.map(v => ({ label: v, value: v }))} /> : f.type === 'date' ? <DatePicker disabled={disabled} format="YYYY-MM-DD" style={{ width: '100%' }} /> : f.type === 'amount' ? <ForecastAmountInput disabled={disabled} onChange={f.key === 'estimatedAmount' || f.key === 'signedAmount' ? updateDifference : undefined} /> : <Input disabled={disabled} maxLength={identity ? 200 : 1000} />}
          </Form.Item>;
        })}
      </div></Form>
    </Modal>
    <Modal title="表头及下拉设置" open={!!settings} width={900} destroyOnHidden confirmLoading={busy} onCancel={() => setSettings(undefined)} onOk={async () => {
      if (!settings || !options) return; setBusy(true);
      try { await forecastSettings(settings, options.version); await loadOptions(); setSettings(undefined); message.success('设置已保存，导入请使用最新模板'); }
      finally { setBusy(false); }
    }}><TableGuideText guideKey="signForecast" labels={Object.fromEntries(options?.fields.map(f => [f.key, f.label]) || [])} /><p>表头不能重复。下拉选项每行一个；已有数据使用的选项不能删除。主键字段及组合不可修改。</p>
      {settings?.map((f, i) => <div key={f.key} style={{ marginBottom: 16 }}><Space><span>{String.fromCharCode(65 + i)}列</span><span>{['customerName', 'productName'].includes(f.key) ? '主键字段' : '非主键字段'}</span><Input value={f.label} onChange={e => setSettings(old => old?.map((v, n) => n === i ? { ...v, label: e.target.value } : v))} /></Space>{f.type === 'enum' && <Input.TextArea value={f.options.join('\n')} rows={4} onChange={e => setSettings(old => old?.map((v, n) => n === i ? { ...v, options: e.target.value.split('\n') } : v))} />}</div>)}
    </Modal>
  </SemiDataPage>;
}
