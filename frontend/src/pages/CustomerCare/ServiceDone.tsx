import React, { useState, useEffect, useCallback, useRef } from 'react';
import { App, Card, Form, Input, Select, Button, Space, Modal, DatePicker } from '../../components/SemiAntCompat';
import { IconSearch, IconExport, IconImport, IconDownload, IconDelete, IconPlus } from '@douyinfe/semi-icons';
import { Button as SemiButton, DatePicker as SemiDatePicker, Input as SemiInput, Select as SemiSelect } from '@douyinfe/semi-ui';
import type { ColumnsType } from '../../components/SemiAntCompat';
import dayjs from 'dayjs';
import type { Dayjs } from 'dayjs';
import {
  listServiceDone, addServiceDone, updateServiceDone, deleteServiceDone,
  exportServiceDone, downloadDoneTemplate, importServiceDone,
} from '../../api/customerServiceDone';
import { submitWeek } from '../../api/weeklyReport';
import useWeeklySubmitStatus from '../../hooks/useWeeklySubmitStatus';
import { useCanWriteRow, usePermission } from '../../contexts/PermissionContext';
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

type DoneRecord = any;

const SERVICE_TYPES = ['回访', '巡检', '问题追踪记录表', '服务报告'];
const METHODS = ['现场', '远程'];
const FOCUS_OPTIONS = ['本周新增', '历史完成'];

const defaultWidths: Record<string, number> = {
  focus: 100, responsible: 100, customerName: 180, serviceType: 130,
  completionMethod: 100, completionTime: 120, contact: 140,
  visitEmailFeedbackTime: 160, remainingIssues: 240, operation: 80,
};

type DoneFilterState = {
  customerName: string;
  responsible: string;
  serviceType?: string;
  focus?: string;
  dateRange?: any[];
};

const initialFilters: DoneFilterState = {
  customerName: '',
  responsible: '',
  serviceType: undefined,
  focus: undefined,
  dateRange: undefined,
};

