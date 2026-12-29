import { useCallback, useContext, useEffect, useRef, useState } from 'react';
import dayjs from 'dayjs';
import { App, DatePicker, Form, Input, InputNumber, Modal, Select, type ColumnsType } from '../../components/SemiAntCompat';
import { FieldRuleContext } from '../../contexts/FieldRuleContext';
import { Button, Input as SemiInput, Select as SemiSelect } from '@douyinfe/semi-ui';
import { IconDelete, IconDownload, IconExport, IconImport, IconPlus, IconSearch } from '@douyinfe/semi-icons';
import ManagerFilter from '../../components/ManagerFilter';
import ColumnFreezeControl, { useColumnFreeze } from '../../components/ColumnFreezeControl';
import FreezableTable from '../../components/FreezableTable';
import ImportResultModal, { type ImportResult } from '../../components/ImportResultModal';
import { normalizeSemiValue, SemiDataPage, SemiFilterGrid, SemiFilterItem, SemiStickyFilter, SemiTableCard, SemiToolbar } from '../../components/SemiDataPage';
import { useCanWriteRow, usePermission } from '../../contexts/PermissionContext';
import useRecordSort from '../../hooks/useRecordSort';
import { getVisibleManagers, type ManagerOption } from '../../api/scope';
import { addMarketPromotion, updateMarketPromotion, deleteMarketPromotions, listMarketPromotions,
  exportMarketPromotions, downloadMarketPromotionTemplate, importMarketPromotions, type MarketPromotionQuery } from '../../api/marketPromotion';
import { showImportError } from '../../utils/importError';
import { submitWeek } from '../../api/weeklyReport';
import useWeeklySubmitStatus from '../../hooks/useWeeklySubmitStatus';

export const MARKET_FIELDS: { key: string; label: string; length: number; options?: string[] }[] = [
  {"key":"promotionProduct","label":"推广产品","length":200},
  {"key":"institutionName","label":"机构名称","length":200},
  {"key":"institutionNature","label":"机构性质","length":100},
  {"key":"serviceManager","label":"客户经理","length":200},
  {"key":"contactDepartment","label":"对接部门","length":200},
  {"key":"departmentHead","label":"部门负责人","length":200},
  {"key":"headPhone","label":"负责人手机","length":100},
  {"key":"contactPerson","label":"联系人","length":200},
  {"key":"contactPhone","label":"联系人手机","length":100},
  {"key":"hasContact","label":"是否加上联系方式","length":20,"options":["是","否"]},
  {"key":"followDates","label":"跟进时间","length":10000},
  {"key":"followProgress","label":"跟进进度","length":2000},
  {"key":"hasSystem","label":"是否有系统","length":20,"options":["是","否"]},
  {"key":"systemVendor","label":"系统厂商","length":200},
  {"key":"customerIntention","label":"客户意向","length":100,"options":["有意向","无意向","不确定","未联系上","已离职"]},
  {"key":"painPoints","label":"目前痛点","length":2000},
  {"key":"nextPlan","label":"后续计划\n（如何接触，如何跟进）","length":2000},
  {"key":"communicationCount","label":"沟通次数","length":0},
  {"key":"leadNumber","label":"是否产生线索","length":100},
];
const widths = Object.fromEntries(MARKET_FIELDS.map(f => [f.key, f.length >= 2000 ? 260 : f.key === 'institutionName' ? 220 : 160]));
const WIDTH_KEY = 'crm_market_promotion_column_widths';
function download(blob: Blob, name: string) {
  const url = URL.createObjectURL(blob);
  const link = document.createElement('a');
  link.href = url; link.download = name; link.click(); URL.revokeObjectURL(url);
}

