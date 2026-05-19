import React, { useState, useEffect, useCallback, useRef, useMemo } from 'react';
import { App, Form, Input as AntInput, Select as AntSelect, Button as AntButton, Modal, InputNumber, DatePicker, Space as AntSpace } from '../../components/SemiAntCompat';
import { IconSearch, IconExport, IconImport, IconDownload, IconDelete } from '@douyinfe/semi-icons';
import { Button, Card, Input, Select, Tag, Table } from '@douyinfe/semi-ui';
import dayjs from 'dayjs';
import { listContracts, updateContract, exportContracts, downloadContractTemplate, importContracts, deleteContracts, refreshContractFocus } from '../../api/contract';
import { getVisibleManagers, type ManagerOption } from '../../api/scope';
import ImportResultModal, { ImportResult } from '../../components/ImportResultModal';
import { getImportErrorMessage } from '../../utils/importError';
import ColumnFreezeControl, { getColumnKey, useColumnFreeze } from '../../components/ColumnFreezeControl';

type ContractRecord = any;
type SemiColumn = any;

type ContractFilterState = {
  customer: string;
  product: string;
  focus?: string;
  manager?: string;
  isConcluded: string;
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

const focusOptions = ['已超期', '2周', '4周', '6周', '60天内', '90天内', '大于90天', '已完成'];
const focusColor: Record<string, 'amber' | 'blue' | 'cyan' | 'green' | 'grey' | 'light-blue' | 'orange' | 'red' | 'yellow'> = {
  '已超期': 'red',
  '2周': 'orange',
  '4周': 'amber',
  '6周': 'yellow',
  '60天内': 'blue',
  '90天内': 'cyan',
  '大于90天': 'green',
  '已完成': 'green',
};
const numFmt = (v: any) => `${v}`.replace(/\B(?=(\d{3})+(?!\d))/g, ',');

const defaultWidths: Record<string, number> = {
  focus: 90, responsible: 100, customerName: 150, productMode: 130,
  isSigned: 110, signDate: 120, estimatedAmount: 130, actualAmount: 130,
  diffAmount: 120, maintainStart: 120, maintainEnd: 120,
  task90d: 150, task60d: 150, task30d: 150, task0d: 140,
  currentStatus: 130, contractNo: 160,
};

const initialFilters: ContractFilterState = {
  customer: '',
  product: '',
  focus: undefined,
  manager: undefined,
  isConcluded: '未办结',
};

const normalizeStringValue = (value: unknown) => {
  if (Array.isArray(value)) return value[0] == null ? undefined : String(value[0]);
  if (value == null || value === '') return undefined;
  return String(value);
};

export default function ContractList() {
  const { modal, message } = App.useApp();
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

  const [searchParams, setSearchParams] = useState<Record<string, any>>({ isConcluded: '未办结' });
  const [selectedRowKeys, setSelectedRowKeys] = useState<(string | number)[]>([]);

  const focusRefreshed = useRef(false);
  useEffect(() => {
    if (!focusRefreshed.current) {
      focusRefreshed.current = true;
      refreshContractFocus().catch(() => {});
    }
  }, []);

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
      .finally(() => setLoading(false));
  }, [pageNum, pageSize, searchParams]);

  useEffect(() => { fetchData(); }, [fetchData]);

  const buildSearchParams = useCallback((nextFilters: ContractFilterState) => {
    const params: Record<string, any> = {
      isConcluded: nextFilters.isConcluded || '未办结',
    };
    if (nextFilters.customer.trim()) params.customerName = nextFilters.customer.trim();
    if (nextFilters.product.trim()) params.productMode = nextFilters.product.trim();
    if (nextFilters.focus) params.focus = nextFilters.focus;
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
    const actual = modalForm.getFieldValue('actualAmount') || 0;
    const estimated = modalForm.getFieldValue('estimatedAmount') || 0;
    modalForm.setFieldsValue({ diffAmount: (actual as number) - (estimated as number) });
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

  const handleConclude = (record: ContractRecord) => {
    modal.confirm({
      title: '确认办结',
      content: `确认将"${record.customerName}"的合同标记为已办结？办结后该记录将从默认视图隐藏，可通过筛选"已办结"查看。`,
      okText: '确认办结',
      okButtonProps: { danger: true },
      cancelText: '取消',
      onOk: () =>
        updateContract({ ...record, isConcluded: '已办结' }).then(() => {
          message.success('已办结');
          fetchData();
        }),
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
    col('isSigned', '是否已签署', { render: yesNoRender }),
    col('signDate', '预计签署时间'),
    col('estimatedAmount', '预计维护金额', { align: 'right', render: (v: number) => v?.toLocaleString() }),
    col('actualAmount', '实际签署金额', { align: 'right', render: (v: number) => v?.toLocaleString() }),
    col('diffAmount', '差异金额', {
      align: 'right',
      render: (v: number) => <span style={{ color: v < 0 ? '#D92D20' : '#039855' }}>{v?.toLocaleString()}</span>,
    }),
    col('maintainStart', '维护开始时间'),
    col('maintainEnd', '维护结束时间'),
    col('task90d', '90D 任务是否完成', { render: yesNoRender }),
    col('task60d', '60D 任务是否完成', { render: yesNoRender }),
    col('task30d', '30D 任务是否完成', { render: yesNoRender }),
    col('task0d', '0D 任务是否完成', { render: yesNoRender }),
    col('currentStatus', '目前进度'),
    col('contractNo', '合同编号'),
  ];

  const {
    freezeOptions,
    frozenColumnKeys,
    draftFrozenColumnKeys,
    setDraftFrozenColumnKeys,
    confirmFrozenColumns,
  } = useColumnFreeze<ContractRecord>('crm_contract_freeze_columns', dataColumns as any);

  const actionColumn: SemiColumn = {
    title: '操作',
    dataIndex: 'operate',
    key: 'operate',
    width: 140,
    resize: false,
    fixed: 'right',
    render: (_: any, record: ContractRecord) => (
      <div className="semi-contract-row-actions">
        <Button theme="borderless" size="small" type="primary" onClick={() => openModal(record)}>修改</Button>
        <Button
          theme="borderless"
          size="small"
          type="danger"
          disabled={!record.contractNo}
          onClick={() => handleConclude(record)}
        >
          办结
        </Button>
      </div>
    ),
  };

  const tableColumns = useMemo(() => {
    const frozenSet = new Set(frozenColumnKeys);
    const frozenColumns = dataColumns
      .filter((column) => frozenSet.has(getColumnKey(column)))
      .map((column) => ({ ...column, fixed: 'left' }));
    const normalColumns = dataColumns
      .filter((column) => !frozenSet.has(getColumnKey(column)))
      .map((column) => ({ ...column, fixed: undefined }));
    return [...frozenColumns, ...normalColumns, actionColumn];
  }, [dataColumns, frozenColumnKeys, actionColumn]);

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
                value={filters.focus}
                onChange={(value) => setFilters((prev) => ({ ...prev, focus: normalizeStringValue(value) }))}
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
            <label className="semi-contract-filter-item">
              <span>是否办结</span>
              <Select
                value={filters.isConcluded}
                onChange={(value) => setFilters((prev) => ({ ...prev, isConcluded: normalizeStringValue(value) || '未办结' }))}
                optionList={[
                  { value: '未办结', label: '未办结' },
                  { value: '已办结', label: '已办结' },
                  { value: '全部', label: '全部' },
                ]}
              />
            </label>
          </div>

          <div className="semi-contract-toolbar">
            <div className="semi-contract-action-group">
              <Button theme="solid" type="primary" icon={<IconSearch />} onClick={handleSearch}>查询</Button>
              <Button theme="light" type="tertiary" onClick={handleReset}>重置</Button>
              <Button theme="light" type="secondary" icon={<IconExport />} onClick={handleExport}>导出</Button>
              <Button theme="light" type="secondary" icon={<IconDownload />} onClick={handleTemplateExport}>模板导出</Button>
              <Button theme="light" type="secondary" icon={<IconImport />} onClick={handleImport}>数据导入</Button>
              <Button theme="light" type="danger" icon={<IconDelete />} disabled={!selectedRowKeys.length} onClick={handleDelete}>删除</Button>
            </div>
            <div className="semi-contract-freeze-control">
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
              <Form.Item name="customerName" label="客户名称" style={{ marginBottom: 0, width: 320 }}>
                <AntInput />
              </Form.Item>
              <Form.Item name="responsible" label="客户经理" style={{ marginBottom: 0, width: 320 }}>
                <AntInput />
              </Form.Item>
            </AntSpace>

            <AntSpace size="middle" wrap style={{ width: '100%' }}>
              <Form.Item name="productMode" label="产品模块" style={{ marginBottom: 0, width: 320 }}>
                <AntInput />
              </Form.Item>
              <Form.Item name="isSigned" label="是否已签署" style={{ marginBottom: 0, width: 320 }}>
                <AntSelect>
                  <AntSelect.Option value="是">是</AntSelect.Option>
                  <AntSelect.Option value="否">否</AntSelect.Option>
                </AntSelect>
              </Form.Item>
            </AntSpace>

            <AntSpace size="middle" wrap style={{ width: '100%' }}>
              <Form.Item name="focus" label="关注标识" style={{ marginBottom: 0, width: 320 }}>
                <AntSelect allowClear placeholder="自动计算">
                  <AntSelect.Option value="已完成">已完成</AntSelect.Option>
                </AntSelect>
              </Form.Item>
              <Form.Item name="signDate" label="预计签署时间" style={{ marginBottom: 0, width: 320 }}>
                <DatePicker style={{ width: '100%' }} />
              </Form.Item>
            </AntSpace>

            <AntSpace size="middle" wrap style={{ width: '100%' }}>
              <Form.Item name="estimatedAmount" label="预计维护金额" style={{ marginBottom: 0, width: 200 }}>
                <InputNumber style={{ width: '100%' }} formatter={numFmt} onChange={recalcDiff} />
              </Form.Item>
              <Form.Item name="actualAmount" label="实际签署金额" style={{ marginBottom: 0, width: 200 }}>
                <InputNumber style={{ width: '100%' }} formatter={numFmt} onChange={recalcDiff} />
              </Form.Item>
              <Form.Item name="diffAmount" label="差异金额" style={{ marginBottom: 0, width: 200 }}>
                <InputNumber readOnly style={{ width: '100%' }} formatter={numFmt} />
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
