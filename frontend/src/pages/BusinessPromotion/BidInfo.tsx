import ManagerFilter from '../../components/ManagerFilter';
import useRecordSort from '../../hooks/useRecordSort';
import { useCallback, useEffect, useRef, useState } from 'react';
import { App, DatePicker, Form, Input, InputNumber, Modal, Select, Tag } from '../../components/SemiAntCompat';
import type { ColumnsType } from '../../components/SemiAntCompat';
import { Table } from 'antd';
import { Button as SemiButton, Input as SemiInput } from '@douyinfe/semi-ui';
import { IconDelete, IconDownload, IconExport, IconImport, IconPlus, IconSearch } from '@douyinfe/semi-icons';
import dayjs, { type Dayjs } from 'dayjs';
import {
  addBidInfo, deleteBidInfo, downloadBidHistoryTemplate, downloadBidTemplate, exportBidInfo,
  importBidHistory, importBidInfo,
  listBidInfo, updateBidInfo, getBidReconciliation, getSignedBidReconciliation, type BidInfoQuery,
} from '../../api/bidInfo';
import { submitWeek } from '../../api/weeklyReport';
import { getVisibleManagers, type ManagerOption } from '../../api/scope';
import { usePermission } from '../../contexts/PermissionContext';
import useWeeklySubmitStatus from '../../hooks/useWeeklySubmitStatus';
import ImportResultModal, { type ImportResult } from '../../components/ImportResultModal';
import { showImportError } from '../../utils/importError';
import ColumnFreezeControl, { useColumnFreeze } from '../../components/ColumnFreezeControl';
import FreezableTable from '../../components/FreezableTable';
import { exportTableToCsv } from '../Dashboard/utils/exportTable';
import {
  SemiDataPage, SemiFilterGrid, SemiFilterItem, SemiStickyFilter, SemiTableCard, SemiToolbar,
} from '../../components/SemiDataPage';

const BID_TIME_TYPES = ['历史中标', '本周中标'];
const CURRENT_YEAR = dayjs().year();
const HISTORY_YEAR = CURRENT_YEAR - 1;
const moneyText = (value: unknown) => value === null || value === undefined || value === '' ? '—'
  : Number(value).toLocaleString('zh-CN', { minimumFractionDigits: 2, maximumFractionDigits: 2 });

const RECONCILIATION_COLUMNS = [
  { title: '线索编号', dataIndex: 'leadNumber', width: 155 },
  { title: '问题类型', dataIndex: 'match', width: 110 },
  { title: '线索跟进客户', dataIndex: 'leadCustomerName', width: 160 },
  { title: '中标信息客户', dataIndex: 'bidCustomerName', width: 160 },
  { title: '线索产出（元）', dataIndex: 'leadAmount', align: 'right' as const, width: 130, render: moneyText },
  { title: '中标金额（元）', dataIndex: 'bidAmount', align: 'right' as const, width: 130, render: moneyText },
  { title: '发现的问题', dataIndex: 'reason', width: 350,
    render: (value: unknown) => <div style={{ whiteSpace: 'pre-wrap' }}>{String(value ?? '')}</div> },
  { title: '处理建议', dataIndex: 'suggestion', width: 280 },
];
const SIGNED_RECONCILIATION_COLUMNS = [
  { title: '合同编号', dataIndex: 'contractNo', width: 170 },
  { title: '对应线索编号', dataIndex: 'leadNumbers', width: 170 },
  { title: '商务＋工单明细数', dataIndex: 'completedCount', align: 'right' as const, width: 110 },
  { title: '线索产出合计（元）', dataIndex: 'leadAmount', align: 'right' as const, width: 150, render: moneyText },
  { title: '已完成金额合计（元）', dataIndex: 'completedAmount', align: 'right' as const, width: 150, render: moneyText },
  { title: '差额（已完成－线索）', dataIndex: 'difference', align: 'right' as const, width: 150, render: moneyText },
  { title: '发现的问题', dataIndex: 'status', width: 230 },
  { title: '处理建议', dataIndex: 'suggestion', width: 300 },
];

