import { filterValues } from '../../utils/listFilters';
import ManagerFilter from '../../components/ManagerFilter';
import useRecordSort from '../../hooks/useRecordSort';
import React, { useState, useEffect, useCallback, useRef } from 'react';
import { App, Card, Form, Input, Select, Button, Table, Space, Modal, InputNumber, Tooltip } from '../../components/SemiAntCompat';
import { IconSearch, IconExport, IconImport, IconDownload, IconDelete, IconPlus } from '@douyinfe/semi-icons';
import { Button as SemiButton, Input as SemiInput, Select as SemiSelect } from '@douyinfe/semi-ui';
import type { ColumnsType } from '../../components/SemiAntCompat';
import {
  listCustomerServices, updateCustomerService, addCustomerService,
  exportCustomerServices, downloadServiceTemplate, importCustomerServices, deleteCustomerServices,
  previewCustomerServiceTasks, generateCustomerServiceTasks,
} from '../../api/customerService';
import { usePermission } from '../../contexts/PermissionContext';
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
import { renderCompletionCountTag } from './completionTag';

type ServiceRecord = any;

const gradeOptions = ['标准级', '重要级', '核心级'];

const defaultWidths: Record<string, number> = {
  responsible: 100, customerName: 150, customerGrade: 90,
  visitFreq: 90, visitDoneCount: 120,
  inspectionFreq: 90, inspectionDoneCount: 120,
  issueTrackingFreq: 130, issueTrackingDoneCount: 160,
  serviceReportFreq: 110, serviceReportDoneCount: 140,
  taskConfirmed: 110, remark: 150, operation: 80,
};

type ServiceFilterState = {
  customerName: string;
  responsible: string;
  customerGrade?: string;
  serviceYear: string;
};

const initialFilters: ServiceFilterState = {
  customerName: '',
  responsible: '',
  customerGrade: undefined,
  serviceYear: '',
};