type FollowUp = { date: string; progress: string };
export function followUpEntries(row: { followDates?: string; followProgress?: string }): FollowUp[] {
  if (!row.followDates) return [];
  const progress = (row.followProgress || '').split(/\r\n|\r|\n/);
  return row.followDates.split(/\r\n|\r|\n/).map((date, index) => ({ date, progress: progress[index] || '' }));
}
export function followUpPayload(entries: FollowUp[] = []) {
  const filled = entries.filter(entry => entry.date || entry.progress.trim());
  if (filled.some(entry => !entry.date)) throw new Error('每次跟进进度都需要填写对应的跟进时间');
  return { followDates: filled.map(entry => entry.date).join('\n') || null,
    followProgress: filled.map(entry => entry.progress.trim()).join('\n') || null };
}
function FollowUpEditor({ value = [], onChange }: { value?: FollowUp[]; onChange?: (value: FollowUp[]) => void }) {
  const { fields } = useContext(FieldRuleContext);
  const change = (index: number, update: Partial<FollowUp>) => onChange?.(value.map((entry, i) => i === index ? { ...entry, ...update } : entry));
  return <div>
    <p>每次跟进的日期与进度成对填写，全部保存在当前这一条记录中。</p>
    <div style={{ display: 'grid', gridTemplateColumns: '160px minmax(0, 1fr) 60px', gap: 8 }}>
      <span>{fields.followDates?.label || '跟进时间'}</span><span>{fields.followProgress?.label || '跟进进度'}</span><span />
      {value.map((entry, index) => <div key={index} style={{ display: 'contents' }}>
        <DatePicker aria-label={`第${index + 1}次跟进时间`} format="YYYY-MM-DD" style={{ width: '100%' }}
          value={entry.date ? dayjs(entry.date) : null} onChange={(date: any) => change(index, { date: date ? date.format('YYYY-MM-DD') : '' })} />
        <Input aria-label={`第${index + 1}次跟进进度`} value={entry.progress} maxLength={2000}
          onChange={(event: any) => change(index, { progress: event.target.value })} />
        <Button type="danger" theme="borderless" aria-label={`删除第${index + 1}次跟进`} onClick={() => onChange?.(value.filter((_, i) => i !== index))}>删除</Button>
      </div>)}
    </div>
    <Button icon={<IconPlus />} style={{ marginTop: 8 }} onClick={() => onChange?.([...value, { date: '', progress: '' }])}>添加跟进</Button>
  </div>;
}

