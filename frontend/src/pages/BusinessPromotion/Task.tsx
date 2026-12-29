import ManagerFilter from '../../components/ManagerFilter';
import useRecordSort from '../../hooks/useRecordSort';
import { useCallback, useEffect, useRef, useState } from 'react';
import { App, Button, Form, Input, Modal, Select, Tabs, Tag } from '../../components/SemiAntCompat';
import { Button as SemiButton, Input as SemiInput, Select as SemiSelect } from '@douyinfe/semi-ui';
import { IconDelete, IconEyeOpened, IconPlus, IconSearch } from '@douyinfe/semi-icons';
import type { ColumnsType } from '../../components/SemiAntCompat';
import {
  createBusinessPromotionTask, deleteBusinessPromotionTaskDetails, discardBusinessPromotionTasks,
  dispatchBusinessPromotionTasks, getBusinessPromotionTaskOptions, listBusinessPromotionMyTasks,
  listBusinessPromotionTaskDetails, listBusinessPromotionTasks,
} from '../../api/businessPromotionTask';
import ColumnFreezeControl, { useColumnFreeze } from '../../components/ColumnFreezeControl';
import FreezableTable from '../../components/FreezableTable';
import {
  normalizeSemiValue, SemiDataPage, SemiFilterGrid, SemiFilterItem,
  SemiStickyFilter, SemiTableCard, SemiToolbar,
} from '../../components/SemiDataPage';

const STATUS_COLORS: Record<string, string> = { 未下发: 'warning', 已下发: 'processing', 废弃: 'default' };
const statusTag = (value: string) => <Tag color={STATUS_COLORS[value] || 'default'}>{value}</Tag>;

function useStickyFilterHeight(defaultHeight = 72) {
  const searchCardRef = useRef<HTMLDivElement>(null);
  const [searchBarH, setSearchBarH] = useState(defaultHeight);

  useEffect(() => {
    const element = searchCardRef.current;
    if (!element) return;
    const observer = new ResizeObserver(() => setSearchBarH(element.offsetHeight));
    observer.observe(element);
    setSearchBarH(element.offsetHeight);
    return () => observer.disconnect();
  }, []);

  return { searchCardRef, searchBarH };
}

