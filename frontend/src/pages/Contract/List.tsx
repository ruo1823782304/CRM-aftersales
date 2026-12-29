import ManagerFilter from '../../components/ManagerFilter';
import { DEFAULT_FOCUS } from '../../utils/listFilters';
import { SemiFilterGrid, SemiFilterItem, SemiToolbar } from '../../components/SemiDataPage';
import { FieldRuleContext } from '../../contexts/FieldRuleContext';
import useRecordSort from '../../hooks/useRecordSort';
import React, { useState, useEffect, useCallback, useRef, useMemo } from 'react';
import { App, Form, Input as AntInput, Select as AntSelect, Button as AntButton, Modal, InputNumber, DatePicker, Space as AntSpace } from '../../components/SemiAntCompat';
import { IconPlus, IconSearch, IconDelete } from '@douyinfe/semi-icons';
import { Button, Card, Input, Select, Tag, Table } from '@douyinfe/semi-ui';
import dayjs from 'dayjs';
import { listContracts, addContract, updateContract, exportContracts, downloadContractTemplate, importContracts, deleteContracts } from '../../api/contract';
import { getCreateOwners, getVisibleManagers, type ManagerOption } from '../../api/scope';
import { usePermission, useCanWriteRow } from '../../contexts/PermissionContext';
import { submitWeek } from '../../api/weeklyReport';
import useWeeklySubmitStatus from '../../hooks/useWeeklySubmitStatus';
import ImportResultModal, { ImportResult } from '../../components/ImportResultModal';
import { showImportError } from '../../utils/importError';
import ColumnFreezeControl, { getColumnKey, useColumnFreeze } from '../../components/ColumnFreezeControl';
import ColumnVisibilityControl, { useHiddenColumns } from '../../components/ColumnVisibilityControl';
import { useSearchParams } from 'react-router-dom';

type ContractRecord = any;
type SemiColumn = any;
type FormRuleContext = { getFieldValue: (name: string) => any };

type ContractFilterState = {
  customer: string;
  product: string;
  focus?: string[];
  manager?: string;
};

const focusOptions = ['已超期', '不能签署', '2周', '4周', '6周', '60天内', '90天内', '大于90天', '已完成'];
const focusColor: Record<string, 'amber' | 'blue' | 'cyan' | 'green' | 'grey' | 'light-blue' | 'orange' | 'red' | 'yellow'> = {
  '已超期': 'red',
  '不能签署': 'red',
  '2周': 'orange',
  '4周': 'amber',
  '6周': 'yellow',
  '60天内': 'blue',
  '90天内': 'cyan',
  '大于90天': 'green',
  '已完成': 'green',
};
const plainAmount = (value: any) => {
  if (value == null || value === '') return '-';
  const fixed = Number(value).toFixed(2);
  return fixed.endsWith('.00') ? fixed.slice(0, -3) : fixed.replace(/0+$/, '').replace(/\.$/, '');
};

const defaultWidths: Record<string, number> = {
  focus: 106, responsible: 100, customerName: 244, productMode: 228,
  canSign: 140, signDate: 132, estimatedAmount: 136, actualAmount: 164,
  diffAmount: 108, annualInvoiceAmount: 164, maintainStart: 136, maintainEnd: 136,
  task90d: 150, task60d: 150, task30d: 150, task0d: 140,
  currentStatus: 130, contractNo: 160,
  specialAnomalyConfirm: 130, presaleSigned: 110, presaleExpireDate: 120,
  amountChangeDirection: 130, amountChangeReason: 200,
};

// 模块C 新增列默认隐藏（列表默认不显示，用户可在「列显隐」里调出）
const CONTRACT_DEFAULT_HIDDEN_COLUMNS = [
  'specialAnomalyConfirm', 'presaleSigned', 'presaleExpireDate',
  'amountChangeDirection', 'amountChangeReason',
];

const initialFilters: ContractFilterState = {
  customer: '',
  product: '',
  focus: DEFAULT_FOCUS,
  manager: undefined,
};

const normalizeStringValue = (value: unknown) => {
  if (Array.isArray(value)) return value[0] == null ? undefined : String(value[0]);
  if (value == null || value === '') return undefined;
  return String(value);
};

