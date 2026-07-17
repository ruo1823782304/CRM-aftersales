import React, { useState, useEffect, useCallback, useRef, useMemo } from 'react';
import { App, Form, Input as AntInput, Select as AntSelect, Button as AntButton, Modal, InputNumber, DatePicker, Space as AntSpace } from '../../components/SemiAntCompat';
import { IconSearch, IconExport, IconImport, IconDownload, IconDelete } from '@douyinfe/semi-icons';
import { Button, Card, Input, Select, Tag, Table } from '@douyinfe/semi-ui';
import dayjs from 'dayjs';
import { listContracts, updateContract, exportContracts, downloadContractTemplate, importContracts, deleteContracts } from '../../api/contract';
import { getVisibleManagers, type ManagerOption } from '../../api/scope';
import { usePermission, useCanWriteRow } from '../../contexts/PermissionContext';
import { submitWeek } from '../../api/weeklyReport';
import useWeeklySubmitStatus from '../../hooks/useWeeklySubmitStatus';
import ImportResultModal, { ImportResult } from '../../components/ImportResultModal';
import { getImportErrorMessage } from '../../utils/importError';
import ColumnFreezeControl, { getColumnKey, useColumnFreeze } from '../../components/ColumnFreezeControl';
import ColumnVisibilityControl, { useHiddenColumns } from '../../components/ColumnVisibilityControl';
import { useSearchParams } from 'react-router-dom';

type ContractRecord = any;
type SemiColumn = any;

type ContractFilterState = {
  customer: string;
  product: string;
  focus?: string[];
  manager?: string;
};

const LAYOUT_HEADER_HEIGHT = 64;
const LAYOUT_CONTENT_VERTICAL_PADDING = 40;
const CONTRACT_TABLE_TOP_SCROLL_HEIGHT = 12;
const CONTRACT_TABLE_HEADER_HEIGHT = 44;
const CONTRACT_TABLE_PAGINATION_HEIGHT = 40;
const CONTRACT_CONTENT_BOTTOM_GAP = 0;
const CONTRACT_TABLE_MIN_BODY_HEIGHT = 320;
const CONTRACT_TABLE_STATIC_HEIGHT =
  LAYOUT_HEADER_HEIGHT +
  LAYOUT_CONTENT_VERTICAL_PADDING +
  CONTRACT_TABLE_TOP_SCROLL_HEIGHT +
  CONTRACT_TABLE_HEADER_HEIGHT +
  CONTRACT_TABLE_PAGINATION_HEIGHT +
  CONTRACT_CONTENT_BOTTOM_GAP;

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
  focus: 90, responsible: 100, customerName: 150, productMode: 130,
  canSign: 120, signDate: 120, estimatedAmount: 130, actualAmount: 130,
  diffAmount: 120, maintainStart: 120, maintainEnd: 120,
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
  focus: undefined,
  manager: undefined,
};

const normalizeStringValue = (value: unknown) => {
  if (Array.isArray(value)) return value[0] == null ? undefined : String(value[0]);
  if (value == null || value === '') return undefined;
  return String(value);
};

