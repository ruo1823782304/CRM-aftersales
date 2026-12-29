import useRecordSort from '../../hooks/useRecordSort';
import React, { useState, useEffect, useCallback } from 'react';
import { App, Card, Form, Input, Select, Button, Table, Tag, Space, Modal, InputNumber } from 'antd';
import { SearchOutlined, ReloadOutlined } from '@ant-design/icons';
import type { ColumnsType } from 'antd/es/table';
import { listRoles, updateRole } from '../../api/role';
import { usePermission } from '../../contexts/PermissionContext';

const { Option } = Select;

const dataScopeMap: Record<string, string> = {
  '1': '全部数据', '2': '自定义', '3': '本部门', '4': '本部门及下属', '5': '仅本人',
};

export default function RoleManagement() {
  const { modal, message } = App.useApp();
  const { canSystemSettings } = usePermission();
  const [form] = Form.useForm();
  const [editForm] = Form.useForm();

  const [dataSource, setDataSource] = useState<any[]>([]);
  const [total, setTotal] = useState(0);
  const [loading, setLoading] = useState(false);
  const [pageNum, setPageNum] = useState(1);
  const [pageSize, setPageSize] = useState(20);
  const sorting = useRecordSort(() => setPageNum(1));
  const [modalOpen, setModalOpen] = useState(false);
  const [editingRecord, setEditingRecord] = useState<any>(null);

  const fetchData = useCallback(async () => {
    const isCurrent = sorting.beginRequest();
    setLoading(true);
    try {
      const params = { ...sorting.query, ...form.getFieldsValue(), pageNum, pageSize };
      const res = await listRoles(params);
      if (!isCurrent()) return;
      setDataSource(res.rows || []);
      setTotal(res.total || 0);
    } catch { /* Request errors are reported by the shared client. */ } finally {
      if (isCurrent()) setLoading(false);
    }
  }, [sorting.query, sorting.beginRequest, pageNum, pageSize, form]);

  useEffect(() => { fetchData(); }, [fetchData]);

  const handleSearch = () => { setPageNum(1); fetchData(); };
  const handleReset = () => { sorting.reset(); form.resetFields(); };

  const handleEdit = (record: any) => {
    if (!canSystemSettings) { message.warning('无操作权限'); return; }
    setEditingRecord(record);
    editForm.setFieldsValue(record);
    setModalOpen(true);
  };

  const handleModalOk = async () => {
    const values = await editForm.validateFields();
    await updateRole({ ...values, roleId: editingRecord.roleId });
    message.success('修改成功');
    setModalOpen(false);
    fetchData();
  };

  const columns: ColumnsType<any> = [
    { title: '角色名称', dataIndex: 'roleName', key: 'roleName', width: 120 },
    { title: '角色标识', dataIndex: 'roleKey', key: 'roleKey', width: 120 },
    { title: '排序', dataIndex: 'roleSort', key: 'roleSort', width: 80 },
    {
      title: '数据范围', dataIndex: 'dataScope', key: 'dataScope', width: 120,
      render: (val: string) => dataScopeMap[val] || val,
    },
    {
      title: '状态', dataIndex: 'status', key: 'status', width: 80,
      render: (val: string) => (
        <Tag color={val === '0' ? 'green' : 'red'}>{val === '0' ? '正常' : '停用'}</Tag>
      ),
    },
    ...(canSystemSettings ? [{
      title: '操作', key: 'action', width: 80,
      render: (_: any, record: any) => (
        <a onClick={() => handleEdit(record)}>修改</a>
      ),
    }] : []),
  ];

  return (
    <Card title="角色管理" className="crm-fixed-card">
      <Form form={form} layout="inline" style={{ marginBottom: 16 }}>
        <Form.Item name="roleName" label="角色名称">
          <Input placeholder="请输入" allowClear style={{ width: 140 }} />
        </Form.Item>
        <Form.Item name="status" label="状态">
          <Select placeholder="全部" allowClear style={{ width: 100 }}>
            <Option value="0">正常</Option>
            <Option value="1">停用</Option>
          </Select>
        </Form.Item>
        <Form.Item>
          <Space>
            <Button type="primary" icon={<SearchOutlined />} onClick={handleSearch}>查询</Button>
            <Button icon={<ReloadOutlined />} onClick={handleReset}>重置</Button>
          </Space>
        </Form.Item>
      </Form>

      <Table
        className="crm-fixed-table"
        scroll={{ y: '100%' }}
        columns={sorting.columns(columns)}
        dataSource={dataSource}
        rowKey="roleId"
        loading={loading}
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

      <Modal
        title="修改角色"
        open={modalOpen}
        onOk={handleModalOk}
        onCancel={() => setModalOpen(false)}
        destroyOnHidden
        width={480}
      >
        <Form form={editForm} labelCol={{ span: 6 }} wrapperCol={{ span: 16 }} style={{ marginTop: 16 }}>
          <Form.Item label="角色名称" name="roleName">
            <Input disabled />
          </Form.Item>
          <Form.Item label="角色标识" name="roleKey">
            <Input disabled />
          </Form.Item>
          <Form.Item label="排序" name="roleSort">
            <InputNumber min={0} style={{ width: '100%' }} />
          </Form.Item>
          <Form.Item label="状态" name="status" rules={[{ required: true }]}>
            <Select>
              <Option value="0">正常</Option>
              <Option value="1">停用</Option>
            </Select>
          </Form.Item>
        </Form>
      </Modal>
    </Card>
  );
}
