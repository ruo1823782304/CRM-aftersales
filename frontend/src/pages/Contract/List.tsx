import React, { useState, useEffect, useCallback, useRef } from 'react';
import { App, Card, Form, Input, Select, Button, Tag, Space, Modal, InputNumber, DatePicker } from 'antd';
import { SearchOutlined, ExportOutlined, ImportOutlined, DownloadOutlined, DeleteOutlined } from '@ant-design/icons';
import DataScopeSelect from '../../components/DataScopeSelect';
import { Resizable } from 'react-resizable';
import type { ColumnsType } from 'antd/es/table';
import dayjs from 'dayjs';
import { listContracts, updateContract, exportContracts, downloadContractTemplate, importContracts, deleteContracts, refreshContractFocus } from '../../api/contract';
import ImportResultModal, { ImportResult } from '../../components/ImportResultModal';
import ColumnFreezeControl, { useColumnFreeze } from '../../components/ColumnFreezeControl';
import FreezableTable from '../../components/FreezableTable';
import { getImportErrorMessage } from '../../utils/importError';
import 'react-resizable/css/styles.css';

type ContractRecord = any;

const statuses = ['方案沟通中', '报价已提交', '合同审批中', '已通过标签', '待签约'];
const focusOptions = ['已超期', '2周', '4周', '6周', '60天内', '90天内', '大于90天', '已完成', '无需关注'];
const focusColor: Record<string, string> = {
  '已超期': 'red', '2周': 'volcano', '4周': 'orange', '6周': 'gold',
  '60天内': 'blue', '90天内': 'cyan', '大于90天': 'green', '已完成': 'success', '无需关注': 'default',
};
const numFmt = (v: any) => `${v}`.replace(/\B(?=(\d{3})+(?!\d))/g, ',');

// 可拖拽调整宽度的表头单元格
const ResizableTitle = (props: any) => {
  const { onResize, width, ...restProps } = props;
  if (!width) return <th {...restProps} />;
  return (
    <Resizable
      width={width}
      height={0}
      handle={
        <span
          className="react-resizable-handle"
          onClick={(e) => e.stopPropagation()}
          style={{ position: 'absolute', right: -4, bottom: 0, zIndex: 1, width: 8, height: '100%', cursor: 'col-resize' }}
        />
      }
      onResize={onResize}
      draggableOpts={{ enableUserSelectHack: false }}
    >
      <th {...restProps} style={{ position: 'relative', ...restProps.style }} />
    </Resizable>
  );
};

const defaultWidths: Record<string, number> = {
  focus: 90, responsible: 100, customerName: 120, productMode: 110,
  isSigned: 110, signDate: 120, estimatedAmount: 130, actualAmount: 130,
  diffAmount: 120, maintainStart: 120, maintainEnd: 120,
  task90d: 150, task60d: 150, task30d: 150, task0d: 140,
  currentStatus: 130, contractNo: 140,
};

