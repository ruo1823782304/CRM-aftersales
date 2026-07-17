import React, { useState, useEffect, useCallback, useRef } from 'react';
import { App, Card, Form, Input, Select, Button, Table, Tag, Space, Modal, DatePicker } from '../../components/SemiAntCompat';
import { IconSearch, IconExport, IconImport, IconDownload, IconDelete } from '@douyinfe/semi-icons';
import { Button as SemiButton, DatePicker as SemiDatePicker, Input as SemiInput, Select as SemiSelect } from '@douyinfe/semi-ui';
import type { ColumnsType } from '../../components/SemiAntCompat';
import dayjs from 'dayjs';
import {
  listPatches, updatePatch, exportPatches,
  downloadPatchTemplate, importPatches, deletePatches,
} from '../../api/patch';
import { getProductModes } from '../../api/contract';
import { getVisibleManagers, type ManagerOption } from '../../api/scope';
import { usePermission, useCanWriteRow } from '../../contexts/PermissionContext';
import { submitWeek } from '../../api/weeklyReport';
import useWeeklySubmitStatus from '../../hooks/useWeeklySubmitStatus';
import ImportResultModal, { ImportResult } from '../../components/ImportResultModal';
import { getImportErrorMessage } from '../../utils/importError';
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

const versions = ['UPRR', 'UPS', 'NUPS', 'SUPS', 'SUPRR', '其他'];

const yesNoColor: Record<string, string> = { '是': 'green', '否': 'red' };

const defaultWidths: Record<string, number> = {
  serviceManager: 100,
  customerName: 130,
  productModule: 110,
  version: 90,
  patchVersion: 130,
  opsPatchVersion: 140,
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
  manager?: string;
  updated?: string;
  timeRange?: any[];
};

const initialFilters: PatchFilterState = {
  customerName: '',
  productModule: undefined,
  manager: undefined,
  updated: undefined,
  timeRange: undefined,
};

const buildDashboardPatchParams = (urlParams: URLSearchParams) => {
  const params: Record<string, any> = {};
  ['productModule', 'patchVersion', 'receiverConfirmed', 'updated', 'updatedStatus', 'patchPushStatus'].forEach((key) => {
    const value = urlParams.get(key);
    if (value) params[key] = value;
  });
  return params;
};

const buildDashboardPatchFilters = (urlParams: URLSearchParams): PatchFilterState => ({
  ...initialFilters,
  customerName: urlParams.get('customerName') || '',
  productModule: urlParams.get('productModule') || undefined,
  updated: urlParams.get('updated') || undefined,
});