export default function MarketPromotionList({ switcher }: { switcher: React.ReactNode }) {
  const { message, modal } = App.useApp();
  const { submitted, refreshSubmitStatus, markSubmitted } = useWeeklySubmitStatus('business_promotion');
  const permission = usePermission();
  const canWriteRow = useCanWriteRow();
  const [form] = Form.useForm();
  const filterRef = useRef<HTMLDivElement>(null);
  const fileRef = useRef<HTMLInputElement>(null);
  const [filterHeight, setFilterHeight] = useState(160);
  const [rows, setRows] = useState<any[]>([]);
  const [total, setTotal] = useState(0);
  const [loading, setLoading] = useState(false);
  const [pageNum, setPageNum] = useState(1);
  const [pageSize, setPageSize] = useState(20);
  const sorting = useRecordSort(() => setPageNum(1));
  const [filters, setFilters] = useState<MarketPromotionQuery>({});
  const [searchParams, setSearchParams] = useState<MarketPromotionQuery>({});
  const [selected, setSelected] = useState<React.Key[]>([]);
  const [editing, setEditing] = useState<any>();
  const [formOpen, setFormOpen] = useState(false);
  const [saving, setSaving] = useState(false);
  const [managers, setManagers] = useState<ManagerOption[]>([]);
  const [importResult, setImportResult] = useState<ImportResult | null>(null);
  const [columnWidths, setColumnWidths] = useState<Record<string, number>>(() => {
    try { return { ...widths, ...JSON.parse(localStorage.getItem(WIDTH_KEY) || '{}') }; } catch { return widths; }
  });
  const writableManagers = managers.filter(m => permission.writableAll || permission.writableUserIds.includes(m.userId));
  const fetchData = useCallback(() => {
    const current = sorting.beginRequest();
    setLoading(true);
    listMarketPromotions({ ...sorting.query, ...searchParams, pageNum, pageSize })
      .then(res => { if (current()) { setRows(res.rows || []); setTotal(res.total || 0); } })
      .catch(() => {}).finally(() => { if (current()) { setLoading(false); refreshSubmitStatus(); } });
  }, [sorting.query, sorting.beginRequest, searchParams, pageNum, pageSize, refreshSubmitStatus]);
  useEffect(() => { fetchData(); }, [fetchData]);
  useEffect(() => {
    getVisibleManagers('business_promotion').then((res: any) => setManagers(res.data || res || [])).catch(() => {});
    const element = filterRef.current;
    if (!element) return;
    const observer = new ResizeObserver(() => setFilterHeight(element.offsetHeight));
    observer.observe(element); setFilterHeight(element.offsetHeight);
    return () => observer.disconnect();
  }, []);
  useEffect(() => {
    if (!formOpen) return;
    form.resetFields();
    form.setFieldsValue(editing ? { ...editing, followUps: followUpEntries(editing) }
      : { serviceManager: writableManagers.length === 1 ? writableManagers[0].nickName : undefined, followUps: [] });
  }, [formOpen, editing, form]);
  const save = async () => {
    const values = await form.validateFields();
    let followUp;
    try { followUp = followUpPayload(values.followUps); }
    catch (error) { message.error((error as Error).message); return; }
    setSaving(true);
    try {
      const { followUps: _, ...fields } = values;
      const payload = { ...fields, ...followUp, id: editing?.id };
      if (editing) await updateMarketPromotion(payload); else await addMarketPromotion(payload);
      message.success(editing ? '修改成功' : '新增成功');
      setFormOpen(false); fetchData();
    } finally { setSaving(false); }
  };
  const remove = () => modal.confirm({
    title: '确认删除', content: `确认删除选中的 ${selected.length} 条市场推广数据？`, okButtonProps: { danger: true },
    onOk: () => deleteMarketPromotions(selected as number[]).then(() => {
      message.success('删除成功'); setSelected([]); fetchData();
    }),
  });
  const submit = () => submitWeek('business_promotion').then(({ data }) => {
    if (data.submitted) markSubmitted();
  }).catch(() => { /* 请求拦截器显示校验或提交失败原因。 */ });
  const importFile = async (file: File) => {
    const data = new FormData(); data.append('file', file);
    try { const res = await importMarketPromotions(data); setImportResult(res.data || res); setSelected([]); fetchData(); }
    catch (error) { showImportError(error, message.error); }
    finally { if (fileRef.current) fileRef.current.value = ''; }
  };
  const columns: ColumnsType<any> = [
    ...MARKET_FIELDS.map(field => ({
      title: field.label, dataIndex: field.key, width: columnWidths[field.key],
      render: (value: unknown, row: any) => ['followDates', 'followProgress'].includes(field.key)
        ? followUpEntries(row).map((entry, index) => {
          const text = field.key === 'followDates' ? dayjs(entry.date).format('YYYY-MM-DD') : entry.progress;
          return <div key={index} title={text} style={{ height: 28, lineHeight: '28px', whiteSpace: 'nowrap', overflow: 'hidden', textOverflow: 'ellipsis' }}>{text || '—'}</div>;
        })
        : <span style={{ whiteSpace: 'pre-wrap', overflowWrap: 'anywhere' }}>{String(value ?? '')}</span>,
      onHeaderCell: () => ({ onResize: (_: unknown, data: { size: { width: number } }) => setColumnWidths(previous => {
        const next = { ...previous, [field.key]: data.size.width };
        localStorage.setItem(WIDTH_KEY, JSON.stringify(next)); return next;
      }) }),
    })),
    { title: '操作', key: 'action', width: 80, fixed: 'right', render: (_, row) => canWriteRow(row.responsibleUserId)
      ? <Button theme="borderless" type="primary" size="small" onClick={() => { setEditing(row); setFormOpen(true); }}>修改</Button> : null },
  ];
  const freeze = useColumnFreeze<any>('crm_market_promotion_freeze_columns', columns);
  return <SemiDataPage>
    <input hidden ref={fileRef} type="file" accept=".xlsx,.xls" onChange={event => {
      const file = event.target.files?.[0]; if (file) void importFile(file);
    }} />
    <SemiStickyFilter ref={filterRef}>
      <SemiFilterGrid>
        {(['promotionProduct', 'institutionName', 'institutionNature', 'contactPerson'] as const).map(key =>
          <SemiFilterItem key={key} name={key} label={MARKET_FIELDS.find(field => field.key === key)!.label}>
            <SemiInput showClear placeholder="请输入" value={filters[key]} onChange={value => setFilters(old => ({ ...old, [key]: value }))} />
          </SemiFilterItem>)}
        <SemiFilterItem label="客户经理"><ManagerFilter module="business_promotion" value={filters.serviceManager}
          onChange={value => setFilters(old => ({ ...old, serviceManager: value }))} /></SemiFilterItem>
        <SemiFilterItem label="客户意向" name="customerIntention">
          <SemiSelect showClear placeholder="全部" value={filters.customerIntention}
            optionList={MARKET_FIELDS.find(field => field.key === 'customerIntention')!.options!.map(value => ({ label: value, value }))}
            onChange={value => setFilters(old => ({ ...old, customerIntention: normalizeSemiValue(value) }))} />
        </SemiFilterItem>
      </SemiFilterGrid>
      <SemiToolbar actions={<>
        <Button theme="solid" type="primary" icon={<IconSearch />} onClick={() => {
          setPageNum(1); setSelected([]);
          setSearchParams({ ...filters, serviceManager: undefined, 'params[dataScope]': filters.serviceManager ? `user:${filters.serviceManager}` : undefined });
        }}>查询</Button>
        <Button theme="light" type="secondary" icon={<IconPlus />} onClick={() => { setEditing(undefined); setFormOpen(true); }}>新增</Button>
        <Button theme="light" type="secondary" icon={<IconImport />} onClick={() => fileRef.current?.click()}>数据导入</Button>
        <Button theme="light" type="secondary" icon={<IconExport />} onClick={async () => download(await exportMarketPromotions({ ...sorting.query, ...searchParams }, selected as number[]) as unknown as Blob, `市场推广_${dayjs().format('YYYYMMDD')}.xlsx`)}>导出</Button>
        <Button theme="light" type="secondary" icon={<IconDownload />} onClick={async () => download(await downloadMarketPromotionTemplate() as unknown as Blob, '市场推广导入模板.xlsx')}>模板导出</Button>
        <Button theme="solid" type={submitted ? 'primary' : 'warning'} style={submitted ? { backgroundColor: '#52c41a', borderColor: '#52c41a' } : undefined}
          onClick={submit}>提交本周数据</Button>
        {permission.canDelete && <Button theme="light" type="danger" icon={<IconDelete />} disabled={!selected.length} onClick={remove}>删除</Button>}
      </>} freeze={<ColumnFreezeControl options={freeze.freezeOptions} value={freeze.draftFrozenColumnKeys}
        appliedCount={freeze.frozenColumnKeys.length} onChange={freeze.setDraftFrozenColumnKeys} onConfirm={freeze.confirmFrozenColumns} />} />
      {switcher}
    </SemiStickyFilter>
    <SemiTableCard>
      <FreezableTable recordSort={sorting} rowKey="id" size="small" loading={loading} columns={columns}
        freezeOptions={freeze.freezeOptions} frozenColumnKeys={freeze.frozenColumnKeys} dataSource={rows}
        rowSelection={{ selectedRowKeys: selected, onChange: setSelected }}
        scrollX={columns.reduce((sum, column) => sum + Number(column.width || 120), 0)}
        topOffset={filterHeight} sticky={{ offsetHeader: filterHeight + 6 }} compactBottomArea
        pagination={{ current: pageNum, pageSize, total, showSizeChanger: true, pageSizeOptions: ['20', '50', '100'],
          showTotal: count => `共 ${count} 条`, onChange: (page, size) => { setPageNum(page); setPageSize(size); } }} />
    </SemiTableCard>
    <Modal title={editing ? '修改市场推广' : '新增市场推广'} open={formOpen} width={860} destroyOnHidden
      onCancel={() => setFormOpen(false)} onOk={save} confirmLoading={saving}>
      <Form form={form} layout="vertical">
        <div style={{ display: 'grid', gridTemplateColumns: '1fr 1fr', gap: '0 16px' }}>
          {MARKET_FIELDS.filter(field => !['followDates', 'followProgress'].includes(field.key)).map(field => <Form.Item key={field.key} name={field.key} label={field.label}
            rules={['promotionProduct', 'institutionName'].includes(field.key) ? [{ required: true }] : undefined}
            extra={field.key === 'leadNumber' ? '可留空；如产生线索，请填写线索编号。提交时未找到对应线索将提醒，核对后可继续提交。' : undefined}>
            {field.key === 'serviceManager' ? <Select allowClear showSearch optionFilterProp="label"
              optionList={writableManagers.map(m => ({ label: m.nickName, value: m.nickName }))} />
              : field.options ? <Select allowClear optionList={field.options.map(value => ({ label: value, value }))} />
              : field.key === 'communicationCount' ? <InputNumber min={0} max={2147483647} precision={0} style={{ width: '100%' }} />
              : field.length >= 2000 ? <Input.TextArea rows={4} maxLength={field.length} />
              : <Input allowClear placeholder={field.key === 'leadNumber' ? '可留空，产生线索时填写线索编号' : undefined}
                disabled={!!editing && ['promotionProduct', 'institutionName'].includes(field.key)} maxLength={field.length} />}
          </Form.Item>)}
        </div>
        <Form.Item name="followUps" label="跟进记录"><FollowUpEditor /></Form.Item>
      </Form>
    </Modal>
    <ImportResultModal open={!!importResult} result={importResult} onClose={() => setImportResult(null)} />
  </SemiDataPage>;
}

