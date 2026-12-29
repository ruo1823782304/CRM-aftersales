import useRecordSort from '../../hooks/useRecordSort';
import React, { useState, useEffect, useCallback, useRef } from 'react';
import { App, Card, Form, Input, Select, Button, Tag, Space, Modal, Tabs, Descriptions, DatePicker } from '../../components/SemiAntCompat';
import { IconPlus, IconDelete, IconSearch, IconEyeOpened } from '@douyinfe/semi-icons';
import { Button as SemiButton, Input as SemiInput, Select as SemiSelect } from '@douyinfe/semi-ui';
import type { ColumnsType } from '../../components/SemiAntCompat';
import dayjs from 'dayjs';
import { useSearchParams } from 'react-router-dom';
import {
  listPatchTasks, createPatchTask, getPatchTaskDetails,
  getMyPatchTasks, dispatchPatchTaskDetails, deletePatchTaskDetails,
  discardPatchTaskDetails, deletePatchTasks,
  getPatchTaskOptions,
} from '../../api/patchTask';
import { usePermission } from '../../contexts/PermissionContext';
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

const statusColor: Record<string, string> = {
  '已下发': 'processing',
  '未下发': 'warning',
  '废弃': 'default',
};

// OPT-4: 时间格式统一为"X年X月X日"
function fmtDate(v: string) {
  if (!v) return '';
  const d = dayjs(v);
  return `${d.year()}年${d.month() + 1}月${d.date()}日`;
}
function fmtDateTime(v: string) {
  if (!v) return '';
  const d = dayjs(v);
  return d.format('YYYY-MM-DD');
}

type TaskManageFilterState = {
  productModule?: string;
  status?: string;
  patchVersion: string;
};

const initialTaskManageFilters: TaskManageFilterState = {
  productModule: undefined,
  status: undefined,
  patchVersion: '',
};

const buildDashboardTaskParams = (urlParams: URLSearchParams) => {
  const params: Record<string, any> = {};
  ['productModule', 'status', 'patchVersion', 'year'].forEach((key) => {
    const value = urlParams.get(key);
    if (value) params[key] = key === 'year' ? Number(value) : value;
  });
  return params;
};

const buildDashboardTaskFilters = (urlParams: URLSearchParams): TaskManageFilterState => ({
  ...initialTaskManageFilters,
  productModule: urlParams.get('productModule') || undefined,
  status: urlParams.get('status') || undefined,
  patchVersion: urlParams.get('patchVersion') || '',
});

type MyTaskFilterState = {
  status?: string;
  customerName: string;
};

const initialMyTaskFilters: MyTaskFilterState = {
  status: undefined,
  customerName: '',
};

function useStickyFilterHeight(defaultHeight = 72) {
  const searchCardRef = useRef<HTMLDivElement>(null);
  const [searchBarH, setSearchBarH] = useState(defaultHeight);

  useEffect(() => {
    const el = searchCardRef.current;
    if (!el) return;
    const ro = new ResizeObserver(() => setSearchBarH(el.offsetHeight));
    ro.observe(el);
    setSearchBarH(el.offsetHeight);
    return () => ro.disconnect();
  }, []);

  return { searchCardRef, searchBarH };
}