export default function PatchList() {
  const { modal, message } = App.useApp();
  const { submitted: weekSubmitted, refreshSubmitStatus, markSubmitted } = useWeeklySubmitStatus('patch');
  const { canDelete } = usePermission();
  const canWriteRow = useCanWriteRow();
  const [urlParams] = useSearchParams();
  const [modalForm] = Form.useForm();
  const [dataSource, setDataSource] = useState<PatchRecord[]>([]);
  const [total, setTotal] = useState(0);
  const [loading, setLoading] = useState(false);
  const [pageNum, setPageNum] = useState(1);
  const [pageSize, setPageSize] = useState(20);
  const [modalOpen, setModalOpen] = useState(false);
  const [currentRecord, setCurrentRecord] = useState<PatchRecord | null>(null);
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
    setLoading(true);
    listPatches({ pageNum, pageSize, ...params })
      .then((res) => { setDataSource(res.rows); setTotal(res.total); })
      .finally(() => { setLoading(false); refreshSubmitStatus(); });
  }, [pageNum, pageSize, searchParams, refreshSubmitStatus]);

  useEffect(() => { fetchData(); }, [fetchData]);

  const handleSearch = () => {
    const params: Record<string, any> = {};
    if (filters.customerName.trim()) params.customerName = filters.customerName.trim();
    if (filters.productModule) params.productModule = filters.productModule;
    if (filters.manager) params['params[dataScope]'] = `user:${filters.manager}`;
    if (filters.updated) params.updated = filters.updated;
    if (filters.timeRange && filters.timeRange.length === 2) {
      params.beginPatchPushTime = dayjs(filters.timeRange[0]).format('YYYY-MM-DD 00:00:00');
      params.endPatchPushTime = dayjs(filters.timeRange[1]).format('YYYY-MM-DD 23:59:59');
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
      message.error(getImportErrorMessage(err));
    }
  };

  const handleSubmitWeek = () => {
    modal.confirm({
      title: '提交本周数据',
      content: '是否提交本周数据至上级，提交代表本周数据确认已修改无误',
      okText: '是', cancelText: '否',
      onOk() {
        return submitWeek('patch').then(() => {
          markSubmitted();
          message.success('本周数据已提交');
        });
      },
    });
  };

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
    modalForm.setFieldsValue({
      ...record,
      patchNotifyTime: record.patchNotifyTime ? dayjs(record.patchNotifyTime) : null,
      patchPushTime: record.patchPushTime ? dayjs(record.patchPushTime) : null,
      suggestUpdateTime: record.suggestUpdateTime ? dayjs(record.suggestUpdateTime) : null,
      customerUpdateTime: record.customerUpdateTime ? dayjs(record.customerUpdateTime) : null,
    });
    setModalOpen(true);
  };

  const closeModal = () => {
    setModalOpen(false);
    setCurrentRecord(null);
    modalForm.resetFields();
  };

  const handleSave = () => {
    const values = modalForm.getFieldsValue();
    const data = {
      ...currentRecord,
      ...values,
      patchNotifyTime: values.patchNotifyTime ? dayjs(values.patchNotifyTime).format('YYYY-MM-DD') : null,
      patchPushTime: values.patchPushTime ? dayjs(values.patchPushTime).format('YYYY-MM-DD') : null,
      suggestUpdateTime: values.suggestUpdateTime ? dayjs(values.suggestUpdateTime).format('YYYY-MM-DD') : null,
      customerUpdateTime: values.customerUpdateTime ? dayjs(values.customerUpdateTime).format('YYYY-MM-DD') : null,
    };
    updatePatch(data).then(() => { message.success('保存成功'); closeModal(); fetchData(); });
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
    { title: '补丁版本编号', dataIndex: 'patchVersion', width: 130 },
    { title: '运维补丁版本号', dataIndex: 'opsPatchVersion', width: 140 },
    { title: '补丁通知时间', dataIndex: 'patchNotifyTime', width: 170, render: (v: string) => fmtDate(v) },
    { title: '补丁推送时间', dataIndex: 'patchPushTime', width: 170, render: (v: string) => fmtDate(v) },
    { title: '接收人', dataIndex: 'receiver', width: 80 },
    {
      title: '接收人是否确认', dataIndex: 'receiverConfirmed', width: 130,
      render: (v: string) => <Tag color={yesNoColor[v] || 'default'}>{v || '-'}</Tag>,
    },
    { title: '建议更新时间', dataIndex: 'suggestUpdateTime', width: 130, render: (v: string) => fmtDate(v) },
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
          <SemiFilterItem label="客户名称">
            <SemiInput
              placeholder="请输入客户名称"
              showClear
              value={filters.customerName}
              onChange={(value) => setFilters((prev) => ({ ...prev, customerName: value }))}
            />
          </SemiFilterItem>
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
          <SemiFilterItem label="客户经理">
            <SemiSelect
              placeholder="全部"
              showClear
              filter
              value={filters.manager}
              onChange={(value) => setFilters((prev) => ({ ...prev, manager: normalizeSemiValue(value) }))}
              optionList={managers.map((m) => ({ value: String(m.userId), label: m.nickName }))}
            />
          </SemiFilterItem>
          <SemiFilterItem label="是否已更新">
            <SemiSelect
              placeholder="全部"
              showClear
              value={filters.updated}
              onChange={(value) => setFilters((prev) => ({ ...prev, updated: normalizeSemiValue(value) }))}
              optionList={['是', '否'].map((value) => ({ label: value, value }))}
            />
          </SemiFilterItem>
          <SemiFilterItem label="推送时间">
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
        <FreezableTable<PatchRecord>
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
              <Form.Item name="serviceManager" label="客服经理" style={{ marginBottom: 0, width: 310 }}>
                <Input disabled />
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
              <Form.Item name="patchVersion" label="补丁版本编号" style={{ marginBottom: 0, width: 310 }}>
                <Input />
              </Form.Item>
              <Form.Item name="opsPatchVersion" label="运维补丁版本号" style={{ marginBottom: 0, width: 310 }}>
                <Input />
              </Form.Item>
            </Space>
            <Space size="middle" wrap style={{ width: '100%' }}>
              <Form.Item name="patchNotifyTime" label="补丁通知时间" style={{ marginBottom: 0, width: 310 }}>
                <DatePicker disabled style={{ width: '100%' }} />
              </Form.Item>
              <Form.Item name="patchPushTime" label="补丁推送时间" style={{ marginBottom: 0, width: 310 }}>
                <DatePicker style={{ width: '100%' }} />
              </Form.Item>
            </Space>
            <Space size="middle" wrap style={{ width: '100%' }}>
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
              <Form.Item name="suggestUpdateTime" label="建议更新时间" style={{ marginBottom: 0, width: 310 }}>
                <DatePicker style={{ width: '100%' }} />
              </Form.Item>
              <Form.Item name="customerUpdateTime" label="客户更新时间" style={{ marginBottom: 0, width: 310 }}>
                <DatePicker style={{ width: '100%' }} />
              </Form.Item>
            </Space>
            <Space size="middle" wrap style={{ width: '100%' }}>
              <Form.Item name="updated" label="是否已更新" style={{ marginBottom: 0, width: 310 }}>
                <Select>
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
