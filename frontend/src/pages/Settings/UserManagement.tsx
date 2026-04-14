import React, { useState, useEffect, useCallback, useMemo } from 'react';
import {
  App, Card, Form, Input, Select, Button, Table, Tag, Space, Modal, Switch,
  Tree, Upload, Transfer, TreeSelect,
} from 'antd';
import {
  SearchOutlined, ReloadOutlined, PlusOutlined, ExportOutlined, ImportOutlined,
  DownloadOutlined, DeleteOutlined, UploadOutlined, KeyOutlined, DatabaseOutlined,
} from '@ant-design/icons';
import type { ColumnsType } from 'antd/es/table';
import {
  listUsers, getUser, addUser, updateUser, deleteUser,
  exportUser, importUser, importTemplate,
  getDeptTree, getUserAuthMenu, saveUserAuthMenu,
  getUserAuthData, saveUserAuthData,
} from '../../api/user';
import { listAllCustomers } from '../../api/customer';
import { listRoles } from '../../api/role';
import { getImportErrorMessage } from '../../utils/importError';
import { usePermission } from '../../contexts/PermissionContext';

const { Option } = Select;

export default function UserManagement() {
  const { modal, message } = App.useApp();
  const { canSystemSettings } = usePermission();
  const [form] = Form.useForm();
  const [editForm] = Form.useForm();

  const [dataSource, setDataSource] = useState<any[]>([]);
  const [total, setTotal] = useState(0);
  const [loading, setLoading] = useState(false);
  const [pageNum, setPageNum] = useState(1);
  const [pageSize, setPageSize] = useState(20);
  const [selectedRowKeys, setSelectedRowKeys] = useState<React.Key[]>([]);

  // 弹窗状态
  const [modalOpen, setModalOpen] = useState(false);
  const [editingRecord, setEditingRecord] = useState<any>(null);
  const [importModalOpen, setImportModalOpen] = useState(false);

  // 权限分配弹窗
  const [permModalOpen, setPermModalOpen] = useState(false);
  const [permUserId, setPermUserId] = useState<number>(0);
  const [menuTree, setMenuTree] = useState<any[]>([]);
  const [checkedMenuKeys, setCheckedMenuKeys] = useState<number[]>([]);
  const [permLoading, setPermLoading] = useState(false);

  // 数据分配弹窗
  const [dataModalOpen, setDataModalOpen] = useState(false);
  const [dataUserId, setDataUserId] = useState<number>(0);
  const [dataScope, setDataScope] = useState<string>('5');
  const [allCustomers, setAllCustomers] = useState<any[]>([]);
  const [assignedCustomerIds, setAssignedCustomerIds] = useState<string[]>([]);
  const [dataLoading, setDataLoading] = useState(false);

  // 下拉数据
  const [deptTree, setDeptTree] = useState<any[]>([]);
  const [roles, setRoles] = useState<any[]>([]);

  const fetchData = useCallback(async () => {
    setLoading(true);
    try {
      const params = { ...form.getFieldsValue(), pageNum, pageSize };
      const res = await listUsers(params);
      setDataSource(res.rows || []);
      setTotal(res.total || 0);
    } finally {
      setLoading(false);
    }
  }, [pageNum, pageSize, form]);

  useEffect(() => { fetchData(); }, [fetchData]);

  useEffect(() => {
    getDeptTree().then((res: any) => setDeptTree(res.data || []));
    listRoles({ pageNum: 1, pageSize: 100 }).then((res) => setRoles(res.rows || []));
  }, []);

  const handleSearch = () => { setPageNum(1); fetchData(); };
  const handleReset = () => { form.resetFields(); setPageNum(1); setTimeout(fetchData, 0); };

  const guardOp = () => {
    if (!canSystemSettings) { message.warning('无操作权限'); return false; }
    return true;
  };

  const handleAdd = () => {
    if (!guardOp()) return;
    setEditingRecord(null);
    editForm.resetFields();
    editForm.setFieldsValue({ status: '0' });
    setModalOpen(true);
  };

  const handleEdit = async (record: any) => {
    if (!guardOp()) return;
    setEditingRecord(record);
    const res = await getUser(record.userId);
    const user = res.data || record;
    editForm.setFieldsValue({
      ...user,
      deptId: user.deptId,
      roleIds: res.roleIds || [],
    });
    setModalOpen(true);
  };

  const handleModalOk = async () => {
    const values = await editForm.validateFields();
    if (editingRecord) {
      await updateUser({ ...values, userId: editingRecord.userId });
      message.success('修改成功');
    } else {
      await addUser(values);
      message.success('新增成功');
    }
    setModalOpen(false);
    fetchData();
  };

  const handleDelete = (userIds: number[]) => {
    if (!guardOp()) return;
    modal.confirm({
      title: '确认删除',
      content: `确认删除选中的 ${userIds.length} 个用户？`,
      onOk: () => deleteUser(userIds).then(() => {
        message.success(`已删除 ${userIds.length} 个用户`);
        setSelectedRowKeys([]);
        fetchData();
      }),
    });
  };

  const handleExport = async () => {
    if (!guardOp()) return;
    const params = form.getFieldsValue();
    const res = await exportUser(params);
    const url = window.URL.createObjectURL(new Blob([res as any]));
    const a = document.createElement('a');
    a.href = url;
    a.download = '用户数据.xlsx';
    a.click();
    window.URL.revokeObjectURL(url);
  };

  const handleDownloadTemplate = async () => {
    const res = await importTemplate();
    const url = window.URL.createObjectURL(new Blob([res as any]));
    const a = document.createElement('a');
    a.href = url;
    a.download = '用户导入模板.xlsx';
    a.click();
    window.URL.revokeObjectURL(url);
  };

  const handleImportUpload = async (file: File) => {
    try {
      const res = await importUser(file);
      message.success((res as any).msg || '导入成功');
      setImportModalOpen(false);
      fetchData();
    } catch (err: any) {
      message.error(getImportErrorMessage(err));
    }
    return false;
  };

  // ===== 权限分配 =====
  const openPermModal = async (userId: number) => {
    if (!guardOp()) return;
    setPermUserId(userId);
    setPermLoading(true);
    setPermModalOpen(true);
    try {
      const res = await getUserAuthMenu(userId);
      setMenuTree(res.menus || []);
      setCheckedMenuKeys(res.checkedKeys || []);
    } finally {
      setPermLoading(false);
    }
  };

  const handlePermSave = async () => {
    setPermLoading(true);
    try {
      await saveUserAuthMenu(permUserId, checkedMenuKeys);
      message.success('权限分配成功');
      setPermModalOpen(false);
    } finally {
      setPermLoading(false);
    }
  };

  // ===== 数据分配 =====
  const openDataModal = async (userId: number) => {
    if (!guardOp()) return;
    setDataUserId(userId);
    setDataLoading(true);
    setDataModalOpen(true);
    try {
      const [authRes, custRes] = await Promise.all([
        getUserAuthData(userId),
        listAllCustomers(),
      ]);
      setDataScope(authRes.dataScope || '5');
      setAssignedCustomerIds((authRes.customerIds || []).map(String));
      setAllCustomers(custRes.rows || []);
    } finally {
      setDataLoading(false);
    }
  };

  const handleDataSave = async () => {
    setDataLoading(true);
    try {
      await saveUserAuthData(
        dataUserId,
        dataScope,
        assignedCustomerIds.map(Number),
      );
      message.success('数据分配成功');
      setDataModalOpen(false);
    } finally {
      setDataLoading(false);
    }
  };

  // 将部门树扁平化为 id → {label, id, parentId} 的映射
  const flattenDeptTree = useCallback((nodes: any[], parentId?: number): Map<number, any> => {
    const map = new Map<number, any>();
    for (const n of nodes) {
      map.set(n.id, { label: n.label, id: n.id, parentId });
      if (n.children) {
        const childMap = flattenDeptTree(n.children, n.id);
        childMap.forEach((v, k) => map.set(k, v));
      }
    }
    return map;
  }, []);

  const deptMap = useMemo(() => flattenDeptTree(deptTree), [deptTree, flattenDeptTree]);

  const roleColorMap: Record<string, string> = {
    '总监': 'red', '经理': 'blue', '组长': 'green', '下属': 'default', '系统管理员': 'purple',
  };

  const columns: ColumnsType<any> = [
    {
      title: '归属部门', key: 'deptName', width: 120,
      render: (_: any, r: any) => {
        const dept = r.dept;
        if (!dept || !dept.deptId) return '-';
        const info = deptMap.get(dept.deptId);
        if (!info) return dept.deptName || '-';
        // 如果当前部门有父级且父级也有父级（即当前是组别级），归属部门为父级名称
        const parentInfo = info.parentId ? deptMap.get(info.parentId) : null;
        if (parentInfo && parentInfo.parentId != null) {
          // 当前是组别级，显示父部门名称
          return parentInfo.label || '-';
        }
        // 当前就是部门级，直接显示
        return info.label || '-';
      },
    },
    {
      title: '归属组别', key: 'groupName', width: 100,
      render: (_: any, r: any) => {
        const dept = r.dept;
        if (!dept || !dept.deptId) return '-';
        const info = deptMap.get(dept.deptId);
        if (!info) return '-';
        // 如果当前部门有父级且父级也有父级（即当前是组别级），显示当前名称
        const parentInfo = info.parentId ? deptMap.get(info.parentId) : null;
        if (parentInfo && parentInfo.parentId != null) {
          return info.label || '-';
        }
        return '-';
      },
    },
    { title: '登录名', dataIndex: 'userName', key: 'userName', width: 100 },
    { title: '姓名', dataIndex: 'nickName', key: 'nickName', width: 90 },
    {
      title: '角色', key: 'roles', width: 100,
      render: (_: any, r: any) => {
        const roleList = r.roles || [];
        return roleList.map((role: any) => (
          <Tag key={role.roleId} color={roleColorMap[role.roleName] || 'default'}>
            {role.roleName}
          </Tag>
        ));
      },
    },
    {
      title: '是否有效', dataIndex: 'status', key: 'status', width: 90,
      render: (val: string) => (
        <Tag color={val === '0' ? 'green' : 'red'}>{val === '0' ? '有效' : '无效'}</Tag>
      ),
    },
    { title: '手机', dataIndex: 'phonenumber', key: 'phonenumber', width: 120 },
    { title: '邮箱', dataIndex: 'email', key: 'email', width: 160 },
    {
      title: '操作', key: 'action', width: 260, fixed: 'right',
      render: (_: any, record: any) => (
        <Space>
          <a onClick={() => handleEdit(record)}>修改</a>
          <a style={{ color: '#FF4D4F' }} onClick={() => handleDelete([record.userId])}>删除</a>
          <a onClick={() => openPermModal(record.userId)}><KeyOutlined /> 权限</a>
          <a onClick={() => openDataModal(record.userId)}><DatabaseOutlined /> 数据</a>
        </Space>
      ),
    },
  ];

  // 将部门树转换为 TreeSelect 数据
  const convertDeptTree = (nodes: any[]): any[] =>
    nodes.map((n: any) => ({
      title: n.label,
      value: n.id,
      key: n.id,
      children: n.children ? convertDeptTree(n.children) : [],
    }));

  return (
    <Card title="用户管理">
      {/* 搜索栏 */}
      <Form form={form} layout="inline" style={{ marginBottom: 16, flexWrap: 'wrap', gap: '8px 0' }}>
        <Form.Item name="deptId" label="归属部门">
          <TreeSelect
            treeData={convertDeptTree(deptTree)}
            placeholder="请选择"
            allowClear
            style={{ width: 160 }}
            treeDefaultExpandAll
          />
        </Form.Item>
        <Form.Item name="userName" label="登录名">
          <Input placeholder="请输入" allowClear style={{ width: 120 }} />
        </Form.Item>
        <Form.Item name="nickName" label="姓名">
          <Input placeholder="请输入" allowClear style={{ width: 120 }} />
        </Form.Item>
        <Form.Item name="status" label="是否有效">
          <Select placeholder="全部" allowClear style={{ width: 100 }}>
            <Option value="0">有效</Option>
            <Option value="1">无效</Option>
          </Select>
        </Form.Item>
        <Form.Item>
          <Space>
            <Button type="primary" icon={<SearchOutlined />} onClick={handleSearch}>查询</Button>
            <Button icon={<ReloadOutlined />} onClick={handleReset}>重置</Button>
          </Space>
        </Form.Item>
      </Form>

      {/* 操作按钮 */}
      <Space style={{ marginBottom: 12 }}>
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
      </Space>

      {/* 用户表格 */}
      <Table
        columns={columns}
        dataSource={dataSource}
        rowKey="userId"
        loading={loading}
        scroll={{ x: 1300 }}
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
        title={editingRecord ? '修改用户' : '新增用户'}
        open={modalOpen}
        onOk={handleModalOk}
        onCancel={() => setModalOpen(false)}
        destroyOnHidden
        width={550}
      >
        <Form form={editForm} labelCol={{ span: 6 }} wrapperCol={{ span: 16 }} style={{ marginTop: 16 }}>
          <Form.Item label="归属部门" name="deptId" rules={[{ required: true, message: '请选择部门' }]}>
            <TreeSelect
              treeData={convertDeptTree(deptTree)}
              placeholder="请选择部门/组别"
              allowClear
              treeDefaultExpandAll
            />
          </Form.Item>
          <Form.Item label="登录名" name="userName" rules={[{ required: true, message: '请输入登录名' }]}>
            <Input placeholder="请输入登录名" disabled={!!editingRecord} />
          </Form.Item>
          <Form.Item label="姓名" name="nickName" rules={[{ required: true, message: '请输入姓名' }]}>
            <Input placeholder="请输入姓名" />
          </Form.Item>
          <Form.Item
            label="密码" name="password"
            rules={editingRecord ? [] : [{ required: true, message: '请输入密码' }]}
          >
            <Input.Password placeholder={editingRecord ? '留空则不修改密码' : '请输入密码'} />
          </Form.Item>
          <Form.Item label="角色" name="roleIds" rules={[{ required: true, message: '请选择角色' }]}>
            <Select mode="multiple" placeholder="请选择角色">
              {roles.map((r: any) => (
                <Option key={r.roleId} value={r.roleId}>{r.roleName}</Option>
              ))}
            </Select>
          </Form.Item>
          <Form.Item label="手机" name="phonenumber">
            <Input placeholder="请输入手机号" />
          </Form.Item>
          <Form.Item label="邮箱" name="email">
            <Input placeholder="请输入邮箱" />
          </Form.Item>
          <Form.Item label="是否有效" name="status" rules={[{ required: true }]}>
            <Select>
              <Option value="0">有效</Option>
              <Option value="1">无效</Option>
            </Select>
          </Form.Item>
        </Form>
      </Modal>

      {/* 导入弹窗 */}
      <Modal
        title="导入用户"
        open={importModalOpen}
        onCancel={() => setImportModalOpen(false)}
        footer={null}
        destroyOnHidden
      >
        <Space direction="vertical" style={{ width: '100%' }}>
          <Button icon={<DownloadOutlined />} onClick={handleDownloadTemplate}>
            下载导入模板
          </Button>
          <Upload accept=".xlsx,.xls" showUploadList={false} beforeUpload={handleImportUpload}>
            <Button type="primary" icon={<UploadOutlined />}>选择文件并导入</Button>
          </Upload>
        </Space>
      </Modal>

      {/* 权限分配弹窗 */}
      <Modal
        title="功能权限设置"
        open={permModalOpen}
        onOk={handlePermSave}
        onCancel={() => setPermModalOpen(false)}
        confirmLoading={permLoading}
        destroyOnHidden
        width={500}
      >
        <div style={{ maxHeight: 400, overflow: 'auto', border: '1px solid #d9d9d9', borderRadius: 6, padding: 8 }}>
          {menuTree.length > 0 && (
            <Tree
              checkable
              defaultExpandAll
              checkedKeys={checkedMenuKeys}
              onCheck={(checked: any) => {
                setCheckedMenuKeys(checked as number[]);
              }}
              treeData={menuTree}
              fieldNames={{ title: 'label', key: 'id', children: 'children' }}
            />
          )}
        </div>
      </Modal>

      {/* 数据分配弹窗 */}
      <Modal
        title="数据权限设置"
        open={dataModalOpen}
        onOk={handleDataSave}
        onCancel={() => setDataModalOpen(false)}
        confirmLoading={dataLoading}
        destroyOnHidden
        width={700}
      >
        <Form layout="vertical" style={{ marginTop: 8 }}>
          <Form.Item label="数据范围">
            <Select value={dataScope} onChange={setDataScope} style={{ width: 200 }}>
              <Option value="1">全部数据</Option>
              <Option value="3">本部门数据</Option>
              <Option value="4">本部门及下属数据</Option>
              <Option value="5">仅本人数据</Option>
            </Select>
          </Form.Item>
          <Form.Item label="负责客户分配">
            <Transfer
              dataSource={allCustomers.map((c: any) => ({
                key: String(c.id),
                title: c.customerName,
              }))}
              titles={['全部客户', '已分配']}
              targetKeys={assignedCustomerIds}
              onChange={(targetKeys) => setAssignedCustomerIds(targetKeys as string[])}
              render={(item) => item.title || ''}
              showSearch
              filterOption={(input, item) =>
                (item.title || '').toLowerCase().includes(input.toLowerCase())
              }
              listStyle={{ width: 280, height: 300 }}
            />
          </Form.Item>
        </Form>
      </Modal>
    </Card>
  );
}
