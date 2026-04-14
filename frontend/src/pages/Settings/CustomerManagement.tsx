import React, { useState, useEffect, useCallback } from 'react';
import {
  App, Card, Form, Input, Select, Button, Tag, Space, Modal, Upload, DatePicker, InputNumber,
} from 'antd';
import {
  SearchOutlined, ReloadOutlined, PlusOutlined, ExportOutlined, ImportOutlined,
  DownloadOutlined, DeleteOutlined, UploadOutlined,
} from '@ant-design/icons';
import type { ColumnsType } from 'antd/es/table';
import dayjs from 'dayjs';
import {
  listCustomers, addCustomer, updateCustomer, deleteCustomer,
  exportCustomer, importCustomer, importCustomerTemplate,
} from '../../api/customer';
import ImportResultModal, { ImportResult } from '../../components/ImportResultModal';
import { getImportErrorMessage } from '../../utils/importError';
import ColumnFreezeControl, { useColumnFreeze } from '../../components/ColumnFreezeControl';
import FreezableTable from '../../components/FreezableTable';

const { Option } = Select;

export default function CustomerManagement() {
  const { modal, message } = App.useApp();
  const [form] = Form.useForm();
  const [editForm] = Form.useForm();

  const [dataSource, setDataSource] = useState<any[]>([]);
  const [total, setTotal] = useState(0);
  const [loading, setLoading] = useState(false);
  const [pageNum, setPageNum] = useState(1);
  const [pageSize, setPageSize] = useState(20);
  const [selectedRowKeys, setSelectedRowKeys] = useState<React.Key[]>([]);

  const [modalOpen, setModalOpen] = useState(false);
  const [editingRecord, setEditingRecord] = useState<any>(null);
  const [importModalOpen, setImportModalOpen] = useState(false);
  const [importing, setImporting] = useState(false);
  const [importResult, setImportResult] = useState<ImportResult | null>(null);

  const fetchData = useCallback(async () => {
    setLoading(true);
    try {
      const params = { ...form.getFieldsValue(), pageNum, pageSize };
      const res = await listCustomers(params);
      setDataSource(res.rows || []);
      setTotal(res.total || 0);
    } finally {
      setLoading(false);
    }
  }, [pageNum, pageSize, form]);

  useEffect(() => { fetchData(); }, [fetchData]);

  const handleSearch = () => { setPageNum(1); fetchData(); };
  const handleReset = () => { form.resetFields(); setPageNum(1); setTimeout(fetchData, 0); };

  const handleAdd = () => {
    setEditingRecord(null);
    editForm.resetFields();
    setModalOpen(true);
  };

  const handleEdit = (record: any) => {
    setEditingRecord(record);
    editForm.setFieldsValue({
      ...record,
      maintainStart: record.maintainStart ? dayjs(record.maintainStart) : null,
      maintainEnd: record.maintainEnd ? dayjs(record.maintainEnd) : null,
    });
    setModalOpen(true);
  };

  const handleModalOk = async () => {
    const values = await editForm.validateFields();
    const payload = {
      ...values,
      maintainStart: values.maintainStart ? values.maintainStart.format('YYYY-MM-DD') : null,
      maintainEnd: values.maintainEnd ? values.maintainEnd.format('YYYY-MM-DD') : null,
    };
    if (editingRecord) {
      await updateCustomer({ ...payload, id: editingRecord.id });
      message.success('修改成功');
    } else {
      await addCustomer(payload);
      message.success('新增成功');
    }
    setModalOpen(false);
    fetchData();
  };

  const handleDelete = (ids: number[]) => {
    modal.confirm({
      title: '确认删除',
      content: `确认删除选中的 ${ids.length} 条记录？`,
      onOk: () => deleteCustomer(ids).then(() => {
        message.success(`已删除 ${ids.length} 条记录`);
        setSelectedRowKeys([]);
        fetchData();
      }),
    });
  };

  const handleExport = async () => {
    const params = form.getFieldsValue();
    const ids = selectedRowKeys.length ? (selectedRowKeys as number[]) : undefined;
    const res = await exportCustomer(params, ids);
    const url = window.URL.createObjectURL(new Blob([res as any]));
    const a = document.createElement('a');
    a.href = url;
    a.download = '客户管理数据.xlsx';
    a.click();
    window.URL.revokeObjectURL(url);
  };

  const handleDownloadTemplate = async () => {
    const res = await importCustomerTemplate();
    const url = window.URL.createObjectURL(new Blob([res as any]));
    const a = document.createElement('a');
    a.href = url;
    a.download = '客户管理导入模板.xlsx';
    a.click();
    window.URL.revokeObjectURL(url);
  };

  const handleImportUpload = async (file: File) => {
    setImporting(true);
    try {
      const res = await importCustomer(file);
      setImportModalOpen(false);
      setImportResult((res as any).data);
      fetchData();
    } catch (err: any) {
      message.error(getImportErrorMessage(err));
    }
    setImporting(false);
    return false;
  };

  const columns: ColumnsType<any> = [
    { title: '客户经理', dataIndex: 'customerManager', key: 'customerManager', width: 100 },
    { title: '客户名称', dataIndex: 'customerName', key: 'customerName', width: 180 },
    { title: '客户机构类型', dataIndex: 'customerType', key: 'customerType', width: 120 },
    { title: '客户级别', dataIndex: 'customerLevel', key: 'customerLevel', width: 100 },
    { title: '客户地区', dataIndex: 'customerArea', key: 'customerArea', width: 120 },
    { title: '产品模块', dataIndex: 'productModule', key: 'productModule', width: 140 },
    { title: '版本', dataIndex: 'version', key: 'version', width: 100 },
    {
      title: '是否收费模块', dataIndex: 'isPaidModule', key: 'isPaidModule', width: 120,
      render: (val: string) => val ? <Tag color={val === '是' ? 'green' : 'default'}>{val}</Tag> : '-',
    },
    { title: '目前补丁', dataIndex: 'currentPatch', key: 'currentPatch', width: 140 },
    {
      title: '维护开始时间', dataIndex: 'maintainStart', key: 'maintainStart', width: 120,
      render: (val: string) => val ? dayjs(val).format('YYYY-MM-DD') : '-',
    },
    {
      title: '维护结束时间', dataIndex: 'maintainEnd', key: 'maintainEnd', width: 120,
      render: (val: string) => val ? dayjs(val).format('YYYY-MM-DD') : '-',
    },
    {
      title: '维护金额', dataIndex: 'maintainAmount', key: 'maintainAmount', width: 110,
      render: (val: number) => val != null ? `¥${Number(val).toLocaleString()}` : '-',
    },
    { title: '备注', dataIndex: 'remark', key: 'remark', width: 160 },
    {
      title: '操作', key: 'action', width: 140, fixed: 'right',
      render: (_: any, record: any) => (
        <Space>
          <a onClick={() => handleEdit(record)}>修改</a>
          <a style={{ color: '#FF4D4F' }} onClick={() => handleDelete([record.id])}>删除</a>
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
  } = useColumnFreeze<any>('crm_customer_management_freeze_columns', columns);

  return (
    <Card title="客户管理">
      <Form form={form} layout="inline" style={{ marginBottom: 16, flexWrap: 'wrap', gap: '8px 0' }}>
        <Form.Item name="customerName" label="客户名称">
          <Input placeholder="请输入" allowClear style={{ width: 150 }} />
        </Form.Item>
        <Form.Item name="customerManager" label="客户经理">
          <Input placeholder="请输入" allowClear style={{ width: 120 }} />
        </Form.Item>
        <Form.Item name="customerType" label="机构类型">
          <Input placeholder="请输入" allowClear style={{ width: 120 }} />
        </Form.Item>
        <Form.Item name="customerLevel" label="客户级别">
          <Select placeholder="全部" allowClear style={{ width: 100 }}>
            <Option value="VIP">VIP</Option>
            <Option value="重要">重要</Option>
            <Option value="普通">普通</Option>
          </Select>
        </Form.Item>
        <Form.Item name="customerArea" label="客户地区">
          <Input placeholder="请输入" allowClear style={{ width: 120 }} />
        </Form.Item>
        <Form.Item name="productModule" label="产品模块">
          <Input placeholder="请输入" allowClear style={{ width: 120 }} />
        </Form.Item>
        <Form.Item name="isPaidModule" label="是否收费">
          <Select placeholder="全部" allowClear style={{ width: 90 }}>
            <Option value="是">是</Option>
            <Option value="否">否</Option>
          </Select>
        </Form.Item>
        <Form.Item>
          <Space>
            <Button type="primary" icon={<SearchOutlined />} onClick={handleSearch}>查询</Button>
            <Button icon={<ReloadOutlined />} onClick={handleReset}>重置</Button>
          </Space>
        </Form.Item>
      </Form>

      <Space wrap style={{ marginBottom: 12 }}>
        <Button type="primary" icon={<PlusOutlined />} onClick={handleAdd}>新增</Button>
        <Button icon={<ImportOutlined />} onClick={() => setImportModalOpen(true)}>导入</Button>
        <Button icon={<ExportOutlined />} onClick={handleExport}>导出</Button>
        <Button
          danger icon={<DeleteOutlined />}
          disabled={!selectedRowKeys.length}
          onClick={() => handleDelete(selectedRowKeys as number[])}
        >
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

      <FreezableTable<any>
        columns={columns}
        freezeOptions={freezeOptions}
        frozenColumnKeys={frozenColumnKeys}
        dataSource={dataSource}
        rowKey="id"
        loading={loading}
        scrollX={2000}
        topOffset={0}
        rowSelection={{ selectedRowKeys, onChange: setSelectedRowKeys }}
        pagination={{
          current: pageNum,
          pageSize,
          total,
          showSizeChanger: true,
          pageSizeOptions: ['20', '50', '100'],
          showTotal: (t) => `共 ${t} 条`,
          onChange: (p, s) => { setPageNum(p); setPageSize(s); },
        }}
      />

      {/* 新增/修改弹窗 */}
      <Modal
        title={editingRecord ? '修改客户' : '新增客户'}
        open={modalOpen}
        onOk={handleModalOk}
        onCancel={() => setModalOpen(false)}
        destroyOnHidden
        width={640}
      >
        <Form form={editForm} labelCol={{ span: 6 }} wrapperCol={{ span: 16 }} style={{ marginTop: 16 }}>
          <Form.Item label="客户经理" name="customerManager">
            <Input placeholder="请输入客户经理" />
          </Form.Item>
          <Form.Item label="客户名称" name="customerName" rules={[{ required: true, message: '请输入客户名称' }]}>
            <Input placeholder="请输入客户名称" />
          </Form.Item>
          <Form.Item label="客户机构类型" name="customerType">
            <Input placeholder="请输入客户机构类型" />
          </Form.Item>
          <Form.Item label="客户级别" name="customerLevel">
            <Select placeholder="请选择" allowClear>
              <Option value="VIP">VIP</Option>
              <Option value="重要">重要</Option>
              <Option value="普通">普通</Option>
            </Select>
          </Form.Item>
          <Form.Item label="客户地区" name="customerArea">
            <Input placeholder="请输入客户地区" />
          </Form.Item>
          <Form.Item label="产品模块" name="productModule">
            <Input placeholder="请输入产品模块" />
          </Form.Item>
          <Form.Item label="版本" name="version">
            <Input placeholder="请输入版本" />
          </Form.Item>
          <Form.Item label="是否收费模块" name="isPaidModule">
            <Select placeholder="请选择" allowClear>
              <Option value="是">是</Option>
              <Option value="否">否</Option>
            </Select>
          </Form.Item>
          <Form.Item label="目前补丁" name="currentPatch">
            <Input placeholder="请输入目前补丁" />
          </Form.Item>
          <Form.Item label="维护开始时间" name="maintainStart">
            <DatePicker style={{ width: '100%' }} placeholder="请选择" />
          </Form.Item>
          <Form.Item label="维护结束时间" name="maintainEnd">
            <DatePicker style={{ width: '100%' }} placeholder="请选择" />
          </Form.Item>
          <Form.Item label="维护金额" name="maintainAmount">
            <InputNumber min={0} precision={2} style={{ width: '100%' }} placeholder="请输入维护金额" />
          </Form.Item>
          <Form.Item label="备注" name="remark">
            <Input.TextArea rows={2} placeholder="请输入备注" />
          </Form.Item>
        </Form>
      </Modal>

      {/* 导入弹窗 */}
      <Modal
        title="导入客户"
        open={importModalOpen}
        onCancel={() => setImportModalOpen(false)}
        footer={null}
        destroyOnHidden
      >
        <Space direction="vertical" style={{ width: '100%' }}>
          <Button icon={<DownloadOutlined />} onClick={handleDownloadTemplate}>
            下载导入模板
          </Button>
          <Upload
            accept=".xlsx,.xls"
            showUploadList={false}
            beforeUpload={handleImportUpload}
            disabled={importing}
          >
            <Button type="primary" icon={<UploadOutlined />} loading={importing}>
              {importing ? '导入中，请耐心等待...' : '选择文件并导入'}
            </Button>
          </Upload>
        </Space>
      </Modal>
      <ImportResultModal open={!!importResult} result={importResult} onClose={() => setImportResult(null)} />
    </Card>
  );
}
