import ManagerFilter from '../../components/ManagerFilter';
import useRecordSort from '../../hooks/useRecordSort';
import React, { useState, useEffect, useCallback, useRef } from 'react';
import { useSearchParams } from 'react-router-dom';
import dayjs from 'dayjs';
import { App, Form, Input, Select, Button, Space, Modal, DatePicker, Tag } from '../../components/SemiAntCompat';
import { IconSearch, IconExport, IconImport, IconDownload, IconDelete, IconPlus } from '@douyinfe/semi-icons';
import { Button as SemiButton, Input as SemiInput, Select as SemiSelect } from '@douyinfe/semi-ui';
import type { ColumnsType } from '../../components/SemiAntCompat';
import {
  listProjectHandovers, updateProjectHandover, addProjectHandover,
  updateProjectHandoverFocus, exportProjectHandovers, downloadHandoverTemplate, importProjectHandovers, deleteProjectHandovers,
} from '../../api/projectHandover';
import { submitWeek } from '../../api/weeklyReport';
import useWeeklySubmitStatus from '../../hooks/useWeeklySubmitStatus';
import { usePermission, useCanWriteRow } from '../../contexts/PermissionContext';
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

type HandoverRecord = any;

export const FLOW_STATUS_OPTIONS = ['已办结', '已打回', '待处理'];
export const ADJUST_TYPE_OPTIONS = ['本周新增', '历史完成'];
const flowStatusColor: Record<string, string> = { '已办结': 'green', '已打回': 'red', '待处理': 'orange' };
const adjustTypeColor: Record<string, string> = { '本周新增': 'orange', '历史完成': 'default' };

const defaultWidths: Record<string, number> = {
  adjustType: 100, serviceManager: 100, customerName: 180, projectNo: 150, projectName: 200,
  projectManager: 100, flowArriveTime: 140, flowHandleTime: 140, flowStatus: 100,
  hasLegacyIssue: 120, legacyIssueSolution: 260,
};

const DT_FMT = 'YYYY-MM-DD HH:mm:ss';
const fmtDate = (v: any) => (v ? dayjs(v).format(DT_FMT) : null);
// 业务日期统一显示年月日。
const showDate = (v: any) => {
  if (!v) return '-';
  const d = dayjs(v);
  return d.format('YYYY-MM-DD');
};

type HandoverFilterState = {
  projectNo: string;
  customerName: string;
  flowStatus?: string;
  adjustType?: string;
  serviceManager: string;
};

const initialFilters: HandoverFilterState = {
  projectNo: '',
  customerName: '',
  flowStatus: undefined,
  adjustType: undefined,
  serviceManager: '',
};