function exportCheckResults(filename: string, columns: { title: string; dataIndex: string }[], rows: Record<string, unknown>[]) {
  return exportTableToCsv(`${filename}_${dayjs().format('YYYYMMDD_HHmmss')}`, columns.map(column => ({
    title: column.title,
    type: ['leadAmount', 'bidAmount', 'completedAmount', 'difference', 'completedCount'].includes(column.dataIndex) ? 'number' : 'text',
    get: (row) => row[column.dataIndex],
  })), rows);
}

const dateText = (value: unknown) => {
  if (!value) return '';
  const parsed = dayjs(value as any);
  return parsed.isValid() ? parsed.format('YYYY-MM-DD') : '';
};

function downloadBlob(blob: Blob, name: string) {
  const url = URL.createObjectURL(blob);
  const link = document.createElement('a');
  link.href = url;
  link.download = name;
  link.click();
  URL.revokeObjectURL(url);
}

function useStickyFilterHeight(defaultHeight = 112) {
  const searchCardRef = useRef<HTMLDivElement>(null);
  const [searchBarH, setSearchBarH] = useState(defaultHeight);
  useEffect(() => {
    const element = searchCardRef.current;
    if (!element) return;
    const observer = new ResizeObserver(() => setSearchBarH(element.offsetHeight));
    observer.observe(element);
    setSearchBarH(element.offsetHeight);
    return () => observer.disconnect();
  }, []);
  return { searchCardRef, searchBarH };
}

