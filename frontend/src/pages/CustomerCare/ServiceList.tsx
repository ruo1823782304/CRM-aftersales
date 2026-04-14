import React, { useState, useEffect, useCallback, useRef } from 'react';
import { App, Card, Form, Input, Select, Button, Table, Tag, Space, Modal, InputNumber } from 'antd';
import { SearchOutlined, ExportOutlined, ImportOutlined, DownloadOutlined, DeleteOutlined, PlusOutlined } from '@ant-design/icons';
import { Resizable } from 'react-resizable';
import type { ColumnsType } from 'antd/es/table';
import {
  listCustomerServices, updateCustomerService, addCustomerService,
  exportCustomerServices, downloadServiceTemplate, importCustomerServices, deleteCustomerServices,
} from '../../api/customerService';
import ImportResultModal, { ImportResult } from '../../components/ImportResultModal';
import { getImportErrorMessage } from '../../utils/importError';
import ColumnFreezeControl, { useColumnFreeze } from '../../components/ColumnFreezeControl';
import FreezableTable from '../../components/FreezableTable';
import 'react-resizable/css/styles.css';

type ServiceRecord = any;

const gradeOptions = ['标准级', '重要级', '核心级'];

const ResizableTitle = (props: any) => {
  const { onResize, width, ...restProps } = props;
  if (!width) return <th {...restProps} />;
  return (
    <Resizable width={width} height={0}
      handle={<span className="react-resizable-handle" onClick={e => e.stopPropagation()}
        style={{ position: 'absolute', right: -4, bottom: 0, zIndex: 1, width: 8, height: '100%', cursor: 'col-resize' }} />}
      onResize={onResize} draggableOpts={{ enableUserSelectHack: false }}>
      <th {...restProps} style={{ position: 'relative', ...restProps.style }} />
    </Resizable>
  );
};

const defaultWidths: Record<string, number> = {
  responsible: 100, customerName: 150, customerGrade: 90,
  visitFreq: 90, visitDoneCount: 120,
  inspectionFreq: 90, inspectionDoneCount: 120,
  issueTrackingFreq: 130, issueTrackingDoneCount: 160,
  serviceReportFreq: 110, serviceReportDoneCount: 140,
  remark: 150,
};

