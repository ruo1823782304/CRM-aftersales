import ManagerFilter from '../../components/ManagerFilter';
import useRecordSort from '../../hooks/useRecordSort';
import React, { useState, useEffect, useCallback, useRef } from 'react';
import { App, Card, Form, Input, Select, Button, Table, Tag, Space, Modal, DatePicker } from '../../components/SemiAntCompat';
import { IconSearch, IconExport, IconImport, IconDownload, IconDelete } from '@douyinfe/semi-icons';
import { Button as SemiButton, DatePicker as SemiDatePicker, Input as SemiInput, Select as SemiSelect } from '@douyinfe/semi-ui';
import type { ColumnsType } from '../../components/SemiAntCompat';
import dayjs from 'dayjs';
import {
  listPatches, updatePatch, exportPatches, getPatchSuggestUpdateLock,
  downloadPatchTemplate, importPatches, deletePatches,
} from '../../api/patch';
import { getProductModes } from '../../api/contract';
import { getVisibleManagers, type ManagerOption } from '../../api/scope';
import { usePermission, useCanWriteRow } from '../../contexts/PermissionContext';
import { submitWeek } from '../../api/weeklyReport';
import useWeeklySubmitStatus from '../../hooks/useWeeklySubmitStatus';
import ImportResultModal, { ImportResult } from '../../components/ImportResultModal';
import { showImportError } from '../../utils/importError';
import ColumnFreezeControl, { useColumnFreeze } from '../../components/ColumnFreezeControl';
import FreezableTable from '../../components/FreezableTable';
import { useSearchParams } from 'react-router-dom';
import {
  normalizeSemiValue,
  SemiDataPage,
  SemiFilterGrid,
  SemiFilterItem,
  SemiStickyFilter,
  SemiTableCard,
  SemiToolbar,
} from '../../components/SemiDataPage';

type PatchRecord = any;

const pushStatuses = ['已推送', '未推送', '确认不推送'];
const versions = ['UPRR', 'UPS', 'NUPS', 'SUPS', 'SUPRR', '其他'];

const yesNoColor: Record<string, string> = { '是': 'green', '否': 'red' };

const defaultWidths: Record<string, number> = {
  serviceManager: 100,
  customerName: 130,
  productModule: 110,
  version: 90,
  patchVersion: 130,
  patchNotifyTime: 160,
  patchPushTime: 160,
  receiver: 80,
  receiverConfirmed: 130,
  suggestUpdateTime: 120,
  customerUpdateTime: 120,
  updated: 100,
  remark: 220,
};

type PatchFilterState = {
  customerName: string;
  productModule?: string;
  patchVersion?: string;
  manager?: string;
  updated?: string;
  patchPushStatus?: string;
  timeRange?: any[];
};

const initialFilters: PatchFilterState = {
  customerName: '',
  productModule: undefined,
  patchVersion: undefined,
  manager: undefined,
  updated: undefined,
  patchPushStatus: undefined,
  timeRange: undefined,
};

const buildDashboardPatchParams = (urlParams: URLSearchParams) => {
  const params: Record<string, any> = {};
  ['productModule', 'patchVersion', 'receiverConfirmed', 'updated', 'updatedStatus', 'patchPushStatus',
    'beginPatchPushTime', 'endPatchPushTime', 'beginSuggestUpdateTime', 'endSuggestUpdateTime'].forEach((key) => {
    const value = urlParams.get(key);
    if (value) params[key] = value;
  });
  return params;
};

const buildDashboardPatchFilters = (urlParams: URLSearchParams): PatchFilterState => ({
  ...initialFilters,
  customerName: urlParams.get('customerName') || '',
  productModule: urlParams.get('productModule') || undefined,
  patchVersion: urlParams.get('patchVersion') || undefined,
  updated: urlParams.get('updated') || undefined,
  patchPushStatus: urlParams.get('patchPushStatus') || undefined,
});

