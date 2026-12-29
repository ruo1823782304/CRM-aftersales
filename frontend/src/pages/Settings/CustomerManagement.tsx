import ManagerFilter from '../../components/ManagerFilter';
import useRecordSort from '../../hooks/useRecordSort';
import React, { useState, useEffect, useCallback, useRef } from 'react';
import {
  App, Card, Form, Input, Select, Button, Tag, Space, Modal, Upload, DatePicker, InputNumber,
} from '../../components/SemiAntCompat';
import {
  IconSearch, IconRefresh, IconPlus, IconExport, IconImport,
  IconDownload, IconDelete, IconUpload,
} from '@douyinfe/semi-icons';
import { Button as SemiButton, Input as SemiInput, Select as SemiSelect } from '@douyinfe/semi-ui';
import type { ColumnsType } from '../../components/SemiAntCompat';
import dayjs from 'dayjs';
import {
  listCustomers, addCustomer, updateCustomer, deleteCustomer,
  exportCustomer, importCustomer, importCustomerTemplate,
} from '../../api/customer';
import { usePermission } from '../../contexts/PermissionContext';
import { getVisibleManagers, type ManagerOption } from '../../api/scope';
import ImportResultModal, { ImportResult } from '../../components/ImportResultModal';
import { showImportError } from '../../utils/importError';
import ColumnFreezeControl, { useColumnFreeze } from '../../components/ColumnFreezeControl';
import FreezableTable from '../../components/FreezableTable';
import {
  normalizeSemiValue,
  SemiDataPage,
  SemiFilterGrid,
  SemiFilterItem,
  SemiStickyFilter,
  SemiTableCard,
  SemiToolbar,
} from '../../components/SemiDataPage';

const { Option } = Select;

type CustomerFilterState = {
  customerName: string;
  customerManager: string;
  customerType: string;
  customerLevel?: string;
  customerArea: string;
  productModule: string;
  isPaidModule?: string;
};

const initialFilters: CustomerFilterState = {
  customerName: '',
  customerManager: '',
  customerType: '',
  customerLevel: undefined,
  customerArea: '',
  productModule: '',
  isPaidModule: undefined,
};

