import React, { useState, useEffect, useCallback, useRef } from 'react';
import { App, Card, Form, Input, Select, Button, Tag, Space, Modal, Tabs, TreeSelect, Descriptions, DatePicker } from '../../components/SemiAntCompat';
import { IconPlus, IconDelete, IconSearch, IconEyeOpened } from '@douyinfe/semi-icons';
import { Button as SemiButton, Input as SemiInput, Select as SemiSelect } from '@douyinfe/semi-ui';
import type { ColumnsType } from '../../components/SemiAntCompat';
import dayjs from 'dayjs';
import { useSearchParams } from 'react-router-dom';
import {
  listPatchTasks, createPatchTask, getPatchTaskDetails,
  getMyPatchTasks, confirmPatchTaskDetails, deletePatchTasks,
  getDeptUserTree,
} from '../../api/patchTask';
import { getProductModes } from '../../api/contract';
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

const versions = ['UPRR', 'UPS', 'NUPS', 'SUPS', 'SUPRR', '其他'];

const statusColor: Record<string, string> = {
  '已下发': 'processing',
  '已完成': 'success',
  '待确认': 'warning',
  '已确认': 'success',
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
  return `${d.year()}年${d.month() + 1}月${d.date()}日 ${d.format('HH:mm')}`;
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
  const [searchParams, setSearchParams] = useState<Record<string, any>>(() => buildDashboardTaskParams(urlParams));
  const [filters, setFilters] = useState<TaskManageFilterState>(() => buildDashboardTaskFilters(urlParams));
  const [selectedRowKeys, setSelectedRowKeys] = useState<React.Key[]>([]);
  const [productModes, setProductModes] = useState<string[]>([]);
  const [createOpen, setCreateOpen] = useState(false);
  const [detailOpen, setDetailOpen] = useState(false);
  const [currentTask, setCurrentTask] = useState<any>(null);
  const [detailData, setDetailData] = useState<any[]>([]);
  const [detailTotal, setDetailTotal] = useState(0);
  const [detailLoading, setDetailLoading] = useState(false);
  const [detailPage, setDetailPage] = useState(1);
  const [detailSize, setDetailSize] = useState(20);
  const [treeData, setTreeData] = useState<any[]>([]);
  const [creating, setCreating] = useState(false);
  const [detailSelectedKeys, setDetailSelectedKeys] = useState<React.Key[]>([]);

  useEffect(() => {
    getProductModes().then((res) => setProductModes(res.data || [])).catch(() => {});
  }, []);

  const fetchData = useCallback((params: Record<string, any> = searchParams) => {
    setLoading(true);
    listPatchTasks({ pageNum, pageSize, ...params })
      .then((res) => { setDataSource(res.rows); setTotal(res.total); })
      .finally(() => setLoading(false));
  }, [pageNum, pageSize, searchParams]);

  useEffect(() => { fetchData(); }, [fetchData]);

  const handleSearch = () => {
    const params: Record<string, any> = {};
    if (filters.productModule) params.productModule = filters.productModule;
    if (filters.status) params.status = filters.status;
    if (filters.patchVersion.trim()) params.patchVersion = filters.patchVersion.trim();
    setPageNum(1);
    setSearchParams(params);
  };

  const handleReset = () => {
    setFilters(initialTaskManageFilters);
    setPageNum(1);
    setSearchParams({});
  };

  const openCreateModal = () => {
    createForm.resetFields();
    getDeptUserTree().then((res) => setTreeData(res.data || [])).catch(() => {});
    setCreateOpen(true);
  };

  const handleCreate = async () => {
    try {
      const values = await createForm.validateFields();
      // 从 TreeSelect 的值中提取 userId（过滤掉 dept_ 前缀）
      const targetUserIds = (values.targetUserIds || [])
        .filter((v: any) => typeof v === 'number' || (typeof v === 'string' && !String(v).startsWith('dept_')))
        .map((v: any) => Number(v));
      if (targetUserIds.length === 0) {
        message.warning('请选择至少一个推送对象');
        return;
      }
      setCreating(true);
      const res = await createPatchTask({
        productModule: values.productModule,
        patchVersion: values.patchVersion,
        version: values.version,
        opsPatchVersion: values.opsPatchVersion || '',
        suggestUpdateTime: dayjs(values.suggestUpdateTime).format('YYYY-MM-DD'),
        targetUserIds,
      });
      message.success(res.msg || '下发成功');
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

  const handleConfirmInDetail = () => {
    if (!detailSelectedKeys.length) { message.warning('请先选择要确认的明细'); return; }
    const ids = detailSelectedKeys as number[];
    modal.confirm({
      title: '确认操作',
      content: `确认选中的 ${ids.length} 条明细？确认后数据将流转到补丁信息。`,
      okText: '确认', cancelText: '取消',
      onOk() {
        return confirmPatchTaskDetails(ids).then((res) => {
          message.success(res.msg || '确认成功');
          setDetailSelectedKeys([]);
          fetchDetails();
          fetchData(); // 刷新任务列表状态
        });
      },
    });
  };

  const columns: ColumnsType<any> = [
    { title: '产品模块', dataIndex: 'productModule', width: 140 },
    { title: '补丁版本编号', dataIndex: 'patchVersion', width: 150 },
    { title: '版本', dataIndex: 'version', width: 100 },
    { title: '运维补丁版本号', dataIndex: 'opsPatchVersion', width: 150 },
    {
      title: '进度', width: 120,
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
    { title: '运维补丁版本号', dataIndex: 'opsPatchVersion', width: 140 },
    {
      title: '状态', dataIndex: 'status', width: 90,
      render: (v: string) => <Tag color={statusColor[v] || 'default'}>{v}</Tag>,
    },
    {
      title: '确认时间', dataIndex: 'confirmTime', width: 180,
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

  // 转换后端返回的部门-用户树为 TreeSelect 格式（递归支持多级部门）
  const convertTree = (nodes: any[]): any[] =>
    (nodes || []).map((n) => {
      const isDept = typeof n.value === 'string' && String(n.value).startsWith('dept_');
      return {
        title: n.label,
        value: n.value,
        key: String(n.value),
        selectable: !isDept,
        children: n.children && n.children.length ? convertTree(n.children) : undefined,
      };
    });

  return (
    <>
      <SemiStickyFilter ref={searchCardRef}>
        <SemiFilterGrid>
          <SemiFilterItem label="产品模块">
            <SemiSelect
              placeholder="全部"
              showClear
              filter
              value={filters.productModule}
              onChange={(value) => setFilters((prev) => ({ ...prev, productModule: normalizeSemiValue(value) }))}
              optionList={productModes.map((value) => ({ label: value, value }))}
            />
          </SemiFilterItem>
          <SemiFilterItem label="状态">
            <SemiSelect
              placeholder="全部"
              showClear
              value={filters.status}
              onChange={(value) => setFilters((prev) => ({ ...prev, status: normalizeSemiValue(value) }))}
              optionList={['已下发', '已完成'].map((value) => ({ label: value, value }))}
            />
          </SemiFilterItem>
          <SemiFilterItem label="补丁版本编号">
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
        <FreezableTable<any>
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
              {productModes.map((m) => <Select.Option key={m} value={m}>{m}</Select.Option>)}
            </Select>
          </Form.Item>
          <Form.Item name="patchVersion" label="补丁版本编号" rules={[{ required: true, message: '请输入补丁版本编号' }]}>
            <Input placeholder="例如：P1.0.0" />
          </Form.Item>
          <Form.Item name="version" label="版本" rules={[{ required: true, message: '请选择版本' }]}>
            <Select placeholder="请选择">
              {versions.map((v) => <Select.Option key={v} value={v}>{v}</Select.Option>)}
            </Select>
          </Form.Item>
          <Form.Item name="opsPatchVersion" label="运维补丁版本号">
            <Input placeholder="可选" />
          </Form.Item>
          <Form.Item name="suggestUpdateTime" label="建议更新时间" rules={[{ required: true, message: '请选择建议更新时间' }]}>
            <DatePicker style={{ width: '100%' }} placeholder="选择或输入日期，如 2026-07-01" />
          </Form.Item>
          <Form.Item name="targetUserIds" label="推送对象" rules={[{ required: true, message: '请选择推送对象' }]}>
            <TreeSelect
              treeData={convertTree(treeData)}
              treeCheckable
              showCheckedStrategy={TreeSelect.SHOW_CHILD}
              placeholder="选择部门或人员"
              style={{ width: '100%' }}
              treeDefaultExpandAll
              maxTagCount={10}
              allowClear
            />
          </Form.Item>
        </Form>
      </Modal>

      {/* 任务详情 Modal */}
      <Modal
        title="任务详情"
        open={detailOpen}
        onCancel={() => setDetailOpen(false)}
        width={1000}
        footer={null}
        destroyOnHidden
      >
        {currentTask && (
          <>
            <Descriptions size="small" bordered column={3} style={{ marginBottom: 16 }}>
              <Descriptions.Item label="产品模块">{currentTask.productModule}</Descriptions.Item>
              <Descriptions.Item label="补丁版本编号">{currentTask.patchVersion}</Descriptions.Item>
              <Descriptions.Item label="版本">{currentTask.version}</Descriptions.Item>
              <Descriptions.Item label="运维补丁版本号">{currentTask.opsPatchVersion}</Descriptions.Item>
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
                onClick={handleConfirmInDetail}
                disabled={!detailSelectedKeys.length}
              >
                确认选中 {detailSelectedKeys.length > 0 && `(${detailSelectedKeys.length})`}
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
                getCheckboxProps: (r) => ({ disabled: r.status === '已确认' }),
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
  const [searchParams, setSearchParams] = useState<Record<string, any>>({});
  const [filters, setFilters] = useState<MyTaskFilterState>(initialMyTaskFilters);
  const [selectedRowKeys, setSelectedRowKeys] = useState<React.Key[]>([]);

  const fetchData = useCallback((params: Record<string, any> = searchParams) => {
    setLoading(true);
    getMyPatchTasks({ pageNum, pageSize, ...params })
      .then((res) => { setDataSource(res.rows); setTotal(res.total); })
      .finally(() => setLoading(false));
  }, [pageNum, pageSize, searchParams]);

  useEffect(() => { fetchData(); }, [fetchData]);

  const handleSearch = () => {
    const params: Record<string, any> = {};
    if (filters.status) params.status = filters.status;
    if (filters.customerName.trim()) params.customerName = filters.customerName.trim();
    setPageNum(1);
    setSearchParams(params);
  };

  const handleReset = () => {
    setFilters(initialMyTaskFilters);
    setPageNum(1);
    setSearchParams({});
  };

  const handleConfirm = () => {
    if (!selectedRowKeys.length) { message.warning('请先选择要确认的记录'); return; }
    const ids = selectedRowKeys as number[];
    modal.confirm({
      title: '确认操作',
      content: `确认选中的 ${ids.length} 条代办？确认后数据将流转到补丁信息。`,
      okText: '确认', cancelText: '取消',
      onOk() {
        return confirmPatchTaskDetails(ids).then((res) => {
          message.success(res.msg || '确认成功');
          setSelectedRowKeys([]);
          fetchData();
        });
      },
    });
  };

  const columns: ColumnsType<any> = [
    { title: '客服经理', dataIndex: 'serviceManager', width: 100 },
    { title: '客户名称', dataIndex: 'customerName', width: 160 },
    { title: '产品模块', dataIndex: 'productModule', width: 120 },
    { title: '版本', dataIndex: 'version', width: 80 },
    { title: '补丁版本编号', dataIndex: 'patchVersion', width: 140 },
    { title: '运维补丁版本号', dataIndex: 'opsPatchVersion', width: 140 },
    {
      title: '状态', dataIndex: 'status', width: 90,
      render: (v: string) => <Tag color={statusColor[v] || 'default'}>{v}</Tag>,
    },
    {
      title: '确认时间', dataIndex: 'confirmTime', width: 180,
      render: (v: string) => fmtDateTime(v),
    },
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
          <SemiFilterItem label="状态">
            <SemiSelect
              placeholder="全部"
              showClear
              value={filters.status}
              onChange={(value) => setFilters((prev) => ({ ...prev, status: normalizeSemiValue(value) }))}
              optionList={['待确认', '已确认'].map((value) => ({ label: value, value }))}
            />
          </SemiFilterItem>
          <SemiFilterItem label="客户名称">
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
              <SemiButton theme="light" type="secondary" onClick={handleConfirm} disabled={!selectedRowKeys.length}>
                确认 {selectedRowKeys.length > 0 && `(${selectedRowKeys.length})`}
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
        <FreezableTable<any>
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
            getCheckboxProps: (r) => ({ disabled: r.status === '已确认' }),
          }}
          scrollX={1100}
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
