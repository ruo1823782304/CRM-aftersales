import ManagerFilter from '../../components/ManagerFilter';
import { DEFAULT_FOCUS } from '../../utils/listFilters';
import useRecordSort from '../../hooks/useRecordSort';
import React, { useState, useEffect, useCallback, useRef, useMemo } from 'react';
import { App, Card, Form, Input, Select, Button, Table, Tag, Modal, DatePicker, Tooltip } from '../../components/SemiAntCompat';
import { IconPlus, IconSearch, IconExport, IconImport, IconDownload, IconDelete } from '@douyinfe/semi-icons';
import { Button as SemiButton, Card as SemiCard, Input as SemiInput, Select as SemiSelect } from '@douyinfe/semi-ui';
import type { ColumnsType } from '../../components/SemiAntCompat';
import dayjs from 'dayjs';
import {
  listInvoices, addInvoice, updateInvoice, exportInvoices,
  downloadInvoiceTemplate, importInvoices, deleteInvoices,
} from '../../api/invoice';
import { getCreateOwners, getVisibleManagers, type ManagerOption } from '../../api/scope';
import { usePermission, useCanWriteModuleRow } from '../../contexts/PermissionContext';
import { submitWeek } from '../../api/weeklyReport';
import useWeeklySubmitStatus from '../../hooks/useWeeklySubmitStatus';
import ImportResultModal, { ImportResult } from '../../components/ImportResultModal';
import { showImportError } from '../../utils/importError';
import ColumnFreezeControl, { useColumnFreeze, getColumnKey } from '../../components/ColumnFreezeControl';
import ColumnVisibilityControl, { useHiddenColumns } from '../../components/ColumnVisibilityControl';
import FreezableTable from '../../components/FreezableTable';
import {
  normalizeSemiValue,
  SemiDataPage,
  SemiFilterGrid,
  SemiFilterItem,
  SemiStickyFilter,
  SemiTableCard,
  SemiToolbar,
} from '../../components/SemiDataPage';

type InvoiceRecord = any;

const defaultWidths: Record<string, number> = {
  paymentType: 100,
  needChange: 120,
  expectedChangeTime: 120,
  changeReason: 180,
  changeCount: 110,
  cumulativeChangeTime: 120,
  focus: 100,
  expectedInvoiceTime: 120,
  invoiceDueDate: 120,
  customerName: 130,
  contractNo: 130,
  contractName: 160,
  firstInvoiceTime: 130,
  contractAmount: 120,
  paymentRound: 90,
  paymentCondition: 160,
  amount: 120,
  responsible: 100,
};

const paymentTypes = ['维护', '项目尾款', '商务款', '工单', '制度包'];
const focusOptions = ['未激活', '已超期', '2周', '4周', '6周', '已完成'];

const focusColor: Record<string, string> = {
  '未激活': 'default', '已超期': 'red', '2周': 'volcano', '4周': 'orange', '6周': 'gold', '已完成': 'blue',
};

const changeColor: Record<string, string> = { '是': 'red', '否': 'green' };

type InvoiceFilterState = {
  customerName: string;
  paymentType?: string;
  manager?: string;
  needChange?: string;
  focus?: string[];
  expectedInvoiceTime?: string;
};

const initialFilters: InvoiceFilterState = {
  customerName: '',
  paymentType: undefined,
  manager: undefined,
  needChange: undefined,
  focus: DEFAULT_FOCUS,
  expectedInvoiceTime: undefined,
};