export default function BidInfoList() {
  const { message, modal } = App.useApp();
  const { currentUserId, roleLevel, loaded } = usePermission();
  const { searchCardRef, searchBarH } = useStickyFilterHeight();
  const { submitted, refreshSubmitStatus, markSubmitted } = useWeeklySubmitStatus('bid_info');
  const [form] = Form.useForm();
  const importFileRef = useRef<HTMLInputElement>(null);
  const historyFileRef = useRef<HTMLInputElement>(null);
  const [rows, setRows] = useState<any[]>([]);
  const [total, setTotal] = useState(0);
  const [loading, setLoading] = useState(false);
  const [pageNum, setPageNum] = useState(1);
  const [pageSize, setPageSize] = useState(20);
  const sorting = useRecordSort(() => setPageNum(1));
  const [filters, setFilters] = useState<BidInfoQuery>({});
  const [searchParams, setSearchParams] = useState<BidInfoQuery>({});
  useEffect(() => {
    if (loaded && ['admin', 'sysadmin', 'data_entry'].includes(roleLevel)) { setFilters({}); setSearchParams({}); }
  }, [loaded, roleLevel]);
  const [selected, setSelected] = useState<React.Key[]>([]);
  const selectedIds = selected.map(Number);
  const [editing, setEditing] = useState<any | null>(null);
  const [formOpen, setFormOpen] = useState(false);
  const [saving, setSaving] = useState(false);
  const [managers, setManagers] = useState<ManagerOption[]>([]);
  const [importing, setImporting] = useState(false);
  const [historyOpen, setHistoryOpen] = useState(false);
  const [reconciliation, setReconciliation] = useState<Awaited<ReturnType<typeof getBidReconciliation>>['data'] | null>(null);
  const [checking, setChecking] = useState(false);
  const [signedReconciliation, setSignedReconciliation] = useState<Awaited<ReturnType<typeof getSignedBidReconciliation>>['data'] | null>(null);
  const [checkingSigned, setCheckingSigned] = useState(false);
  const [historyImporting, setHistoryImporting] = useState(false);
  const [importResult, setImportResult] = useState<ImportResult | null>(null);

  const fetchData = useCallback(() => {
    const isCurrent = sorting.beginRequest();
    setLoading(true);
    listBidInfo({ ...sorting.query, ...searchParams, pageNum, pageSize })
      .then((res) => { if (!isCurrent()) return; setRows(res.rows || []); setTotal(res.total || 0); })
      .catch(() => {})
      .finally(() => { if (isCurrent()) setLoading(false); });
  }, [sorting.query, sorting.beginRequest, searchParams, pageNum, pageSize]);

  useEffect(() => { fetchData(); }, [fetchData]);
  useEffect(() => {
    refreshSubmitStatus();
    getVisibleManagers('bid_info').then((res: any) => setManagers(res.data || res || []));
  }, [refreshSubmitStatus]);

  const openAdd = () => { setEditing(null); setFormOpen(true); };
  const openEdit = (row: any) => { setEditing(row); setFormOpen(true); };

  useEffect(() => {
    if (!formOpen) return;
    form.resetFields();
    if (editing) {
      form.setFieldsValue({
        ...editing,
        bidTimeType: editing.bidTimeType === '本周新增' ? '本周中标' : editing.bidTimeType,
        bidDate: editing.bidDate ? dayjs(editing.bidDate) : null,
        contractSignDate: editing.contractSignDate ? dayjs(editing.contractSignDate) : null,
      });
    } else {
      form.setFieldsValue({ bidTimeType: '本周中标', bidDate: dayjs() });
    }
  }, [editing, form, formOpen]);

  const save = async () => {
    const values = await form.validateFields();
    const contractNo = values.contractNo?.trim() || null;
    if (values.contractSigned === '是') {
      if (!contractNo) { message.warning('请输入合同编号'); return; }
      if (!values.contractSignDate) { message.warning('请选择合同签署日期'); return; }
    }
    setSaving(true);
    try {
      const payload = {
        ...values,
        id: editing?.id,
        bidDate: values.bidDate ? dayjs(values.bidDate).format('YYYY-MM-DD') : null,
        contractSigned: values.contractSigned ?? null,
        contractNo,
        contractSignDate: dateText(values.contractSignDate) || null,
      };
      if (editing) await updateBidInfo(payload); else await addBidInfo(payload);
      message.success(editing ? '修改成功' : '新增成功');
      setFormOpen(false);
      fetchData();
      refreshSubmitStatus();
    } finally { setSaving(false); }
  };

  const remove = () => {
    if (!selected.length) return message.warning('请选择要删除的数据');
    modal.confirm({
      title: '确认删除', content: `确认删除选中的 ${selectedIds.length} 条中标信息？`, okButtonProps: { danger: true },
      onOk: () => deleteBidInfo(selectedIds).then(() => {
        message.success('删除成功'); setSelected([]); fetchData(); refreshSubmitStatus();
      }),
    });
  };

  const submit = () => submitWeek('bid_info').then(({ data }) => {
    if (data.submitted) markSubmitted();
  }).catch(() => { /* 请求拦截器显示校验或提交失败原因。 */ });

  const exportData = async () => {
    const blob = await exportBidInfo(searchParams, selectedIds) as unknown as Blob;
    downloadBlob(blob, `中标信息_${dayjs().format('YYYYMMDD')}.xlsx`);
  };

  const currentYear = CURRENT_YEAR;
  const historyYear = HISTORY_YEAR;

  const downloadCurrentTemplate = async () => {
    const blob = await downloadBidTemplate() as unknown as Blob;
    downloadBlob(blob, `${currentYear}年中标信息导入模板.xlsx`);
  };

  const importCurrentFile = async (file: File) => {
    const data = new FormData();
    data.append('file', file);
    setImporting(true);
    try {
      const response: any = await importBidInfo(data);
      setImportResult(response.data || response);
      fetchData();
      refreshSubmitStatus();
    } catch (error) {
      showImportError(error, message.error);
    } finally {
      setImporting(false);
      if (importFileRef.current) importFileRef.current.value = '';
    }
  };

  const downloadHistoryTemplate = async () => {
    const blob = await downloadBidHistoryTemplate() as unknown as Blob;
    downloadBlob(blob, `${historyYear}年历史中标导入模板.xlsx`);
  };

  const importHistoryFile = async (file: File) => {
    const data = new FormData();
    data.append('file', file);
    setHistoryImporting(true);
    try {
      const response: any = await importBidHistory(data);
      setImportResult(response.data || response);
      setHistoryOpen(false);
      fetchData();
      refreshSubmitStatus();
    } catch (error) {
      showImportError(error, message.error);
    } finally {
      setHistoryImporting(false);
      if (historyFileRef.current) historyFileRef.current.value = '';
    }
  };

  const columns: ColumnsType<any> = [
    { title: '中标时间', dataIndex: 'bidTimeType', width: 110,
      render: (value) => <Tag color={value === '本周中标' || value === '本周新增' ? 'green' : 'blue'}>{value === '本周新增' ? '本周中标' : value}</Tag> },
    { title: '中标日期', dataIndex: 'bidDate', width: 115, render: dateText },
    { title: '客户名称', dataIndex: 'customerName', width: 220, ellipsis: true },
    { title: '线索编号', dataIndex: 'leadNumber', width: 140, ellipsis: true, render: (value) => value || '-' },
    { title: '线索名称', dataIndex: 'leadName', width: 220, ellipsis: true, render: (value) => value || '-' },
    { title: '客户关系责任人', dataIndex: 'customerRelationOwner', width: 140, ellipsis: true },
    { title: '中标金额（元）', dataIndex: 'bidAmount', width: 150, align: 'right',
      render: (value) => Number(value || 0).toLocaleString('zh-CN', { maximumFractionDigits: 2 }) },
    { title: '合同是否已签署', dataIndex: 'contractSigned', width: 145,
      render: (value, row) => <>{value || '—'} {row.contractNeedsReview && <Tag color="orange">待核对</Tag>}</> },
    { title: '合同编号', dataIndex: 'contractNo', width: 160, ellipsis: true },
    { title: '合同签署日期', dataIndex: 'contractSignDate', width: 125, render: dateText },
    { title: '产品名称', dataIndex: 'productName', width: 200, ellipsis: true },
    { title: '前后期状态', dataIndex: 'phaseStatus', width: 260, ellipsis: true },
    { title: '操作', key: 'action', fixed: 'right', width: 80, render: (_, row) =>
      <SemiButton theme="borderless" size="small" type="primary" onClick={() => openEdit(row)}>修改</SemiButton> },
  ];
  const {
    freezeOptions, frozenColumnKeys, draftFrozenColumnKeys, setDraftFrozenColumnKeys, confirmFrozenColumns,
  } = useColumnFreeze<any>('crm_bid_info_freeze_columns', columns);
  const totalWidth = columns.reduce((sum, column: any) => sum + (Number(column.width) || 120), 0);

  return (
    <SemiDataPage>
      <input ref={importFileRef} hidden type="file" accept=".xlsx,.xls"
        onChange={(event) => event.target.files?.[0] && importCurrentFile(event.target.files[0])} />
      <input ref={historyFileRef} hidden type="file" accept=".xlsx,.xls"
        onChange={(event) => event.target.files?.[0] && importHistoryFile(event.target.files[0])} />
      <SemiStickyFilter ref={searchCardRef}>
        <SemiFilterGrid>
          <SemiFilterItem label="客户名称" name="customerName">
            <SemiInput showClear placeholder="请输入客户名称" value={filters.customerName}
              onChange={(value) => setFilters((previous) => ({ ...previous, customerName: value }))} />
          </SemiFilterItem>
          <SemiFilterItem label="中标日期（月）">
            <DatePicker type="month" format="YYYY-MM" style={{ width: '100%' }}
              value={filters.bidMonth ? dayjs(filters.bidMonth, 'YYYY-MM') : null}
              onChange={(value: Dayjs | null) => setFilters((previous) => ({
                ...previous, bidMonth: value ? dayjs(value).format('YYYY-MM') : undefined,
              }))} />
          </SemiFilterItem>
          <SemiFilterItem label="线索名称" name="leadName">
            <SemiInput showClear placeholder="请输入线索名称" value={filters.leadName}
              onChange={(value) => setFilters((previous) => ({ ...previous, leadName: value }))} />
          </SemiFilterItem>
          <SemiFilterItem label="中标年份" name="bidYear">
            <Select
              style={{ width: '100%' }}
              value={filters.bidYear}
              optionList={Array.from({ length: 6 }, (_, index) => ({ value: CURRENT_YEAR - index, label: `${CURRENT_YEAR - index}年` }))}
              onChange={(value) => setFilters((previous) => ({ ...previous, bidYear: String(value || '') || undefined }))}
            />
          </SemiFilterItem>
          <SemiFilterItem label="客户经理">
            <ManagerFilter module="bid_info" options={managers} value={filters['params[dataScope]']?.replace(/^user:/, '')}
              onChange={value => setFilters(previous => ({ ...previous, 'params[dataScope]': `user:${value}` }))} />
          </SemiFilterItem>
        </SemiFilterGrid>
        <SemiToolbar
          actions={<>
            <SemiButton theme="solid" type="primary" icon={<IconSearch />}
              onClick={() => { setPageNum(1); setSearchParams(filters); }}>查询</SemiButton>
            <SemiButton theme="solid" type={submitted ? 'primary' : 'warning'}
              style={submitted ? { backgroundColor: '#52c41a', borderColor: '#52c41a' } : undefined}
              onClick={submit}>提交本周数据</SemiButton>
            <SemiButton theme="light" type="secondary" icon={<IconPlus />} onClick={openAdd}>新增</SemiButton>
            <SemiButton theme="light" type="secondary" icon={<IconExport />} onClick={exportData}>导出</SemiButton>
            {currentUserId === 1 && <>
              <SemiButton theme="light" type="secondary" loading={checking} onClick={async () => {
                setChecking(true);
                try { setReconciliation((await getBidReconciliation()).data || []); }
                finally { setChecking(false); }
              }}>线索与中标核查</SemiButton>
              <SemiButton theme="light" type="secondary" loading={checkingSigned} onClick={async () => {
                setCheckingSigned(true);
                try { setSignedReconciliation((await getSignedBidReconciliation()).data || []); }
                finally { setCheckingSigned(false); }
              }}>商务＋工单金额核查</SemiButton>
            </>}
            <SemiButton theme="light" type="secondary" icon={<IconDownload />} onClick={downloadCurrentTemplate}>
              下载{currentYear}年模板
            </SemiButton>
            <SemiButton theme="solid" type="primary" icon={<IconImport />} loading={importing}
              onClick={() => importFileRef.current?.click()}>导入{currentYear}年数据</SemiButton>
            <SemiButton theme="light" type="secondary" icon={<IconImport />} onClick={() => setHistoryOpen(true)}>历史导入</SemiButton>
            <SemiButton theme="light" type="danger" icon={<IconDelete />} disabled={!selected.length} onClick={remove}>
              删除{selectedIds.length ? `(${selectedIds.length})` : ''}
            </SemiButton>
          </>}
          freeze={<ColumnFreezeControl options={freezeOptions} value={draftFrozenColumnKeys}
            appliedCount={frozenColumnKeys.length} onChange={setDraftFrozenColumnKeys} onConfirm={confirmFrozenColumns} />}
        />
      </SemiStickyFilter>
      <SemiTableCard>
        <FreezableTable<any> recordSort={sorting}
          rowKey="id" size="small" loading={loading} columns={columns} freezeOptions={freezeOptions}
          frozenColumnKeys={frozenColumnKeys} dataSource={rows}
          rowSelection={{ selectedRowKeys: selected, onChange: setSelected }} scrollX={totalWidth}
          topOffset={searchBarH} sticky={{ offsetHeader: searchBarH + 6 }} compactBottomArea
          pagination={{ current: pageNum, pageSize, total, showSizeChanger: true, pageSizeOptions: ['20', '50', '100'],
            showTotal: (count) => `共 ${count} 条`, onChange: (page, size) => { setPageNum(page); setPageSize(size); } }}
        />
      </SemiTableCard>

      <Modal title={editing ? '修改中标信息' : '新增中标信息'} open={formOpen}
        onCancel={() => setFormOpen(false)} onOk={save} confirmLoading={saving} width={760} destroyOnHidden>
        <Form form={form} layout="vertical">
          <div style={{ display: 'grid', gridTemplateColumns: '1fr 1fr', gap: '0 16px' }}>
            <Form.Item name="bidTimeType" label="中标时间" rules={[{ required: true, message: '请选择中标时间' }]}>
              <Select optionList={BID_TIME_TYPES.map((value) => ({ value, label: value }))} />
            </Form.Item>
            <Form.Item name="bidDate" label="中标日期" rules={[{ required: true, message: '请选择中标日期' }]}>
              <DatePicker format="YYYY-MM-DD" style={{ width: '100%' }} />
            </Form.Item>
            <Form.Item name="customerName" label="客户名称" rules={[{ required: true }]}>
              <Input maxLength={200} />
            </Form.Item>
            <Form.Item name="leadNumber" label="线索编号" rules={[{ required: true, message: '请输入线索编号' }]}>
              <Input maxLength={100} />
            </Form.Item>
            <Form.Item name="leadName" label="线索名称"><Input maxLength={200} /></Form.Item>
            <Form.Item name="customerRelationOwner" label="客户关系责任人" rules={[{ required: true }]}>
              <Select showSearch optionFilterProp="label"
                optionList={managers.map((manager) => ({ value: manager.nickName, label: manager.nickName }))} />
            </Form.Item>
            <Form.Item name="bidAmount" label="中标金额（元）" rules={[{ required: true }]}>
              <InputNumber min={0} precision={2} style={{ width: '100%' }} />
            </Form.Item>
            <Form.Item name="contractSigned" label="合同是否已签署">
              <Select allowClear optionList={['是', '否'].map((value) => ({ value, label: value }))} />
            </Form.Item>
            <Form.Item name="contractNo" label="合同编号"><Input maxLength={100} /></Form.Item>
            <Form.Item name="contractSignDate" label="合同签署日期">
              <DatePicker format="YYYY-MM-DD" style={{ width: '100%' }} />
            </Form.Item>
          </div>
        </Form>
      </Modal>

      <Modal title={`${historyYear}年历史中标导入`} open={historyOpen} footer={null} onCancel={() => setHistoryOpen(false)} width={560} destroyOnHidden>
        <div style={{ display: 'grid', gap: 18 }}>
          <div style={{ color: '#666', lineHeight: 1.7 }}>
            历史导入仅接受上一自然年（{historyYear}年）的专用模板，不允许通过历史导入写入{currentYear}年任务。
            线索编号为唯一主键；客户名称必须已存在于客户管理中。
          </div>
          <div style={{ display: 'flex', justifyContent: 'flex-end', gap: 12 }}>
            <SemiButton theme="light" type="secondary" icon={<IconDownload />} onClick={downloadHistoryTemplate}>
              下载{historyYear}年历史模板
            </SemiButton>
            <SemiButton theme="solid" type="primary" icon={<IconImport />} loading={historyImporting}
              onClick={() => historyFileRef.current?.click()}>选择文件并导入</SemiButton>
          </div>
        </div>
      </Modal>
      <Modal title={`线索与中标核查：${reconciliation?.length ? `${reconciliation.length} 条待处理` : '未发现问题'}`}
        open={reconciliation !== null} onCancel={() => setReconciliation(null)} width={1400} destroyOnHidden
        footer={<SemiButton theme="solid" type="primary" icon={<IconExport />} disabled={!reconciliation?.length}
          onClick={() => exportCheckResults('线索与中标核查结果', RECONCILIATION_COLUMNS, reconciliation ?? [])}>导出全部结果</SemiButton>}>
        <p>仅显示需要处理的问题。按线索编号核对；客户全称和简称在客户管理中对应同一客户时，视为一致。线索产出已从万元换算为元。</p>
        <Table size="small" rowKey="key" dataSource={reconciliation ?? []} scroll={{ x: 1480 }}
          locale={{ emptyText: '核查完成，你可查看的数据中未发现需要处理的问题' }}
          columns={RECONCILIATION_COLUMNS} pagination={{ pageSize: 20 }} />
      </Modal>
      <Modal title={`商务＋工单金额核查：${signedReconciliation?.length ? `${signedReconciliation.length} 条待处理` : '未发现问题'}`}
        open={signedReconciliation !== null} onCancel={() => setSignedReconciliation(null)} width={1400} destroyOnHidden
        footer={<SemiButton theme="solid" type="primary" icon={<IconExport />} disabled={!signedReconciliation?.length}
          onClick={() => exportCheckResults('商务工单金额核查结果', SIGNED_RECONCILIATION_COLUMNS, signedReconciliation ?? [])}>导出全部结果</SemiButton>}>
        <p>仅显示需要处理的问题，金额一致的合同不显示。按合同编号，将已完成商务、工单的售卖金额合计与已中标且已签署线索的产出比较；所有金额均为元，保留两位小数。</p>
        <Table size="small" rowKey="key" dataSource={signedReconciliation ?? []} scroll={{ x: 1430 }}
          locale={{ emptyText: '核查完成，你可查看的数据中未发现需要处理的问题' }}
          columns={SIGNED_RECONCILIATION_COLUMNS} pagination={{ pageSize: 20 }} />
      </Modal>
      <ImportResultModal open={!!importResult} result={importResult} onClose={() => setImportResult(null)} />
    </SemiDataPage>
  );
}