function TaskManagement() {
  const { message } = App.useApp();
  const { searchCardRef, searchBarH } = useStickyFilterHeight();
  const [form] = Form.useForm();
  const [rows, setRows] = useState<any[]>([]);
  const [loading, setLoading] = useState(false);
  const [pageNum, setPageNum] = useState(1);
  const [pageSize, setPageSize] = useState(20);
  const sorting = useRecordSort(() => setPageNum(1));
  const [total, setTotal] = useState(0);
  const [filters, setFilters] = useState({ publicationName: '', status: undefined as string | undefined });
  const [query, setQuery] = useState<Record<string, any>>({});
  const [createOpen, setCreateOpen] = useState(false);
  const [creating, setCreating] = useState(false);
  const [options, setOptions] = useState({ productModules: [] as string[], versions: [] as string[], customerTypes: [] as string[] });
  const [detailOpen, setDetailOpen] = useState(false);
  const [details, setDetails] = useState<any[]>([]);
  const [detailLoading, setDetailLoading] = useState(false);

  const load = useCallback(() => {
    const isCurrent = sorting.beginRequest();
    setLoading(true);
    listBusinessPromotionTasks({ ...sorting.query, ...query, pageNum, pageSize })
      .then((res) => { if (!isCurrent()) return; setRows(res.rows || []); setTotal(res.total || 0); })
      .catch(() => {})
      .finally(() => { if (isCurrent()) setLoading(false); });
  }, [sorting.query, sorting.beginRequest, query, pageNum, pageSize]);

  useEffect(() => { load(); }, [load]);
  useEffect(() => { getBusinessPromotionTaskOptions().then((res: any) => setOptions(res.data || res)); }, []);

  const handleSearch = () => {
    setPageNum(1);
    setQuery({
      ...(filters.publicationName.trim() ? { publicationName: filters.publicationName.trim() } : {}),
      ...(filters.status ? { status: filters.status } : {}),
    });
  };

  const handleReset = () => { sorting.reset();
    setFilters({ publicationName: '', status: undefined });
    setPageNum(1);
    setQuery({});
  };

  const create = async () => {
    try {
      const values = await form.validateFields();
      setCreating(true);
      const res: any = await createBusinessPromotionTask(values);
      message.success(res.msg || '任务创建成功');
      setCreateOpen(false);
      form.resetFields();
      load();
    } catch (error: any) {
      if (error?.errorFields) return;
    } finally {
      setCreating(false);
    }
  };

  const openDetails = (taskId: number) => {
    setDetailOpen(true);
    setDetailLoading(true);
    listBusinessPromotionTaskDetails(taskId, { pageNum: 1, pageSize: 1000 })
      .then((res) => setDetails(res.rows || []))
      .finally(() => setDetailLoading(false));
  };

  const columns: ColumnsType<any> = [
    { title: '发文名称', dataIndex: 'publicationName', width: 200 },
    { title: '产品模块', dataIndex: 'productModule', width: 180 },
    { title: '版本', dataIndex: 'versions', width: 180, render: (value) => (value || []).join('、') || '-' },
    { title: '客户机构类型', dataIndex: 'customerTypes', width: 220, render: (value) => (value || []).join('、') || '-' },
    { title: '进度', key: 'progress', width: 130, render: (_, record) => `${record.dispatchedCount || 0}/${record.totalCount || 0}` },
    { title: '状态', dataIndex: 'status', width: 90, render: statusTag },
    { title: '创建时间', dataIndex: 'createTime', width: 170 },
    {
      title: '操作', width: 90, fixed: 'right',
      render: (_, record) => (
        <SemiButton theme="borderless" size="small" type="primary" icon={<IconEyeOpened />} onClick={() => openDetails(record.id)}>
          详情
        </SemiButton>
      ),
    },
  ];
  const {
    freezeOptions,
    frozenColumnKeys,
    draftFrozenColumnKeys,
    setDraftFrozenColumnKeys,
    confirmFrozenColumns,
  } = useColumnFreeze<any>('crm_business_promotion_task_manage_freeze_columns', columns);
  const totalWidth = columns.reduce((sum, column: any) => sum + (Number(column.width) || 120), 0);

  const detailColumns: ColumnsType<any> = [
    { title: '客户经理', dataIndex: 'serviceManager', width: 110 },
    { title: '客户名称', dataIndex: 'customerName', width: 200 },
    { title: '产品名称', dataIndex: 'productName', width: 170 },
    { title: '版本', dataIndex: 'version', width: 100 },
    { title: '机构类型', dataIndex: 'customerType', width: 140 },
    { title: '状态', dataIndex: 'status', width: 90, render: statusTag },
    { title: '下发时间', dataIndex: 'dispatchTime', width: 170 },
    { title: '废弃原因', dataIndex: 'discardReason', width: 200 },
  ];
  const {
    freezeOptions: detailFreezeOptions,
    frozenColumnKeys: detailFrozenColumnKeys,
    draftFrozenColumnKeys: detailDraftFrozenColumnKeys,
    setDraftFrozenColumnKeys: setDetailDraftFrozenColumnKeys,
    confirmFrozenColumns: confirmDetailFrozenColumns,
  } = useColumnFreeze<any>('crm_business_promotion_task_detail_freeze_columns', detailColumns);
  const detailWidth = detailColumns.reduce((sum, column: any) => sum + (Number(column.width) || 120), 0);

  return (
    <>
      <SemiStickyFilter ref={searchCardRef}>
        <SemiFilterGrid>
          <SemiFilterItem label="发文名称" name="publicationName" api="/crm/businessPromotionTask">
            <SemiInput showClear placeholder="请输入发文名称" value={filters.publicationName}
              onChange={(value) => setFilters((prev) => ({ ...prev, publicationName: value }))} />
          </SemiFilterItem>
          <SemiFilterItem label="状态" name="status" api="/crm/businessPromotionTask">
            <SemiSelect showClear placeholder="全部" value={filters.status}
              onChange={(value) => setFilters((prev) => ({ ...prev, status: normalizeSemiValue(value) }))}
              optionList={['已下发', '未下发'].map((value) => ({ label: value, value }))} />
          </SemiFilterItem>
        </SemiFilterGrid>
        <SemiToolbar
          actions={<>
            <SemiButton theme="solid" type="primary" icon={<IconSearch />} onClick={handleSearch}>查询</SemiButton>
            <SemiButton theme="light" type="tertiary" onClick={handleReset}>重置</SemiButton>
            <SemiButton theme="light" type="secondary" icon={<IconPlus />} onClick={() => setCreateOpen(true)}>新建发文任务</SemiButton>
          </>}
          freeze={<ColumnFreezeControl options={freezeOptions} value={draftFrozenColumnKeys}
            appliedCount={frozenColumnKeys.length} onChange={setDraftFrozenColumnKeys} onConfirm={confirmFrozenColumns} />}
        />
      </SemiStickyFilter>
      <SemiTableCard>
        <FreezableTable<any> recordSort={sorting}
          rowKey="id"
          size="small"
          sticky={{ offsetHeader: searchBarH + 6 }}
          columns={columns}
          freezeOptions={freezeOptions}
          frozenColumnKeys={frozenColumnKeys}
          dataSource={rows}
          loading={loading}
          scrollX={totalWidth}
          topOffset={searchBarH}
          compactBottomArea
          pagination={{ current: pageNum, pageSize, total, showSizeChanger: true, pageSizeOptions: ['20', '50', '100'],
            showTotal: (count) => `共 ${count} 条`, onChange: (page, size) => { setPageNum(page); setPageSize(size); } }}
        />
      </SemiTableCard>

      <Modal title="新建发文任务" open={createOpen} onCancel={() => setCreateOpen(false)} onOk={create}
        confirmLoading={creating} destroyOnHidden>
        <Form form={form} layout="vertical">
          <Form.Item name="publicationName" label="发文名称" rules={[{ required: true, message: '请输入发文名称' }]}>
            <Input maxLength={200} placeholder="请输入发文名称" />
          </Form.Item>
          <Form.Item name="productModule" label="产品模块" rules={[{ required: true, message: '请选择产品模块' }]}>
            <Select showSearch placeholder="请选择产品模块"
              filterOption={(input, option) => (option?.children as unknown as string)?.includes(input)}>
              {options.productModules.map((value) => <Select.Option key={value} value={value}>{value}</Select.Option>)}
            </Select>
          </Form.Item>
          <Button style={{ marginBottom: 12 }} onClick={() => form.setFieldsValue({ versions: options.versions, customerTypes: options.customerTypes })}>
            一键全选
          </Button>
          <Form.Item name="versions" label="版本" rules={[{ required: true, message: '请选择版本' }]}>
            <Select mode="multiple" placeholder="可多选" showSearch>
              {options.versions.map((value) => <Select.Option key={value} value={value}>{value}</Select.Option>)}
            </Select>
          </Form.Item>
          <Form.Item name="customerTypes" label="客户机构类型" rules={[{ required: true, message: '请选择客户机构类型' }]}>
            <Select mode="multiple" placeholder="可多选" showSearch>
              {options.customerTypes.map((value) => <Select.Option key={value} value={value}>{value}</Select.Option>)}
            </Select>
          </Form.Item>
        </Form>
      </Modal>

      <Modal title="任务详情" open={detailOpen} onCancel={() => setDetailOpen(false)} footer={null} width="80%" destroyOnHidden>
        <div style={{ display: 'flex', justifyContent: 'flex-end', marginBottom: 8 }}>
          <ColumnFreezeControl options={detailFreezeOptions} value={detailDraftFrozenColumnKeys}
            appliedCount={detailFrozenColumnKeys.length} onChange={setDetailDraftFrozenColumnKeys}
            onConfirm={confirmDetailFrozenColumns} />
        </div>
        <FreezableTable<any>
          rowKey="id"
          size="small"
          columns={detailColumns}
          freezeOptions={detailFreezeOptions}
          frozenColumnKeys={detailFrozenColumnKeys}
          dataSource={details}
          loading={detailLoading}
          scrollX={detailWidth}
          topOffset={0}
          compactBottomArea
          pagination={{ pageSize: 20, showSizeChanger: true, pageSizeOptions: ['20', '50', '100'], showTotal: (count) => `共 ${count} 条` }}
        />
      </Modal>
    </>
  );
}