export default function InvoiceList() {
  const { modal, message } = App.useApp();
  const { submitted: weekSubmitted, refreshSubmitStatus, markSubmitted } = useWeeklySubmitStatus('invoice');
  const { canDelete, roleLevel, currentUserId, loaded: permissionLoaded } = usePermission();
  const isAdmin = ['admin', 'sysadmin', 'data_entry'].includes(roleLevel);
  const canWriteRow = useCanWriteModuleRow('invoice');
  const [modalForm] = Form.useForm();
  const [dataSource, setDataSource] = useState<InvoiceRecord[]>([]);
  const [total, setTotal] = useState(0);
  const [loading, setLoading] = useState(false);
  const [pageNum, setPageNum] = useState(1);
  const [pageSize, setPageSize] = useState(20);
  const sorting = useRecordSort(() => setPageNum(1));
  const [modalOpen, setModalOpen] = useState(false);
  const [currentRecord, setCurrentRecord] = useState<InvoiceRecord | null>(null);
  const [searchParams, setSearchParams] = useState<Record<string, any>>({ focus: JSON.stringify(DEFAULT_FOCUS) });
  const [filters, setFilters] = useState<InvoiceFilterState>(initialFilters);
  const [selectedRowKeys, setSelectedRowKeys] = useState<React.Key[]>([]);
  const [managers, setManagers] = useState<ManagerOption[]>([]);
  const [createOwners, setCreateOwners] = useState<ManagerOption[]>([]);
  const [saving, setSaving] = useState(false);
  const savePending = useRef(false);
  useEffect(() => { getCreateOwners('invoice').then(({ data }) => setCreateOwners(data)).catch(() => {}); }, []);

  useEffect(() => {
    getVisibleManagers('invoice').then((res: any) => {
      const list = res?.data || res || [];
      setManagers(Array.isArray(list) ? list : []);
    }).catch(() => {});
  }, []);

  const fileInputRef = useRef<HTMLInputElement>(null);
  const [importResult, setImportResult] = useState<ImportResult | null>(null);
  const searchCardRef = useRef<HTMLDivElement>(null);
  const [searchBarH, setSearchBarH] = useState(72);
  const topScrollRef = useRef<HTMLDivElement>(null);
  const tableWrapRef = useRef<HTMLDivElement>(null);

  const [colWidths, setColWidths] = useState<Record<string, number>>(() => {
    try {
      const saved = localStorage.getItem('crm_invoice_col_widths');
      return saved ? { ...defaultWidths, ...JSON.parse(saved) } : defaultWidths;
    } catch {
      return defaultWidths;
    }
  });

  useEffect(() => {
    const el = searchCardRef.current;
    if (!el) return;
    const ro = new ResizeObserver(() => setSearchBarH(el.offsetHeight));
    ro.observe(el);
    setSearchBarH(el.offsetHeight);
    return () => ro.disconnect();
  }, []);

  useEffect(() => {
    const topScroll = topScrollRef.current;
    if (!topScroll) return;
    let cleanup: (() => void) | null = null;
    const timer = setTimeout(() => {
      const tableWrap = tableWrapRef.current;
      if (!tableWrap) return;
      const tableBody = (
        tableWrap.querySelector('.ant-table-body') ||
        tableWrap.querySelector('.ant-table-content')
      ) as HTMLElement | null;
      if (!tableBody) return;
      let syncing = false;
      const onTop = () => { if (syncing) return; syncing = true; tableBody.scrollLeft = topScroll.scrollLeft; syncing = false; };
      const onTable = () => { if (syncing) return; syncing = true; topScroll.scrollLeft = tableBody.scrollLeft; syncing = false; };
      topScroll.addEventListener('scroll', onTop);
      tableBody.addEventListener('scroll', onTable);
      cleanup = () => { topScroll.removeEventListener('scroll', onTop); tableBody.removeEventListener('scroll', onTable); };
    }, 100);
    return () => { clearTimeout(timer); cleanup?.(); };
  }, [dataSource, colWidths]);

  const handleResize = useCallback(
    (key: string) => (_: any, { size }: { size: { width: number } }) => {
      setColWidths((prev) => {
        const next = { ...prev, [key]: Math.max(size.width, 60) };
        localStorage.setItem('crm_invoice_col_widths', JSON.stringify(next));
        return next;
      });
    },
    []
  );

  // 关注标识：写入时原样保留，仅每周五定时任务统一修正；仅管理员可手动改，无需在打开列表页时刷新
  const fetchData = useCallback((params: Record<string, any> = searchParams) => {
    const isCurrent = sorting.beginRequest();
    setLoading(true);
    listInvoices({ ...sorting.query, pageNum, pageSize, ...params })
      .then((res) => { if (!isCurrent()) return; setDataSource(res.rows); setTotal(res.total); })
      .catch(() => {})
      .finally(() => { if (!isCurrent()) return; setLoading(false); refreshSubmitStatus(); });
  }, [sorting.query, sorting.beginRequest, pageNum, pageSize, searchParams, refreshSubmitStatus]);

  useEffect(() => { fetchData(); }, [fetchData]);

  const handleSearch = () => {
    const params: Record<string, any> = {};
    if (filters.customerName.trim()) params.customerName = filters.customerName.trim();
    if (filters.paymentType) params.paymentType = filters.paymentType;
    params['params[dataScope]'] = filters.manager ? `user:${filters.manager}` : undefined;
    if (filters.needChange) params.needChange = filters.needChange;
    if (filters.focus && filters.focus.length) params.focus = JSON.stringify(filters.focus);
    if (filters.expectedInvoiceTime) params.expectedInvoiceTime = filters.expectedInvoiceTime;
    setPageNum(1);
    setSearchParams(params);
  };

  // ---- 文件操作 ----
  const triggerDownload = (blob: Blob, filename: string) => {
    const url = URL.createObjectURL(blob);
    const a = document.createElement('a');
    a.href = url; a.download = filename; a.click();
    URL.revokeObjectURL(url);
  };

  const handleExport = async () => {
    const ids = selectedRowKeys.length ? (selectedRowKeys as number[]) : undefined;
    const blob = await exportInvoices(searchParams, ids);
    triggerDownload(blob as unknown as Blob,
      ids ? `开票信息数据_选中${ids.length}条.xlsx` : '开票信息数据.xlsx');
  };

  const handleTemplateExport = async () => {
    const blob = await downloadInvoiceTemplate();
    triggerDownload(blob as unknown as Blob, '开票信息导入模板.xlsx');
  };

  const handleImport = () => fileInputRef.current?.click();

  const handleFileChange = async (e: React.ChangeEvent<HTMLInputElement>) => {
    const file = e.target.files?.[0];
    if (!file) return;
    const formData = new FormData();
    formData.append('file', file);
    e.target.value = '';
    try {
      const res = await importInvoices(formData);
      setImportResult(res.data);
      fetchData();
    } catch (err: any) {
      showImportError(err, message.error);
    }
  };

  const handleSubmitWeek = () => submitWeek('invoice').then(({ data }) => {
    if (data.submitted) markSubmitted();
  }).catch(() => { /* 请求拦截器显示校验或提交失败原因。 */ });

  const handleDelete = () => {
    console.log('[DELETE] selectedRowKeys:', selectedRowKeys);
    if (!selectedRowKeys.length) { message.warning('请先选择要删除的记录'); return; }
    const ids = [...selectedRowKeys] as number[];
    modal.confirm({
      title: '确认删除',
      content: `确认删除选中的 ${ids.length} 条记录？此操作不可恢复。`,
      okText: '删除', okButtonProps: { danger: true }, cancelText: '取消',
      onOk() {
        console.log('[DELETE] sending ids:', ids);
        return deleteInvoices(ids).then(() => {
          message.success(`已删除 ${ids.length} 条记录`);
          setSelectedRowKeys([]);
          fetchData();
        }).catch((err: any) => {
          console.error('[DELETE] error:', err);
          message.error('删除失败: ' + (err?.message || '未知错误'));
        });
      },
    });
  };

  // ---- 编辑弹窗 ----
  const openModal = (record: InvoiceRecord | null = null) => {
    setCurrentRecord(record);
    modalForm.resetFields();
    const initial = record ?? { responsibleUserId: currentUserId };
    modalForm.setFieldsValue({
      ...initial,
      expectedChangeTime: initial.expectedChangeTime ? dayjs(initial.expectedChangeTime) : null,
      expectedInvoiceTime: initial.expectedInvoiceTime ? dayjs(initial.expectedInvoiceTime) : null,
      invoiceDueDate: initial.invoiceDueDate ? dayjs(initial.invoiceDueDate) : null,
      firstInvoiceTime: initial.firstInvoiceTime ? dayjs(initial.firstInvoiceTime) : null,
      changeCount: initial.changeCount == null || Number(initial.changeCount) === 0 ? null : initial.changeCount,
    });
    setModalOpen(true);
  };

  const closeModal = () => {
    setModalOpen(false);
    setCurrentRecord(null);
    modalForm.resetFields();
  };

  const handleSave = async () => {
    if (savePending.current) return;
    savePending.current = true;
    setSaving(true);
    try {
      const values = await modalForm.validateFields();
      const selectedOwner = createOwners.find(owner => owner.userId === values.responsibleUserId);
      if (!currentRecord && !selectedOwner) { message.warning('请选择责任人'); return; }
      const data = {
        ...(!currentRecord ? { responsible: selectedOwner!.nickName } : {}),
        ...currentRecord,
        ...values,
        expectedChangeTime: values.expectedChangeTime ? dayjs(values.expectedChangeTime).format('YYYY-MM-DD') : null,
        expectedInvoiceTime: values.expectedInvoiceTime ? dayjs(values.expectedInvoiceTime).format('YYYY-MM-DD') : null,
        invoiceDueDate: values.invoiceDueDate ? dayjs(values.invoiceDueDate).format('YYYY-MM-DD') : null,
        firstInvoiceTime: values.firstInvoiceTime ? dayjs(values.firstInvoiceTime).format('YYYY-MM-DD') : null,
        changeCount: values.changeCount === '' || values.changeCount == null ? null : Number(values.changeCount),
      };
      if (currentRecord) await updateInvoice(data);
      else await addInvoice(data);
      message.success(currentRecord ? '保存成功' : '新增成功');
      closeModal();
      fetchData();
    } catch { /* 校验和接口错误由现有提示展示，失败时保留表单。 */ }
    finally { savePending.current = false; setSaving(false); }
  };

  const baseCols: ColumnsType<InvoiceRecord> = [
    { title: '款项类型', dataIndex: 'paymentType', width: colWidths.paymentType },
    {
      title: '是否需要变更', dataIndex: 'needChange', width: colWidths.needChange,
      render: (v: string) => <Tag color={changeColor[v] || 'default'}>{v || '-'}</Tag>,
    },
    { title: '预计变更时间', dataIndex: 'expectedChangeTime', width: colWidths.expectedChangeTime },
    {
      title: '变更原因', dataIndex: 'changeReason', width: colWidths.changeReason, ellipsis: true,
      render: (v: string) => <Tooltip title={v}><span>{v || '-'}</span></Tooltip>,
    },
    { title: '本次变更次数', dataIndex: 'changeCount', width: colWidths.changeCount, align: 'center', render: (v: number | null) => v == null || Number(v) === 0 ? '' : v },
    { title: '累积变更时间', dataIndex: 'cumulativeChangeTime', width: colWidths.cumulativeChangeTime },
    {
      title: '关注标识', dataIndex: 'focus', width: colWidths.focus,
      render: (v: string) => v ? <Tag color={focusColor[v] || 'default'}>{v}</Tag> : '-',
    },
    { title: '预计开票时间', dataIndex: 'expectedInvoiceTime', width: colWidths.expectedInvoiceTime },
    { title: '应开票时间', dataIndex: 'invoiceDueDate', width: colWidths.invoiceDueDate },
    { title: '客户名称', dataIndex: 'customerName', width: colWidths.customerName, ellipsis: true },
    { title: '合同编号', dataIndex: 'contractNo', width: colWidths.contractNo, ellipsis: true },
    { title: '合同名称', dataIndex: 'contractName', width: colWidths.contractName, ellipsis: true },
    { title: '第一次应开票时间', dataIndex: 'firstInvoiceTime', width: colWidths.firstInvoiceTime },
    {
      title: '合同金额', dataIndex: 'contractAmount', width: colWidths.contractAmount, align: 'right',
      render: (v: number) => v != null ? Number(v).toLocaleString() : '-',
    },
    { title: '回款笔次', dataIndex: 'paymentRound', width: colWidths.paymentRound, align: 'center' },
    {
      title: '支付条件', dataIndex: 'paymentCondition', width: colWidths.paymentCondition, ellipsis: true,
      render: (v: string) => <Tooltip title={v}><span>{v || '-'}</span></Tooltip>,
    },
    {
      title: '应付金额', dataIndex: 'amount', width: colWidths.amount, align: 'right',
      render: (v: number) => v != null ? Number(v).toLocaleString() : '-',
    },
    { title: '开票责任人', dataIndex: 'responsible', width: colWidths.responsible },
    {
      title: '操作', width: 80, fixed: 'right',
      render: (_: any, record: InvoiceRecord) => (
        <div className="semi-contract-row-actions">
          {record.focus !== '已完成' && canWriteRow((record as any).responsibleUserId) && (
            <SemiButton theme="borderless" size="small" type="primary" onClick={() => openModal(record)}>编辑</SemiButton>
          )}
        </div>
      ),
    },
  ];

  const columns = baseCols.map((col: any) => {
    const key = col.dataIndex as string;
    if (!key || !colWidths[key]) return col;
    return { ...col, onHeaderCell: () => ({ width: colWidths[key], onResize: handleResize(key) }) };
  });
  const {
    visibilityOptions,
    hiddenColumnKeys,
    setHiddenColumnKeys,
  } = useHiddenColumns<InvoiceRecord>('crm_invoice_hidden_columns', columns as any);

  const visibleColumns = useMemo(() => {
    const hiddenSet = new Set(hiddenColumnKeys);
    return columns.filter((col: any) => !hiddenSet.has(getColumnKey(col)));
  }, [columns, hiddenColumnKeys]);

  const {
    freezeOptions,
    frozenColumnKeys,
    draftFrozenColumnKeys,
    setDraftFrozenColumnKeys,
    confirmFrozenColumns,
  } = useColumnFreeze<InvoiceRecord>('crm_invoice_freeze_columns', visibleColumns);

  const totalWidth = Object.values(colWidths).reduce((a, b) => a + b, 0) + 80;

  return (
    <SemiDataPage>
      <input ref={fileInputRef} type="file" accept=".xlsx,.xls" style={{ display: 'none' }} onChange={handleFileChange} />

      <SemiStickyFilter ref={searchCardRef}>
        <SemiFilterGrid>
          <SemiFilterItem label="客户名称" name="customerName">
            <SemiInput
              placeholder="请输入客户名称"
              showClear
              value={filters.customerName}
              onChange={(value) => setFilters((prev) => ({ ...prev, customerName: value }))}
            />
          </SemiFilterItem>
          <SemiFilterItem label="款项类型" name="paymentType">
            <SemiSelect
              placeholder="全部"
              showClear
              value={filters.paymentType}
              onChange={(value) => setFilters((prev) => ({ ...prev, paymentType: normalizeSemiValue(value) }))}
              optionList={paymentTypes.map((value) => ({ label: value, value }))}
            />
          </SemiFilterItem>
          <SemiFilterItem label="开票责任人">
            <ManagerFilter value={filters.manager} options={managers} onChange={(value) => setFilters((prev) => ({ ...prev, manager: value || undefined }))} />
          </SemiFilterItem>
          <SemiFilterItem label="是否需要变更" name="needChange">
            <SemiSelect
              placeholder="全部"
              showClear
              value={filters.needChange}
              onChange={(value) => setFilters((prev) => ({ ...prev, needChange: normalizeSemiValue(value) }))}
              optionList={['是', '否'].map((value) => ({ label: value, value }))}
            />
          </SemiFilterItem>
          <SemiFilterItem label="关注标识" name="focus">
            <SemiSelect
              placeholder="全部"
              showClear
              multiple
              maxTagCount={2}
              value={filters.focus}
              onChange={(value) => setFilters((prev) => ({ ...prev, focus: value as string[] }))}
              optionList={[...new Set([...DEFAULT_FOCUS, ...focusOptions])].map((value) => ({ label: value, value }))}
            />
          </SemiFilterItem>
          <SemiFilterItem label="预计开票时间">
            <DatePicker
              allowClear
              style={{ width: '100%' }}
              value={filters.expectedInvoiceTime ? dayjs(filters.expectedInvoiceTime) : null}
              onChange={(value: any) => setFilters((prev) => ({
                ...prev,
                expectedInvoiceTime: value ? dayjs(value).format('YYYY-MM-DD') : undefined,
              }))}
            />
          </SemiFilterItem>
        </SemiFilterGrid>
        <SemiToolbar
          actions={
            <>
              <SemiButton theme="solid" type="primary" icon={<IconSearch />} onClick={handleSearch}>查询</SemiButton>
              <SemiButton theme="light" type="primary" icon={<IconPlus />} disabled={!permissionLoaded || currentUserId == null || !createOwners.length} onClick={() => openModal()}>新增</SemiButton>
              <SemiButton theme="solid" type={weekSubmitted ? 'primary' : 'warning'} style={weekSubmitted ? { backgroundColor: '#52c41a', borderColor: '#52c41a' } : undefined} onClick={handleSubmitWeek}>提交本周数据</SemiButton>
              <SemiButton theme="light" type="secondary" icon={<IconExport />} onClick={handleExport}>导出</SemiButton>
              <SemiButton theme="light" type="secondary" icon={<IconDownload />} onClick={handleTemplateExport}>模板下载</SemiButton>
              <SemiButton theme="light" type="secondary" icon={<IconImport />} onClick={handleImport}>导入</SemiButton>
              {canDelete && <SemiButton theme="light" type="danger" icon={<IconDelete />} onClick={handleDelete} disabled={!selectedRowKeys.length}>删除</SemiButton>}
            </>
          }
          freeze={
            <>
              <ColumnVisibilityControl
                options={visibilityOptions}
                value={hiddenColumnKeys}
                onChange={setHiddenColumnKeys}
              />
              <ColumnFreezeControl
                options={freezeOptions}
                value={draftFrozenColumnKeys}
                appliedCount={frozenColumnKeys.length}
                onChange={setDraftFrozenColumnKeys}
                onConfirm={confirmFrozenColumns}
              />
            </>
          }
        />
      </SemiStickyFilter>

      <SemiTableCard>
        <FreezableTable<InvoiceRecord> recordSort={sorting}
          size="small"
          sticky={{ offsetHeader: searchBarH + 6 }}
          columns={visibleColumns}
          freezeOptions={freezeOptions}
          frozenColumnKeys={frozenColumnKeys}
          dataSource={dataSource}
          rowKey="id"
          loading={loading}
          scrollX={totalWidth}
          topOffset={searchBarH}
          compactBottomArea
          rowSelection={{ selectedRowKeys, onChange: setSelectedRowKeys }}
          pagination={{
            current: pageNum, pageSize, total, showSizeChanger: true,
            pageSizeOptions: ['20', '50', '100'],
            showTotal: (t) => `共 ${t} 条`,
            onChange: (page, size) => { setPageNum(page); setPageSize(size); },
          }}
        />
      </SemiTableCard>

      {/* 编辑弹窗 */}
      <Modal
        title={currentRecord ? '编辑开票信息' : '新增开票信息'}
        open={modalOpen}
        onOk={handleSave}
        onCancel={() => { if (!saving) closeModal(); }}
        confirmLoading={saving}
        width={960}
        centered
        style={{ maxWidth: 'calc(100vw - 32px)' }}
        bodyStyle={{ maxHeight: 'calc(100vh - 180px)', overflowY: 'auto' }}
        destroyOnClose
        okText="保存"
      >
        <Form form={modalForm} layout="vertical" style={{ marginTop: 16 }}>
          <div className="crm-finance-edit-grid">
            <Form.Item name="focus" label={!currentRecord || isAdmin ? '关注标识' : '关注标识（仅管理员可改）'} style={{ marginBottom: 0 }}>
              <Select allowClear placeholder="请选择" disabled={!!currentRecord && !isAdmin}>
                {focusOptions.map((v) => (
                  <Select.Option key={v} value={v}>{v}</Select.Option>
                ))}
              </Select>
            </Form.Item>
            <Form.Item name="customerName" label={!currentRecord || isAdmin ? '客户名称' : '客户名称（不可修改）'} rules={currentRecord ? [] : [{ required: true, message: '请输入客户名称或简称' }]} style={{ marginBottom: 0 }}>
              <Input disabled={!!currentRecord && !isAdmin} />
            </Form.Item>
            <Form.Item name="paymentType" label="款项类型" style={{ marginBottom: 0 }}>
              <Select>
                {paymentTypes.map(p => <Select.Option key={p} value={p}>{p}</Select.Option>)}
              </Select>
            </Form.Item>
            <Form.Item name={currentRecord ? 'responsible' : 'responsibleUserId'} label={currentRecord && !isAdmin ? '开票责任人（不可修改）' : '开票责任人'} rules={currentRecord ? [] : [{ required: true, message: '请选择责任人' }]} style={{ marginBottom: 0 }}>
              {currentRecord ? <Input disabled={!isAdmin} /> : <Select showSearch options={createOwners.map(owner => ({ value: owner.userId, label: owner.nickName }))} />}
            </Form.Item>
            <Form.Item name="contractNo" label={!currentRecord || isAdmin ? '合同编号' : '合同编号（不可修改）'} style={{ marginBottom: 0 }}>
              <Input disabled={!!currentRecord && !isAdmin} />
            </Form.Item>
            <Form.Item name="contractName" label={!currentRecord || isAdmin ? '合同名称' : '合同名称（不可修改）'} style={{ marginBottom: 0 }}>
              <Input disabled={!!currentRecord && !isAdmin} />
            </Form.Item>
            <Form.Item name="contractAmount" label={!currentRecord || isAdmin ? '合同金额' : '合同金额（不可修改）'} style={{ marginBottom: 0 }}>
              <Input type="number" disabled={!!currentRecord && !isAdmin} />
            </Form.Item>
            <Form.Item name="amount" label={!currentRecord || isAdmin ? '应付金额' : '应付金额（不可修改）'} style={{ marginBottom: 0 }}>
              <Input type="number" disabled={!!currentRecord && !isAdmin} />
            </Form.Item>
            <Form.Item name="paymentRound" label={!currentRecord || isAdmin ? '回款笔次' : '回款笔次（不可修改）'} style={{ marginBottom: 0 }}>
              <Input disabled={!!currentRecord && !isAdmin} />
            </Form.Item>
            <Form.Item name="paymentCondition" label={!currentRecord || isAdmin ? '支付条件' : '支付条件（不可修改）'} style={{ marginBottom: 0 }}>
              <Input disabled={!!currentRecord && !isAdmin} />
            </Form.Item>
            <Form.Item name="invoiceDueDate" label={!currentRecord || isAdmin ? '应开票时间' : '应开票时间（不可修改）'} style={{ marginBottom: 0 }}>
              <DatePicker disabled={!!currentRecord && !isAdmin} style={{ width: '100%' }} />
            </Form.Item>
            <Form.Item
              name="firstInvoiceTime"
              label="第一次应开票时间（自动计算）"
              style={{ marginBottom: 0 }}
            >
              <DatePicker disabled style={{ width: '100%' }} />
            </Form.Item>
            <Form.Item name="expectedInvoiceTime" label="预计开票时间" style={{ marginBottom: 0 }}>
              <DatePicker style={{ width: '100%' }} />
            </Form.Item>
            <Form.Item name="cumulativeChangeTime" label="累积变更时间" style={{ marginBottom: 0 }}>
              <Input disabled placeholder="根据预计变更时间自动计算" />
            </Form.Item>
            <Form.Item name="needChange" label="是否需要变更" style={{ marginBottom: 0 }}>
              <Select onChange={(v) => { if (v === '否') modalForm.setFieldsValue({ generateChange: '否', expectedChangeTime: null, cumulativeChangeTime: null }); }}>
                <Select.Option value="是">是</Select.Option>
                <Select.Option value="否">否</Select.Option>
              </Select>
            </Form.Item>
            <Form.Item name="generateChange" label="是否生成变更（需要变更=是时填）" style={{ marginBottom: 0 }}>
              <Select placeholder="否" disabled={currentRecord?.changeRevocable === false}>
                <Select.Option value="是">是</Select.Option>
                <Select.Option value="否">否</Select.Option>
              </Select>
            </Form.Item>
            <Form.Item
              name="expectedChangeTime"
              label="预计变更时间"
              dependencies={['needChange']}
              rules={[({ getFieldValue }: { getFieldValue: (name: string) => any }) => ({ required: getFieldValue('needChange') === '是', message: '请选择预计变更时间' })]}
              style={{ marginBottom: 0 }}
            >
              <DatePicker style={{ width: '100%' }} />
            </Form.Item>
            <Form.Item
              name="changeCount"
              label="本次变更次数"
              dependencies={['needChange']}
              rules={[({ getFieldValue }: { getFieldValue: (name: string) => any }) => ({ required: getFieldValue('needChange') === '是', message: '请输入本次变更次数' })]}
              style={{ marginBottom: 0 }}
            >
              <Input type="number" min={1} step={1} />
            </Form.Item>
            <Form.Item
              name="changeReason"
              label="变更原因"
              dependencies={['needChange']}
              rules={[({ getFieldValue }: { getFieldValue: (name: string) => any }) => ({ required: getFieldValue('needChange') === '是', whitespace: true, message: '请输入变更原因' })]}
              style={{ marginBottom: 0, gridColumn: '1 / -1' }}
            >
              <Input.TextArea rows={3} autosize={{ minRows: 3, maxRows: 14 }} showCount maxLength={2000} placeholder="请输入变更原因（最多2000字）" />
            </Form.Item>
          </div>
        </Form>
      </Modal>
      <ImportResultModal open={!!importResult} result={importResult} onClose={() => setImportResult(null)} />
    </SemiDataPage>
  );
}
