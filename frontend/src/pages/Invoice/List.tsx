import React, { useState, useEffect, useCallback, useRef } from 'react';
import { App, Card, Form, Input, Select, Button, Table, Tag, Space, Modal, DatePicker, Tooltip } from 'antd';
import { SearchOutlined, ExportOutlined, ImportOutlined, DownloadOutlined, DeleteOutlined } from '@ant-design/icons';
import DataScopeSelect from '../../components/DataScopeSelect';
import type { ColumnsType } from 'antd/es/table';
import dayjs from 'dayjs';
import { Resizable } from 'react-resizable';
import 'react-resizable/css/styles.css';
import {
  listInvoices, updateInvoice, exportInvoices,
  downloadInvoiceTemplate, importInvoices, deleteInvoices, refreshInvoiceFocus,
} from '../../api/invoice';
import ImportResultModal, { ImportResult } from '../../components/ImportResultModal';
import { getImportErrorMessage } from '../../utils/importError';
import ColumnFreezeControl, { useColumnFreeze } from '../../components/ColumnFreezeControl';
import FreezableTable from '../../components/FreezableTable';

type InvoiceRecord = any;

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
      <th {...restProps} style={{ ...restProps.style, position: 'relative' }} />
    </Resizable>
  );
};

const defaultWidths: Record<string, number> = {
  paymentType: 100,
  needChange: 120,
  expectedChangeTime: 120,
  changeReason: 180,
  changeCount: 110,
  cumulativeChangeTime: 120,
  focus: 100,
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
const focusOptions = ['已超期', '2周', '4周', '6周', '6周以上'];

const focusColor: Record<string, string> = {
  '已超期': 'red', '2周': 'volcano', '4周': 'orange', '6周': 'gold', '6周以上': 'green',
};

const changeColor: Record<string, string> = { '是': 'green', '否': 'red' };

export default function InvoiceList() {
  const { modal, message } = App.useApp();
  const [form] = Form.useForm();
  const [modalForm] = Form.useForm();
  const [dataSource, setDataSource] = useState<InvoiceRecord[]>([]);
  const [total, setTotal] = useState(0);
  const [loading, setLoading] = useState(false);
  const [pageNum, setPageNum] = useState(1);
  const [pageSize, setPageSize] = useState(20);
  const [modalOpen, setModalOpen] = useState(false);
  const [currentRecord, setCurrentRecord] = useState<InvoiceRecord | null>(null);
  const [searchParams, setSearchParams] = useState<Record<string, any>>({});
  const [selectedRowKeys, setSelectedRowKeys] = useState<React.Key[]>([]);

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

  // 页面首次加载时静默刷新关注标识，完成后再拉数据
  const focusRefreshed = useRef(false);
  const [focusReady, setFocusReady] = useState(false);
  useEffect(() => {
    if (!focusRefreshed.current) {
      focusRefreshed.current = true;
      refreshInvoiceFocus().catch(() => {}).finally(() => setFocusReady(true));
    }
  }, []);

  const fetchData = useCallback((params: Record<string, any> = searchParams) => {
    setLoading(true);
    listInvoices({ pageNum, pageSize, ...params })
      .then((res) => { setDataSource(res.rows); setTotal(res.total); })
      .finally(() => setLoading(false));
  }, [pageNum, pageSize, searchParams]);

  useEffect(() => { if (focusReady) fetchData(); }, [focusReady, fetchData]);

  const handleSearch = () => {
    const v = form.getFieldsValue();
    const params: Record<string, any> = {};
    if (v.customerName) params.customerName = v.customerName;
    if (v.paymentType) params.paymentType = v.paymentType;
    if (v.needChange) params.needChange = v.needChange;
    if (v.focus) params.focus = v.focus;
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
      message.error(getImportErrorMessage(err));
    }
  };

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
  const openModal = (record: InvoiceRecord) => {
    setCurrentRecord(record);
    modalForm.setFieldsValue({
      ...record,
      expectedChangeTime: record.expectedChangeTime ? dayjs(record.expectedChangeTime) : null,
      invoiceDueDate: record.invoiceDueDate ? dayjs(record.invoiceDueDate) : null,
      firstInvoiceTime: record.firstInvoiceTime ? dayjs(record.firstInvoiceTime) : null,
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
      ...currentRecord,
      ...values,
      expectedChangeTime: values.expectedChangeTime ? dayjs(values.expectedChangeTime).format('YYYY-MM-DD') : null,
      invoiceDueDate: values.invoiceDueDate ? dayjs(values.invoiceDueDate).format('YYYY-MM-DD') : null,
      firstInvoiceTime: values.firstInvoiceTime ? dayjs(values.firstInvoiceTime).format('YYYY-MM-DD') : null,
    };
    updateInvoice(data).then(() => { message.success('保存成功'); closeModal(); fetchData(); });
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
    { title: '本次变更次数', dataIndex: 'changeCount', width: colWidths.changeCount, align: 'center' },
    { title: '累积变更时间', dataIndex: 'cumulativeChangeTime', width: colWidths.cumulativeChangeTime },
    {
      title: '关注标识', dataIndex: 'focus', width: colWidths.focus,
      render: (v: string) => v ? <Tag color={focusColor[v] || 'default'}>{v}</Tag> : '-',
    },
    { title: '应开票时间', dataIndex: 'invoiceDueDate', width: colWidths.invoiceDueDate },
    { title: '客户名称', dataIndex: 'customerName', width: colWidths.customerName, ellipsis: true },
    { title: '合同编号', dataIndex: 'contractNo', width: colWidths.contractNo, ellipsis: true },
    { title: '合同名称', dataIndex: 'contractName', width: colWidths.contractName, ellipsis: true },
    { title: '第一次开票时间', dataIndex: 'firstInvoiceTime', width: colWidths.firstInvoiceTime },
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
        <Button type="link" size="small" onClick={() => openModal(record)}>编辑</Button>
      ),
    },
  ];

  const columns = baseCols.map((col: any) => {
    const key = col.dataIndex as string;
    if (!key || !colWidths[key]) return col;
    return { ...col, onHeaderCell: () => ({ width: colWidths[key], onResize: handleResize(key) }) };
  });
  const {
    freezeOptions,
    frozenColumnKeys,
    draftFrozenColumnKeys,
    setDraftFrozenColumnKeys,
    confirmFrozenColumns,
  } = useColumnFreeze<InvoiceRecord>('crm_invoice_freeze_columns', columns);

  const totalWidth = Object.values(colWidths).reduce((a, b) => a + b, 0) + 80;

  return (
    <div style={{ width: '100%' }}>
      <input ref={fileInputRef} type="file" accept=".xlsx,.xls" style={{ display: 'none' }} onChange={handleFileChange} />

      <div ref={searchCardRef} style={{ position: 'sticky', top: 0, zIndex: 20, background: '#f5f7fa' }}>
        <Card style={{ borderBottomLeftRadius: 0, borderBottomRightRadius: 0 }}>
          <Form form={form} layout="inline" style={{ flexWrap: 'wrap', gap: 8 }}>
            <Form.Item name="customerName" label="客户名称">
              <Input placeholder="请输入客户名称" allowClear style={{ width: 180 }} />
            </Form.Item>
            <Form.Item name="paymentType" label="款项类型">
              <Select placeholder="全部" allowClear style={{ width: 140 }}>
                {paymentTypes.map(p => <Select.Option key={p} value={p}>{p}</Select.Option>)}
              </Select>
            </Form.Item>
            <Form.Item name="dataScope" label="数据范围">
              <DataScopeSelect />
            </Form.Item>
            <Form.Item name="needChange" label="是否需要变更">
              <Select placeholder="全部" allowClear style={{ width: 120 }}>
                <Select.Option value="是">是</Select.Option>
                <Select.Option value="否">否</Select.Option>
              </Select>
            </Form.Item>
            <Form.Item name="focus" label="关注标识">
              <Select placeholder="全部" allowClear style={{ width: 120 }}>
                {focusOptions.map(f => <Select.Option key={f} value={f}>{f}</Select.Option>)}
              </Select>
            </Form.Item>
            <Form.Item>
              <Space wrap>
                <Button type="primary" icon={<SearchOutlined />} onClick={handleSearch}>查询</Button>
                <Button icon={<ExportOutlined />} onClick={handleExport}>导出</Button>
                <Button icon={<DownloadOutlined />} onClick={handleTemplateExport}>模板下载</Button>
                <Button icon={<ImportOutlined />} onClick={handleImport}>导入</Button>
                <Button danger icon={<DeleteOutlined />} onClick={handleDelete} disabled={!selectedRowKeys.length}>
                  删除
                </Button>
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

      <Card style={{ borderTop: 'none', borderTopLeftRadius: 0, borderTopRightRadius: 0 }}>
        <FreezableTable<InvoiceRecord>
          size="small"
          sticky={{ offsetHeader: searchBarH + 6 }}
          components={{ header: { cell: ResizableTitle } }}
          columns={columns}
          freezeOptions={freezeOptions}
          frozenColumnKeys={frozenColumnKeys}
          dataSource={dataSource}
          rowKey="id"
          loading={loading}
          scrollX={totalWidth}
          topOffset={searchBarH}
          rowSelection={{ selectedRowKeys, onChange: setSelectedRowKeys }}
          pagination={{
            current: pageNum, pageSize, total, showSizeChanger: true,
            pageSizeOptions: ['20', '50', '100'],
            showTotal: (t) => `共 ${t} 条`,
            onChange: (page, size) => { setPageNum(page); setPageSize(size); },
          }}
        />
      </Card>

      {/* 编辑弹窗 */}
      <Modal
        title="编辑开票信息"
        open={modalOpen}
        onOk={handleSave}
        onCancel={closeModal}
        width={720}
        destroyOnClose
        okText="保存"
      >
        <Form form={modalForm} layout="vertical" style={{ marginTop: 16 }}>
          <Space direction="vertical" size="middle" style={{ width: '100%' }}>
            <Space size="middle" wrap style={{ width: '100%' }}>
              <Form.Item name="customerName" label="客户名称" style={{ marginBottom: 0, width: 310 }}>
                <Input />
              </Form.Item>
              <Form.Item name="paymentType" label="款项类型" style={{ marginBottom: 0, width: 310 }}>
                <Select>
                  {paymentTypes.map(p => <Select.Option key={p} value={p}>{p}</Select.Option>)}
                </Select>
              </Form.Item>
            </Space>
            <Space size="middle" wrap style={{ width: '100%' }}>
              <Form.Item name="contractNo" label="合同编号" style={{ marginBottom: 0, width: 310 }}>
                <Input />
              </Form.Item>
              <Form.Item name="contractName" label="合同名称" style={{ marginBottom: 0, width: 310 }}>
                <Input />
              </Form.Item>
            </Space>
            <Space size="middle" wrap style={{ width: '100%' }}>
              <Form.Item name="contractAmount" label="合同金额" style={{ marginBottom: 0, width: 310 }}>
                <Input type="number" />
              </Form.Item>
              <Form.Item name="amount" label="应付金额" style={{ marginBottom: 0, width: 310 }}>
                <Input type="number" />
              </Form.Item>
            </Space>
            <Space size="middle" wrap style={{ width: '100%' }}>
              <Form.Item name="paymentRound" label="回款笔次" style={{ marginBottom: 0, width: 310 }}>
                <Input />
              </Form.Item>
              <Form.Item name="paymentCondition" label="支付条件" style={{ marginBottom: 0, width: 310 }}>
                <Input />
              </Form.Item>
            </Space>
            <Space size="middle" wrap style={{ width: '100%' }}>
              <Form.Item name="responsible" label="开票责任人" style={{ marginBottom: 0, width: 310 }}>
                <Input />
              </Form.Item>
              <Form.Item name="invoiceDueDate" label="应开票时间" style={{ marginBottom: 0, width: 310 }}>
                <DatePicker style={{ width: '100%' }} />
              </Form.Item>
            </Space>
            <Space size="middle" wrap style={{ width: '100%' }}>
              <Form.Item name="firstInvoiceTime" label="第一次开票时间" style={{ marginBottom: 0, width: 310 }}>
                <DatePicker style={{ width: '100%' }} />
              </Form.Item>
              <Form.Item name="needChange" label="是否需要变更" style={{ marginBottom: 0, width: 310 }}>
                <Select>
                  <Select.Option value="是">是</Select.Option>
                  <Select.Option value="否">否</Select.Option>
                </Select>
              </Form.Item>
              <Form.Item name="expectedChangeTime" label="预计变更时间" style={{ marginBottom: 0, width: 310 }}>
                <DatePicker style={{ width: '100%' }} />
              </Form.Item>
            </Space>
            <Space size="middle" wrap style={{ width: '100%' }}>
              <Form.Item name="changeCount" label="本次变更次数" style={{ marginBottom: 0, width: 310 }}>
                <Input type="number" />
              </Form.Item>
              <Form.Item name="cumulativeChangeTime" label="累积变更时间" style={{ marginBottom: 0, width: 310 }}>
                <Input />
              </Form.Item>
            </Space>
            <Form.Item name="changeReason" label="变更原因" style={{ marginBottom: 0 }}>
              <Input.TextArea rows={3} maxLength={2000} placeholder="请输入变更原因（最多2000字）" />
            </Form.Item>
          </Space>
        </Form>
      </Modal>
      <ImportResultModal open={!!importResult} result={importResult} onClose={() => setImportResult(null)} />
    </div>
  );
}