export default function ServiceList() {
  const { modal, message } = App.useApp();
  const { roleLevel } = usePermission();
  const isAdmin = ['admin', 'sysadmin', 'data_entry'].includes(roleLevel);
  const [modalForm] = Form.useForm();
  const [dataSource, setDataSource] = useState<ServiceRecord[]>([]);
  const [total, setTotal] = useState(0);
  const [loading, setLoading] = useState(false);
  const [pageNum, setPageNum] = useState(1);
  const [pageSize, setPageSize] = useState(20);
  const sorting = useRecordSort(() => setPageNum(1));
  const [modalOpen, setModalOpen] = useState(false);
  const [modalMode, setModalMode] = useState<'add' | 'edit'>('edit');
  const [currentRecord, setCurrentRecord] = useState<ServiceRecord | null>(null);
  const [searchParams, setSearchParams] = useState<Record<string, any>>({});
  const [filters, setFilters] = useState<ServiceFilterState>(initialFilters);
  const [selectedRowKeys, setSelectedRowKeys] = useState<React.Key[]>([]);

  const [colWidths, setColWidths] = useState<Record<string, number>>(() => {
    try {
      const saved = localStorage.getItem('crm_customer_service_col_widths');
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
        localStorage.setItem('crm_customer_service_col_widths', JSON.stringify(next));
        return next;
      });
    }, []
  );

  const fetchData = useCallback((params: Record<string, any> = searchParams) => {
    const isCurrent = sorting.beginRequest();
    setLoading(true);
    listCustomerServices({ ...sorting.query, pageNum, pageSize, ...params })
      .then(res => { if (!isCurrent()) return; setDataSource(res.rows); setTotal(res.total); })
      .catch(() => {})
      .finally(() => { if (isCurrent()) setLoading(false); });
  }, [sorting.query, sorting.beginRequest, pageNum, pageSize, searchParams]);

  useEffect(() => { fetchData(); }, [fetchData]);

  const handleSearch = () => {
    const params: Record<string, any> = {};
    if (filters.customerName.trim()) params.customerName = filters.customerName.trim();
    params['params[dataScope]'] = filters.responsible ? `user:${filters.responsible}` : undefined;
    if (filters.customerGrade) params.customerGrade = filters.customerGrade;
    if (filters.serviceYear) params.serviceYear = filters.serviceYear;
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
    const blob = await exportCustomerServices(searchParams, ids);
    triggerDownload(blob as unknown as Blob, ids ? `客户服务数据_选中${ids.length}条.xlsx` : '客户服务数据.xlsx');
  };

  const handleTemplateExport = async () => {
    const blob = await downloadServiceTemplate();
    triggerDownload(blob as unknown as Blob, '客户服务导入模板.xlsx');
  };

  const handleImport = () => fileInputRef.current?.click();

  const previewText = (data: any) =>
    `服务要求 ${data.requirementCount ?? 0} 条，计划任务 ${data.desiredTaskCount ?? 0} 条；` +
    `已关联 ${data.alreadyLinkedCount ?? 0} 条，待关联历史完成记录 ${data.linkableCount ?? 0} 条` +
    `（补入未生成计划 ${data.linkMissingCount ?? 0} 条，替换已有空任务 ${data.replaceExistingCount ?? 0} 条）；` +
    `本次生成可激活 ${data.pendingTaskCount ?? 0} 条，本次生成未激活 ${data.futureTaskCount ?? 0} 条；` +
    `无法自动关联 ${data.unableToLinkCount ?? data.unmatchedCount ?? 0} 条` +
    `（无对应年度计划 ${data.unmatchedNoPlanCount ?? 0} 条，超过年度计划频次 ${data.unmatchedExcessCount ?? 0} 条，` +
    `对应计划已完成 ${data.unmatchedOccupiedCount ?? 0} 条）。`;

  const handleTaskPreview = async () => {
    if (filterValues(filters.serviceYear).length !== 1) { message.warning('请先选择一个服务年度再预览任务'); return; }
    const res = await previewCustomerServiceTasks(Number(filterValues(filters.serviceYear)[0]));
    modal.info({ title: `${filterValues(filters.serviceYear)[0]} 年任务预览`, content: previewText(res.data) });
  };

  const handleTaskGenerate = async () => {
    if (filterValues(filters.serviceYear).length !== 1) { message.warning('请先选择一个服务年度再生成任务'); return; }
    const preview = await previewCustomerServiceTasks(Number(filterValues(filters.serviceYear)[0]));
    modal.confirm({
      title: `生成 ${filterValues(filters.serviceYear)[0]} 年客户服务任务`,
      content: `${previewText(preview.data)} 未自动关联的历史记录会原样保留；正式生成还会按今天重新计算该年度已完成数据的关注标识。确认正式生成？`,
      okText: '正式生成',
      cancelText: '取消',
      onOk: async () => {
        const res = await generateCustomerServiceTasks(Number(filterValues(filters.serviceYear)[0]));
        message.success(`生成完成：确认 ${res.data.confirmedRequirementCount ?? 0} 条要求，新增 ${res.data.createdCount ?? 0} 条，关联 ${res.data.linkedCount ?? 0} 条，重算关注标识 ${res.data.focusRecalculatedCount ?? 0} 条`);
        fetchData();
      },
    });
  };

  const handleFileChange = async (e: React.ChangeEvent<HTMLInputElement>) => {
    const file = e.target.files?.[0];
    if (!file) return;
    const fd = new FormData();
    fd.append('file', file);
    e.target.value = '';
    try {
      const res = await importCustomerServices(fd);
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
    modalForm.setFieldsValue({ serviceYear: new Date().getFullYear() });
    setModalOpen(true);
  };

  const closeModal = () => { setModalOpen(false); setCurrentRecord(null); modalForm.resetFields(); };

  const openEditModal = (record: ServiceRecord) => {
    setModalMode('edit');
    setCurrentRecord(record);
    modalForm.resetFields();
    modalForm.setFieldsValue(record);
    setModalOpen(true);
  };

  const handleSave = async () => {
    const values = await modalForm.validateFields();
    if (modalMode === 'add') {
      await addCustomerService(values);
      message.success('新增成功');
    } else {
      await updateCustomerService({ id: currentRecord.id, ...values });
      message.success('保存成功');
    }
    closeModal();
    fetchData();
  };

  const handleDelete = () => {
    if (!selectedRowKeys.length) { message.warning('请先选择要删除的记录'); return; }
    const ids = [...selectedRowKeys] as number[];
    modal.confirm({
      title: '确认删除',
      content: `确认删除选中的 ${ids.length} 条记录？此操作不可恢复。`,
      okText: '删除', okButtonProps: { danger: true }, cancelText: '取消',
      onOk() {
        return deleteCustomerServices(ids).then(() => {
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

  const columns: ColumnsType<ServiceRecord> = [
    col('responsible', '客户经理'),
    col('customerName', '客户名称'),
    col('customerGrade', '客户分级'),
    col('visitFreq', '回访频率', { align: 'center' }),
    col('visitDoneCount', '回访已完成次数', { align: 'center', render: (_: any, r: any) => renderCompletionCountTag(r.visitFreq, r.visitDoneCount) }),
    col('inspectionFreq', '巡检频率', { align: 'center' }),
    col('inspectionDoneCount', '巡检已完成次数', { align: 'center', render: (_: any, r: any) => renderCompletionCountTag(r.inspectionFreq, r.inspectionDoneCount) }),
    col('issueTrackingFreq', '问题追踪记录表', { align: 'center' }),
    col('issueTrackingDoneCount', '问题追踪记录表已完成次数', { align: 'center', render: (_: any, r: any) => renderCompletionCountTag(r.issueTrackingFreq, r.issueTrackingDoneCount) }),
    col('serviceReportFreq', '服务报告(年)', { align: 'center' }),
    col('serviceReportDoneCount', '服务报告已完成次数', { align: 'center', render: (_: any, r: any) => renderCompletionCountTag(r.serviceReportFreq, r.serviceReportDoneCount) }),
    col('taskConfirmed', '任务下发情况', {
      key: 'taskConfirmed', dataIndex: 'taskDispatchSummary', sortable: false,
      render: (value: string) => (
        <Tooltip style={{ maxWidth: 'none' }} title={<div style={{ whiteSpace: 'pre' }}>{value || '-'}</div>}>
          <div tabIndex={0} style={{ whiteSpace: 'pre', overflow: 'hidden', textOverflow: 'ellipsis', maxHeight: 28, lineHeight: '14px' }}>{value || '-'}</div>
        </Tooltip>
      ),
    }),
    col('remark', '备注', { ellipsis: true }),
    ...(isAdmin ? [{ title: '操作', key: 'operation', width: 80, fixed: 'right' as const,
      render: (_: any, record: ServiceRecord) => <SemiButton theme="borderless" size="small" type="primary" onClick={() => openEditModal(record)}>修改</SemiButton>,
    }] : []),
  ];
  const {
    freezeOptions,
    frozenColumnKeys,
    draftFrozenColumnKeys,
    setDraftFrozenColumnKeys,
    confirmFrozenColumns,
  } = useColumnFreeze<ServiceRecord>('crm_customer_care_service_freeze_columns', columns);

  const totalWidth = Object.values(colWidths).reduce((a, b) => a + b, 0) + 80;

  const currentYear = new Date().getFullYear();
  const yearOptions = Array.from({ length: 5 }, (_, i) => currentYear - 2 + i);

  return (
    <SemiDataPage>
      <input ref={fileInputRef} type="file" accept=".xlsx,.xls" style={{ display: 'none' }} onChange={handleFileChange} />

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
          <SemiFilterItem label="客户经理">
            <ManagerFilter value={filters.responsible} onChange={(value) => setFilters((prev) => ({ ...prev, responsible: value }))} />
          </SemiFilterItem>
          <SemiFilterItem label="客户分级" name="customerGrade">
            <SemiSelect
              placeholder="全部"
              showClear
              value={filters.customerGrade}
              onChange={(value) => setFilters((prev) => ({ ...prev, customerGrade: normalizeSemiValue(value) }))}
              optionList={gradeOptions.map((value) => ({ label: value, value }))}
            />
          </SemiFilterItem>
          <SemiFilterItem label="服务年度" name="serviceYear">
            <SemiSelect
              value={filters.serviceYear}
              onChange={(value) => setFilters((prev) => ({ ...prev, serviceYear: String(value || '') }))}
              optionList={yearOptions.map((value) => ({ label: String(value), value }))}
            />
          </SemiFilterItem>
        </SemiFilterGrid>
        <SemiToolbar
          actions={
            <>
              <SemiButton theme="solid" type="primary" icon={<IconSearch />} onClick={handleSearch}>查询</SemiButton>
              {isAdmin && (
                <>
                  <SemiButton theme="light" type="secondary" icon={<IconPlus />} onClick={openAddModal}>新增</SemiButton>
                  <SemiButton theme="light" type="secondary" icon={<IconExport />} onClick={handleExport}>导出</SemiButton>
                  <SemiButton theme="light" type="secondary" icon={<IconDownload />} onClick={handleTemplateExport}>模板导出</SemiButton>
                  <SemiButton theme="light" type="secondary" icon={<IconImport />} onClick={handleImport}>数据导入</SemiButton>
                  <SemiButton theme="light" type="secondary" onClick={handleTaskPreview}>任务预览</SemiButton>
                  <SemiButton theme="light" type="secondary" onClick={handleTaskGenerate}>正式生成任务</SemiButton>
                  <SemiButton theme="light" type="danger" icon={<IconDelete />} disabled={!selectedRowKeys.length} onClick={handleDelete}>删除</SemiButton>
                </>
              )}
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
        <FreezableTable<ServiceRecord> recordSort={sorting}
          sticky={{ offsetHeader: searchBarH + 6 }}
          rowSelection={isAdmin ? { selectedRowKeys, onChange: setSelectedRowKeys } : undefined}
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
        title={modalMode === 'add' ? '新增客户服务要求' : '修改客户服务要求'}
        open={modalOpen}
        onCancel={closeModal}
        width={700}
        destroyOnHidden
        footer={<Space><Button type="primary" onClick={handleSave}>保存</Button><Button onClick={closeModal}>取消</Button></Space>}
      >
        <Form form={modalForm} layout="vertical" style={{ marginTop: 16 }}>
          <Space direction="vertical" size="middle" style={{ width: '100%' }}>
            <Space size="middle" wrap style={{ width: '100%' }}>
              <Form.Item name="customerName" label="客户名称" style={{ marginBottom: 0, width: 280 }}>
                <Input disabled={modalMode === 'edit'} />
              </Form.Item>
              <Form.Item name="responsible" label="客户经理" rules={[{ required: true, message: '请填写客户经理' }]} style={{ marginBottom: 0, width: 200 }}>
                <Input />
              </Form.Item>
              <Form.Item name="customerGrade" label="客户分级" style={{ marginBottom: 0, width: 120 }}>
                <Select>
                  {gradeOptions.map(g => <Select.Option key={g} value={g}>{g}</Select.Option>)}
                </Select>
              </Form.Item>
            </Space>
            <Space size="middle" wrap style={{ width: '100%' }}>
              <Form.Item name="visitFreq" label="回访频率" style={{ marginBottom: 0, width: 120 }}>
                <InputNumber min={0} max={4} precision={0} style={{ width: '100%' }} />
              </Form.Item>
              <Form.Item name="inspectionFreq" label="巡检频率" style={{ marginBottom: 0, width: 120 }}>
                <InputNumber min={0} max={4} precision={0} style={{ width: '100%' }} />
              </Form.Item>
              <Form.Item name="issueTrackingFreq" label="问题追踪记录表" style={{ marginBottom: 0, width: 140 }}>
                <InputNumber min={0} max={4} precision={0} style={{ width: '100%' }} />
              </Form.Item>
              <Form.Item name="serviceReportFreq" label="服务报告(年)" style={{ marginBottom: 0, width: 120 }}>
                <InputNumber min={0} max={4} precision={0} style={{ width: '100%' }} />
              </Form.Item>
            </Space>
            <Space size="middle" wrap style={{ width: '100%' }}>
              <Form.Item name="serviceYear" label="服务年度" style={{ marginBottom: 0, width: 120 }}>
                <InputNumber disabled={modalMode === 'edit'} style={{ width: '100%' }} />
              </Form.Item>
              <Form.Item name="remark" label="备注" style={{ marginBottom: 0, width: 440 }}>
                <Input.TextArea rows={2} maxLength={500} />
              </Form.Item>
            </Space>
          </Space>
        </Form>
      </Modal>
      <ImportResultModal open={!!importResult} result={importResult} onClose={() => setImportResult(null)} />
    </SemiDataPage>
  );
}