export default function ContractList() {
  const { modal, message } = App.useApp();
  const [form] = Form.useForm();
  const [modalForm] = Form.useForm();
  const [dataSource, setDataSource] = useState<ContractRecord[]>([]);
  const [total, setTotal] = useState(0);
  const [loading, setLoading] = useState(false);
  const [pageNum, setPageNum] = useState(1);
  const [pageSize, setPageSize] = useState(20);
  const [modalOpen, setModalOpen] = useState(false);
  const [currentRecord, setCurrentRecord] = useState<ContractRecord | null>(null);

  // 当前查询参数（含 isConcluded，供分页时复用）
  const [searchParams, setSearchParams] = useState<Record<string, any>>({ isConcluded: '未办结' });

  const [selectedRowKeys, setSelectedRowKeys] = useState<React.Key[]>([]);

  // 页面首次加载时静默刷新关注标识，完成后再拉数据
  const focusRefreshed = useRef(false);
  const [focusReady, setFocusReady] = useState(false);
  useEffect(() => {
    if (!focusRefreshed.current) {
      focusRefreshed.current = true;
      refreshContractFocus().catch(() => {}).finally(() => setFocusReady(true));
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

  // 固定搜索栏高度，供表头吸顶偏移使用
  const searchCardRef = useRef<HTMLDivElement>(null);
  const [searchBarH, setSearchBarH] = useState(72);

  useEffect(() => {
    const el = searchCardRef.current;
    if (!el) return;
    const ro = new ResizeObserver(() => setSearchBarH(el.offsetHeight));
    ro.observe(el);
    setSearchBarH(el.offsetHeight);
    return () => ro.disconnect();
  }, []);

  const handleResize = useCallback(
    (key: string) => (_: any, { size }: { size: { width: number } }) => {
      setColWidths((prev) => {
        const next = { ...prev, [key]: Math.max(size.width, 60) };
        localStorage.setItem('crm_contract_col_widths', JSON.stringify(next));
        return next;
      });
    },
    []
  );

  // 拉取数据（分页变化时用 searchParams，查询时用新 params）
  const fetchData = useCallback((params: Record<string, any> = searchParams) => {
    setLoading(true);
    listContracts({ pageNum, pageSize, ...params })
      .then((res) => { setDataSource(res.rows); setTotal(res.total); })
      .finally(() => setLoading(false));
  // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [pageNum, pageSize, searchParams]);

  useEffect(() => { if (focusReady) fetchData(); }, [focusReady, fetchData]);

  const handleSearch = () => {
    const v = form.getFieldsValue();
    const params: Record<string, any> = {
      isConcluded: v.isConcluded || '未办结',
    };
    if (v.customer) params.customerName = v.customer;
    if (v.product)  params.productMode  = v.product;
    if (v.focus) params.focus = v.focus;
    setPageNum(1);
    setSearchParams(params);
  };

  // ---- 文件操作 ----
  const fileInputRef = useRef<HTMLInputElement>(null);
  const [importResult, setImportResult] = useState<ImportResult | null>(null);

  const triggerDownload = (blob: Blob, filename: string) => {
    const url = URL.createObjectURL(blob);
    const a = document.createElement('a');
    a.href = url; a.download = filename; a.click();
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

  // ---- 修改弹窗 ----
  const openModal = (record: ContractRecord) => {
    setCurrentRecord(record);
    modalForm.setFieldsValue({
      ...record,
      signDate:      record.signDate      ? dayjs(record.signDate)      : null,
      maintainStart: record.maintainStart ? dayjs(record.maintainStart) : null,
      maintainEnd:   record.maintainEnd   ? dayjs(record.maintainEnd)   : null,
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
      signDate:      values.signDate      ? dayjs(values.signDate).format('YYYY-MM-DD')      : null,
      maintainStart: values.maintainStart ? dayjs(values.maintainStart).format('YYYY-MM-DD') : null,
      maintainEnd:   values.maintainEnd   ? dayjs(values.maintainEnd).format('YYYY-MM-DD')   : null,
    };
    updateContract(data).then(() => { message.success('保存成功'); closeModal(); fetchData(); });
  };

  // 差异金额自动计算
  const recalcDiff = () => {
    const actual    = modalForm.getFieldValue('actualAmount')    || 0;
    const estimated = modalForm.getFieldValue('estimatedAmount') || 0;
    modalForm.setFieldsValue({ diffAmount: (actual as number) - (estimated as number) });
  };

  // ---- 删除 ----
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
        return deleteContracts(ids).then(() => {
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

  // ---- 办结 ----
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

  const yesNoRender = (v: string) => <Tag color={v === '是' ? 'green' : 'red'}>{v || '-'}</Tag>;

  const col = (key: string, title: string, extra: object = {}) => ({
    title, dataIndex: key, width: colWidths[key],
    onHeaderCell: (column: any) => ({ width: column.width, onResize: handleResize(key) }),
    ...extra,
  });

  const columns: ColumnsType<ContractRecord> = [
    col('focus', '关注标识', { render: (v: string) => v ? <Tag color={focusColor[v] || 'default'}>{v}</Tag> : '-' }),
    col('responsible', '客户经理'),
    col('customerName', '客户名称'),
    col('productMode', '产品模块'),
    col('isSigned', '是否已签署', { render: yesNoRender }),
    col('signDate', '预计签署时间'),
    col('estimatedAmount', '预计维护金额', { align: 'right', render: (v: number) => v?.toLocaleString() }),
    col('actualAmount',    '实际签署金额', { align: 'right', render: (v: number) => v?.toLocaleString() }),
    col('diffAmount', '差异金额', {
      align: 'right',
      render: (v: number) => <span style={{ color: v < 0 ? '#FF4D4F' : '#52C41A' }}>{v?.toLocaleString()}</span>,
    }),
    col('maintainStart', '维护开始时间'),
    col('maintainEnd',   '维护结束时间'),
    col('task90d', '90D 任务是否完成', { render: yesNoRender }),
    col('task60d', '60D 任务是否完成', { render: yesNoRender }),
    col('task30d', '30D 任务是否完成', { render: yesNoRender }),
    col('task0d',  '0D 任务是否完成',  { render: yesNoRender }),
    col('currentStatus', '目前进度'),
    col('contractNo', '合同编号'),
    {
      title: '操作', width: 140, fixed: 'right',
      render: (_: any, record: ContractRecord) => (
        <Space size={4}>
          <Button type="link" size="small" onClick={() => openModal(record)}>修改</Button>
          <Button
            type="link" size="small" danger
            disabled={!record.contractNo}
            onClick={() => handleConclude(record)}
          >
            办结
          </Button>
        </Space>
      ),
    },
  ];

  const {
    freezeOptions,
    frozenColumnKeys,
    draftFrozenColumnKeys,
    setDraftFrozenColumnKeys,
    confirmFrozenColumns,
  } = useColumnFreeze<ContractRecord>('crm_contract_freeze_columns', columns);

  const totalWidth = Object.values(colWidths).reduce((a, b) => a + b, 0) + 140;

  return (
    <div style={{ width: '100%', marginTop: -20 }}>
      <input ref={fileInputRef} type="file" accept=".xlsx,.xls" style={{ display: 'none' }} onChange={handleFileChange} />

      {/* 搜索栏（固定在顶部） */}
      <div
        ref={searchCardRef}
        className="contract-list-sticky-search"
        style={{
          position: 'sticky',
          top: 0,
          zIndex: 40,
          background: '#fff',
        }}
      >
        <Card style={{ borderBottomLeftRadius: 0, borderBottomRightRadius: 0, marginBottom: 0, background: '#fff' }}>
          <Form form={form} layout="inline" initialValues={{ isConcluded: '未办结' }} style={{ flexWrap: 'wrap', gap: 8 }}>
            <Form.Item name="customer" label="客户名称">
              <Input placeholder="请输入客户名称" allowClear style={{ width: 180 }} />
            </Form.Item>
            <Form.Item name="product" label="产品模块">
              <Input placeholder="请输入产品模块" allowClear style={{ width: 160 }} />
            </Form.Item>
            <Form.Item name="focus" label="关注标识">
              <Select placeholder="全部" allowClear style={{ width: 120 }}>
                {focusOptions.map((f) => <Select.Option key={f} value={f}>{f}</Select.Option>)}
              </Select>
            </Form.Item>
            <Form.Item name="dataScope" label="数据范围">
              <DataScopeSelect />
            </Form.Item>
            <Form.Item name="isConcluded" label="是否办结">
              <Select style={{ width: 120 }}>
                <Select.Option value="未办结">未办结</Select.Option>
                <Select.Option value="已办结">已办结</Select.Option>
                <Select.Option value="全部">全部</Select.Option>
              </Select>
            </Form.Item>
            <Form.Item>
              <Space wrap>
                <Button type="primary" icon={<SearchOutlined />} onClick={handleSearch}>查询</Button>
                <Button icon={<ExportOutlined />} onClick={handleExport}>导出</Button>
                <Button icon={<DownloadOutlined />} onClick={handleTemplateExport}>模板导出</Button>
                <Button icon={<ImportOutlined />} onClick={handleImport}>数据导入</Button>
                <Button danger icon={<DeleteOutlined />} disabled={!selectedRowKeys.length} onClick={handleDelete}>删除</Button>
                <ColumnFreezeControl
                  options={freezeOptions}
                  value={draftFrozenColumnKeys}
                  appliedCount={frozenColumnKeys.length}
                  onChange={setDraftFrozenColumnKeys}
                  onConfirm={confirmFrozenColumns}
                />
              </Space>
            </Form.Item>
          </Form>
        </Card>
      </div>

      {/* 数据表格 */}
      <Card style={{ borderTop: 'none', borderTopLeftRadius: 0, borderTopRightRadius: 0, marginTop: 0 }}>
        <FreezableTable<ContractRecord>
          size="small"
          sticky={{ offsetHeader: searchBarH + 6 }}
          components={{ header: { cell: ResizableTitle } }}
          rowSelection={{ selectedRowKeys, onChange: setSelectedRowKeys }}
          columns={columns}
          freezeOptions={freezeOptions}
          frozenColumnKeys={frozenColumnKeys}
          dataSource={dataSource}
          rowKey="id"
          loading={loading}
          scrollX={totalWidth}
          topOffset={searchBarH}
          stickyHeader
          pagination={{
            current: pageNum,
            pageSize,
            total,
            showSizeChanger: true,
            pageSizeOptions: ['20', '50', '100'],
            showTotal: (t) => `共 ${t} 条`,
            onChange: (page, size) => { setPageNum(page); setPageSize(size); },
          }}
        />
      </Card>

      {/* 修改弹窗 */}
      <Modal
        title="修改合同信息"
        open={modalOpen}
        onCancel={closeModal}
        width={760}
        destroyOnHidden
        footer={
          <Space>
            <Button type="primary" onClick={handleSave}>保存</Button>
            <Button onClick={closeModal}>取消</Button>
          </Space>
        }
      >
        <Form form={modalForm} layout="vertical" style={{ marginTop: 16 }}>
          <Space direction="vertical" size="middle" style={{ width: '100%' }}>

            <Space size="middle" wrap style={{ width: '100%' }}>
              <Form.Item name="customerName" label="客户名称" style={{ marginBottom: 0, width: 320 }}>
                <Input />
              </Form.Item>
              <Form.Item name="responsible" label="客户经理" style={{ marginBottom: 0, width: 320 }}>
                <Input />
              </Form.Item>
            </Space>

            <Space size="middle" wrap style={{ width: '100%' }}>
              <Form.Item name="productMode" label="产品模块" style={{ marginBottom: 0, width: 320 }}>
                <Input />
              </Form.Item>
              <Form.Item name="isSigned" label="是否已签署" style={{ marginBottom: 0, width: 320 }}>
                <Select>
                  <Select.Option value="是">是</Select.Option>
                  <Select.Option value="否">否</Select.Option>
                </Select>
              </Form.Item>
            </Space>

            <Space size="middle" wrap style={{ width: '100%' }}>
              <Form.Item name="focus" label="关注标识" style={{ marginBottom: 0, width: 320 }}>
                <Select allowClear placeholder="自动计算">
                  <Select.Option value="已完成">已完成</Select.Option>
                </Select>
              </Form.Item>
              <Form.Item name="signDate" label="预计签署时间" style={{ marginBottom: 0, width: 320 }}>
                <DatePicker style={{ width: '100%' }} />
              </Form.Item>
            </Space>

            <Space size="middle" wrap style={{ width: '100%' }}>
              <Form.Item name="estimatedAmount" label="预计维护金额" style={{ marginBottom: 0, width: 200 }}>
                <InputNumber style={{ width: '100%' }} formatter={numFmt} onChange={recalcDiff} />
              </Form.Item>
              <Form.Item name="actualAmount" label="实际签署金额" style={{ marginBottom: 0, width: 200 }}>
                <InputNumber style={{ width: '100%' }} formatter={numFmt} onChange={recalcDiff} />
              </Form.Item>
              <Form.Item name="diffAmount" label="差异金额" style={{ marginBottom: 0, width: 200 }}>
                <InputNumber readOnly style={{ width: '100%' }} formatter={numFmt} />
              </Form.Item>
            </Space>

            <Space size="middle" wrap style={{ width: '100%' }}>
              <Form.Item name="maintainStart" label="维护开始时间" style={{ marginBottom: 0, width: 320 }}>
                <DatePicker style={{ width: '100%' }} />
              </Form.Item>
              <Form.Item name="maintainEnd" label="维护结束时间" style={{ marginBottom: 0, width: 320 }}>
                <DatePicker style={{ width: '100%' }} />
              </Form.Item>
            </Space>

            <Space size="middle" wrap style={{ width: '100%' }}>
              <Form.Item name="task90d" label="90D 任务是否完成" style={{ marginBottom: 0, width: 145 }}>
                <Select><Select.Option value="是">是</Select.Option><Select.Option value="否">否</Select.Option></Select>
              </Form.Item>
              <Form.Item name="task60d" label="60D 任务是否完成" style={{ marginBottom: 0, width: 145 }}>
                <Select><Select.Option value="是">是</Select.Option><Select.Option value="否">否</Select.Option></Select>
              </Form.Item>
              <Form.Item name="task30d" label="30D 任务是否完成" style={{ marginBottom: 0, width: 145 }}>
                <Select><Select.Option value="是">是</Select.Option><Select.Option value="否">否</Select.Option></Select>
              </Form.Item>
              <Form.Item name="task0d" label="0D 任务是否完成" style={{ marginBottom: 0, width: 145 }}>
                <Select><Select.Option value="是">是</Select.Option><Select.Option value="否">否</Select.Option></Select>
              </Form.Item>
            </Space>

            <Space size="middle" wrap style={{ width: '100%' }}>
              <Form.Item name="currentStatus" label="目前进度" style={{ marginBottom: 0, width: 320 }}>
                <Select>
                  {statuses.map((s) => <Select.Option key={s} value={s}>{s}</Select.Option>)}
                </Select>
              </Form.Item>
              <Form.Item name="contractNo" label="合同编号" style={{ marginBottom: 0, width: 320 }}>
                <Input />
              </Form.Item>
            </Space>

          </Space>
        </Form>
      </Modal>
      <ImportResultModal open={!!importResult} result={importResult} onClose={() => setImportResult(null)} />
    </div>
  );
}