export default function ProjectHandoverList() {
  const { modal, message } = App.useApp();
  const { submitted: weekSubmitted, refreshSubmitStatus, markSubmitted } = useWeeklySubmitStatus('handover');
  const { canDelete, roleLevel } = usePermission();
  const canWriteRow = useCanWriteRow();
  const [modalForm] = Form.useForm();
  const [urlParams] = useSearchParams();
  const initialFlowStatus = urlParams.get('flowStatus') || undefined;
  const initialAdjustType = urlParams.get('adjustType') || undefined;
  const [dataSource, setDataSource] = useState<HandoverRecord[]>([]);
  const [total, setTotal] = useState(0);
  const [loading, setLoading] = useState(false);
  const [pageNum, setPageNum] = useState(1);
  const [pageSize, setPageSize] = useState(20);
  const sorting = useRecordSort(() => setPageNum(1));
  const [modalOpen, setModalOpen] = useState(false);
  const [modalMode, setModalMode] = useState<'add' | 'edit'>('edit');
  const [currentRecord, setCurrentRecord] = useState<HandoverRecord | null>(null);
  const [focusEditRecord, setFocusEditRecord] = useState<HandoverRecord | null>(null);
  const [focusEditValue, setFocusEditValue] = useState<string>();
  const [hasLegacy, setHasLegacy] = useState<string | undefined>(undefined);
  const [searchParams, setSearchParams] = useState<Record<string, any>>(
    { ...(initialFlowStatus ? { flowStatus: initialFlowStatus } : {}), adjustType: initialAdjustType }
  );
  const [filters, setFilters] = useState<HandoverFilterState>(
    { ...initialFilters, flowStatus: initialFlowStatus, adjustType: initialAdjustType }
  );
  const [selectedRowKeys, setSelectedRowKeys] = useState<React.Key[]>([]);

  const [colWidths, setColWidths] = useState<Record<string, number>>(() => {
    try {
      const saved = localStorage.getItem('crm_project_handover_col_widths');
      return saved ? { ...defaultWidths, ...JSON.parse(saved) } : defaultWidths;
    } catch { return defaultWidths; }
  });

  const searchCardRef = useRef<HTMLDivElement>(null);
  const [searchBarH, setSearchBarH] = useState(72);
  const topScrollRef = useRef<HTMLDivElement>(null);
  const tableWrapRef = useRef<HTMLDivElement>(null);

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
      const tableBody = (tableWrap.querySelector('.ant-table-body') || tableWrap.querySelector('.ant-table-content')) as HTMLElement | null;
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
      setColWidths(prev => {
        const next = { ...prev, [key]: Math.max(size.width, 60) };
        localStorage.setItem('crm_project_handover_col_widths', JSON.stringify(next));
        return next;
      });
    }, []
  );

  const fetchData = useCallback((params: Record<string, any> = searchParams) => {
    const isCurrent = sorting.beginRequest();
    setLoading(true);
    listProjectHandovers({ ...sorting.query, pageNum, pageSize, ...params })
      .then(res => { if (!isCurrent()) return; setDataSource(res.rows); setTotal(res.total); })
      .catch(() => {})
      .finally(() => { if (!isCurrent()) return; setLoading(false); refreshSubmitStatus(); });
  }, [sorting.query, sorting.beginRequest, pageNum, pageSize, searchParams, refreshSubmitStatus]);

  useEffect(() => { fetchData(); }, [fetchData]);

  const handleSearch = () => {
    const params: Record<string, any> = {};
    if (filters.projectNo.trim()) params.projectNo = filters.projectNo.trim();
    if (filters.customerName.trim()) params.customerName = filters.customerName.trim();
    if (filters.flowStatus) params.flowStatus = filters.flowStatus;
    if (filters.adjustType) params.adjustType = filters.adjustType;
    params['params[dataScope]'] = filters.serviceManager ? `user:${filters.serviceManager}` : undefined;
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
    const blob = await exportProjectHandovers(searchParams, ids);
    triggerDownload(blob as unknown as Blob, ids ? `结项转售后数据_选中${ids.length}条.xlsx` : '结项转售后数据.xlsx');
  };

  const handleTemplateExport = async () => {
    const blob = await downloadHandoverTemplate();
    triggerDownload(blob as unknown as Blob, '结项转售后导入模板.xlsx');
  };

  const handleImport = () => fileInputRef.current?.click();

  const handleFileChange = async (e: React.ChangeEvent<HTMLInputElement>) => {
    const file = e.target.files?.[0];
    if (!file) return;
    const fd = new FormData();
    fd.append('file', file);
    e.target.value = '';
    try {
      const res = await importProjectHandovers(fd);
      setImportResult(res.data);
      fetchData();
    } catch (err: any) {
      showImportError(err, message.error, '导入失败');
    }
  };

  const openAddModal = () => {
    setModalMode('add');
    setCurrentRecord(null);
    modalForm.resetFields();
    modalForm.setFieldValue('adjustType', '本周新增');
    setHasLegacy(undefined);
    setModalOpen(true);
  };

  const openEditModal = (record: HandoverRecord) => {
    setModalMode('edit');
    setCurrentRecord(record);
    modalForm.setFieldsValue({
      ...record,
      flowArriveTime: record.flowArriveTime ? dayjs(record.flowArriveTime) : undefined,
      flowHandleTime: record.flowHandleTime ? dayjs(record.flowHandleTime) : undefined,
    });
    setHasLegacy(record.hasLegacyIssue || undefined);
    setModalOpen(true);
  };

  const closeModal = () => { setModalOpen(false); setCurrentRecord(null); setHasLegacy(undefined); modalForm.resetFields(); };

  const handleFocusSave = async () => {
    if (!focusEditRecord || !focusEditValue) { message.warning('请选择关注标识'); return; }
    await updateProjectHandoverFocus(focusEditRecord.id, focusEditValue);
    message.success('关注标识修改成功');
    setFocusEditRecord(null);
    setFocusEditValue(undefined);
    fetchData();
  };

  const handleSave = async () => {
    const values = modalForm.getFieldsValue();
    const legacy = values.hasLegacyIssue;
    const solution = (values.legacyIssueSolution || '').trim();
    if (legacy === '否' && solution) {
      message.warning('「是否有遗留问题」为“否”时，「遗留问题处理方案」不能填写');
      return;
    }
    if (legacy === '是' && !solution) {
      message.warning('「是否有遗留问题」为“是”时，「遗留问题处理方案」不能为空');
      return;
    }
    const payload = {
      ...values,
      flowArriveTime: fmtDate(values.flowArriveTime),
      flowHandleTime: fmtDate(values.flowHandleTime),
    };
    if (modalMode === 'add') {
      await addProjectHandover(payload);
      message.success('新增成功');
    } else {
      await updateProjectHandover({ ...currentRecord, ...payload });
      message.success('保存成功');
    }
    closeModal();
    fetchData();
  };

  const handleSubmitWeek = () => submitWeek('handover').then(({ data }) => {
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
        return deleteProjectHandovers(ids).then(() => {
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

  const columns: ColumnsType<HandoverRecord> = [
    col('adjustType', '关注标识', {
      render: (v: string) => (v ? <Tag color={adjustTypeColor[v] || 'default'}>{v}</Tag> : '-'),
    }),
    col('serviceManager', '客户经理'),
    col('customerName', '客户名称', { ellipsis: true }),
    col('projectNo', '项目编号'),
    col('projectName', '项目名称', { ellipsis: true }),
    col('projectManager', '项目经理'),
    col('flowArriveTime', '流程到达时间', { render: showDate }),
    col('flowHandleTime', '流程处理时间', { render: showDate }),
    col('flowStatus', '流程状态', {
      render: (v: string) => (v ? <Tag color={flowStatusColor[v] || 'default'}>{v}</Tag> : '-'),
    }),
    col('hasLegacyIssue', '是否有遗留问题', { render: (v: string) => v || '-' }),
    col('legacyIssueSolution', '遗留问题处理方案', { ellipsis: true, render: (v: string) => v || '-' }),
    {
      title: '操作', width: 80, fixed: 'right',
      render: (_: any, record: HandoverRecord) => {
        // 历史完成数据仅开放关注标识，其他字段仍保持原权限
        const locked = record.adjustType === '历史完成' && roleLevel !== 'admin' && roleLevel !== 'sysadmin';
        return (
          <div className="semi-contract-row-actions">
            {canWriteRow((record as any).responsibleUserId) && (locked ? (
              <SemiButton theme="borderless" size="small" type="primary" onClick={() => { setFocusEditRecord(record); setFocusEditValue(record.adjustType); }}>修改标识</SemiButton>
            ) : (
              <SemiButton theme="borderless" size="small" type="primary" onClick={() => openEditModal(record)}>修改</SemiButton>
            ))}
          </div>
        );
      },
    },
  ];
  const {
    freezeOptions,
    frozenColumnKeys,
    draftFrozenColumnKeys,
    setDraftFrozenColumnKeys,
    confirmFrozenColumns,
  } = useColumnFreeze<HandoverRecord>('crm_project_handover_freeze_columns', columns);

  const totalWidth = Object.values(colWidths).reduce((a, b) => a + b, 0) + 80;

  return (
    <SemiDataPage>
      <input ref={fileInputRef} type="file" accept=".xlsx,.xls" style={{ display: 'none' }} onChange={handleFileChange} />

      <SemiStickyFilter ref={searchCardRef}>
        <SemiFilterGrid>
          <SemiFilterItem label="项目编号" name="projectNo">
            <SemiInput
              placeholder="请输入项目编号"
              showClear
              value={filters.projectNo}
              onChange={(value) => setFilters((prev) => ({ ...prev, projectNo: value }))}
            />
          </SemiFilterItem>
          <SemiFilterItem label="客户名称" name="customerName">
            <SemiInput
              placeholder="请输入客户名称"
              showClear
              value={filters.customerName}
              onChange={(value) => setFilters((prev) => ({ ...prev, customerName: value }))}
            />
          </SemiFilterItem>
          <SemiFilterItem label="当前状态" name="flowStatus">
            <SemiSelect
              placeholder="全部"
              showClear
              value={filters.flowStatus}
              onChange={(value) => setFilters((prev) => ({ ...prev, flowStatus: normalizeSemiValue(value) }))}
              optionList={FLOW_STATUS_OPTIONS.map((value) => ({ label: value, value }))}
            />
          </SemiFilterItem>
          <SemiFilterItem label="关注标识" name="adjustType">
            <SemiSelect
              placeholder="全部"
              showClear
              value={filters.adjustType}
              onChange={(value) => setFilters((prev) => ({ ...prev, adjustType: normalizeSemiValue(value) }))}
              optionList={ADJUST_TYPE_OPTIONS.map((value) => ({ label: value, value }))}
            />
          </SemiFilterItem>
          <SemiFilterItem label="客户经理">
            <ManagerFilter value={filters.serviceManager} onChange={(value) => setFilters((prev) => ({ ...prev, serviceManager: value }))} />
          </SemiFilterItem>
        </SemiFilterGrid>
        <SemiToolbar
          actions={
            <>
              <SemiButton theme="solid" type="primary" icon={<IconSearch />} onClick={handleSearch}>查询</SemiButton>
              <SemiButton theme="solid" type={weekSubmitted ? 'primary' : 'warning'} style={weekSubmitted ? { backgroundColor: '#52c41a', borderColor: '#52c41a' } : undefined} onClick={handleSubmitWeek}>提交本周数据</SemiButton>
              <SemiButton theme="light" type="secondary" icon={<IconPlus />} onClick={openAddModal}>新增</SemiButton>
              <SemiButton theme="light" type="secondary" icon={<IconExport />} onClick={handleExport}>导出</SemiButton>
              <SemiButton theme="light" type="secondary" icon={<IconDownload />} onClick={handleTemplateExport}>模板导出</SemiButton>
              <SemiButton theme="light" type="secondary" icon={<IconImport />} onClick={handleImport}>数据导入</SemiButton>
              {canDelete && <SemiButton theme="light" type="danger" icon={<IconDelete />} disabled={!selectedRowKeys.length} onClick={handleDelete}>删除</SemiButton>}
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
        <FreezableTable<HandoverRecord> recordSort={sorting}
          sticky={{ offsetHeader: searchBarH + 6 }}
          rowSelection={{ selectedRowKeys, onChange: setSelectedRowKeys }}
          columns={columns}
          freezeOptions={freezeOptions}
          frozenColumnKeys={frozenColumnKeys}
          dataSource={dataSource}
          rowKey="id"
          loading={loading}
          scrollX={totalWidth}
          topOffset={searchBarH}
          compactBottomArea
          pagination={{
            current: pageNum, pageSize, total, showSizeChanger: true,
            pageSizeOptions: ['20', '50', '100'],
            showTotal: t => `共 ${t} 条`,
            onChange: (page, size) => { setPageNum(page); setPageSize(size); },
          }}
        />
      </SemiTableCard>

      <Modal
        title={modalMode === 'add' ? '新增结项转售后' : '修改结项转售后'}
        open={modalOpen}
        onCancel={closeModal}
        width={760}
        destroyOnHidden
        footer={<Space><Button type="primary" onClick={handleSave}>保存</Button><Button onClick={closeModal}>取消</Button></Space>}
      >
        <Form form={modalForm} layout="vertical" style={{ marginTop: 16 }}>
          <Space direction="vertical" size="middle" style={{ width: '100%' }}>
            <Space size="middle" wrap style={{ width: '100%' }}>
              <Form.Item name="customerName" label="客户名称" style={{ marginBottom: 0, width: 300 }}>
                <Input />
              </Form.Item>
              <Form.Item name="serviceManager" label="客户经理" style={{ marginBottom: 0, width: 180 }}>
                <Input />
              </Form.Item>
              <Form.Item name="projectManager" label="项目经理" style={{ marginBottom: 0, width: 180 }}>
                <Input />
              </Form.Item>
            </Space>
            <Space size="middle" wrap style={{ width: '100%' }}>
              <Form.Item name="projectNo" label="项目编号" style={{ marginBottom: 0, width: 240 }}>
                <Input />
              </Form.Item>
              <Form.Item name="projectName" label="项目名称" style={{ marginBottom: 0, width: 440 }}>
                <Input />
              </Form.Item>
            </Space>
            <Space size="middle" wrap style={{ width: '100%' }}>
              <Form.Item name="flowArriveTime" label="流程到达时间" style={{ marginBottom: 0, width: 220 }}>
                <DatePicker format="YYYY-MM-DD" style={{ width: '100%' }} />
              </Form.Item>
              <Form.Item name="flowHandleTime" label="流程处理时间" style={{ marginBottom: 0, width: 220 }}>
                <DatePicker format="YYYY-MM-DD" style={{ width: '100%' }} />
              </Form.Item>
              <Form.Item name="flowStatus" label="流程状态" style={{ marginBottom: 0, width: 160 }}>
                <Select>
                  {FLOW_STATUS_OPTIONS.map(s => <Select.Option key={s} value={s}>{s}</Select.Option>)}
                </Select>
              </Form.Item>
              <Form.Item name="adjustType" label="关注标识" style={{ marginBottom: 0, width: 160 }}>
                <Select>
                  {ADJUST_TYPE_OPTIONS.map(s => <Select.Option key={s} value={s}>{s}</Select.Option>)}
                </Select>
              </Form.Item>
            </Space>
            <Space size="middle" wrap style={{ width: '100%' }}>
              <Form.Item name="hasLegacyIssue" label="是否有遗留问题" style={{ marginBottom: 0, width: 160 }}>
                <Select
                  onChange={(val: any) => {
                    const v = normalizeSemiValue(val);
                    setHasLegacy(v);
                    if (v === '否') modalForm.setFieldValue('legacyIssueSolution', '');
                  }}
                >
                  <Select.Option value="是">是</Select.Option>
                  <Select.Option value="否">否</Select.Option>
                </Select>
              </Form.Item>
              <Form.Item
                name="legacyIssueSolution"
                label={hasLegacy === '是' ? '遗留问题处理方案（必填）' : '遗留问题处理方案'}
                style={{ marginBottom: 0, width: 560 }}
              >
                <Input.TextArea
                  rows={3}
                  maxLength={1000}
                  showCount
                  disabled={hasLegacy === '否'}
                  placeholder={hasLegacy === '否' ? '“是否有遗留问题”选择“否”时无需填写' : '请输入遗留问题处理方案（1000 字以内）'}
                />
              </Form.Item>
            </Space>
          </Space>
        </Form>
      </Modal>
      <Modal
        title="修改关注标识"
        open={!!focusEditRecord}
        onCancel={() => { setFocusEditRecord(null); setFocusEditValue(undefined); }}
        destroyOnHidden
        footer={<Space><Button type="primary" onClick={handleFocusSave}>保存</Button><Button onClick={() => { setFocusEditRecord(null); setFocusEditValue(undefined); }}>取消</Button></Space>}
      >
        <Select style={{ width: '100%', marginTop: 12 }} value={focusEditValue} onChange={setFocusEditValue} placeholder="请选择关注标识">
          {ADJUST_TYPE_OPTIONS.map(s => <Select.Option key={s} value={s}>{s}</Select.Option>)}
        </Select>
      </Modal>
      <ImportResultModal open={!!importResult} result={importResult} onClose={() => setImportResult(null)} />
    </SemiDataPage>
  );
}