export default function ContractList() {
  const { modal, message } = App.useApp();
  const { submitted: weekSubmitted, refreshSubmitStatus, markSubmitted } = useWeeklySubmitStatus('contract');
  const { canDelete } = usePermission();
  const canWriteRow = useCanWriteRow();
  const [modalForm] = Form.useForm();
  const [managers, setManagers] = useState<ManagerOption[]>([]);
  const [dataSource, setDataSource] = useState<ContractRecord[]>([]);
  const [total, setTotal] = useState(0);
  const [loading, setLoading] = useState(false);
  const [pageNum, setPageNum] = useState(1);
  const [pageSize, setPageSize] = useState(20);
  const [modalOpen, setModalOpen] = useState(false);
  const [currentRecord, setCurrentRecord] = useState<ContractRecord | null>(null);
  const [filters, setFilters] = useState<ContractFilterState>(initialFilters);

  const [searchParams, setSearchParams] = useState<Record<string, any>>({});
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

  const searchCardRef = useRef<HTMLDivElement>(null);
  const topScrollRef = useRef<HTMLDivElement>(null);
  const tableWrapRef = useRef<HTMLDivElement>(null);
  const [searchBarH, setSearchBarH] = useState(72);

  useEffect(() => {
    const el = searchCardRef.current;
    if (!el) return;
    const ro = new ResizeObserver(() => setSearchBarH(el.offsetHeight));
    ro.observe(el);
    setSearchBarH(el.offsetHeight);
    return () => ro.disconnect();
  }, []);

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
    setLoading(true);
    listContracts({ pageNum, pageSize, ...params })
      .then((res) => { setDataSource(res.rows); setTotal(res.total); })
      .finally(() => { setLoading(false); refreshSubmitStatus(); });
  }, [pageNum, pageSize, searchParams, refreshSubmitStatus]);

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
      if (fc) setFilters((prev) => ({ ...prev, focus: [fc] }));
    }
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, []);

  const buildSearchParams = useCallback((nextFilters: ContractFilterState) => {
    const params: Record<string, any> = {};
    if (nextFilters.customer.trim()) params.customerName = nextFilters.customer.trim();
    if (nextFilters.product.trim()) params.productMode = nextFilters.product.trim();
    if (nextFilters.focus && nextFilters.focus.length) params.focus = nextFilters.focus.join(',');
    if (nextFilters.manager) params['params[dataScope]'] = `user:${nextFilters.manager}`;
    return params;
  }, []);

  const handleSearch = () => {
    setPageNum(1);
    setSearchParams(buildSearchParams(filters));
  };

  const handleReset = () => {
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
      message.error(getImportErrorMessage(err));
    }
  };

  const openModal = (record: ContractRecord) => {
    setCurrentRecord(record);
    modalForm.setFieldsValue({
      ...record,
      signDate: record.signDate ? dayjs(record.signDate) : null,
      maintainStart: record.maintainStart ? dayjs(record.maintainStart) : null,
      maintainEnd: record.maintainEnd ? dayjs(record.maintainEnd) : null,
    });
    setModalOpen(true);
  };

  const closeModal = () => {
    setModalOpen(false);
    setCurrentRecord(null);
    modalForm.resetFields();
  };

  const handleSave = () => {
    const values = modalForm.getFieldsValue();
    const data = {
      ...currentRecord, ...values,
      signDate: values.signDate ? dayjs(values.signDate).format('YYYY-MM-DD') : null,
      maintainStart: values.maintainStart ? dayjs(values.maintainStart).format('YYYY-MM-DD') : null,
      maintainEnd: values.maintainEnd ? dayjs(values.maintainEnd).format('YYYY-MM-DD') : null,
    };
    updateContract(data).then(() => { message.success('保存成功'); closeModal(); fetchData(); });
  };

  const recalcDiff = () => {
    const actual = Number(modalForm.getFieldValue('actualAmount') || 0);
    const estimated = Number(modalForm.getFieldValue('estimatedAmount') || 0);
    modalForm.setFieldsValue({ diffAmount: actual - estimated });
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

  const handleSubmitWeek = () => {
    modal.confirm({
      title: '提交本周数据',
      content: '是否提交本周数据至上级，提交代表本周数据确认已修改无误',
      okText: '是', cancelText: '否',
      onOk() {
        return submitWeek('contract').then(() => {
          markSubmitted();
          message.success('本周数据已提交');
        });
      },
    });
  };

  const yesNoRender = (v: string) => <Tag color={v === '是' ? 'green' : 'red'} type="light" shape="circle">{v || '-'}</Tag>;

  const col = (key: string, title: string, extra: object = {}) => ({
    title, dataIndex: key, key, width: colWidths[key], resize: true, ellipsis: true,
    ...extra,
  });

  const dataColumns: SemiColumn[] = [
    col('focus', '关注标识', { render: (v: string) => v ? <Tag color={focusColor[v] || 'grey'} type="light" shape="circle">{v}</Tag> : '-' }),
    col('responsible', '客户经理'),
    col('customerName', '客户名称'),
    col('productMode', '产品模块'),
    col('canSign', '是否能正常签署', { render: yesNoRender }),
    col('signDate', '预计签署时间'),
    col('estimatedAmount', '预计维护金额', { align: 'right', render: plainAmount }),
    col('actualAmount', '实际签署金额', { align: 'right', render: plainAmount }),
    col('diffAmount', '差异金额', {
      align: 'right',
      render: (v: number) => <span style={{ color: v < 0 ? '#D92D20' : '#039855' }}>{plainAmount(v)}</span>,
    }),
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

  const totalWidth = useMemo(
    () => tableColumns.reduce((sum, column) => sum + (Number(column.width) || 120), 48),
    [tableColumns]
  );
  const tableBodyHeight = useMemo(
    () => `max(${CONTRACT_TABLE_MIN_BODY_HEIGHT}px, calc(100vh - ${searchBarH + CONTRACT_TABLE_STATIC_HEIGHT}px))`,
    [searchBarH]
  );

  useEffect(() => {
    const topScroll = topScrollRef.current;
    const tableWrap = tableWrapRef.current;
    if (!topScroll || !tableWrap) return;

    let cleanup: (() => void) | null = null;
    const timer = window.setTimeout(() => {
      const tableBody = tableWrap.querySelector('.semi-table-body') as HTMLElement | null;
      if (!tableBody) return;
      let syncing = false;
      const onTop = () => {
        if (syncing) return;
        syncing = true;
        tableBody.scrollLeft = topScroll.scrollLeft;
        syncing = false;
      };
      const onTable = () => {
        if (syncing) return;
        syncing = true;
        topScroll.scrollLeft = tableBody.scrollLeft;
        syncing = false;
      };
      topScroll.addEventListener('scroll', onTop);
      tableBody.addEventListener('scroll', onTable);
      cleanup = () => {
        topScroll.removeEventListener('scroll', onTop);
        tableBody.removeEventListener('scroll', onTable);
      };
    }, 100);

    return () => {
      window.clearTimeout(timer);
      cleanup?.();
    };
  }, [totalWidth, tableColumns, dataSource]);

  const managerSelectOptions = useMemo(() =>
    managers.map((m) => ({ value: String(m.userId), label: m.nickName })),
  [managers]);

  return (
    <div className="semi-contract-page">
      <input ref={fileInputRef} type="file" accept=".xlsx,.xls" style={{ display: 'none' }} onChange={handleFileChange} />

      <div ref={searchCardRef} className="semi-contract-sticky-search">
        <Card className="semi-contract-filter-card" shadows="hover">
          <div className="semi-contract-filter-grid">
            <label className="semi-contract-filter-item">
              <span>客户名称</span>
              <Input
                placeholder="请输入客户名称"
                showClear
                value={filters.customer}
                onChange={(value) => setFilters((prev) => ({ ...prev, customer: value }))}
              />
            </label>
            <label className="semi-contract-filter-item">
              <span>产品模块</span>
              <Input
                placeholder="请输入产品模块"
                showClear
                value={filters.product}
                onChange={(value) => setFilters((prev) => ({ ...prev, product: value }))}
              />
            </label>
            <label className="semi-contract-filter-item">
              <span>关注标识</span>
              <Select
                placeholder="全部"
                showClear
                multiple
                maxTagCount={2}
                value={filters.focus}
                onChange={(value) => setFilters((prev) => ({ ...prev, focus: value as string[] }))}
                optionList={focusOptions.map((value) => ({ label: value, value }))}
              />
            </label>
            <label className="semi-contract-filter-item">
              <span>客户经理</span>
              <Select
                placeholder="全部"
                showClear
                filter
                value={filters.manager}
                onChange={(value) => setFilters((prev) => ({ ...prev, manager: normalizeStringValue(value) }))}
                optionList={managerSelectOptions}
              />
            </label>
          </div>

          <div className="semi-contract-toolbar">
            <div className="semi-contract-action-group">
              <Button theme="solid" type="primary" icon={<IconSearch />} onClick={handleSearch}>查询</Button>
              <Button theme="light" type="tertiary" onClick={handleReset}>重置</Button>
              <Button theme="solid" type={weekSubmitted ? 'primary' : 'warning'} style={weekSubmitted ? { backgroundColor: '#52c41a', borderColor: '#52c41a' } : undefined} onClick={handleSubmitWeek}>提交本周数据</Button>
              <Button theme="light" type="secondary" icon={<IconExport />} onClick={handleExport}>导出</Button>
              <Button theme="light" type="secondary" icon={<IconDownload />} onClick={handleTemplateExport}>模板导出</Button>
              <Button theme="light" type="secondary" icon={<IconImport />} onClick={handleImport}>数据导入</Button>
              {canDelete && <Button theme="light" type="danger" icon={<IconDelete />} disabled={!selectedRowKeys.length} onClick={handleDelete}>删除</Button>}
            </div>
            <div className="semi-contract-freeze-control">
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
            </div>
          </div>
        </Card>
      </div>

      {drill && (
        <div style={{ margin: '8px 0', padding: '8px 12px', background: '#e6f4ff', border: '1px solid #91caff', borderRadius: 6, display: 'flex', alignItems: 'center', gap: 8, flexWrap: 'wrap' }}>
          <span>看板下钻筛选：</span>
          {drill.forecastStatus && <Tag color="blue" type="light">预测维度：{drill.forecastStatus}</Tag>}
          {drill.amountChangeDirection && <Tag color="blue" type="light">签署金额变更方向：{drill.amountChangeDirection}</Tag>}
          {drill.focus && <Tag color="blue" type="light">关注标识：{drill.focus}</Tag>}
          <Button size="small" theme="borderless" type="tertiary" onClick={clearDrill}>清除下钻</Button>
        </div>
      )}

      <Card className="semi-contract-table-card" shadows="hover">
        <div ref={topScrollRef} className="semi-contract-top-scroll">
          <div style={{ width: totalWidth, height: 1 }} />
        </div>
        <div
          ref={tableWrapRef}
          className="semi-contract-table-wrap"
          style={{ '--semi-contract-body-height': tableBodyHeight } as React.CSSProperties}
        >
          <Table
            className="semi-contract-table contract-list-table crm-pagination-compact"
            size="small"
            bordered
            loading={loading}
            columns={tableColumns}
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
        title="修改合同信息"
        open={modalOpen}
        onCancel={closeModal}
        width={760}
        destroyOnHidden
        footer={
          <AntSpace>
            <AntButton type="primary" onClick={handleSave}>保存</AntButton>
            <AntButton onClick={closeModal}>取消</AntButton>
          </AntSpace>
        }
      >
        <Form form={modalForm} layout="vertical" style={{ marginTop: 16 }}>
          <AntSpace direction="vertical" size="middle" style={{ width: '100%' }}>

            <AntSpace size="middle" wrap style={{ width: '100%' }}>
              <Form.Item name="customerName" label="客户名称（不可修改）" style={{ marginBottom: 0, width: 320 }}>
                <AntInput disabled />
              </Form.Item>
              <Form.Item name="responsible" label="客户经理（不可修改）" style={{ marginBottom: 0, width: 320 }}>
                <AntInput disabled />
              </Form.Item>
            </AntSpace>

            <AntSpace size="middle" wrap style={{ width: '100%' }}>
              <Form.Item name="productMode" label="产品模块（不可修改）" style={{ marginBottom: 0, width: 320 }}>
                <AntInput disabled />
              </Form.Item>
              <Form.Item name="canSign" label="是否能正常签署" style={{ marginBottom: 0, width: 320 }}>
                <AntSelect>
                  <AntSelect.Option value="是">是</AntSelect.Option>
                  <AntSelect.Option value="否">否</AntSelect.Option>
                </AntSelect>
              </Form.Item>
            </AntSpace>

            <AntSpace size="middle" wrap style={{ width: '100%' }}>
              <Form.Item name="focus" label="关注标识" style={{ marginBottom: 0, width: 320 }}>
                <AntSelect allowClear placeholder="请选择">
                  {focusOptions.map((v) => (
                    <AntSelect.Option key={v} value={v}>{v}</AntSelect.Option>
                  ))}
                </AntSelect>
              </Form.Item>
              <Form.Item name="signDate" label="预计签署时间" style={{ marginBottom: 0, width: 320 }}>
                <DatePicker style={{ width: '100%' }} />
              </Form.Item>
            </AntSpace>

            <AntSpace size="middle" wrap style={{ width: '100%' }}>
              <Form.Item name="estimatedAmount" label="预计维护金额" style={{ marginBottom: 0, width: 200 }}>
                <InputNumber style={{ width: '100%' }} onChange={recalcDiff} />
              </Form.Item>
              <Form.Item name="actualAmount" label="实际签署金额" style={{ marginBottom: 0, width: 200 }}>
                <InputNumber style={{ width: '100%' }} onChange={recalcDiff} />
              </Form.Item>
              <Form.Item name="diffAmount" label="差异金额" style={{ marginBottom: 0, width: 200 }}>
                <InputNumber readOnly style={{ width: '100%' }} />
              </Form.Item>
            </AntSpace>

            <AntSpace size="middle" wrap style={{ width: '100%' }}>
              <Form.Item name="maintainStart" label="维护开始时间" style={{ marginBottom: 0, width: 320 }}>
                <DatePicker style={{ width: '100%' }} />
              </Form.Item>
              <Form.Item name="maintainEnd" label="维护结束时间" style={{ marginBottom: 0, width: 320 }}>
                <DatePicker style={{ width: '100%' }} />
              </Form.Item>
            </AntSpace>

            <AntSpace size="middle" wrap style={{ width: '100%' }}>
              <Form.Item name="task90d" label="90D 任务是否完成" style={{ marginBottom: 0, width: 145 }}>
                <AntSelect><AntSelect.Option value="是">是</AntSelect.Option><AntSelect.Option value="否">否</AntSelect.Option></AntSelect>
              </Form.Item>
              <Form.Item name="task60d" label="60D 任务是否完成" style={{ marginBottom: 0, width: 145 }}>
                <AntSelect><AntSelect.Option value="是">是</AntSelect.Option><AntSelect.Option value="否">否</AntSelect.Option></AntSelect>
              </Form.Item>
              <Form.Item name="task30d" label="30D 任务是否完成" style={{ marginBottom: 0, width: 145 }}>
                <AntSelect><AntSelect.Option value="是">是</AntSelect.Option><AntSelect.Option value="否">否</AntSelect.Option></AntSelect>
              </Form.Item>
              <Form.Item name="task0d" label="0D 任务是否完成" style={{ marginBottom: 0, width: 145 }}>
                <AntSelect><AntSelect.Option value="是">是</AntSelect.Option><AntSelect.Option value="否">否</AntSelect.Option></AntSelect>
              </Form.Item>
            </AntSpace>

            <AntSpace size="middle" wrap style={{ width: '100%' }}>
              <Form.Item name="contractNo" label="合同编号" style={{ marginBottom: 0, width: 320 }}>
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
              <Form.Item name="amountChangeReason" label="签署金额变更原因（对账用）" style={{ marginBottom: 0, width: 540 }}>
                <AntInput.TextArea rows={2} maxLength={500} showCount placeholder="实际签署金额与预计不一致时，填写原因，供年底合数据对账" />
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
