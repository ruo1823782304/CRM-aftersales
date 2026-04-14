import React, { useState, useEffect, useCallback, useRef } from 'react';
import { App, Card, Form, Input, Select, Button, Space, Modal, DatePicker } from 'antd';
import { SearchOutlined, ExportOutlined, ImportOutlined, DownloadOutlined, DeleteOutlined, PlusOutlined } from '@ant-design/icons';
import { Resizable } from 'react-resizable';
import type { ColumnsType } from 'antd/es/table';
import dayjs from 'dayjs';
import {
  listServiceDone, addServiceDone, deleteServiceDone,
  exportServiceDone, downloadDoneTemplate, importServiceDone,
} from '../../api/customerServiceDone';
import ImportResultModal, { ImportResult } from '../../components/ImportResultModal';
import { getImportErrorMessage } from '../../utils/importError';
import ColumnFreezeControl, { useColumnFreeze } from '../../components/ColumnFreezeControl';
import FreezableTable from '../../components/FreezableTable';
import 'react-resizable/css/styles.css';

type DoneRecord = any;

const SERVICE_TYPES = ['回访', '巡检', '问题追踪记录表', '服务报告'];
const METHODS = ['现场', '远程'];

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
  responsible: 100, customerName: 180, serviceType: 130,
  completionMethod: 100, completionTime: 120, contact: 140,
};