export default function ServiceList() {
  const { modal, message } = App.useApp();
  const [form] = Form.useForm();
  const [modalForm] = Form.useForm();
  const [dataSource, setDataSource] = useState<ServiceRecord[]>([]);
  const [total, setTotal] = useState(0);
  const [loading, setLoading] = useState(false);
  const [pageNum, setPageNum] = useState(1);
  const [pageSize, setPageSize] = useState(20);
  const [modalOpen, setModalOpen] = useState(false);
  const [modalMode, setModalMode] = useState<'add' | 'edit'>('edit');
  const [currentRecord, setCurrentRecord] = useState<ServiceRecord | null>(null);
  const [searchParams, setSearchParams] = useState<Record<string, any>>({ serviceYear: new Date().getFullYear() });
  const [selectedRowKeys, setSelectedRowKeys] = useState<React.Key[]>([]);

  const [colWidths, setColWidths] = useState<Record<string, number>>(() => {
    try {
      const saved = localStorage.getItem('crm_customer_service_col_widths');
      return saved ? { ...defaultWidths, ...JSON.parse(saved) } : defaultWidths;
    } catch { return defaultWidths; }
  });

  const searchCardRef = useRef<HTMLDivElement>(null);
  const [searchBarH, setSearchBarH] = useState(72);
  const topScrollRef = useRef<HTMLDivElement>(null);
  const tableWrapRef = useRef<HTMLDivElement>(null);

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
      const tableBody = (tableWrap.querySelector('.ant-table-body') || tableWrap.querySelector('.ant-table-content')) as HTMLElement | null;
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
      setColWidths(prev => {
        const next = { ...prev, [key]: Math.max(size.width, 60) };
        localStorage.setItem('crm_customer_service_col_widths', JSON.stringify(next));
        return next;
      });
    }, []
  );

  const fetchData = useCallback((params: Record<string, any> = searchParams) => {
    setLoading(true);
    listCustomerServices({ pageNum, pageSize, ...params })
      .then(res => { setDataSource(res.rows); setTotal(res.total); })
      .finally(() => setLoading(false));
  }, [pageNum, pageSize, searchParams]);

  useEffect(() => { fetchData(); }, [fetchData]);

  const handleSearch = () => {
    const v = form.getFieldsValue();
    const params: Record<string, any> = {};
    if (v.customerName) params.customerName = v.customerName;
    if (v.responsible) params.responsible = v.responsible;
    if (v.customerGrade) params.customerGrade = v.customerGrade;
    params.serviceYear = v.serviceYear || new Date().getFullYear();
    setPageNum(1);
    setSearchParams(params);
  };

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
    const blob = await exportCustomerServices(searchParams, ids);
    triggerDownload(blob as unknown as Blob, ids ? `客户服务数据_选中${ids.length}条.xlsx` : '客户服务数据.xlsx');
  };

  const handleTemplateExport = async () => {
    const blob = await downloadServiceTemplate();
    triggerDownload(blob as unknown as Blob, '客户服务导入模板.xlsx');
  };

  const handleImport = () => fileInputRef.current?.click();

  const handleFileChange = async (e: React.ChangeEvent<HTMLInputElement>) => {
    const file = e.target.files?.[0];
    if (!file) return;
    const fd = new FormData();
    fd.append('file', file);
    e.target.value = '';
    try {
      const res = await importCustomerServices(fd);
      setImportResult(res.data);
      fetchData();
    } catch (err: any) {
      message.error(getImportErrorMessage(err, '导入失败'));
    }
  };

  const openAddModal = () => {
    setModalMode('add');
    setCurrentRecord(null);
    modalForm.resetFields();
    modalForm.setFieldsValue({ serviceYear: new Date().getFullYear() });
    setModalOpen(true);
  };

  const openEditModal = (record: ServiceRecord) => {
    setModalMode('edit');
    setCurrentRecord(record);
    modalForm.setFieldsValue({ ...record });
    setModalOpen(true);
  };

  const closeModal = () => { setModalOpen(false); setCurrentRecord(null); modalForm.resetFields(); };

  const handleSave = async () => {
    const values = modalForm.getFieldsValue();
    if (modalMode === 'add') {
      await addCustomerService(values);
      message.success('新增成功');
    } else {
      await updateCustomerService({ ...currentRecord, ...values });
      message.success('保存成功');
    }
    closeModal();
    fetchData();
  };

  const handleDelete = () => {
    if (!selectedRowKeys.length) { message.warning('请先选择要删除的记录'); return; }
    const ids = [...selectedRowKeys] as number[];
    modal.confirm({
      title: '确认删除',
      content: `确认删除选中的 ${ids.length} 条记录？此操作不可恢复。`,
      okText: '删除', okButtonProps: { danger: true }, cancelText: '取消',
      onOk() {
        return deleteCustomerServices(ids).then(() => {
          message.success(`已删除 ${ids.length} 条记录`);
          setSelectedRowKeys([]);
          fetchData();
        });
      },
    });
  };

  const freqDoneRender = (freq: number, done: number) => {
    if (freq == null || freq === 0) return <span style={{ color: '#999' }}>-</span>;
    const color = done >= freq ? '#52C41A' : '#FF4D4F';
    return <Tag color={done >= freq ? 'green' : 'red'}>{done ?? 0}</Tag>;
  };

  const col = (key: string, title: string, extra: object = {}) => ({
    title, dataIndex: key, width: colWidths[key],
    onHeaderCell: (column: any) => ({ width: column.width, onResize: handleResize(key) }),
    ...extra,
  });

  const columns: ColumnsType<ServiceRecord> = [
    col('responsible', '客户经理'),
    col('customerName', '客户名称'),
    col('customerGrade', '客户分级'),
    col('visitFreq', '回访频率', { align: 'center' }),
    col('visitDoneCount', '回访已完成次数', { align: 'center', render: (_: any, r: any) => freqDoneRender(r.visitFreq, r.visitDoneCount) }),
    col('inspectionFreq', '巡检频率', { align: 'center' }),
    col('inspectionDoneCount', '巡检已完成次数', { align: 'center', render: (_: any, r: any) => freqDoneRender(r.inspectionFreq, r.inspectionDoneCount) }),
    col('issueTrackingFreq', '问题追踪记录表', { align: 'center' }),
    col('issueTrackingDoneCount', '问题追踪记录表已完成次数', { align: 'center', render: (_: any, r: any) => freqDoneRender(r.issueTrackingFreq, r.issueTrackingDoneCount) }),
    col('serviceReportFreq', '服务报告(年)', { align: 'center' }),
    col('serviceReportDoneCount', '服务报告已完成次数', { align: 'center', render: (_: any, r: any) => freqDoneRender(r.serviceReportFreq, r.serviceReportDoneCount) }),
    col('remark', '备注', { ellipsis: true }),
    {
      title: '操作', width: 80, fixed: 'right',
      render: (_: any, record: ServiceRecord) => (
        <Button type="link" size="small" onClick={() => openEditModal(record)}>修改</Button>
      ),
    },
  ];
  const {
    freezeOptions,
    frozenColumnKeys,
    draftFrozenColumnKeys,
    setDraftFrozenColumnKeys,
    confirmFrozenColumns,
  } = useColumnFreeze<ServiceRecord>('crm_customer_care_service_freeze_columns', columns);

  const totalWidth = Object.values(colWidths).reduce((a, b) => a + b, 0) + 80;

  const currentYear = new Date().getFullYear();
  const yearOptions = Array.from({ length: 5 }, (_, i) => currentYear - 2 + i);

  return (
    <Space direction="vertical" size="middle" style={{ width: '100%' }}>
      <input ref={fileInputRef} type="file" accept=".xlsx,.xls" style={{ display: 'none' }} onChange={handleFileChange} />

      <div ref={searchCardRef} style={{ position: 'sticky', top: 0, zIndex: 20 }}>
        <Card>
          <Form form={form} layout="inline" initialValues={{ serviceYear: currentYear }} style={{ flexWrap: 'wrap', gap: 8 }}>
            <Form.Item name="customerName" label="客户名称">
              <Input placeholder="请输入客户名称" allowClear style={{ width: 180 }} />
            </Form.Item>
            <Form.Item name="responsible" label="客户经理">
              <Input placeholder="请输入客户经理" allowClear style={{ width: 140 }} />
            </Form.Item>
            <Form.Item name="customerGrade" label="客户分级">
              <Select placeholder="全部" allowClear style={{ width: 110 }}>
                {gradeOptions.map(g => <Select.Option key={g} value={g}>{g}</Select.Option>)}
              </Select>
            </Form.Item>
            <Form.Item name="serviceYear" label="服务年度">
              <Select style={{ width: 100 }}>
                {yearOptions.map(y => <Select.Option key={y} value={y}>{y}</Select.Option>)}
              </Select>
            </Form.Item>
            <Form.Item>
              <Space wrap>
                <Button type="primary" icon={<SearchOutlined />} onClick={handleSearch}>查询</Button>
                <Button icon={<PlusOutlined />} onClick={openAddModal}>新增</Button>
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

      <Card>
        <FreezableTable<ServiceRecord>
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
          pagination={{
            current: pageNum, pageSize, total, showSizeChanger: true,
            pageSizeOptions: ['20', '50', '100'],
            showTotal: t => `共 ${t} 条`,
            onChange: (page, size) => { setPageNum(page); setPageSize(size); },
          }}
        />
      </Card>

      <Modal
        title={modalMode === 'add' ? '新增客户服务要求' : '修改客户服务要求'}
        open={modalOpen}
        onCancel={closeModal}
        width={700}
        destroyOnHidden
        footer={<Space><Button type="primary" onClick={handleSave}>保存</Button><Button onClick={closeModal}>取消</Button></Space>}
      >
        <Form form={modalForm} layout="vertical" style={{ marginTop: 16 }}>
          <Space direction="vertical" size="middle" style={{ width: '100%' }}>
            <Space size="middle" wrap style={{ width: '100%' }}>
              <Form.Item name="customerName" label="客户名称" style={{ marginBottom: 0, width: 280 }}>
                <Input />
              </Form.Item>
              <Form.Item name="responsible" label="客户经理" style={{ marginBottom: 0, width: 200 }}>
                <Input />
              </Form.Item>
              <Form.Item name="customerGrade" label="客户分级" style={{ marginBottom: 0, width: 120 }}>
                <Select>
                  {gradeOptions.map(g => <Select.Option key={g} value={g}>{g}</Select.Option>)}
                </Select>
              </Form.Item>
            </Space>
            <Space size="middle" wrap style={{ width: '100%' }}>
              <Form.Item name="visitFreq" label="回访频率" style={{ marginBottom: 0, width: 120 }}>
                <InputNumber min={0} style={{ width: '100%' }} />
              </Form.Item>
              <Form.Item name="inspectionFreq" label="巡检频率" style={{ marginBottom: 0, width: 120 }}>
                <InputNumber min={0} style={{ width: '100%' }} />
              </Form.Item>
              <Form.Item name="issueTrackingFreq" label="问题追踪记录表" style={{ marginBottom: 0, width: 140 }}>
                <InputNumber min={0} style={{ width: '100%' }} />
              </Form.Item>
              <Form.Item name="serviceReportFreq" label="服务报告(年)" style={{ marginBottom: 0, width: 120 }}>
                <InputNumber min={0} style={{ width: '100%' }} />
              </Form.Item>
            </Space>
            <Space size="middle" wrap style={{ width: '100%' }}>
              <Form.Item name="serviceYear" label="服务年度" style={{ marginBottom: 0, width: 120 }}>
                <InputNumber style={{ width: '100%' }} />
              </Form.Item>
              <Form.Item name="remark" label="备注" style={{ marginBottom: 0, width: 440 }}>
                <Input.TextArea rows={2} maxLength={500} />
              </Form.Item>
            </Space>
          </Space>
        </Form>
      </Modal>
      <ImportResultModal open={!!importResult} result={importResult} onClose={() => setImportResult(null)} />
    </Space>
  );
}