export default function CustomerManagement() {
  const { modal, message } = App.useApp();
  const { canDelete, namedPersonnelScope, writableUserIds } = usePermission();
  const [visibleManagers, setVisibleManagers] = useState<ManagerOption[]>([]);
  useEffect(() => {
    if (namedPersonnelScope) getVisibleManagers('customer').then((res: any) => setVisibleManagers(res.data || [])).catch(() => {});
  }, [namedPersonnelScope]);
  const canMaintainRow = (record: any) => !namedPersonnelScope || visibleManagers.some(
    manager => manager.nickName === record.customerManager && writableUserIds.includes(manager.userId));
  const [editForm] = Form.useForm();

  const [dataSource, setDataSource] = useState<any[]>([]);
  const [total, setTotal] = useState(0);
  const [loading, setLoading] = useState(false);
  const [pageNum, setPageNum] = useState(1);
  const [pageSize, setPageSize] = useState(20);
  const sorting = useRecordSort(() => setPageNum(1));
  const [selectedRowKeys, setSelectedRowKeys] = useState<React.Key[]>([]);
  const [searchParams, setSearchParams] = useState<Record<string, any>>({});
  const [filters, setFilters] = useState<CustomerFilterState>(initialFilters);
  const searchCardRef = useRef<HTMLDivElement>(null);
  const [searchBarH, setSearchBarH] = useState(72);

  const [modalOpen, setModalOpen] = useState(false);
  const [editingRecord, setEditingRecord] = useState<any>(null);
  const [importModalOpen, setImportModalOpen] = useState(false);
  const [importing, setImporting] = useState(false);
  const [importResult, setImportResult] = useState<ImportResult | null>(null);

  const fetchData = useCallback(async () => {
    const isCurrent = sorting.beginRequest();
    setLoading(true);
    try {
      const params = { ...sorting.query, ...searchParams, pageNum, pageSize };
      const res = await listCustomers(params);
      if (!isCurrent()) return;
      setDataSource(res.rows || []);
      setTotal(res.total || 0);
    } catch { /* Request errors are reported by the shared client. */ } finally {
      if (isCurrent()) setLoading(false);
    }
  }, [sorting.query, sorting.beginRequest, pageNum, pageSize, searchParams]);

  useEffect(() => { fetchData(); }, [fetchData]);

  useEffect(() => {
    const el = searchCardRef.current;
    if (!el) return;
    const ro = new ResizeObserver(() => setSearchBarH(el.offsetHeight));
    ro.observe(el);
    setSearchBarH(el.offsetHeight);
    return () => ro.disconnect();
  }, []);

  const buildSearchParams = (nextFilters: CustomerFilterState) => {
    const params: Record<string, any> = {};
    if (nextFilters.customerName.trim()) params.customerName = nextFilters.customerName.trim();
    params['params[dataScope]'] = nextFilters.customerManager ? `user:${nextFilters.customerManager}` : undefined;
    if (nextFilters.customerType.trim()) params.customerType = nextFilters.customerType.trim();
    if (nextFilters.customerLevel) params.customerLevel = nextFilters.customerLevel;
    if (nextFilters.customerArea.trim()) params.customerArea = nextFilters.customerArea.trim();
    if (nextFilters.productModule.trim()) params.productModule = nextFilters.productModule.trim();
    if (nextFilters.isPaidModule) params.isPaidModule = nextFilters.isPaidModule;
    return params;
  };

  const handleSearch = () => { setPageNum(1); setSearchParams(buildSearchParams(filters)); };
  const handleReset = () => { sorting.reset(); setFilters(initialFilters); setPageNum(1); setSearchParams({}); };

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
    const ids = selectedRowKeys.length ? (selectedRowKeys as number[]) : undefined;
    const res = await exportCustomer(searchParams, ids);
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
      showImportError(err, message.error);
    }
    setImporting(false);
    return false;
  };

  const columns: ColumnsType<any> = [
    { title: '客户经理', dataIndex: 'customerManager', key: 'customerManager', width: 100 },
    { title: '客户名称', dataIndex: 'customerName', key: 'customerName', width: 180 },
    { title: '客户简称', dataIndex: 'customerShortName', key: 'customerShortName', width: 140 },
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
        <div className="semi-contract-row-actions">
          {canMaintainRow(record) && (<SemiButton theme="borderless" size="small" type="primary" onClick={() => handleEdit(record)}>修改</SemiButton>)}
          {canDelete && <SemiButton theme="borderless" size="small" type="danger" onClick={() => handleDelete([record.id])}>删除</SemiButton>}
        </div>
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
    <SemiDataPage>
      <SemiStickyFilter ref={searchCardRef}>
        <SemiFilterGrid>
          <SemiFilterItem label="客户名称" name="customerName">
            <SemiInput placeholder="请输入" showClear value={filters.customerName} onChange={(value) => setFilters((prev) => ({ ...prev, customerName: value }))} />
          </SemiFilterItem>
          <SemiFilterItem label="客户经理">
            <ManagerFilter module="customer" value={filters.customerManager} onChange={(value) => setFilters((prev) => ({ ...prev, customerManager: value }))} />
          </SemiFilterItem>
          <SemiFilterItem label="机构类型" name="customerType">
            <SemiInput placeholder="请输入" showClear value={filters.customerType} onChange={(value) => setFilters((prev) => ({ ...prev, customerType: value }))} />
          </SemiFilterItem>
          <SemiFilterItem label="客户级别" name="customerLevel">
            <SemiSelect
              placeholder="全部"
              showClear
              value={filters.customerLevel}
              onChange={(value) => setFilters((prev) => ({ ...prev, customerLevel: normalizeSemiValue(value) }))}
              optionList={['VIP', '重要', '普通'].map((value) => ({ label: value, value }))}
            />
          </SemiFilterItem>
          <SemiFilterItem label="客户地区" name="customerArea">
            <SemiInput placeholder="请输入" showClear value={filters.customerArea} onChange={(value) => setFilters((prev) => ({ ...prev, customerArea: value }))} />
          </SemiFilterItem>
          <SemiFilterItem label="产品模块" name="productModule">
            <SemiInput placeholder="请输入" showClear value={filters.productModule} onChange={(value) => setFilters((prev) => ({ ...prev, productModule: value }))} />
          </SemiFilterItem>
          <SemiFilterItem label="是否收费" name="isPaidModule">
            <SemiSelect
              placeholder="全部"
              showClear
              value={filters.isPaidModule}
              onChange={(value) => setFilters((prev) => ({ ...prev, isPaidModule: normalizeSemiValue(value) }))}
              optionList={['是', '否'].map((value) => ({ label: value, value }))}
            />
          </SemiFilterItem>
        </SemiFilterGrid>
        <SemiToolbar
          actions={
            <>
              <SemiButton theme="solid" type="primary" icon={<IconSearch />} onClick={handleSearch}>查询</SemiButton>
              <SemiButton theme="light" type="tertiary" icon={<IconRefresh />} onClick={handleReset}>重置</SemiButton>
              <SemiButton theme="light" type="secondary" icon={<IconPlus />} onClick={handleAdd}>新增</SemiButton>
              <SemiButton theme="light" type="secondary" icon={<IconImport />} onClick={() => setImportModalOpen(true)}>导入</SemiButton>
              <SemiButton theme="light" type="secondary" icon={<IconExport />} onClick={handleExport}>导出</SemiButton>
              {canDelete && <SemiButton theme="light" type="danger" icon={<IconDelete />} disabled={!selectedRowKeys.length} onClick={() => handleDelete(selectedRowKeys as number[])}>删除</SemiButton>}
            </>
          }
          freeze={
            <ColumnFreezeControl
              options={freezeOptions}
              value={draftFrozenColumnKeys}
              appliedCount={frozenColumnKeys.length}
              onChange={setDraftFrozenColumnKeys}
              onConfirm={confirmFrozenColumns}
            />
          }
        />
      </SemiStickyFilter>

      <SemiTableCard>
      <FreezableTable<any> recordSort={sorting}
        columns={columns}
        freezeOptions={freezeOptions}
        frozenColumnKeys={frozenColumnKeys}
        dataSource={dataSource}
        rowKey="id"
        loading={loading}
        scrollX={2000}
        topOffset={searchBarH}
        compactBottomArea
        sticky={{ offsetHeader: searchBarH + 6 }}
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
      </SemiTableCard>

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
          <Form.Item label="客户简称" name="customerShortName">
            <Input placeholder="请输入客户简称" maxLength={200} />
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
          <Button icon={<IconDownload />} onClick={handleDownloadTemplate}>
            下载导入模板
          </Button>
          <Upload
            accept=".xlsx,.xls"
            showUploadList={false}
            beforeUpload={handleImportUpload}
            disabled={importing}
          >
            <Button type="primary" icon={<IconUpload />} loading={importing}>
              {importing ? '导入中，请耐心等待...' : '选择文件并导入'}
            </Button>
          </Upload>
        </Space>
      </Modal>
      <ImportResultModal open={!!importResult} result={importResult} onClose={() => setImportResult(null)} />
    </SemiDataPage>
  );
}