/* ========== 任务管理 Tab ========== */
function TaskManagement() {
  const { modal, message } = App.useApp();
  const { canDelete } = usePermission();
  const [urlParams] = useSearchParams();
  const { searchCardRef, searchBarH } = useStickyFilterHeight();
  const [createForm] = Form.useForm();
  const [dataSource, setDataSource] = useState<any[]>([]);
  const [total, setTotal] = useState(0);
  const [loading, setLoading] = useState(false);
  const [pageNum, setPageNum] = useState(1);
  const [pageSize, setPageSize] = useState(20);
  const sorting = useRecordSort(() => setPageNum(1));
  const [searchParams, setSearchParams] = useState<Record<string, any>>(() => buildDashboardTaskParams(urlParams));
  const [filters, setFilters] = useState<TaskManageFilterState>(() => buildDashboardTaskFilters(urlParams));
  const [selectedRowKeys, setSelectedRowKeys] = useState<React.Key[]>([]);
  const [taskOptions, setTaskOptions] = useState({ productModules: [] as string[], versions: [] as string[], customerTypes: [] as string[] });
  const [createOpen, setCreateOpen] = useState(false);
  const [detailOpen, setDetailOpen] = useState(false);
  const [currentTask, setCurrentTask] = useState<any>(null);
  const [detailData, setDetailData] = useState<any[]>([]);
  const [detailTotal, setDetailTotal] = useState(0);
  const [detailLoading, setDetailLoading] = useState(false);
  const [detailPage, setDetailPage] = useState(1);
  const [detailSize, setDetailSize] = useState(20);
  const [creating, setCreating] = useState(false);
  const [detailSelectedKeys, setDetailSelectedKeys] = useState<React.Key[]>([]);

  useEffect(() => {
    getPatchTaskOptions().then((res: any) => setTaskOptions(res.data || res)).catch(() => {});
  }, []);

  const fetchData = useCallback((params: Record<string, any> = searchParams) => {
    const isCurrent = sorting.beginRequest();
    setLoading(true);
    listPatchTasks({ ...sorting.query, pageNum, pageSize, ...params })
      .then((res) => { if (!isCurrent()) return; setDataSource(res.rows); setTotal(res.total); })
      .catch(() => {})
      .finally(() => { if (isCurrent()) setLoading(false); });
  }, [sorting.query, sorting.beginRequest, pageNum, pageSize, searchParams]);

  useEffect(() => { fetchData(); }, [fetchData]);

  const handleSearch = () => {
    const params: Record<string, any> = {};
    if (filters.productModule) params.productModule = filters.productModule;
    if (filters.status) params.status = filters.status;
    if (filters.patchVersion.trim()) params.patchVersion = filters.patchVersion.trim();
    setPageNum(1);
    setSearchParams(params);
  };

  const handleReset = () => { sorting.reset();
    setFilters(initialTaskManageFilters);
    setPageNum(1);
    setSearchParams({});
  };

  const openCreateModal = () => {
    createForm.resetFields();
    setCreateOpen(true);
  };

  const handleCreate = async () => {
    try {
      const values = await createForm.validateFields();
      setCreating(true);
      const res = await createPatchTask({
        productModule: values.productModule,
        patchVersion: values.patchVersion,
        versions: values.versions,
        suggestUpdateTime: values.suggestUpdateTime
          ? dayjs(values.suggestUpdateTime).format('YYYY-MM-DD')
          : null,
        customerTypes: values.customerTypes,
      });
      message.success(res.msg || '创建成功');
      setCreateOpen(false);
      fetchData();
    } catch (err: any) {
      if (err?.errorFields) return; // form validation error
    } finally {
      setCreating(false);
    }
  };

  const handleDelete = () => {
    if (!selectedRowKeys.length) { message.warning('请先选择要删除的记录'); return; }
    const ids = [...selectedRowKeys] as number[];
    modal.confirm({
      title: '确认删除',
      content: `确认删除选中的 ${ids.length} 条任务？关联的代办明细将一并删除。`,
      okText: '删除', okButtonProps: { danger: true }, cancelText: '取消',
      onOk() {
        return deletePatchTasks(ids).then(() => {
          message.success(`已删除 ${ids.length} 条任务`);
          setSelectedRowKeys([]);
          fetchData();
        });
      },
    });
  };

  const openDetail = (record: any) => {
    setCurrentTask(record);
    setDetailSelectedKeys([]);
    setDetailPage(1);
    setDetailOpen(true);
  };

  // 获取任务明细
  const fetchDetails = useCallback(() => {
    if (!currentTask) return;
    setDetailLoading(true);
    getPatchTaskDetails(currentTask.id, { pageNum: detailPage, pageSize: detailSize })
      .then((res) => { setDetailData(res.rows); setDetailTotal(res.total); })
      .finally(() => setDetailLoading(false));
  }, [currentTask, detailPage, detailSize]);

  useEffect(() => {
    if (detailOpen) fetchDetails();
  }, [detailOpen, fetchDetails]);

  const handleDispatchInDetail = () => {
    if (!detailSelectedKeys.length) { message.warning('请先选择要下发的明细'); return; }
    const ids = detailSelectedKeys as number[];
    modal.confirm({
      title: '确认下发',
      content: `确认下发选中的 ${ids.length} 条明细？下发后数据将流转到补丁信息。`,
      okText: '下发', cancelText: '取消',
      onOk() {
        return dispatchPatchTaskDetails(ids).then((res) => {
          message.success(res.msg || '下发成功');
          setDetailSelectedKeys([]);
          fetchDetails();
          fetchData(); // 刷新任务列表状态
        });
      },
    });
  };

  const columns: ColumnsType<any> = [
    { title: '产品模块', dataIndex: 'productModule', width: 140 },
    { title: '客户机构类型', dataIndex: 'customerTypes', width: 180, render: (v) => (v || []).join('、') || '-' },
    { title: '补丁版本编号', dataIndex: 'patchVersion', width: 150 },
    { title: '版本', dataIndex: 'versions', width: 180, render: (v) => (v || []).join('、') || '-' },
    {
      title: '进度', key: 'progress', width: 120,
      render: (_, r) => `${r.confirmedCount ?? 0} / ${r.totalCount ?? 0}`,
    },
    {
      title: '状态', dataIndex: 'status', width: 100,
      render: (v: string) => <Tag color={statusColor[v] || 'default'}>{v}</Tag>,
    },
    { title: '创建人', dataIndex: 'createBy', width: 100 },
    {
      title: '创建时间', dataIndex: 'createTime', width: 180,
      render: (v: string) => fmtDateTime(v),
    },
    {
      title: '操作', width: 100, fixed: 'right' as const,
      render: (_, r) => (
        <div className="semi-contract-row-actions">
          <SemiButton theme="borderless" size="small" type="primary" icon={<IconEyeOpened />} onClick={() => openDetail(r)}>
            详情
          </SemiButton>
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
  } = useColumnFreeze<any>('crm_patch_task_manage_freeze_columns', columns);

  const detailColumns: ColumnsType<any> = [
    { title: '客服经理', dataIndex: 'serviceManager', width: 100 },
    { title: '客户名称', dataIndex: 'customerName', width: 160 },
    { title: '产品模块', dataIndex: 'productModule', width: 120 },
    { title: '版本', dataIndex: 'version', width: 80 },
    { title: '补丁版本编号', dataIndex: 'patchVersion', width: 140 },
    {
      title: '状态', dataIndex: 'status', width: 90,
      render: (v: string) => <Tag color={statusColor[v] || 'default'}>{v}</Tag>,
    },
    {
      title: '下发时间', dataIndex: 'confirmTime', width: 180,
      render: (v: string) => fmtDateTime(v),
    },
  ];
  const {
    freezeOptions: detailFreezeOptions,
    frozenColumnKeys: detailFrozenColumnKeys,
    draftFrozenColumnKeys: detailDraftFrozenColumnKeys,
    setDraftFrozenColumnKeys: setDetailDraftFrozenColumnKeys,
    confirmFrozenColumns: confirmDetailFrozenColumns,
  } = useColumnFreeze<any>('crm_patch_task_detail_freeze_columns', detailColumns);

  return (
    <>
      <SemiStickyFilter ref={searchCardRef}>
        <SemiFilterGrid>
          <SemiFilterItem label="产品模块" name="productModule" api="/crm/patchTask">
            <SemiSelect
              placeholder="全部"
              showClear
              filter
              value={filters.productModule}
              onChange={(value) => setFilters((prev) => ({ ...prev, productModule: normalizeSemiValue(value) }))}
              optionList={taskOptions.productModules.map((value) => ({ label: value, value }))}
            />
          </SemiFilterItem>
          <SemiFilterItem label="状态" name="status" api="/crm/patchTask">
            <SemiSelect
              placeholder="全部"
              showClear
              value={filters.status}
              onChange={(value) => setFilters((prev) => ({ ...prev, status: normalizeSemiValue(value) }))}
              optionList={['已下发', '未下发'].map((value) => ({ label: value, value }))}
            />
          </SemiFilterItem>
          <SemiFilterItem label="补丁版本编号" name="patchVersion" api="/crm/patchTask">
            <SemiInput
              placeholder="模糊搜索"
              showClear
              value={filters.patchVersion}
              onChange={(value) => setFilters((prev) => ({ ...prev, patchVersion: value }))}
            />
          </SemiFilterItem>
        </SemiFilterGrid>
        <SemiToolbar
          actions={
            <>
              <SemiButton theme="solid" type="primary" icon={<IconSearch />} onClick={handleSearch}>查询</SemiButton>
              <SemiButton theme="light" type="tertiary" onClick={handleReset}>重置</SemiButton>
              <SemiButton theme="light" type="secondary" icon={<IconPlus />} onClick={openCreateModal}>新建补丁推送任务</SemiButton>
              {canDelete && <SemiButton theme="light" type="danger" icon={<IconDelete />} onClick={handleDelete} disabled={!selectedRowKeys.length}>
                删除 {selectedRowKeys.length > 0 && `(${selectedRowKeys.length})`}
              </SemiButton>}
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
          size="small"
          rowKey="id"
          sticky={{ offsetHeader: searchBarH + 6 }}
          columns={columns}
          freezeOptions={freezeOptions}
          frozenColumnKeys={frozenColumnKeys}
          dataSource={dataSource}
          loading={loading}
          rowSelection={{ selectedRowKeys, onChange: setSelectedRowKeys }}
          scrollX={1200}
          topOffset={searchBarH}
          compactBottomArea
          pagination={{
            current: pageNum, pageSize, total,
            showSizeChanger: true, pageSizeOptions: ['20', '50', '100'],
            showTotal: (t) => `共 ${t} 条`,
            onChange: (p, s) => { setPageNum(p); setPageSize(s); },
          }}
        />
      </SemiTableCard>

      {/* 新建任务 Modal */}
      <Modal
        title="新建补丁推送任务"
        open={createOpen}
        onOk={handleCreate}
        onCancel={() => setCreateOpen(false)}
        confirmLoading={creating}
        width={600}
        destroyOnHidden
      >
        <Form form={createForm} layout="vertical">
          <Form.Item name="productModule" label="产品模块" rules={[{ required: true, message: '请选择产品模块' }]}>
            <Select placeholder="请选择" showSearch
              filterOption={(input, opt) => (opt?.children as unknown as string)?.includes(input)}>
              {taskOptions.productModules.map((m) => <Select.Option key={m} value={m}>{m}</Select.Option>)}
            </Select>
          </Form.Item>
          <Form.Item name="patchVersion" label="补丁版本编号" rules={[{ required: true, message: '请输入补丁版本编号' }]}>
            <Input placeholder="例如：P1.0.0" />
          </Form.Item>
          <Button style={{ marginBottom: 12 }} onClick={() => createForm.setFieldsValue({ versions: taskOptions.versions, customerTypes: taskOptions.customerTypes })}>一键全选</Button>
          <Form.Item name="versions" label="版本" rules={[{ required: true, message: '请选择版本' }]}>
            <Select mode="multiple" placeholder="可多选" showSearch>
              {taskOptions.versions.map((value) => <Select.Option key={value} value={value}>{value}</Select.Option>)}
            </Select>
          </Form.Item>
          <Form.Item name="suggestUpdateTime" label="建议更新时间">
            <DatePicker style={{ width: '100%' }} placeholder="选择或输入日期，如 2026-07-01" />
          </Form.Item>
          <Form.Item name="customerTypes" label="客户机构类型" rules={[{ required: true, message: '请选择客户机构类型' }]}>
            <Select mode="multiple" placeholder="可多选" showSearch>
              {taskOptions.customerTypes.map((value) => <Select.Option key={value} value={value}>{value}</Select.Option>)}
            </Select>
          </Form.Item>
        </Form>
      </Modal>

      {/* 任务详情 Modal */}
      <Modal
        title="任务详情"
        open={detailOpen}
        onCancel={() => setDetailOpen(false)}
        width="80%"
        footer={null}
        destroyOnHidden
      >
        {currentTask && (
          <>
            <Descriptions size="small" bordered column={3} style={{ marginBottom: 16 }}>
              <Descriptions.Item label="产品模块">{currentTask.productModule}</Descriptions.Item>
              <Descriptions.Item label="客户机构类型">{(currentTask.customerTypes || []).join('、') || '-'}</Descriptions.Item>
              <Descriptions.Item label="补丁版本编号">{currentTask.patchVersion}</Descriptions.Item>
              <Descriptions.Item label="版本">{(currentTask.versions || []).join('、') || '-'}</Descriptions.Item>
              <Descriptions.Item label="状态">
                <Tag color={statusColor[currentTask.status] || 'default'}>{currentTask.status}</Tag>
              </Descriptions.Item>
              <Descriptions.Item label="进度">
                {currentTask.confirmedCount ?? 0} / {currentTask.totalCount ?? 0}
              </Descriptions.Item>
            </Descriptions>
            <Space wrap style={{ marginBottom: 8 }}>
              <Button
                type="primary"
                onClick={handleDispatchInDetail}
                disabled={!detailSelectedKeys.length}
              >
                下发 {detailSelectedKeys.length > 0 && `(${detailSelectedKeys.length})`}
              </Button>
              <ColumnFreezeControl
                options={detailFreezeOptions}
                value={detailDraftFrozenColumnKeys}
                appliedCount={detailFrozenColumnKeys.length}
                onChange={setDetailDraftFrozenColumnKeys}
                onConfirm={confirmDetailFrozenColumns}
              />
            </Space>
            <FreezableTable<any>
              size="small"
              rowKey="id"
              columns={detailColumns}
              freezeOptions={detailFreezeOptions}
              frozenColumnKeys={detailFrozenColumnKeys}
              dataSource={detailData}
              loading={detailLoading}
              rowSelection={{
                selectedRowKeys: detailSelectedKeys,
                onChange: setDetailSelectedKeys,
                getCheckboxProps: (r) => ({ disabled: r.status !== '未下发' }),
              }}
              pagination={{
                current: detailPage, pageSize: detailSize, total: detailTotal,
                showSizeChanger: true, pageSizeOptions: ['20', '50', '100'],
                showTotal: (t) => `共 ${t} 条`,
                onChange: (p, s) => { setDetailPage(p); setDetailSize(s); },
              }}
              scrollX={1100}
              topOffset={0}
              compactBottomArea
            />
          </>
        )}
      </Modal>
    </>
  );
}

/* ========== 我的代办 Tab ========== */
function MyTasks() {
  const { modal, message } = App.useApp();
  const { searchCardRef, searchBarH } = useStickyFilterHeight();
  const [dataSource, setDataSource] = useState<any[]>([]);
  const [total, setTotal] = useState(0);
  const [loading, setLoading] = useState(false);
  const [pageNum, setPageNum] = useState(1);
  const [pageSize, setPageSize] = useState(20);
  const sorting = useRecordSort(() => setPageNum(1));
  const [searchParams, setSearchParams] = useState<Record<string, any>>({});
  const [filters, setFilters] = useState<MyTaskFilterState>(initialMyTaskFilters);
  const [selectedRowKeys, setSelectedRowKeys] = useState<React.Key[]>([]);
  const [discardOpen, setDiscardOpen] = useState(false);
  const [discardReason, setDiscardReason] = useState('');
  const [discarding, setDiscarding] = useState(false);

  const fetchData = useCallback((params: Record<string, any> = searchParams) => {
    const isCurrent = sorting.beginRequest();
    setLoading(true);
    getMyPatchTasks({ ...sorting.query, pageNum, pageSize, ...params })
      .then((res) => { if (!isCurrent()) return; setDataSource(res.rows); setTotal(res.total); })
      .catch(() => {})
      .finally(() => { if (isCurrent()) setLoading(false); });
  }, [sorting.query, sorting.beginRequest, pageNum, pageSize, searchParams]);

  useEffect(() => { fetchData(); }, [fetchData]);

  const handleSearch = () => {
    const params: Record<string, any> = {};
    if (filters.status) params.status = filters.status;
    if (filters.customerName.trim()) params.customerName = filters.customerName.trim();
    setPageNum(1);
    setSearchParams(params);
  };

  const handleReset = () => { sorting.reset();
    setFilters(initialMyTaskFilters);
    setPageNum(1);
    setSearchParams({});
  };

  const hasNonPendingSelection = () => {
    const selected = new Set(selectedRowKeys);
    return dataSource.some((row) => selected.has(row.id) && row.status !== '未下发');
  };

  const handleDispatch = () => {
    if (!selectedRowKeys.length) { message.warning('请先选择要下发的记录'); return; }
    if (hasNonPendingSelection()) { message.warning('下发只能选择未下发记录'); return; }
    const ids = selectedRowKeys as number[];
    modal.confirm({
      title: '确认下发',
      content: `确认下发选中的 ${ids.length} 条代办？下发后数据将流转到补丁信息。`,
      okText: '下发', cancelText: '取消',
      onOk() {
        return dispatchPatchTaskDetails(ids).then((res) => {
          message.success(res.msg || '下发成功');
          setSelectedRowKeys([]);
          fetchData();
        });
      },
    });
  };

  const handleDelete = () => {
    if (!selectedRowKeys.length) { message.warning('请先选择要删除的记录'); return; }
    const ids = selectedRowKeys as number[];
    modal.confirm({
      title: '确认删除',
      content: `确认删除选中的 ${ids.length} 条代办？`,
      okText: '删除', okButtonProps: { danger: true }, cancelText: '取消',
      onOk() {
        return deletePatchTaskDetails(ids).then((res) => {
          message.success(res.msg || `已删除 ${ids.length} 条记录`);
          setSelectedRowKeys([]);
          fetchData();
        });
      },
    });
  };

  const openDiscard = () => {
    if (!selectedRowKeys.length) { message.warning('请先选择要废弃的记录'); return; }
    if (hasNonPendingSelection()) { message.warning('废弃只能选择未下发记录'); return; }
    setDiscardReason('');
    setDiscardOpen(true);
  };

  const handleDiscard = async () => {
    const reason = discardReason.trim();
    if (!reason) { message.warning('请输入废弃原因'); return; }
    setDiscarding(true);
    try {
      const res = await discardPatchTaskDetails(selectedRowKeys as number[], reason);
      message.success(res.msg || `已废弃 ${selectedRowKeys.length} 条记录`);
      setDiscardOpen(false);
      setSelectedRowKeys([]);
      fetchData();
    } finally {
      setDiscarding(false);
    }
  };

  const columns: ColumnsType<any> = [
    { title: '客服经理', dataIndex: 'serviceManager', width: 100 },
    { title: '客户名称', dataIndex: 'customerName', width: 160 },
    { title: '产品模块', dataIndex: 'productModule', width: 120 },
    { title: '版本', dataIndex: 'version', width: 80 },
    { title: '补丁版本编号', dataIndex: 'patchVersion', width: 140 },
    {
      title: '状态', dataIndex: 'status', width: 90,
      render: (v: string) => <Tag color={statusColor[v] || 'default'}>{v}</Tag>,
    },
    {
      title: '下发时间', dataIndex: 'confirmTime', width: 180,
      render: (v: string) => fmtDateTime(v),
    },
    { title: '废弃原因', dataIndex: 'discardReason', width: 180 },
  ];
  const {
    freezeOptions,
    frozenColumnKeys,
    draftFrozenColumnKeys,
    setDraftFrozenColumnKeys,
    confirmFrozenColumns,
  } = useColumnFreeze<any>('crm_patch_task_mine_freeze_columns', columns);

  return (
    <>
      <SemiStickyFilter ref={searchCardRef}>
        <SemiFilterGrid>
          <SemiFilterItem label="状态" name="status" api="/crm/patchTask/myTasks">
            <SemiSelect
              placeholder="全部"
              showClear
              value={filters.status}
              onChange={(value) => setFilters((prev) => ({ ...prev, status: normalizeSemiValue(value) }))}
              optionList={['已下发', '未下发', '废弃'].map((value) => ({ label: value, value }))}
            />
          </SemiFilterItem>
          <SemiFilterItem label="客户名称" name="customerName" api="/crm/patchTask/myTasks">
            <SemiInput
              placeholder="模糊搜索"
              showClear
              value={filters.customerName}
              onChange={(value) => setFilters((prev) => ({ ...prev, customerName: value }))}
            />
          </SemiFilterItem>
        </SemiFilterGrid>
        <SemiToolbar
          actions={
            <>
              <SemiButton theme="solid" type="primary" icon={<IconSearch />} onClick={handleSearch}>查询</SemiButton>
              <SemiButton theme="light" type="tertiary" onClick={handleReset}>重置</SemiButton>
              <SemiButton theme="light" type="secondary" onClick={handleDispatch} disabled={!selectedRowKeys.length}>
                下发 {selectedRowKeys.length > 0 && `(${selectedRowKeys.length})`}
              </SemiButton>
              <SemiButton theme="light" type="danger" icon={<IconDelete />} onClick={handleDelete} disabled={!selectedRowKeys.length}>
                删除 {selectedRowKeys.length > 0 && `(${selectedRowKeys.length})`}
              </SemiButton>
              <SemiButton theme="light" type="warning" onClick={openDiscard} disabled={!selectedRowKeys.length}>
                废弃 {selectedRowKeys.length > 0 && `(${selectedRowKeys.length})`}
              </SemiButton>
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
          size="small"
          rowKey="id"
          sticky={{ offsetHeader: searchBarH + 6 }}
          columns={columns}
          freezeOptions={freezeOptions}
          frozenColumnKeys={frozenColumnKeys}
          dataSource={dataSource}
          loading={loading}
          rowSelection={{
            selectedRowKeys,
            onChange: setSelectedRowKeys,
          }}
          scrollX={1280}
          topOffset={searchBarH}
          compactBottomArea
          pagination={{
            current: pageNum, pageSize, total,
            showSizeChanger: true, pageSizeOptions: ['20', '50', '100'],
            showTotal: (t) => `共 ${t} 条`,
            onChange: (p, s) => { setPageNum(p); setPageSize(s); },
          }}
        />
      </SemiTableCard>

      <Modal
        title="废弃代办"
        open={discardOpen}
        onOk={handleDiscard}
        onCancel={() => setDiscardOpen(false)}
        confirmLoading={discarding}
        okText="废弃"
        cancelText="取消"
        destroyOnHidden
      >
        <Input.TextArea
          rows={4}
          maxLength={500}
          showCount
          value={discardReason}
          onChange={(e: any) => setDiscardReason(e.target.value)}
          placeholder="请输入废弃原因（必填）"
        />
      </Modal>
    </>
  );
}

/* ========== 主组件 ========== */
export default function PatchTask() {
  const [searchParams] = useSearchParams();
  const defaultActiveKey = searchParams.get('tab') === 'myTasks' ? 'myTasks' : 'manage';

  return (
    <SemiDataPage>
      <Tabs
        defaultActiveKey={defaultActiveKey}
        items={[
          { key: 'manage', label: '任务管理', children: <TaskManagement /> },
          { key: 'myTasks', label: '我的代办', children: <MyTasks /> },
        ]}
      />
    </SemiDataPage>
  );
}