export default function PatchList() {
  const { modal, message } = App.useApp();
  const { submitted: weekSubmitted, refreshSubmitStatus, markSubmitted } = useWeeklySubmitStatus('patch');
  const { canDelete, roleLevel } = usePermission();
  const isAdmin = ['admin', 'sysadmin', 'data_entry'].includes(roleLevel);
  const canWriteRow = useCanWriteRow();
  const [urlParams] = useSearchParams();
  const [modalForm] = Form.useForm();
  const [dataSource, setDataSource] = useState<PatchRecord[]>([]);
  const [total, setTotal] = useState(0);
  const [loading, setLoading] = useState(false);
  const [pageNum, setPageNum] = useState(1);
  const [pageSize, setPageSize] = useState(20);
  const sorting = useRecordSort(() => setPageNum(1));
  const [modalOpen, setModalOpen] = useState(false);
  const [currentRecord, setCurrentRecord] = useState<PatchRecord | null>(null);
  const [suggestUpdateLocked, setSuggestUpdateLocked] = useState(false);
  const [searchParams, setSearchParams] = useState<Record<string, any>>(() => buildDashboardPatchParams(urlParams));
  const [filters, setFilters] = useState<PatchFilterState>(() => buildDashboardPatchFilters(urlParams));
  const [selectedRowKeys, setSelectedRowKeys] = useState<React.Key[]>([]);
  const [productModes, setProductModes] = useState<string[]>([]);
  const [managers, setManagers] = useState<ManagerOption[]>([]);

  useEffect(() => {
    getVisibleManagers().then((res: any) => {
      const list = res?.data || res || [];
      setManagers(Array.isArray(list) ? list : []);
    }).catch(() => {});
  }, []);

  const fileInputRef = useRef<HTMLInputElement>(null);
  const [importResult, setImportResult] = useState<ImportResult | null>(null);
  const searchCardRef = useRef<HTMLDivElement>(null);
  const [searchBarH, setSearchBarH] = useState(72);
  const topScrollRef = useRef<HTMLDivElement>(null);
  const tableWrapRef = useRef<HTMLDivElement>(null);

  const [colWidths, setColWidths] = useState<Record<string, number>>(() => {
    try {
      const saved = localStorage.getItem('crm_patch_col_widths');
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
        localStorage.setItem('crm_patch_col_widths', JSON.stringify(next));
        return next;
      });
    },
    []
  );

  useEffect(() => {
    getProductModes().then((res) => setProductModes(res.data || [])).catch(() => {});
  }, []);

  const fetchData = useCallback((params: Record<string, any> = searchParams) => {
    const isCurrent = sorting.beginRequest();
    setLoading(true);
    listPatches({ ...sorting.query, pageNum, pageSize, ...params })
      .then((res) => { if (!isCurrent()) return; setDataSource(res.rows); setTotal(res.total); })
      .catch(() => {})
      .finally(() => { if (!isCurrent()) return; setLoading(false); refreshSubmitStatus(); });
  }, [sorting.query, sorting.beginRequest, pageNum, pageSize, searchParams, refreshSubmitStatus]);

  useEffect(() => { fetchData(); }, [fetchData]);

  const handleSearch = () => {
    const params: Record<string, any> = buildDashboardPatchParams(urlParams);
    if (filters.customerName.trim()) params.customerName = filters.customerName.trim();
    if (filters.productModule) params.productModule = filters.productModule; else delete params.productModule;
    if (filters.patchVersion?.trim()) params.patchVersion = filters.patchVersion.trim(); else delete params.patchVersion;
    params['params[dataScope]'] = filters.manager ? `user:${filters.manager}` : undefined;
    if (filters.updated) params.updated = filters.updated; else delete params.updated;
    if (filters.patchPushStatus) params.patchPushStatus = filters.patchPushStatus; else delete params.patchPushStatus;
    if (filters.timeRange && filters.timeRange.length === 2) {
      params.beginSuggestUpdateTime = dayjs(filters.timeRange[0]).format('YYYY-MM-DD 00:00:00');
      params.endSuggestUpdateTime = dayjs(filters.timeRange[1]).format('YYYY-MM-DD 23:59:59');
    }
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
    const blob = await exportPatches(searchParams, ids);
    triggerDownload(blob as unknown as Blob,
      ids ? `补丁信息数据_选中${ids.length}条.xlsx` : '补丁信息数据.xlsx');
  };

  const handleTemplateExport = async () => {
    const blob = await downloadPatchTemplate();
    triggerDownload(blob as unknown as Blob, '补丁信息导入模板.xlsx');
  };

  const handleImport = () => fileInputRef.current?.click();

  const handleFileChange = async (e: React.ChangeEvent<HTMLInputElement>) => {
    const file = e.target.files?.[0];
    if (!file) return;
    const formData = new FormData();
    formData.append('file', file);
    e.target.value = '';
    try {
      const res = await importPatches(formData);
      setImportResult(res.data);
      fetchData();
    } catch (err: any) {
      showImportError(err, message.error);
    }
  };

  const handleSubmitWeek = () => submitWeek('patch').then(({ data }) => {
    if (data.submitted) markSubmitted();
  }).catch(() => { /* 请求拦截器显示校验或提交失败原因。 */ });

  const handleDelete = () => {
    if (!selectedRowKeys.length) { message.warning('请先选择要删除的记录'); return; }
    const ids = [...selectedRowKeys] as number[];
    modal.confirm({
      title: '确认删除',
      content: `确认删除选中的 ${ids.length} 条记录？此操作不可恢复。`,
      okText: '删除', okButtonProps: { danger: true }, cancelText: '取消',
      onOk() {
        return deletePatches(ids).then(() => {
          message.success(`已删除 ${ids.length} 条记录`);
          setSelectedRowKeys([]);
          fetchData();
        });
      },
    });
  };

  // ---- 编辑弹窗 ----
  const openModal = (record: PatchRecord) => {
    setCurrentRecord(record);
    // 普通用户在权限结果返回前先保持只读，避免锁定字段短暂可编辑。
    setSuggestUpdateLocked(!isAdmin);
    modalForm.setFieldsValue({
      ...record,
      patchNotifyTime: record.patchNotifyTime ? dayjs(record.patchNotifyTime) : null,
      patchPushTime: record.patchPushTime ? dayjs(record.patchPushTime) : null,
      suggestUpdateTime: record.suggestUpdateTime ? dayjs(record.suggestUpdateTime) : null,
      customerUpdateTime: record.customerUpdateTime ? dayjs(record.customerUpdateTime) : null,
    });
    setModalOpen(true);
    if (!isAdmin && record.id != null) {
      getPatchSuggestUpdateLock(record.id)
        .then((res) => setSuggestUpdateLocked(Boolean(res.data?.locked)))
        .catch(() => setSuggestUpdateLocked(true));
    }
  };

  const closeModal = () => {
    setModalOpen(false);
    setCurrentRecord(null);
    setSuggestUpdateLocked(false);
    modalForm.resetFields();
  };

  const handleSave = () => {
    modalForm.validateFields().then((values) => {
      if (values.pushStatusLabel === '确认不推送' && !String(values.noPushReason ?? '').trim()) {
        message.warning('请填写不推送原因');
        return;
      }
      if (values.pushStatusLabel === '已推送') {
        if (!String(values.receiver ?? '').trim()) {
          message.warning('请填写接收人');
          return;
        }
        if (values.receiverConfirmed !== '是' && values.receiverConfirmed !== '否') {
          message.warning('请选择接收人是否确认');
          return;
        }
      }
      const data = {
        ...currentRecord,
        ...values,
        noPushReason: values.pushStatusLabel === '确认不推送' ? String(values.noPushReason || '').trim() : null,
        patchNotifyTime: values.patchNotifyTime ? dayjs(values.patchNotifyTime).format('YYYY-MM-DD') : null,
        patchPushTime: values.patchPushTime ? dayjs(values.patchPushTime).format('YYYY-MM-DD') : null,
        suggestUpdateTime: values.suggestUpdateTime ? dayjs(values.suggestUpdateTime).format('YYYY-MM-DD') : null,
        customerUpdateTime: values.customerUpdateTime ? dayjs(values.customerUpdateTime).format('YYYY-MM-DD') : null,
      };
      return updatePatch(data).then(() => { message.success('保存成功'); closeModal(); fetchData(); });
    });
  };

  // OPT-4: 时间格式统一为"X年X月X日"
  const fmtDate = (v: string) => {
    if (!v) return '-';
    const d = dayjs(v);
    return `${d.year()}年${d.month() + 1}月${d.date()}日`;
  };
  const columns: ColumnsType<PatchRecord> = [
    { title: '客服经理', dataIndex: 'serviceManager', width: 100 },
    { title: '客户名称', dataIndex: 'customerName', width: 130, ellipsis: true },
    { title: '产品模块', dataIndex: 'productModule', width: 110 },
    { title: '版本', dataIndex: 'version', width: 90 },
    { title: '补丁版本编号', dataIndex: 'patchVersion', width: 130, render: (value: string) => value?.trim() || '未填写' },
    { title: '补丁通知时间', dataIndex: 'patchNotifyTime', width: 170, render: (v: string) => fmtDate(v) },
    { title: '建议更新时间', dataIndex: 'suggestUpdateTime', width: 130, render: (v: string) => fmtDate(v) },
    { title: '补丁推送时间', dataIndex: 'patchPushTime', width: 170, render: (v: string) => fmtDate(v) },
    { title: '推送状态', dataIndex: 'pushStatusLabel', width: 120, sortable: false, render: (value: string) => value || '—' },
    { title: '不推送原因', dataIndex: 'noPushReason', width: 200, ellipsis: true, sortable: false },
    { title: '接收人', dataIndex: 'receiver', width: 80 },
    {
      title: '接收人是否确认', dataIndex: 'receiverConfirmed', width: 130,
      render: (v: string) => <Tag color={yesNoColor[v] || 'default'}>{v || '-'}</Tag>,
    },
    { title: '客户更新时间', dataIndex: 'customerUpdateTime', width: 130, render: (v: string) => fmtDate(v) },
    {
      title: '是否已更新', dataIndex: 'updated', width: 100,
      render: (v: string) => <Tag color={yesNoColor[v] || 'default'}>{v || '-'}</Tag>,
    },
    {
      title: '备注', dataIndex: 'remark', width: 220, ellipsis: true,
      render: (v: string) => v || '-',
    },
    {
      title: '操作', width: 80, fixed: 'right',
      render: (_: any, record: PatchRecord) => (
        <div className="semi-contract-row-actions">
          {canWriteRow((record as any).serviceManagerUserId) && (
            <SemiButton theme="borderless" size="small" type="primary" onClick={() => openModal(record)}>编辑</SemiButton>
          )}
        </div>
      ),
    },
  ];

  const totalWidth = Object.values(colWidths).reduce((a, b) => a + b, 0) + 140;

  const resizableCols = columns.map((col: any) => {
    const key = col.dataIndex || col.key;
    if (!key || !colWidths[key]) return col;
    return {
      ...col,
      width: colWidths[key],
      onHeaderCell: () => ({ width: colWidths[key], onResize: handleResize(key) }),
    };
  });
  const {
    freezeOptions,
    frozenColumnKeys,
    draftFrozenColumnKeys,
    setDraftFrozenColumnKeys,
    confirmFrozenColumns,
  } = useColumnFreeze<PatchRecord>('crm_patch_freeze_columns', resizableCols);

  return (
    <SemiDataPage>
      <SemiStickyFilter ref={searchCardRef}>
        <SemiFilterGrid>
          <SemiFilterItem label="客户名称" name="customerName">
            <SemiInput
              placeholder="请输入客户名称"
              showClear
              value={filters.customerName}
              onChange={(value) => setFilters((prev) => ({ ...prev, customerName: value }))}
            />
          </SemiFilterItem>
          <SemiFilterItem label="产品模块" name="productModule">
            <SemiSelect
              placeholder="全部"
              showClear
              filter
              value={filters.productModule}
              onChange={(value) => setFilters((prev) => ({ ...prev, productModule: normalizeSemiValue(value) }))}
              optionList={productModes.map((value) => ({ label: value, value }))}
            />
          </SemiFilterItem>
          <SemiFilterItem label="补丁版本编号" name="patchVersion">
            <SemiInput
              placeholder="请输入补丁版本编号"
              showClear
              value={filters.patchVersion}
              onChange={(value) => setFilters((prev) => ({ ...prev, patchVersion: value || undefined }))}
            />
          </SemiFilterItem>
          <SemiFilterItem label="客户经理">
            <ManagerFilter value={filters.manager} options={managers} onChange={(value) => setFilters((prev) => ({ ...prev, manager: value || undefined }))} />
          </SemiFilterItem>
          <SemiFilterItem label="是否已更新" name="updated">
            <SemiSelect
              placeholder="全部"
              showClear
              value={filters.updated}
              onChange={(value) => setFilters((prev) => ({ ...prev, updated: normalizeSemiValue(value) }))}
              optionList={['是', '否'].map((value) => ({ label: value, value }))}
            />
          </SemiFilterItem>
          <SemiFilterItem label="推送状态" name="patchPushStatus">
            <SemiSelect
              placeholder="全部"
              showClear
              value={filters.patchPushStatus}
              onChange={(value) => setFilters((prev) => ({ ...prev, patchPushStatus: normalizeSemiValue(value) }))}
              optionList={[
                { label: '已推送', value: 'pushed' },
                { label: '未推送（含未填写）', value: 'notPushed' },
                { label: '确认不推送', value: 'noPush' },
              ]}
            />
          </SemiFilterItem>
          <SemiFilterItem label="建议更新时间">
            <SemiDatePicker
              type="dateRange"
              value={filters.timeRange}
              onChange={(value) => setFilters((prev) => ({ ...prev, timeRange: Array.isArray(value) ? value : undefined }))}
            />
          </SemiFilterItem>
        </SemiFilterGrid>
        <SemiToolbar
          actions={
            <>
              <SemiButton theme="solid" type="primary" icon={<IconSearch />} onClick={handleSearch}>查询</SemiButton>
              <SemiButton theme="solid" type={weekSubmitted ? 'primary' : 'warning'} style={weekSubmitted ? { backgroundColor: '#52c41a', borderColor: '#52c41a' } : undefined} onClick={handleSubmitWeek}>提交本周数据</SemiButton>
              <SemiButton theme="light" type="secondary" icon={<IconExport />} onClick={handleExport}>导出</SemiButton>
              <SemiButton theme="light" type="secondary" icon={<IconDownload />} onClick={handleTemplateExport}>模板下载</SemiButton>
              <SemiButton theme="light" type="secondary" icon={<IconImport />} onClick={handleImport}>导入</SemiButton>
              {canDelete && <SemiButton theme="light" type="danger" icon={<IconDelete />} onClick={handleDelete} disabled={!selectedRowKeys.length}>删除</SemiButton>}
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
        <input ref={fileInputRef} type="file" accept=".xlsx,.xls" style={{ display: 'none' }} onChange={handleFileChange} />
      </SemiStickyFilter>

      <SemiTableCard>
        <FreezableTable<PatchRecord> recordSort={sorting}
          size="small"
          sticky={{ offsetHeader: searchBarH + 6 }}
          columns={resizableCols}
          freezeOptions={freezeOptions}
          frozenColumnKeys={frozenColumnKeys}
          dataSource={dataSource}
          rowKey="id"
          loading={loading}
          scrollX={totalWidth}
          topOffset={searchBarH}
          compactBottomArea
          rowSelection={{ selectedRowKeys, onChange: setSelectedRowKeys }}
          pagination={{
            current: pageNum,
            pageSize,
            total,
            showSizeChanger: true,
            pageSizeOptions: ['20', '50', '100'],
            showTotal: (t) => `共 ${t} 条`,
            onChange: (page, size) => { setPageNum(page); setPageSize(size); },
          }}
        />
      </SemiTableCard>

      {/* 编辑弹窗 */}
      <Modal
        title="编辑补丁信息"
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
              <Form.Item name="serviceManager" label="客服经理" rules={isAdmin ? [{ required: true, message: '请选择客服经理' }] : []} style={{ marginBottom: 0, width: 310 }}>
                <Select disabled={!isAdmin} showSearch
                  optionList={managers.map((m) => ({ value: m.nickName, label: m.nickName }))} />
              </Form.Item>
              <Form.Item name="customerName" label="客户名称" style={{ marginBottom: 0, width: 310 }}>
                <Input disabled />
              </Form.Item>
            </Space>
            <Space size="middle" wrap style={{ width: '100%' }}>
              <Form.Item name="productModule" label="产品模块" style={{ marginBottom: 0, width: 310 }}>
                <Select disabled showSearch
                  filterOption={(input, option) => (option?.children as unknown as string)?.toLowerCase().includes(input.toLowerCase())}>
                  {productModes.map(p => <Select.Option key={p} value={p}>{p}</Select.Option>)}
                </Select>
              </Form.Item>
              <Form.Item name="version" label="版本" style={{ marginBottom: 0, width: 310 }}>
                <Select disabled>
                  {versions.map(v => <Select.Option key={v} value={v}>{v}</Select.Option>)}
                </Select>
              </Form.Item>
            </Space>
            <Space size="middle" wrap style={{ width: '100%' }}>
              <Form.Item name="patchVersion" label="补丁版本编号" rules={[{ required: true, whitespace: true, message: '请输入补丁版本编号' }]} style={{ marginBottom: 0, width: 310 }}>
                <Input />
              </Form.Item>
            </Space>
            <Space size="middle" wrap style={{ width: '100%' }}>
              <Form.Item name="patchNotifyTime" label="补丁通知时间" style={{ marginBottom: 0, width: 310 }}>
                <DatePicker disabled style={{ width: '100%' }} />
              </Form.Item>
              <Form.Item name="suggestUpdateTime" label="建议更新时间" style={{ marginBottom: 0, width: 310 }}>
                <DatePicker
                  disabled={!isAdmin && suggestUpdateLocked}
                  style={{ width: '100%' }}
                />
              </Form.Item>
            </Space>
            <Space size="middle" wrap style={{ width: '100%' }}>
              <Form.Item name="patchPushTime" label="补丁推送时间" style={{ marginBottom: 0, width: 310 }}>
                <DatePicker style={{ width: '100%' }} />
              </Form.Item>
            </Space>
            <Space size="middle" wrap style={{ width: '100%' }}>
              <Form.Item name="pushStatusLabel" label="推送状态" rules={[{ required: true, message: '请选择推送状态' }]} style={{ marginBottom: 0, width: 310 }}>
                <Select placeholder="请选择推送状态" optionList={pushStatuses.map(value => ({ label: value, value }))} />
              </Form.Item>
              <Form.Item name="noPushReason" label="不推送原因" style={{ marginBottom: 0, width: 310 }}>
                <Input maxLength={500} placeholder="确认不推送时填写" />
              </Form.Item>
              <Form.Item name="receiver" label="接收人" style={{ marginBottom: 0, width: 310 }}>
                <Input />
              </Form.Item>
              <Form.Item name="receiverConfirmed" label="接收人是否确认" style={{ marginBottom: 0, width: 310 }}>
                <Select>
                  <Select.Option value="是">是</Select.Option>
                  <Select.Option value="否">否</Select.Option>
                </Select>
              </Form.Item>
            </Space>
            <Space size="middle" wrap style={{ width: '100%' }}>
              <Form.Item
                name="customerUpdateTime"
                label="客户更新时间"
                dependencies={['updated']}
                rules={[({ getFieldValue }: any) => ({
                  validator(_: any, value: any) {
                    if (value && getFieldValue('updated') !== '是') {
                      return Promise.reject(new Error('填写客户更新时间时是否已更新必须为是'));
                    }
                    return Promise.resolve();
                  },
                })]}
                style={{ marginBottom: 0, width: 310 }}
              >
                <DatePicker style={{ width: '100%' }} />
              </Form.Item>
            </Space>
            <Space size="middle" wrap style={{ width: '100%' }}>
              <Form.Item
                name="updated"
                label="是否已更新"
                dependencies={['customerUpdateTime']}
                rules={[({ getFieldValue }: any) => ({
                  validator(_: any, value: any) {
                    if (value === '是' && !getFieldValue('customerUpdateTime')) {
                      return Promise.reject(new Error('是否已更新为是时客户更新时间必填'));
                    }
                    return Promise.resolve();
                  },
                })]}
                style={{ marginBottom: 0, width: 310 }}
              >
                <Select onChange={(value) => {
                  if (value === '否') modalForm.setFieldValue('customerUpdateTime', null);
                }}>
                  <Select.Option value="是">是</Select.Option>
                  <Select.Option value="否">否</Select.Option>
                </Select>
              </Form.Item>
            </Space>
            <Form.Item name="remark" label="备注" style={{ marginBottom: 0 }}>
              <Input.TextArea rows={3} maxLength={1000} showCount placeholder="可填写备注信息，不超过1000字符" />
            </Form.Item>
          </Space>
        </Form>
      </Modal>
      <ImportResultModal open={!!importResult} result={importResult} onClose={() => setImportResult(null)} />
    </SemiDataPage>
  );
}