export default function ServiceDone() {
  const { modal, message } = App.useApp();
  const [form] = Form.useForm();
  const [modalForm] = Form.useForm();
  const [dataSource, setDataSource] = useState<DoneRecord[]>([]);
  const [total, setTotal] = useState(0);
  const [loading, setLoading] = useState(false);
  const [pageNum, setPageNum] = useState(1);
  const [pageSize, setPageSize] = useState(20);
  const [modalOpen, setModalOpen] = useState(false);
  const [searchParams, setSearchParams] = useState<Record<string, any>>({});
  const [selectedRowKeys, setSelectedRowKeys] = useState<React.Key[]>([]);

  const [colWidths, setColWidths] = useState<Record<string, number>>(() => {
    try {
      const saved = localStorage.getItem('crm_service_done_col_widths');
      return saved ? { ...defaultWidths, ...JSON.parse(saved) } : defaultWidths;
    } catch { return defaultWidths; }
  });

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
      setColWidths(prev => {
        const next = { ...prev, [key]: Math.max(size.width, 60) };
        localStorage.setItem('crm_service_done_col_widths', JSON.stringify(next));
        return next;
      });
    }, []
  );

  const fetchData = useCallback((params: Record<string, any> = searchParams) => {
    setLoading(true);
    listServiceDone({ pageNum, pageSize, ...params })
      .then(res => { setDataSource(res.rows); setTotal(res.total); })
      .finally(() => setLoading(false));
  }, [pageNum, pageSize, searchParams]);

  useEffect(() => { fetchData(); }, [fetchData]);

  const handleSearch = () => {
    const v = form.getFieldsValue();
    const params: Record<string, any> = {};
    if (v.customerName) params.customerName = v.customerName;
    if (v.responsible) params.responsible = v.responsible;
    if (v.serviceType) params.serviceType = v.serviceType;
    if (v.dateRange && v.dateRange[0]) params.beginCompletionTime = dayjs(v.dateRange[0]).format('YYYY-MM-DD');
    if (v.dateRange && v.dateRange[1]) params.endCompletionTime = dayjs(v.dateRange[1]).format('YYYY-MM-DD');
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
    const blob = await exportServiceDone(searchParams, ids);
    triggerDownload(blob as unknown as Blob, ids ? `客户服务已完成_选中${ids.length}条.xlsx` : '客户服务已完成数据.xlsx');
  };

  const handleTemplateExport = async () => {
    const blob = await downloadDoneTemplate();
    triggerDownload(blob as unknown as Blob, '客户服务已完成导入模板.xlsx');
  };

  const handleImport = () => fileInputRef.current?.click();

  const handleFileChange = async (e: React.ChangeEvent<HTMLInputElement>) => {
    const file = e.target.files?.[0];
    if (!file) return;
    const fd = new FormData();
    fd.append('file', file);
    e.target.value = '';
    try {
      const res = await importServiceDone(fd);
      setImportResult(res.data);
      fetchData();
    } catch (err: any) {
      message.error(getImportErrorMessage(err, '导入失败'));
    }
  };

  const openAddModal = () => {
    modalForm.resetFields();
    setModalOpen(true);
  };

  const closeModal = () => { setModalOpen(false); modalForm.resetFields(); };

  const handleSave = async () => {
    const values = modalForm.getFieldsValue();
    await addServiceDone({
      ...values,
      completionTime: values.completionTime ? dayjs(values.completionTime).format('YYYY-MM-DD') : null,
    });
    message.success('新增成功');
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
        return deleteServiceDone(ids).then(() => {
          message.success(`已删除 ${ids.length} 条记录`);
          setSelectedRowKeys([]);
          fetchData();
        });
      },
    });
  };

  const col = (key: string, title: string, extra: object = {}) => ({
    title, dataIndex: key, width: colWidths[key],
    onHeaderCell: (column: any) => ({ width: column.width, onResize: handleResize(key) }),
    ...extra,
  });

  const columns: ColumnsType<DoneRecord> = [
    col('responsible', '客户经理'),
    col('customerName', '客户名称'),
    col('serviceType', '服务类型'),
    col('completionMethod', '完成方式'),
    col('completionTime', '完成时间'),
    col('contact', '客户对接人'),
  ];

  const totalWidth = Object.values(colWidths).reduce((a, b) => a + b, 0);
  const {
    freezeOptions,
    frozenColumnKeys,
    draftFrozenColumnKeys,
    setDraftFrozenColumnKeys,
    confirmFrozenColumns,
  } = useColumnFreeze<DoneRecord>('crm_customer_care_done_freeze_columns', columns);

  return (
    <Space direction="vertical" size="middle" style={{ width: '100%' }}>
      <input ref={fileInputRef} type="file" accept=".xlsx,.xls" style={{ display: 'none' }} onChange={handleFileChange} />

      <div ref={searchCardRef} style={{ position: 'sticky', top: 0, zIndex: 20 }}>
        <Card>
          <Form form={form} layout="inline" style={{ flexWrap: 'wrap', gap: 8 }}>
            <Form.Item name="customerName" label="客户名称">
              <Input placeholder="请输入客户名称" allowClear style={{ width: 180 }} />
            </Form.Item>
            <Form.Item name="responsible" label="客户经理">
              <Input placeholder="请输入客户经理" allowClear style={{ width: 140 }} />
            </Form.Item>
            <Form.Item name="serviceType" label="服务类型">
              <Select placeholder="全部" allowClear style={{ width: 150 }}>
                {SERVICE_TYPES.map(t => <Select.Option key={t} value={t}>{t}</Select.Option>)}
              </Select>
            </Form.Item>
            <Form.Item name="dateRange" label="完成时间">
              <DatePicker.RangePicker style={{ width: 240 }} />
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
        <FreezableTable<DoneRecord>
          sticky={{ offsetHeader: searchBarH + 8 }}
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
        title="新增客户服务已完成"
        open={modalOpen}
        onCancel={closeModal}
        width={600}
        destroyOnHidden
        footer={<Space><Button type="primary" onClick={handleSave}>保存</Button><Button onClick={closeModal}>取消</Button></Space>}
      >
        <Form form={modalForm} layout="vertical" style={{ marginTop: 16 }}>
          <Space direction="vertical" size="middle" style={{ width: '100%' }}>
            <Space size="middle" wrap style={{ width: '100%' }}>
              <Form.Item name="customerName" label="客户名称" style={{ marginBottom: 0, width: 250 }}>
                <Input />
              </Form.Item>
              <Form.Item name="responsible" label="客户经理" style={{ marginBottom: 0, width: 200 }}>
                <Input />
              </Form.Item>
            </Space>
            <Space size="middle" wrap style={{ width: '100%' }}>
              <Form.Item name="serviceType" label="服务类型" style={{ marginBottom: 0, width: 180 }}>
                <Select placeholder="请选择">
                  {SERVICE_TYPES.map(t => <Select.Option key={t} value={t}>{t}</Select.Option>)}
                </Select>
              </Form.Item>
              <Form.Item name="completionMethod" label="完成方式" style={{ marginBottom: 0, width: 140 }}>
                <Select placeholder="请选择">
                  {METHODS.map(m => <Select.Option key={m} value={m}>{m}</Select.Option>)}
                </Select>
              </Form.Item>
            </Space>
            <Space size="middle" wrap style={{ width: '100%' }}>
              <Form.Item name="completionTime" label="完成时间" style={{ marginBottom: 0, width: 200 }}>
                <DatePicker style={{ width: '100%' }} />
              </Form.Item>
              <Form.Item name="contact" label="客户对接人" style={{ marginBottom: 0, width: 200 }}>
                <Input />
              </Form.Item>
            </Space>
          </Space>
        </Form>
      </Modal>
      <ImportResultModal open={!!importResult} result={importResult} onClose={() => setImportResult(null)} />
    </Space>
  );
}