function MyTasks({ active }: { active: boolean }) {
  const { message, modal } = App.useApp();
  const { searchCardRef, searchBarH } = useStickyFilterHeight();
  const [rows, setRows] = useState<any[]>([]);
  const [loading, setLoading] = useState(false);
  const [pageNum, setPageNum] = useState(1);
  const [pageSize, setPageSize] = useState(20);
  const sorting = useRecordSort(() => setPageNum(1));
  const [total, setTotal] = useState(0);
  const [filters, setFilters] = useState({ status: undefined as string | undefined, serviceManager: '', customerName: '' });
  const [query, setQuery] = useState<Record<string, any>>({});
  const [selected, setSelected] = useState<React.Key[]>([]);
  const [discardOpen, setDiscardOpen] = useState(false);
  const [reason, setReason] = useState('');
  const [discarding, setDiscarding] = useState(false);

  const load = useCallback(() => {
    const isCurrent = sorting.beginRequest();
    setLoading(true);
    listBusinessPromotionMyTasks({ ...sorting.query, ...query, pageNum, pageSize })
      .then((res) => { if (!isCurrent()) return; setRows(res.rows || []); setTotal(res.total || 0); })
      .catch(() => {})
      .finally(() => { if (isCurrent()) setLoading(false); });
  }, [sorting.query, sorting.beginRequest, query, pageNum, pageSize]);

  useEffect(() => {
    if (active) load();
  }, [active, load]);

  const handleSearch = () => {
    setPageNum(1);
    setQuery({
      ...(filters.status ? { status: filters.status } : {}),
      ...(filters.serviceManager.trim() ? { 'params[dataScope]': `user:${filters.serviceManager}` } : {}),
      ...(filters.customerName.trim() ? { customerName: filters.customerName.trim() } : {}),
    });
  };

  const handleReset = () => { sorting.reset();
    setFilters({ status: undefined, serviceManager: '', customerName: '' });
    setPageNum(1);
    setQuery({});
  };

  const selectedRows = rows.filter((record) => selected.includes(record.id));
  const onlyPending = selectedRows.length > 0 && selectedRows.every((record) => record.status === '未下发');

  const dispatch = () => {
    if (!selected.length) return message.warning('请选择要下发的数据');
    if (!onlyPending) return message.warning('下发只能选择未下发数据');
    modal.confirm({
      title: '确认下发', content: `确认下发选中的 ${selected.length} 条数据？`,
      onOk: () => dispatchBusinessPromotionTasks(selected as number[]).then((res: any) => {
        message.success(res.msg || '下发成功'); setSelected([]); load();
      }),
    });
  };

  const remove = () => {
    if (!selected.length) return message.warning('请选择要删除的数据');
    modal.confirm({
      title: '确认删除', content: '已下发待办删除后，商务推广主数据仍会保留。', okButtonProps: { danger: true },
      onOk: () => deleteBusinessPromotionTaskDetails(selected as number[]).then((res: any) => {
        message.success(res.msg || '删除成功'); setSelected([]); load();
      }),
    });
  };

  const openDiscard = () => {
    if (!selected.length) return message.warning('请选择要废弃的数据');
    if (!onlyPending) return message.warning('废弃只能选择未下发数据');
    setReason('');
    setDiscardOpen(true);
  };

  const discard = async () => {
    if (!reason.trim()) return message.warning('请输入废弃原因');
    setDiscarding(true);
    try {
      const res: any = await discardBusinessPromotionTasks(selected as number[], reason.trim());
      message.success(res.msg || '废弃成功');
      setDiscardOpen(false);
      setSelected([]);
      load();
    } finally {
      setDiscarding(false);
    }
  };

  const columns: ColumnsType<any> = [
    { title: '发文名称', dataIndex: 'publicationName', width: 180 },
    { title: '客户经理', dataIndex: 'serviceManager', width: 110 },
    { title: '客户名称', dataIndex: 'customerName', width: 200 },
    { title: '产品名称', dataIndex: 'productName', width: 170 },
    { title: '版本', dataIndex: 'version', width: 100 },
    { title: '客户机构类型', dataIndex: 'customerType', width: 140 },
    { title: '状态', dataIndex: 'status', width: 90, render: statusTag },
    { title: '下发时间', dataIndex: 'dispatchTime', width: 170 },
    { title: '废弃原因', dataIndex: 'discardReason', width: 200 },
  ];
  const {
    freezeOptions,
    frozenColumnKeys,
    draftFrozenColumnKeys,
    setDraftFrozenColumnKeys,
    confirmFrozenColumns,
  } = useColumnFreeze<any>('crm_business_promotion_task_mine_freeze_columns', columns);
  const totalWidth = columns.reduce((sum, column: any) => sum + (Number(column.width) || 120), 0);

  return (
    <>
      <SemiStickyFilter ref={searchCardRef}>
        <SemiFilterGrid>
          <SemiFilterItem label="状态" name="status" api="/crm/businessPromotionTask/myTasks">
            <SemiSelect showClear placeholder="全部" value={filters.status}
              onChange={(value) => setFilters((prev) => ({ ...prev, status: normalizeSemiValue(value) }))}
              optionList={['已下发', '未下发', '废弃'].map((value) => ({ label: value, value }))} />
          </SemiFilterItem>
          <SemiFilterItem label="客户经理">
            <ManagerFilter module="business_promotion" value={filters.serviceManager} onChange={(value) => setFilters((prev) => ({ ...prev, serviceManager: value }))} />
          </SemiFilterItem>
          <SemiFilterItem label="客户名称" name="customerName" api="/crm/businessPromotionTask/myTasks">
            <SemiInput showClear placeholder="请输入客户名称" value={filters.customerName}
              onChange={(value) => setFilters((prev) => ({ ...prev, customerName: value }))} />
          </SemiFilterItem>
        </SemiFilterGrid>
        <SemiToolbar
          actions={<>
            <SemiButton theme="solid" type="primary" icon={<IconSearch />} onClick={handleSearch}>查询</SemiButton>
            <SemiButton theme="light" type="tertiary" onClick={handleReset}>重置</SemiButton>
            <SemiButton theme="light" type="secondary" onClick={dispatch} disabled={!selected.length}>下发{selected.length ? `(${selected.length})` : ''}</SemiButton>
            <SemiButton theme="light" type="danger" icon={<IconDelete />} onClick={remove} disabled={!selected.length}>删除{selected.length ? `(${selected.length})` : ''}</SemiButton>
            <SemiButton theme="light" type="warning" onClick={openDiscard} disabled={!selected.length}>废弃{selected.length ? `(${selected.length})` : ''}</SemiButton>
          </>}
          freeze={<ColumnFreezeControl options={freezeOptions} value={draftFrozenColumnKeys}
            appliedCount={frozenColumnKeys.length} onChange={setDraftFrozenColumnKeys} onConfirm={confirmFrozenColumns} />}
        />
      </SemiStickyFilter>
      <SemiTableCard>
        <FreezableTable<any> recordSort={sorting}
          rowKey="id"
          size="small"
          sticky={{ offsetHeader: searchBarH + 6 }}
          columns={columns}
          freezeOptions={freezeOptions}
          frozenColumnKeys={frozenColumnKeys}
          dataSource={rows}
          loading={loading}
          rowSelection={{ selectedRowKeys: selected, onChange: setSelected }}
          scrollX={totalWidth}
          topOffset={searchBarH}
          compactBottomArea
          pagination={{ current: pageNum, pageSize, total, showSizeChanger: true, pageSizeOptions: ['20', '50', '100'],
            showTotal: (count) => `共 ${count} 条`, onChange: (page, size) => { setPageNum(page); setPageSize(size); } }}
        />
      </SemiTableCard>

      <Modal title="废弃待办" open={discardOpen} onCancel={() => setDiscardOpen(false)} onOk={discard}
        confirmLoading={discarding} okText="废弃" okButtonProps={{ danger: true }} destroyOnHidden>
        <Input.TextArea rows={4} maxLength={500} showCount value={reason}
          onChange={(event) => setReason(event.target.value)} placeholder="请输入废弃原因（必填）" />
      </Modal>
    </>
  );
}

export default function BusinessPromotionTask() {
  const [activeTab, setActiveTab] = useState('manage');

  return (
    <SemiDataPage>
      <Tabs activeKey={activeTab} onChange={setActiveTab} items={[
        { key: 'manage', label: '任务管理', children: <TaskManagement /> },
        { key: 'mine', label: '我的待办', children: <MyTasks active={activeTab === 'mine'} /> },
      ]} />
    </SemiDataPage>
  );
}