export default function ServiceDone() {
  const { modal, message } = App.useApp();
  const { submitted: weekSubmitted, refreshSubmitStatus, markSubmitted } = useWeeklySubmitStatus('customer_service');
  const { canDelete } = usePermission();
  const canWriteRow = useCanWriteRow();
  const [modalForm] = Form.useForm();
  const [dataSource, setDataSource] = useState<DoneRecord[]>([]);
  const [total, setTotal] = useState(0);
  const [loading, setLoading] = useState(false);
  const [pageNum, setPageNum] = useState(1);
  const [pageSize, setPageSize] = useState(20);
  const [modalOpen, setModalOpen] = useState(false);
  const [currentRecord, setCurrentRecord] = useState<DoneRecord | null>(null);
  const [searchParams, setSearchParams] = useState<Record<string, any>>({});
  const [filters, setFilters] = useState<DoneFilterState>(initialFilters);
  const [selectedRowKeys, setSelectedRowKeys] = useState<React.Key[]>([]);

  const [colWidths, setColWidths] = useState<Record<string, number>>(() => {
    try {
      const saved = localStorage.getItem('crm_service_done_col_widths');
      return saved ? { ...defaultWidths, ...JSON.parse(saved) } : defaultWidths;
    } catch { return defaultWidths; }
  });

  const searchCardRef = useRef<HTMLDivElement>(null);
  const [searchBarH, setSearchBarH] = useState(72);

  useEffect(() => {
    const el = searchCardRef.current;
    if (!el) return;
    const ro = new ResizeObserver(() => setSearchBarH(el.offsetHeight));
    ro.observe(el);
    setSearchBarH(el.offsetHeight);
    return () => ro.disconnect();
  }, []);

  const handleResize = useCallback(
    (key: string) => (_: any, { size }: { size: { width: number } }) => {
      setColWidths(prev => {
        const next = { ...prev, [key]: Math.max(size.width, 60) };
        localStorage.setItem('crm_service_done_col_widths', JSON.stringify(next));
        return next;
      });
    }, []
  );

  const fetchData = useCallback((params: Record<string, any> = searchParams) => {
    setLoading(true);
    listServiceDone({ pageNum, pageSize, ...params })
      .then(res => { setDataSource(res.rows); setTotal(res.total); })
      .finally(() => { setLoading(false); refreshSubmitStatus(); });
  }, [pageNum, pageSize, searchParams, refreshSubmitStatus]);

  useEffect(() => { fetchData(); }, [fetchData]);

  const handleSearch = () => {
    const params: Record<string, any> = {};
    if (filters.customerName.trim()) params.customerName = filters.customerName.trim();
    if (filters.responsible.trim()) params.responsible = filters.responsible.trim();
    if (filters.serviceType) params.serviceType = filters.serviceType;
    if (filters.focus) params.focus = filters.focus;
    if (filters.dateRange?.[0]) params.beginCompletionTime = dayjs(filters.dateRange[0]).format('YYYY-MM-DD');
    if (filters.dateRange?.[1]) params.endCompletionTime = dayjs(filters.dateRange[1]).format('YYYY-MM-DD');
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
    const blob = await exportServiceDone(searchParams, ids);
    triggerDownload(blob as unknown as Blob, ids ? `客户服务已完成_选中${ids.length}条.xlsx` : '客户服务已完成数据.xlsx');
  };

  const handleTemplateExport = async () => {
    const blob = await downloadDoneTemplate();
    triggerDownload(blob as unknown as Blob, '客户服务已完成导入模板.xlsx');
  };

  const handleImport = () => fileInputRef.current?.click();

  const handleFileChange = async (e: React.ChangeEvent<HTMLInputElement>) => {
    const file = e.target.files?.[0];
    if (!file) return;
    const fd = new FormData();
    fd.append('file', file);
    e.target.value = '';
    try {
      const res = await importServiceDone(fd);
      setImportResult(res.data);
      fetchData();
    } catch (err: any) {
      message.error(getImportErrorMessage(err, '导入失败'));
    }
  };

  const openAddModal = () => {
    setCurrentRecord(null);
    modalForm.resetFields();
    setModalOpen(true);
  };

  const openEditModal = (record: DoneRecord) => {
    setCurrentRecord(record);
    modalForm.setFieldsValue({
      ...record,
      completionTime: record.completionTime ? dayjs(record.completionTime) : null,
      visitEmailFeedbackTime: record.visitEmailFeedbackTime ? dayjs(record.visitEmailFeedbackTime) : null,
    });
    setModalOpen(true);
  };

  const closeModal = () => { setModalOpen(false); setCurrentRecord(null); modalForm.resetFields(); };

  const handleSave = async () => {
    const values = modalForm.getFieldsValue();
    const payload = {
      ...currentRecord,
      ...values,
      completionTime: values.completionTime ? dayjs(values.completionTime).format('YYYY-MM-DD') : null,
      visitEmailFeedbackTime: values.visitEmailFeedbackTime ? dayjs(values.visitEmailFeedbackTime).format('YYYY-MM-DD') : null,
    };
    if (currentRecord?.id) {
      await updateServiceDone(payload);
      message.success('保存成功');
    } else {
      await addServiceDone(payload);
      message.success('新增成功');
    }
    closeModal();
    fetchData();
  };

  const handleSubmitWeek = () => {
    modal.confirm({
      title: '提交本周数据',
      content: '是否提交本周数据至上级，提交代表本周数据确认已修改无误',
      okText: '是', cancelText: '否',
      onOk() {
        return submitWeek('customer_service').then(() => {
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
        return deleteServiceDone(ids).then(() => {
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

  const columns: ColumnsType<DoneRecord> = [
    col('focus', '关注标识'),
    col('responsible', '客户经理'),
    col('customerName', '客户名称'),
    col('serviceType', '服务类型'),
    col('completionMethod', '完成方式'),
    col('completionTime', '完成时间'),
    col('contact', '客户对接人'),
    col('visitEmailFeedbackTime', '回访邮件反馈时间'),
    col('remainingIssues', '遗留事项'),
    {
      title: '操作',
      dataIndex: 'operation',
      key: 'operation',
      width: colWidths.operation,
      fixed: 'right',
      render: (_: any, record: DoneRecord) => (
        canWriteRow(record.responsibleUserId) ? (
          <SemiButton theme="borderless" size="small" type="primary" onClick={() => openEditModal(record)}>修改</SemiButton>
        ) : null
      ),
    },
  ];

  const totalWidth = Object.values(colWidths).reduce((a, b) => a + b, 0);
  const {
    freezeOptions,
    frozenColumnKeys,
    draftFrozenColumnKeys,
    setDraftFrozenColumnKeys,
    confirmFrozenColumns,
  } = useColumnFreeze<DoneRecord>('crm_customer_care_done_freeze_columns', columns);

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
          <SemiFilterItem label="服务类型">
            <SemiSelect
              placeholder="全部"
              showClear
              value={filters.serviceType}
              onChange={(value) => setFilters((prev) => ({ ...prev, serviceType: normalizeSemiValue(value) }))}
              optionList={SERVICE_TYPES.map((value) => ({ label: value, value }))}
            />
          </SemiFilterItem>
          <SemiFilterItem label="关注标识">
            <SemiSelect
              placeholder="全部"
              showClear
              value={filters.focus}
              onChange={(value) => setFilters((prev) => ({ ...prev, focus: normalizeSemiValue(value) }))}
              optionList={FOCUS_OPTIONS.map((value) => ({ label: value, value }))}
            />
          </SemiFilterItem>
          <SemiFilterItem label="完成时间">
            <SemiDatePicker
              type="dateRange"
              value={filters.dateRange}
              onChange={(value) => setFilters((prev) => ({ ...prev, dateRange: Array.isArray(value) ? value : undefined }))}
            />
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
        <FreezableTable<DoneRecord>
          sticky={{ offsetHeader: searchBarH + 8 }}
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
        title={currentRecord ? '修改客户服务已完成' : '新增客户服务已完成'}
        open={modalOpen}
        onCancel={closeModal}
        width={600}
        destroyOnHidden
        footer={<Space><Button type="primary" onClick={handleSave}>保存</Button><Button onClick={closeModal}>取消</Button></Space>}
      >
        <Form form={modalForm} layout="vertical" style={{ marginTop: 16 }}>
          <Space direction="vertical" size="middle" style={{ width: '100%' }}>
            <Space size="middle" wrap style={{ width: '100%' }}>
              <Form.Item name="customerName" label="客户名称" style={{ marginBottom: 0, width: 250 }}>
                <Input />
              </Form.Item>
              <Form.Item name="responsible" label="客户经理" style={{ marginBottom: 0, width: 200 }}>
                <Input disabled={!!currentRecord} />
              </Form.Item>
            </Space>
            <Space size="middle" wrap style={{ width: '100%' }}>
              <Form.Item name="focus" label="关注标识" style={{ marginBottom: 0, width: 180 }}>
                <Select placeholder="请选择" allowClear>
                  {FOCUS_OPTIONS.map(f => <Select.Option key={f} value={f}>{f}</Select.Option>)}
                </Select>
              </Form.Item>
              <Form.Item name="serviceType" label="服务类型" style={{ marginBottom: 0, width: 180 }}>
                <Select placeholder="请选择">
                  {SERVICE_TYPES.map(t => <Select.Option key={t} value={t}>{t}</Select.Option>)}
                </Select>
              </Form.Item>
              <Form.Item name="completionMethod" label="完成方式" style={{ marginBottom: 0, width: 140 }}>
                <Select placeholder="请选择">
                  {METHODS.map(m => <Select.Option key={m} value={m}>{m}</Select.Option>)}
                </Select>
              </Form.Item>
            </Space>
            <Space size="middle" wrap style={{ width: '100%' }}>
              <Form.Item name="completionTime" label="完成时间" style={{ marginBottom: 0, width: 200 }}>
                <DatePicker
                  style={{ width: '100%' }}
                  disabledDate={(current: Dayjs) => current.startOf('day').isAfter(dayjs().startOf('day'))}
                />
              </Form.Item>
              <Form.Item name="contact" label="客户对接人" style={{ marginBottom: 0, width: 200 }}>
                <Input />
              </Form.Item>
            </Space>
            <Space size="middle" wrap style={{ width: '100%' }}>
              <Form.Item name="visitEmailFeedbackTime" label="回访邮件反馈时间" style={{ marginBottom: 0, width: 200 }}>
                <DatePicker style={{ width: '100%' }} />
              </Form.Item>
              <Form.Item name="remainingIssues" label="遗留事项" style={{ marginBottom: 0, width: 360 }}>
                <Input.TextArea rows={3} maxLength={1000} placeholder="请输入遗留事项（最多1000字）" />
              </Form.Item>
            </Space>
          </Space>
        </Form>
      </Modal>
      <ImportResultModal open={!!importResult} result={importResult} onClose={() => setImportResult(null)} />
    </SemiDataPage>
  );
}