export default function ContractList() {
  const { modal, message } = App.useApp();
  const { fields: configuredFields, filterOptions: configuredFilters } = React.useContext(FieldRuleContext);
  const { submitted: weekSubmitted, refreshSubmitStatus, markSubmitted } = useWeeklySubmitStatus('contract');
  const { canDelete, canSystemSettings, roleLevel, currentUserId, loaded: permissionLoaded } = usePermission();
  const isAdmin = ['admin', 'sysadmin', 'data_entry'].includes(roleLevel);
  const canWriteRow = useCanWriteRow();
  const [modalForm] = Form.useForm();
  const contractCompleted = React.useSyncExternalStore(modalForm.__subscribe, () => modalForm.getFieldValue('focus') === '已完成', () => false);
  useEffect(() => {
    if (contractCompleted) modalForm.setFieldsValue({ task90d: '是', task60d: '是', task30d: '是', task0d: '是' });
  }, [contractCompleted, modalForm]);
  const [managers, setManagers] = useState<ManagerOption[]>([]);
  const [createOwners, setCreateOwners] = useState<ManagerOption[]>([]);
  const [saving, setSaving] = useState(false);
  const savePending = useRef(false);
  useEffect(() => { getCreateOwners('contract').then(({ data }) => setCreateOwners(data)).catch(() => {}); }, []);
  const [dataSource, setDataSource] = useState<ContractRecord[]>([]);
  const [total, setTotal] = useState(0);
  const [loading, setLoading] = useState(false);
  const [pageNum, setPageNum] = useState(1);
  const [pageSize, setPageSize] = useState(20);
  const sorting = useRecordSort(() => setPageNum(1));
  const [modalOpen, setModalOpen] = useState(false);
  const [currentRecord, setCurrentRecord] = useState<ContractRecord | null>(null);
  const [filters, setFilters] = useState<ContractFilterState>(initialFilters);

  const [searchParams, setSearchParams] = useState<Record<string, any>>({ focus: JSON.stringify(DEFAULT_FOCUS) });
  const [routerQuery, setRouterQuery] = useSearchParams();
  const [drill, setDrill] = useState<{ forecastStatus?: string; amountChangeDirection?: string; focus?: string } | null>(null);
  const [selectedRowKeys, setSelectedRowKeys] = useState<(string | number)[]>([]);

  // 关注标识：所有有行编辑权限的用户均可手动修改；每周五定时任务仍会统一修正
  const [colWidths, setColWidths] = useState<Record<string, number>>(() => {
    try {
      const saved = localStorage.getItem('crm_contract_col_widths');
      return saved ? { ...defaultWidths, ...JSON.parse(saved) } : defaultWidths;
    } catch {
      return defaultWidths;
    }
  });

  const topScrollRef = useRef<HTMLDivElement>(null);
  const tableWrapRef = useRef<HTMLDivElement>(null);
  const [tableBodyHeight, setTableBodyHeight] = useState(320);

  useEffect(() => {
    getVisibleManagers().then((res: any) => {
      const list = res?.data || res || [];
      setManagers(Array.isArray(list) ? list : []);
    }).catch(() => {});
  }, []);

  const saveColumnWidth = useCallback((key: string, width: number) => {
    setColWidths((prev) => {
      const next = { ...prev, [key]: Math.max(width, 60) };
      localStorage.setItem('crm_contract_col_widths', JSON.stringify(next));
      return next;
    });
  }, []);

  const resizable = useMemo(() => ({
    onResize: (column: SemiColumn) => {
      const key = getColumnKey(column);
      const width = Number(column.width);
      if (key && Number.isFinite(width)) saveColumnWidth(key, width);
      return column;
    },
  }), [saveColumnWidth]);

  const fetchData = useCallback((params: Record<string, any> = searchParams) => {
    const isCurrent = sorting.beginRequest();
    setLoading(true);
    listContracts({ ...sorting.query, pageNum, pageSize, ...params })
      .then((res) => { if (!isCurrent()) return; setDataSource(res.rows); setTotal(res.total); })
      .catch(() => {})
      .finally(() => { if (!isCurrent()) return; setLoading(false); refreshSubmitStatus(); });
  }, [sorting.query, sorting.beginRequest, pageNum, pageSize, searchParams, refreshSubmitStatus]);

  useEffect(() => { fetchData(); }, [fetchData]);

  // 看板下钻：进入页面时读取 URL 参数（forecastStatus/amountChangeDirection/focus/contractNo）注入查询条件
  useEffect(() => {
    const fs = routerQuery.get('forecastStatus') || undefined;
    const acd = routerQuery.get('amountChangeDirection') || undefined;
    const fc = routerQuery.get('focus') || undefined;
    const cn = routerQuery.get('contractNo') || undefined;
    const next: Record<string, any> = {};
    if (fs) next.forecastStatus = fs;
    if (acd) next.amountChangeDirection = acd;
    if (fc) next.focus = fc;
    if (cn) next.contractNo = cn;
    if (Object.keys(next).length) {
      setSearchParams(next);
      setDrill({ forecastStatus: fs, amountChangeDirection: acd, focus: fc });
      setFilters((prev) => ({ ...prev, focus: fc ? [fc] : undefined }));
    }
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, []);

  const buildSearchParams = useCallback((nextFilters: ContractFilterState) => {
    const params: Record<string, any> = {};
    if (nextFilters.customer.trim()) params.customerName = nextFilters.customer.trim();
    if (nextFilters.product.trim()) params.productMode = nextFilters.product.trim();
    if (nextFilters.focus && nextFilters.focus.length) params.focus = JSON.stringify(nextFilters.focus);
    params['params[dataScope]'] = nextFilters.manager ? `user:${nextFilters.manager}` : undefined;
    return params;
  }, []);

  const handleSearch = () => {
    setPageNum(1);
    setSearchParams(buildSearchParams(filters));
  };

  const handleReset = () => { sorting.reset();
    const nextFilters = { ...initialFilters };
    setFilters(nextFilters);
    setSelectedRowKeys([]);
    setPageNum(1);
    setSearchParams(buildSearchParams(nextFilters));
  };

  const clearDrill = () => {
    setDrill(null);
    setRouterQuery({});
    handleReset();
  };

  const fileInputRef = useRef<HTMLInputElement>(null);
  const [importResult, setImportResult] = useState<ImportResult | null>(null);

  const triggerDownload = (blob: Blob, filename: string) => {
    const url = URL.createObjectURL(blob);
    const a = document.createElement('a');
    a.href = url;
    a.download = filename;
    a.click();
    URL.revokeObjectURL(url);
  };

  const handleExport = async () => {
    const ids = selectedRowKeys.length ? (selectedRowKeys as number[]) : undefined;
    const blob = await exportContracts(searchParams, ids);
    triggerDownload(blob as unknown as Blob,
      ids ? `合同管理数据_选中${ids.length}条.xlsx` : '合同管理数据.xlsx');
  };

  const handleTemplateExport = async () => {
    const blob = await downloadContractTemplate();
    triggerDownload(blob as unknown as Blob, '合同新签导入模板.xlsx');
  };

  const handleImport = () => fileInputRef.current?.click();

  const handleFileChange = async (e: React.ChangeEvent<HTMLInputElement>) => {
    const file = e.target.files?.[0];
    if (!file) return;
    const formData = new FormData();
    formData.append('file', file);
    e.target.value = '';
    try {
      const res = await importContracts(formData);
      setImportResult(res.data);
      fetchData();
    } catch (err: any) {
      showImportError(err, message.error);
    }
  };

  const openModal = (record: ContractRecord | null = null) => {
    setCurrentRecord(record);
    modalForm.resetFields();
    const initial = record ?? { responsibleUserId: currentUserId };
    modalForm.setFieldsValue({
      ...initial,
      signDate: initial.signDate ? dayjs(initial.signDate) : null,
      maintainStart: initial.maintainStart ? dayjs(initial.maintainStart) : null,
      maintainEnd: initial.maintainEnd ? dayjs(initial.maintainEnd) : null,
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
      const values = await modalForm.validateFields().catch(() => null);
      if (!values) return;
      const selectedOwner = createOwners.find(owner => owner.userId === values.responsibleUserId);
      if (!currentRecord && !selectedOwner) { message.warning('请选择客户经理'); return; }
      const data = {
        ...(!currentRecord ? { responsible: selectedOwner!.nickName } : {}),
        ...currentRecord, ...values,
        signDate: values.signDate ? dayjs(values.signDate).format('YYYY-MM-DD') : null,
        maintainStart: values.maintainStart ? dayjs(values.maintainStart).format('YYYY-MM-DD') : null,
        maintainEnd: values.maintainEnd ? dayjs(values.maintainEnd).format('YYYY-MM-DD') : null,
      };
      if (currentRecord) await updateContract(data);
      else await addContract(data);
      message.success(currentRecord ? '保存成功' : '新增成功');
      closeModal();
      fetchData();
    } catch { /* 校验和接口错误由现有提示展示，失败时保留表单。 */ }
    finally { savePending.current = false; setSaving(false); }
  };

  const recalcDiff = () => {
    const actualValue = modalForm.getFieldValue('actualAmount');
    const estimatedValue = modalForm.getFieldValue('estimatedAmount');
    if (actualValue == null || estimatedValue == null) {
      modalForm.setFieldsValue({ diffAmount: undefined, amountChangeDirection: undefined });
      return;
    }
    const diffAmount = Number(actualValue) - Number(estimatedValue);
    modalForm.setFieldsValue({
      diffAmount,
      amountChangeDirection: diffAmount > 0 ? '增加' : diffAmount < 0 ? '减少' : '相等',
    });
  };

  const handleDelete = () => {
    if (!selectedRowKeys.length) { message.warning('请先选择要删除的记录'); return; }
    const ids = [...selectedRowKeys] as number[];
    modal.confirm({
      title: '确认删除',
      content: `确认删除选中的 ${ids.length} 条记录？此操作不可恢复。`,
      okText: '删除', okButtonProps: { danger: true }, cancelText: '取消',
      onOk() {
        return deleteContracts(ids).then(() => {
          message.success(`已删除 ${ids.length} 条记录`);
          setSelectedRowKeys([]);
          fetchData();
        }).catch((err: any) => {
          message.error('删除失败: ' + (err?.message || '未知错误'));
        });
      },
    });
  };

  const handleSubmitWeek = () => submitWeek('contract').then(({ data }) => {
    if (data.submitted) markSubmitted();
  }).catch(() => { /* 请求拦截器显示校验或提交失败原因。 */ });

  const yesNoRender = (v: string) => <Tag color={v === '是' ? 'green' : 'red'} type="light" shape="circle">{v || '-'}</Tag>;

  const col = (key: string, title: string, extra: object = {}) => ({
    title, dataIndex: key, key, width: colWidths[key], resize: true, ellipsis: true,
    ...extra,
  });

  const dataColumns: SemiColumn[] = [
    col('focus', '关注标识', { render: (v: string) => v ? <Tag color={focusColor[v] || 'grey'} type="light" shape="circle">{v}</Tag> : '-' }),
    col('responsible', '客户经理'),
    col('customerName', '客户名称', { className: 'contract-text-cell' }),
    col('productMode', '产品模块', { className: 'contract-text-cell' }),
    col('canSign', '是否能正常签署', { render: yesNoRender }),
    col('signDate', '预计签署时间'),
    col('estimatedAmount', '预测维护金额', { align: 'right', className: 'contract-amount-cell', render: plainAmount }),
    col('actualAmount', '预计/实际签署金额', { align: 'right', className: 'contract-amount-cell', render: plainAmount }),
    col('diffAmount', '差异金额', {
      align: 'right',
      className: 'contract-amount-cell',
      render: (v: number) => <span style={{ color: v < 0 ? '#D92D20' : '#039855' }}>{plainAmount(v)}</span>,
    }),
    col('annualInvoiceAmount', '本年预计开票金额', { align: 'right', className: 'contract-amount-cell', render: plainAmount }),
    col('maintainStart', '维护开始时间'),
    col('maintainEnd', '维护结束时间'),
    col('task90d', '90D 任务是否完成', { render: yesNoRender }),
    col('task60d', '60D 任务是否完成', { render: yesNoRender }),
    col('task30d', '30D 任务是否完成', { render: yesNoRender }),
    col('task0d', '0D 任务是否完成', { render: yesNoRender }),
    col('currentStatus', '目前进度'),
    col('contractNo', '合同编号'),
    col('specialAnomalyConfirm', '特殊异常确认', { render: (v: string) => v === '已确认' ? <Tag color="green" type="light" shape="circle">已确认</Tag> : (v || '无需确认') }),
    col('presaleSigned', '是否签署预售'),
    col('presaleExpireDate', '预售到期时间'),
    col('amountChangeDirection', '签署金额变更方向'),
    col('amountChangeReason', '签署金额变更原因'),
  ];

  const {
    freezeOptions,
    frozenColumnKeys,
    draftFrozenColumnKeys,
    setDraftFrozenColumnKeys,
    confirmFrozenColumns,
  } = useColumnFreeze<ContractRecord>('crm_contract_freeze_columns', dataColumns as any);

  const {
    visibilityOptions,
    hiddenColumnKeys,
    setHiddenColumnKeys,
  } = useHiddenColumns<ContractRecord>('crm_contract_hidden_columns', dataColumns as any, CONTRACT_DEFAULT_HIDDEN_COLUMNS);

  const actionColumn: SemiColumn = {
    title: '操作',
    dataIndex: 'operate',
    key: 'operate',
    width: 80,
    resize: false,
    fixed: 'right',
    render: (_: any, record: ContractRecord) => (
      <div className="semi-contract-row-actions">
        {canWriteRow((record as any).responsibleUserId) && (
          <Button theme="borderless" size="small" type="primary" onClick={() => openModal(record)}>修改</Button>
        )}
      </div>
    ),
  };

  const tableColumns = useMemo(() => {
    const hiddenSet = new Set(hiddenColumnKeys);
    const visibleColumns = dataColumns.filter((column) => !hiddenSet.has(getColumnKey(column)));
    const frozenSet = new Set(frozenColumnKeys);
    const frozenColumns = visibleColumns
      .filter((column) => frozenSet.has(getColumnKey(column)))
      .map((column) => ({ ...column, fixed: 'left' }));
    const normalColumns = visibleColumns
      .filter((column) => !frozenSet.has(getColumnKey(column)))
      .map((column) => ({ ...column, fixed: undefined }));
    return [...frozenColumns, ...normalColumns, actionColumn];
  }, [dataColumns, frozenColumnKeys, hiddenColumnKeys, actionColumn]);

  useEffect(() => { sorting.ensureVisible(tableColumns); }, [tableColumns, sorting.ensureVisible]);
  const totalWidth = useMemo(
    () => tableColumns.reduce((sum, column) => sum + (Number(column.width) || 120), 48),
    [tableColumns]
  );
  useEffect(() => {
    const topScroll = topScrollRef.current;
    const tableWrap = tableWrapRef.current;
    if (!topScroll || !tableWrap) return;

    const tableBody = tableWrap.querySelector<HTMLElement>('.semi-table-body');
    const header = tableWrap.querySelector<HTMLElement>('.semi-table-header');
    const pagination = tableWrap.querySelector<HTMLElement>('.semi-table-pagination-outer');
    const track = topScroll.firstElementChild as HTMLElement | null;
    if (!tableBody || !track) return;

    const measure = () => {
      topScroll.hidden = tableBody.scrollWidth <= tableBody.clientWidth + 1;
      topScroll.style.width = `${tableBody.clientWidth}px`;
      track.style.width = `${tableBody.scrollWidth}px`;
      topScroll.scrollLeft = tableBody.scrollLeft;
      setTableBodyHeight(Math.max(1, tableWrap.clientHeight - (header?.offsetHeight ?? 0) - (pagination?.offsetHeight ?? 0)));
    };
    const onTop = () => {
      if (Math.abs(tableBody.scrollLeft - topScroll.scrollLeft) > 1) tableBody.scrollLeft = topScroll.scrollLeft;
    };
    const onTable = () => {
      if (Math.abs(topScroll.scrollLeft - tableBody.scrollLeft) > 1) topScroll.scrollLeft = tableBody.scrollLeft;
    };
    const observer = new ResizeObserver(measure);
    [tableWrap, tableBody, header, pagination].forEach(element => { if (element) observer.observe(element); });
    measure();
    topScroll.addEventListener('scroll', onTop);
    tableBody.addEventListener('scroll', onTable);

    return () => {
      observer.disconnect();
      topScroll.removeEventListener('scroll', onTop);
      tableBody.removeEventListener('scroll', onTable);
    };
  }, [totalWidth, dataSource, loading]);

  return (
    <div className="semi-contract-page contract-signing-page">
      <input ref={fileInputRef} type="file" accept=".xlsx,.xls" style={{ display: 'none' }} onChange={handleFileChange} />

      <div className="semi-contract-sticky-search">
        <Card className="semi-contract-filter-card" shadows="hover">
          <SemiFilterGrid>
            <SemiFilterItem label="客户名称" name="customerName">
              <Input
                placeholder="请输入客户名称"
                showClear
                value={filters.customer}
                onChange={(value) => setFilters((prev) => ({ ...prev, customer: value }))}
              />
            </SemiFilterItem>
            <SemiFilterItem label="产品模块" name="productMode">
              <Input
                placeholder="请输入产品模块"
                showClear
                value={filters.product}
                onChange={(value) => setFilters((prev) => ({ ...prev, product: value }))}
              />
            </SemiFilterItem>
            <SemiFilterItem label="关注标识" name="focus">
              <Select
                placeholder="全部"
                showClear
                multiple
                maxTagCount={2}
                value={filters.focus}
                onChange={(value) => setFilters((prev) => ({ ...prev, focus: value as string[] }))}
                optionList={(configuredFilters?.focus ?? focusOptions).map((value) => ({ label: value, value }))}
              />
            </SemiFilterItem>
            <SemiFilterItem label="客户经理">
              <ManagerFilter value={filters.manager} options={managers} onChange={(value) => setFilters((prev) => ({ ...prev, manager: value || undefined }))} />
            </SemiFilterItem>
          </SemiFilterGrid>

          <SemiToolbar actions={<>
              <Button theme="solid" type="primary" icon={<IconSearch />} onClick={handleSearch}>查询</Button>
              <Button theme="light" type="primary" icon={<IconPlus />} disabled={!permissionLoaded || currentUserId == null || !createOwners.length} onClick={() => openModal()}>新增</Button>
              <Button theme="light" type="tertiary" onClick={handleReset}>重置</Button>
              <Button theme="solid" type={weekSubmitted ? 'primary' : 'warning'} style={weekSubmitted ? { backgroundColor: '#52c41a', borderColor: '#52c41a' } : undefined} onClick={handleSubmitWeek}>提交本周数据</Button>
              <Button theme="light" type="secondary" onClick={handleExport}>导出</Button>
              <Button theme="light" type="secondary" onClick={handleTemplateExport}>模板导出</Button>
              <Button theme="light" type="secondary" onClick={handleImport}>数据导入</Button>
              {canDelete && <Button theme="light" type="danger" icon={<IconDelete />} disabled={!selectedRowKeys.length} onClick={handleDelete}>删除</Button>}
            </>} freeze={<>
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
              {frozenColumnKeys.length > 0 && (
                <span className="semi-contract-freeze-hint">冻结列已置于左侧，避免横向滑动缝隙</span>
              )}
            </>} />
        </Card>
      </div>

      {drill && (
        <div className="contract-signing-drill" style={{ margin: '8px 0', padding: '8px 12px', background: '#e6f4ff', border: '1px solid #91caff', borderRadius: 6, display: 'flex', alignItems: 'center', gap: 8, flexWrap: 'wrap' }}>
          <span>看板下钻筛选：</span>
          {drill.forecastStatus && <Tag color="blue" type="light">预测维度：{drill.forecastStatus}</Tag>}
          {drill.amountChangeDirection && <Tag color="blue" type="light">签署金额变更方向：{drill.amountChangeDirection}</Tag>}
          {drill.focus && <Tag color="blue" type="light">关注标识：{drill.focus}</Tag>}
          <Button size="small" theme="borderless" type="tertiary" onClick={clearDrill}>清除下钻</Button>
        </div>
      )}

      <Card className="semi-contract-table-card" shadows="hover">
        <div ref={topScrollRef} className="semi-contract-top-scroll" hidden>
          <div style={{ width: totalWidth, height: 1 }} />
        </div>
        <div
          ref={tableWrapRef}
          className="semi-contract-table-wrap"
          style={{ '--semi-contract-body-height': `${tableBodyHeight}px` } as React.CSSProperties}
        >
          <Table
            className="semi-contract-table contract-list-table crm-pagination-compact"
            size="small"
            bordered
            loading={loading}
            columns={sorting.columns(tableColumns.map((column: any) => ({ ...column, title: configuredFields[String(column.dataIndex ?? column.key)]?.label ?? column.title })))}
            dataSource={dataSource}
            rowKey="id"
            resizable={resizable}
            rowSelection={{
              selectedRowKeys,
              fixed: Boolean(frozenColumnKeys.length),
              width: 48,
              onChange: (keys) => setSelectedRowKeys(keys || []),
            }}
            scroll={{ x: totalWidth, y: tableBodyHeight }}
            pagination={{
              currentPage: pageNum,
              pageSize,
              total,
              showSizeChanger: true,
              pageSizeOpts: [20, 50, 100],
              popoverPosition: 'topRight',
              showTotal: true,
              onChange: (page, size) => { setPageNum(page); setPageSize(size); },
            }}
          />
        </div>
      </Card>

      <Modal
        title={currentRecord ? '修改合同信息' : '新增合同信息'}
        open={modalOpen}
        onCancel={() => { if (!saving) closeModal(); }}
        width={760}
        destroyOnHidden
        footer={
          <AntSpace>
            <AntButton type="primary" loading={saving} onClick={handleSave}>保存</AntButton>
            <AntButton disabled={saving} onClick={closeModal}>取消</AntButton>
          </AntSpace>
        }
      >
        <Form form={modalForm} layout="vertical" style={{ marginTop: 16 }}>
          <AntSpace direction="vertical" size="middle" style={{ width: '100%' }}>

            <AntSpace size="middle" wrap style={{ width: '100%' }}>
              <Form.Item name="customerName" label={currentRecord ? '客户名称（不可修改）' : '客户名称'} rules={currentRecord ? [] : [{ required: true, message: '请输入客户名称或简称' }]} style={{ marginBottom: 0, width: 320 }}>
                <AntInput disabled={!!currentRecord} />
              </Form.Item>
              <Form.Item name={currentRecord ? 'responsible' : 'responsibleUserId'} label="客户经理" rules={!currentRecord || isAdmin ? [{ required: true, message: '请选择客户经理' }] : []} style={{ marginBottom: 0, width: 320 }}>
                <AntSelect disabled={!!currentRecord && !isAdmin} showSearch
                  optionList={(currentRecord ? managers : createOwners).map((m) => ({ value: currentRecord ? m.nickName : m.userId, label: m.nickName }))} />
              </Form.Item>
            </AntSpace>

            <AntSpace size="middle" wrap style={{ width: '100%' }}>
              <Form.Item name="productMode" label={currentRecord ? '产品模块（不可修改）' : '产品模块'} rules={currentRecord ? [] : [{ required: true, message: '请输入产品模块' }]} style={{ marginBottom: 0, width: 320 }}>
                <AntInput disabled={!!currentRecord} />
              </Form.Item>
              <Form.Item name="canSign" label="是否能正常签署" style={{ marginBottom: 0, width: 320 }}>
                <AntSelect>
                  <AntSelect.Option value="是">是</AntSelect.Option>
                  <AntSelect.Option value="否">否</AntSelect.Option>
                </AntSelect>
              </Form.Item>
            </AntSpace>

            <AntSpace size="middle" wrap style={{ width: '100%' }}>
              <Form.Item
                name="focus"
                label="关注标识"
                dependencies={['contractNo']}
                rules={[({ getFieldValue }: FormRuleContext) => ({
                  validator: (_rule: any, value: any) => {
                    const hasContractNo = String(getFieldValue('contractNo') || '').trim() !== '';
                    if (value === '已完成' && !hasContractNo) return Promise.reject(new Error('关注标识为已完成时，请填写合同编号'));
                    if (hasContractNo && value !== '已完成') return Promise.reject(new Error('填写合同编号后，关注标识必须为已完成'));
                    return Promise.resolve();
                  },
                })]}
                style={{ marginBottom: 0, width: 320 }}
              >
                <AntSelect allowClear placeholder="请选择">
                  {focusOptions.map((v) => (
                    <AntSelect.Option key={v} value={v}>{v}</AntSelect.Option>
                  ))}
                </AntSelect>
              </Form.Item>
              <Form.Item
                name="signDate"
                label="预计签署时间"
                style={{ marginBottom: 0, width: 320 }}
              >
                <DatePicker style={{ width: '100%' }} />
              </Form.Item>
            </AntSpace>

            <AntSpace size="middle" wrap style={{ width: '100%' }}>
              <Form.Item name="estimatedAmount" label={currentRecord ? '预测维护金额（仅管理员可修改）' : '预测维护金额'} style={{ marginBottom: 0, width: 200 }}>
                <InputNumber disabled={!!currentRecord && !canSystemSettings} style={{ width: '100%' }} onChange={recalcDiff} />
              </Form.Item>
              <Form.Item name="actualAmount" label="预计/实际签署金额" style={{ marginBottom: 0, width: 200 }}>
                <InputNumber style={{ width: '100%' }} onChange={recalcDiff} />
              </Form.Item>
              <Form.Item name="diffAmount" label="差异金额" style={{ marginBottom: 0, width: 200 }}>
                <InputNumber readOnly style={{ width: '100%' }} />
              </Form.Item>
              <Form.Item name="annualInvoiceAmount" label="本年预计开票金额" style={{ marginBottom: 0, width: 200 }}>
                <InputNumber precision={2} style={{ width: '100%' }} />
              </Form.Item>
            </AntSpace>

            <AntSpace size="middle" wrap style={{ width: '100%' }}>
              <Form.Item name="maintainStart" label="维护开始时间" rules={[{ required: true, message: '请选择维护开始时间' }]} style={{ marginBottom: 0, width: 320 }}>
                <DatePicker style={{ width: '100%' }} />
              </Form.Item>
              <Form.Item name="maintainEnd" label="维护结束时间" style={{ marginBottom: 0, width: 320 }}>
                <DatePicker style={{ width: '100%' }} />
              </Form.Item>
            </AntSpace>

            <AntSpace size="middle" wrap style={{ width: '100%' }}>
              <Form.Item name="task90d" label="90D 任务是否完成" style={{ marginBottom: 0, width: 145 }}>
                <AntSelect disabled={contractCompleted}><AntSelect.Option value="是">是</AntSelect.Option><AntSelect.Option value="否">否</AntSelect.Option></AntSelect>
              </Form.Item>
              <Form.Item name="task60d" label="60D 任务是否完成" style={{ marginBottom: 0, width: 145 }}>
                <AntSelect disabled={contractCompleted}><AntSelect.Option value="是">是</AntSelect.Option><AntSelect.Option value="否">否</AntSelect.Option></AntSelect>
              </Form.Item>
              <Form.Item name="task30d" label="30D 任务是否完成" style={{ marginBottom: 0, width: 145 }}>
                <AntSelect disabled={contractCompleted}><AntSelect.Option value="是">是</AntSelect.Option><AntSelect.Option value="否">否</AntSelect.Option></AntSelect>
              </Form.Item>
              <Form.Item name="task0d" label="0D 任务是否完成" style={{ marginBottom: 0, width: 145 }}>
                <AntSelect disabled={contractCompleted}><AntSelect.Option value="是">是</AntSelect.Option><AntSelect.Option value="否">否</AntSelect.Option></AntSelect>
              </Form.Item>
            </AntSpace>

            <AntSpace size="middle" wrap style={{ width: '100%' }}>
              <Form.Item
                name="contractNo"
                label="合同编号"
                dependencies={['focus']}
                rules={[({ getFieldValue }: FormRuleContext) => ({
                  validator: (_rule: any, value: any) => {
                    const hasContractNo = String(value || '').trim() !== '';
                    const focus = getFieldValue('focus');
                    if (focus === '已完成' && !hasContractNo) return Promise.reject(new Error('关注标识为已完成时，请填写合同编号'));
                    if (hasContractNo && focus !== '已完成') return Promise.reject(new Error('填写合同编号后，关注标识必须为已完成'));
                    return Promise.resolve();
                  },
                })]}
                style={{ marginBottom: 0, width: 320 }}
              >
                <AntInput />
              </Form.Item>
              <Form.Item name="specialAnomalyConfirm" label="特殊异常确认（不可修改，由异常页领导确认）" style={{ marginBottom: 0, width: 320 }}>
                <AntSelect disabled placeholder="无需确认">
                  <AntSelect.Option value="无需确认">无需确认</AntSelect.Option>
                  <AntSelect.Option value="已确认">已确认</AntSelect.Option>
                </AntSelect>
              </Form.Item>
            </AntSpace>

            <AntSpace size="middle" wrap style={{ width: '100%' }}>
              <Form.Item name="amountChangeDirection" label="签署金额变更方向" style={{ marginBottom: 0, width: 200 }}>
                <AntInput readOnly placeholder="系统自动计算" />
              </Form.Item>
              <Form.Item
                name="amountChangeReason"
                label="签署金额变更原因（对账用）"
                style={{ marginBottom: 0, width: 540 }}
              >
                <AntInput.TextArea rows={2} maxLength={500} showCount placeholder="预计/实际签署金额与预测不一致时，填写原因，供年底合数据对账" />
              </Form.Item>
            </AntSpace>

            <Form.Item name="currentStatus" label="目前进度" style={{ marginBottom: 0 }}>
              <AntInput.TextArea rows={4} maxLength={1000} showCount placeholder="请输入目前进度（1000 字以内）" />
            </Form.Item>

          </AntSpace>
        </Form>
      </Modal>
      <ImportResultModal open={!!importResult} result={importResult} onClose={() => setImportResult(null)} />
    </div>
  );
}
