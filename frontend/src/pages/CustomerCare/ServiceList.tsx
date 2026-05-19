import React, { useState, useEffect, useCallback, useRef } from 'react';
import { App, Card, Form, Input, Select, Button, Table, Space, Modal, InputNumber } from '../../components/SemiAntCompat';
import { IconSearch, IconExport, IconImport, IconDownload, IconDelete, IconPlus } from '@douyinfe/semi-icons';
import { Button as SemiButton, Input as SemiInput, Select as SemiSelect } from '@douyinfe/semi-ui';
import type { ColumnsType } from '../../components/SemiAntCompat';
import {
  listCustomerServices, updateCustomerService, addCustomerService,
  exportCustomerServices, downloadServiceTemplate, importCustomerServices, deleteCustomerServices,
} from '../../api/customerService';
import ImportResultModal, { ImportResult } from '../../components/ImportResultModal';
import { getImportErrorMessage } from '../../utils/importError';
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
  remark: 150,
};

type ServiceFilterState = {
  customerName: string;
  responsible: string;
  customerGrade?: string;
  serviceYear: number;
};

const initialFilters: ServiceFilterState = {
  customerName: '',
  responsible: '',
  customerGrade: undefined,
  serviceYear: new Date().getFullYear(),
};

export default function ServiceList() {
  const { modal, message } = App.useApp();
  const [modalForm] = Form.useForm();
  const [dataSource, setDataSource] = useState<ServiceRecord[]>([]);
  const [total, setTotal] = useState(0);
  const [loading, setLoading] = useState(false);
  const [pageNum, setPageNum] = useState(1);
  const [pageSize, setPageSize] = useState(20);
  const [modalOpen, setModalOpen] = useState(false);
  const [modalMode, setModalMode] = useState<'add' | 'edit'>('edit');
  const [currentRecord, setCurrentRecord] = useState<ServiceRecord | null>(null);
  const [searchParams, setSearchParams] = useState<Record<string, any>>({ serviceYear: new Date().getFullYear() });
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
    setLoading(true);
    listCustomerServices({ pageNum, pageSize, ...params })
      .then(res => { setDataSource(res.rows); setTotal(res.total); })
      .finally(() => setLoading(false));
  }, [pageNum, pageSize, searchParams]);

  useEffect(() => { fetchData(); }, [fetchData]);

  const handleSearch = () => {
    const params: Record<string, any> = {};
    if (filters.customerName.trim()) params.customerName = filters.customerName.trim();
    if (filters.responsible.trim()) params.responsible = filters.responsible.trim();
    if (filters.customerGrade) params.customerGrade = filters.customerGrade;
    params.serviceYear = filters.serviceYear || new Date().getFullYear();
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
      message.error(getImportErrorMessage(err, '导入失败'));
    }
  };

  const openAddModal = () => {
    setModalMode('add');
    setCurrentRecord(null);
    modalForm.resetFields();
    modalForm.setFieldsValue({ serviceYear: new Date().getFullYear() });
    setModalOpen(true);
  };

  const openEditModal = (record: ServiceRecord) => {
    setModalMode('edit');
    setCurrentRecord(record);
    modalForm.setFieldsValue({ ...record });
    setModalOpen(true);
  };

  const closeModal = () => { setModalOpen(false); setCurrentRecord(null); modalForm.resetFields(); };

  const handleSave = async () => {
    const values = modalForm.getFieldsValue();
    if (modalMode === 'add') {
      await addCustomerService(values);
      message.success('新增成功');
    } else {
      await updateCustomerService({ ...currentRecord, ...values });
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
    col('remark', '备注', { ellipsis: true }),
    {
      title: '操作', width: 80, fixed: 'right',
      render: (_: any, record: ServiceRecord) => (
        <div className="semi-contract-row-actions">
          <SemiButton theme="borderless" size="small" type="primary" onClick={() => openEditModal(record)}>修改</SemiButton>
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
  } = useColumnFreeze<ServiceRecord>('crm_customer_care_service_freeze_columns', columns);

  const totalWidth = Object.values(colWidths).reduce((a, b) => a + b, 0) + 80;

  const currentYear = new Date().getFullYear();
  const yearOptions = Array.from({ length: 5 }, (_, i) => currentYear - 2 + i);

  return (
    <SemiDataPage>
      <input ref={fileInputRef} type="file" accept=".xlsx,.xls" style={{ display: 'none' }} onChange={handleFileChange} />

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
          <SemiFilterItem label="客户经理">
            <SemiInput
              placeholder="请输入客户经理"
              showClear
              value={filters.responsible}
              onChange={(value) => setFilters((prev) => ({ ...prev, responsible: value }))}
            />
          </SemiFilterItem>
          <SemiFilterItem label="客户分级">
            <SemiSelect
              placeholder="全部"
              showClear
              value={filters.customerGrade}
              onChange={(value) => setFilters((prev) => ({ ...prev, customerGrade: normalizeSemiValue(value) }))}
              optionList={gradeOptions.map((value) => ({ label: value, value }))}
            />
          </SemiFilterItem>
          <SemiFilterItem label="服务年度">
            <SemiSelect
              value={filters.serviceYear}
              onChange={(value) => setFilters((prev) => ({ ...prev, serviceYear: Number(value) || currentYear }))}
              optionList={yearOptions.map((value) => ({ label: String(value), value }))}
            />
          </SemiFilterItem>
        </SemiFilterGrid>
        <SemiToolbar
          actions={
            <>
              <SemiButton theme="solid" type="primary" icon={<IconSearch />} onClick={handleSearch}>查询</SemiButton>
              <SemiButton theme="light" type="secondary" icon={<IconPlus />} onClick={openAddModal}>新增</SemiButton>
              <SemiButton theme="light" type="secondary" icon={<IconExport />} onClick={handleExport}>导出</SemiButton>
              <SemiButton theme="light" type="secondary" icon={<IconDownload />} onClick={handleTemplateExport}>模板导出</SemiButton>
              <SemiButton theme="light" type="secondary" icon={<IconImport />} onClick={handleImport}>数据导入</SemiButton>
              <SemiButton theme="light" type="danger" icon={<IconDelete />} disabled={!selectedRowKeys.length} onClick={handleDelete}>删除</SemiButton>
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
        <FreezableTable<ServiceRecord>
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
                <Input />
              </Form.Item>
              <Form.Item name="responsible" label="客户经理" style={{ marginBottom: 0, width: 200 }}>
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
                <InputNumber min={0} style={{ width: '100%' }} />
              </Form.Item>
              <Form.Item name="inspectionFreq" label="巡检频率" style={{ marginBottom: 0, width: 120 }}>
                <InputNumber min={0} style={{ width: '100%' }} />
              </Form.Item>
              <Form.Item name="issueTrackingFreq" label="问题追踪记录表" style={{ marginBottom: 0, width: 140 }}>
                <InputNumber min={0} style={{ width: '100%' }} />
              </Form.Item>
              <Form.Item name="serviceReportFreq" label="服务报告(年)" style={{ marginBottom: 0, width: 120 }}>
                <InputNumber min={0} style={{ width: '100%' }} />
              </Form.Item>
            </Space>
            <Space size="middle" wrap style={{ width: '100%' }}>
              <Form.Item name="serviceYear" label="服务年度" style={{ marginBottom: 0, width: 120 }}>
                <InputNumber style={{ width: '100%' }} />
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
