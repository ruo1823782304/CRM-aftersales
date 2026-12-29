import ManagerFilter from '../../components/ManagerFilter';
import useRecordSort from '../../hooks/useRecordSort';
import React, { useState, useEffect, useCallback, useRef } from 'react';
import { App, Form, Input, InputNumber, Select, Button, Space, Modal, DatePicker } from '../../components/SemiAntCompat';
import { Segmented } from 'antd';
import { IconSearch, IconExport, IconImport, IconDownload, IconDelete, IconPlus } from '@douyinfe/semi-icons';
import { Button as SemiButton, Input as SemiInput, Select as SemiSelect } from '@douyinfe/semi-ui';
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
import { showImportError } from '../../utils/importError';
import ColumnFreezeControl, { useColumnFreeze } from '../../components/ColumnFreezeControl';
import FreezableTable from '../../components/FreezableTable';
import {
  SemiDataPage,
  SemiFilterGrid,
  SemiFilterItem,
  SemiStickyFilter,
  SemiTableCard,
  SemiToolbar,
} from '../../components/SemiDataPage';

type DoneRecord = any;

const SERVICE_TYPES = ['回访', '巡检', '服务报告', '问题追踪记录表'];
const METHODS = ['现场', '远程'];
const FOCUS_OPTIONS = ['本周新增', '历史完成', '预计下周完成', '预计本月完成', '预计下月完成', '预计本季完成'];
const TASK_STATUS_OPTIONS = ['未激活', '待完成', '已完成', '已超期'];
const PLAN_YEAR_OPTIONS = Array.from({ length: 9000 }, (_, index) => {
  const value = 9999 - index;
  return { label: String(value), value };
});
const COMPLETED_FOCUSES = new Set(['本周新增', '历史完成']);
const isCompletedFocus = (value: unknown) => COMPLETED_FOCUSES.has(String(value ?? ''));

const shanghaiToday = () => dayjs(new Intl.DateTimeFormat('sv-SE', { timeZone: 'Asia/Shanghai' }).format(new Date()));
export function expectedServiceCompletionTime(focus: string, today = shanghaiToday()) {
  switch (focus) {
    case '预计下周完成': return today.subtract((today.day() + 6) % 7, 'day').add(11, 'day');
    case '预计本月完成': return today.endOf('month');
    case '预计下月完成': return today.add(1, 'month').endOf('month');
    case '预计本季完成': return today.month(Math.floor(today.month() / 3) * 3 + 2).endOf('month');
    default: return null;
  }
}
type FormRuleContext = { getFieldValue: (name: string) => unknown };
const requiredWhenCompleted = (messageText: string) =>
  ({ getFieldValue }: FormRuleContext) => ({
    required: isCompletedFocus(getFieldValue('focus')),
    message: messageText,
  });

const defaultWidths: Record<string, number> = {
  focus: 100, responsible: 100, customerName: 180,
  completionMethod: 100, completionTime: 120, contact: 140, visitEmailFeedbackTime: 160,
  visitContactPerson: 140, visitContactLevel: 120, visitContactDepartment: 150,
  visitContactMethod: 130, visitEmailContent: 260, remainingIssues: 240, operation: 80,
  planYear: 90, expectedCompletionTime: 130, planSequence: 90, dispatchDate: 120, deadlineDate: 120,
  taskStatus: 110,
};

type DoneFilterState = {
  customerName: string;
  responsible: string;
  focus: string[];
  taskStatus: string[];
  expectedCompletionTime?: string;
  planYear?: string;
};

const initialFilters: Omit<DoneFilterState, 'planYear'> = {
  customerName: '',
  responsible: '',
  focus: [],
  taskStatus: [],
};

export default function ServiceDone() {
  const { modal, message } = App.useApp();
  const { submitted: weekSubmitted, refreshSubmitStatus, markSubmitted } = useWeeklySubmitStatus('customer_service');
  const { canDelete, roleLevel } = usePermission();
  const isAdmin = ['admin', 'sysadmin', 'data_entry'].includes(roleLevel);
  const canWriteRow = useCanWriteRow();
  const [modalForm] = Form.useForm();
  const [editedFocus, setEditedFocus] = useState<string>();
  const completedFocus = isCompletedFocus(editedFocus);
  const [dataSource, setDataSource] = useState<DoneRecord[]>([]);
  const [total, setTotal] = useState(0);
  const [loading, setLoading] = useState(false);
  const [pageNum, setPageNum] = useState(1);
  const [pageSize, setPageSize] = useState(20);
  const sorting = useRecordSort(() => setPageNum(1));
  const [modalOpen, setModalOpen] = useState(false);
  const [serviceType, setServiceType] = useState(SERVICE_TYPES[0]);
  const isVisit = serviceType === '回访';
  const [currentRecord, setCurrentRecord] = useState<DoneRecord | null>(null);
  const formServiceType = currentRecord?.serviceType ?? serviceType;
  const editingVisit = formServiceType === '回访';
  const [searchParams, setSearchParams] = useState<Record<string, any>>({});
  const [filters, setFilters] = useState<DoneFilterState>(initialFilters);
  const [selectedRowKeys, setSelectedRowKeys] = useState<React.Key[]>([]);
  const [refreshVersion, setRefreshVersion] = useState(0);
  const refreshData = () => setRefreshVersion(version => version + 1);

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

  useEffect(() => {
    const isCurrent = sorting.beginRequest();
    setLoading(true);
    listServiceDone({ ...sorting.query, pageNum, pageSize, ...searchParams, serviceType })
      .then(res => { if (!isCurrent()) return; setDataSource(res.rows); setTotal(res.total); })
      .catch(() => {})
      .finally(() => { if (!isCurrent()) return; setLoading(false); refreshSubmitStatus(); });
  }, [sorting.query, sorting.beginRequest, pageNum, pageSize, searchParams, serviceType, refreshSubmitStatus, refreshVersion]);

  const handleServiceTypeChange = (value: string) => {
    sorting.reset();
    setSelectedRowKeys([]);
    setDataSource([]);
    setTotal(0);
    setServiceType(value);
  };

  const handleSearch = () => {
    const params: Record<string, any> = { planYear: filters.planYear };
    if (filters.customerName.trim()) params.customerName = filters.customerName.trim();
    params['params[dataScope]'] = filters.responsible ? `user:${filters.responsible}` : undefined;
    if (filters.focus.length) params.focus = JSON.stringify(filters.focus);
    if (filters.taskStatus.length) params.taskStatus = JSON.stringify(filters.taskStatus);
    if (filters.expectedCompletionTime) params.expectedCompletionTime = filters.expectedCompletionTime;
    if (filters.planYear !== searchParams.planYear) {
      sorting.beginRequest();
      setSelectedRowKeys([]);
      setDataSource([]);
      setTotal(0);
    }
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
    triggerDownload(blob as unknown as Blob, ids ? `客户服务情况_选中${ids.length}条.xlsx` : '客户服务情况.xlsx');
  };

  const handleTemplateExport = async () => {
    const blob = await downloadDoneTemplate();
    triggerDownload(blob as unknown as Blob, '客户服务情况导入模板.xlsx');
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
      refreshData();
    } catch (err: any) {
      showImportError(err, message.error, '导入失败');
    }
  };

  const openAddModal = () => {
    setCurrentRecord(null);
    modalForm.resetFields();
    modalForm.setFieldsValue({ planYear: dayjs().year() });
    setEditedFocus(undefined);
    setModalOpen(true);
  };

  const openEditModal = (record: DoneRecord) => {
    setCurrentRecord(record);
    setEditedFocus(record.focus);
    modalForm.setFieldsValue({
      ...record,
      expectedCompletionTime: record.expectedCompletionTime ? dayjs(record.expectedCompletionTime) : null,
      dispatchDate: record.dispatchDate ? dayjs(record.dispatchDate) : null,
      deadlineDate: record.deadlineDate ? dayjs(record.deadlineDate) : null,
      completionTime: record.completionTime ? dayjs(record.completionTime) : null,
      visitEmailFeedbackTime: record.visitEmailFeedbackTime ? dayjs(record.visitEmailFeedbackTime) : null,
    });
    setModalOpen(true);
  };

  const closeModal = () => { setModalOpen(false); setCurrentRecord(null); modalForm.resetFields(); };

  const handleSave = async () => {
    const values = await modalForm.validateFields();
    const payload = {
      ...currentRecord,
      ...values,
      serviceType: formServiceType,
      completionMethod: values.completionMethod ?? null,
      expectedCompletionTime: values.expectedCompletionTime ? dayjs(values.expectedCompletionTime).format('YYYY-MM-DD') : null,
      dispatchDate: values.dispatchDate ? dayjs(values.dispatchDate).format('YYYY-MM-DD') : null,
      deadlineDate: values.deadlineDate ? dayjs(values.deadlineDate).format('YYYY-MM-DD') : null,
      completionTime: values.completionTime ? dayjs(values.completionTime).format('YYYY-MM-DD') : null,
      visitEmailFeedbackTime: editingVisit
        ? values.visitEmailFeedbackTime ? dayjs(values.visitEmailFeedbackTime).format('YYYY-MM-DD') : null
        : undefined,
      visitContactPerson: editingVisit ? values.visitContactPerson ?? null : undefined,
      visitContactLevel: editingVisit ? values.visitContactLevel ?? null : undefined,
      visitContactDepartment: editingVisit ? values.visitContactDepartment ?? null : undefined,
      visitContactMethod: editingVisit ? values.visitContactMethod ?? null : undefined,
      visitEmailContent: editingVisit ? values.visitEmailContent ?? null : undefined,
    };
    if (currentRecord?.id) {
      await updateServiceDone(payload);
      message.success('保存成功');
    } else {
      await addServiceDone(payload);
      message.success('保存成功，同主键记录已更新');
    }
    closeModal();
    refreshData();
  };

  const handleSubmitWeek = () => submitWeek('customer_service').then(({ data }) => {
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
        return deleteServiceDone(ids).then(() => {
          message.success(`已删除 ${ids.length} 条记录`);
          setSelectedRowKeys([]);
          refreshData();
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
    col('planYear', '计划年份'),
    col('expectedCompletionTime', '预计完成时间'),
    col('planSequence', '服务次数'),
    col('dispatchDate', '下发日期'),
    col('deadlineDate', '截止日期'),
    col('taskStatus', '任务状态'),
    col('completionMethod', '完成方式'),
    col('completionTime', '完成时间'),
    col('contact', '客户对接人'),
    ...(isVisit ? [
      col('visitEmailFeedbackTime', '回访录音上传时间'),
      col('visitContactPerson', '接触人员'),
      col('visitContactLevel', '级别'),
      col('visitContactDepartment', '部门'),
      col('visitContactMethod', '接触形式'),
      col('visitEmailContent', '回访内容', { ellipsis: true, sortable: false }),
    ] : []),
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

  const totalWidth = columns.reduce((sum, column) => sum + (Number(column.width) || 120), 0);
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
        <SemiFilterGrid style={{ gridTemplateColumns: 'repeat(6, minmax(105px, 1fr))', overflowX: 'auto' }}>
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
          <SemiFilterItem label="关注标识" name="focus">
            <SemiSelect
              placeholder="全部"
              showClear
              multiple
              maxTagCount={2}
              value={filters.focus}
              onChange={(value) => setFilters((prev) => ({ ...prev, focus: value as string[] || [] }))}
              optionList={FOCUS_OPTIONS.map((value) => ({ label: value, value }))}
            />
          </SemiFilterItem>
          <SemiFilterItem label="任务状态" name="taskStatus">
            <SemiSelect
              placeholder="全部"
              showClear
              multiple
              maxTagCount={2}
              value={filters.taskStatus}
              onChange={(value) => setFilters((prev) => ({ ...prev, taskStatus: value as string[] || [] }))}
              optionList={TASK_STATUS_OPTIONS.map((value) => ({ label: value, value }))}
            />
          </SemiFilterItem>
          <SemiFilterItem label="预计完成时间" name="expectedCompletionTime">
            <DatePicker
              placeholder="全部"
              value={filters.expectedCompletionTime ? dayjs(filters.expectedCompletionTime) : null}
              onChange={(value: Dayjs | null) => setFilters(prev => ({ ...prev, expectedCompletionTime: value?.format('YYYY-MM-DD') }))}
            />
          </SemiFilterItem>
          <SemiFilterItem label="计划年度" name="planYear">
            <SemiSelect
              filter
              virtualize={{ height: 240, itemSize: 32 }}
              value={filters.planYear}
              onChange={(value) => setFilters((prev) => ({ ...prev, planYear: String(value || '') || undefined }))}
              optionList={PLAN_YEAR_OPTIONS}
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
        <Segmented
          className="crm-service-type-switch"
          aria-label="服务类型"
          block
          size="large"
          options={SERVICE_TYPES}
          value={serviceType}
          onChange={handleServiceTypeChange}
        />
      </SemiStickyFilter>

      <SemiTableCard>
        <FreezableTable<DoneRecord> recordSort={sorting}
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
        title={`${currentRecord ? '修改' : '新增'}${formServiceType}`}
        open={modalOpen}
        onCancel={closeModal}
        width={600}
        style={{ maxWidth: 'calc(100vw - 32px)' }}
        bodyStyle={{ maxHeight: 'calc(100vh - 260px)', overflowY: 'auto' }}
        destroyOnHidden
        footer={<Space><Button type="primary" onClick={handleSave}>保存</Button><Button onClick={closeModal}>取消</Button></Space>}
      >
        <Form form={modalForm} record={{ serviceType: formServiceType, ...currentRecord }} layout="vertical" style={{ marginTop: 16 }}>
          <div className="crm-service-edit-grid">
            <Form.Item name="customerName" label="客户名称" rules={[{ required: true, message: '请填写客户名称' }]} style={{ marginBottom: 0 }}>
              <Input />
            </Form.Item>
            <Form.Item name="responsible" label={currentRecord && !isAdmin ? '客户经理（不可修改）' : '客户经理'} rules={[{ required: true, message: '请填写客户经理' }]} style={{ marginBottom: 0 }}>
              <Input disabled={!!currentRecord && !isAdmin} />
            </Form.Item>
            <Form.Item name="focus" label="关注标识" rules={[{ required: true, message: '请选择关注标识' }]} style={{ marginBottom: 0 }}>
              <Select placeholder="请选择" allowClear onChange={(focus: string) => {
                setEditedFocus(focus);
                const expected = expectedServiceCompletionTime(focus);
                if (expected) modalForm.setFieldsValue({ expectedCompletionTime: expected });
              }}>
                {FOCUS_OPTIONS.map(f => <Select.Option key={f} value={f}>{f}</Select.Option>)}
              </Select>
            </Form.Item>
            {currentRecord && <Form.Item label="服务类型" style={{ marginBottom: 0 }}>
              <Input value={formServiceType} aria-label="服务类型" readonly />
            </Form.Item>}
            <Form.Item name="completionMethod" label="完成方式" dependencies={['focus']} rules={editingVisit ? [] : [requiredWhenCompleted('请选择完成方式')]} style={{ marginBottom: 0 }}>
              <Select placeholder="请选择" allowClear={editingVisit}>
                {METHODS.map(m => <Select.Option key={m} value={m}>{m}</Select.Option>)}
              </Select>
            </Form.Item>
            <Form.Item name="planYear" label="计划年份" rules={[{ required: true, type: 'integer', min: 1000, max: 9999, message: '请填写有效的计划年份' }]} style={{ marginBottom: 0 }}>
              <InputNumber min={1000} max={9999} precision={0} style={{ width: '100%' }} />
            </Form.Item>
            <Form.Item name="planSequence" label="服务次数" rules={[{ required: true, type: 'integer', min: 1, max: 2147483647, message: '服务次数必须为正整数' }]} style={{ marginBottom: 0 }}>
              <InputNumber min={1} max={2147483647} precision={0} style={{ width: '100%' }} />
            </Form.Item>
            <Form.Item name="expectedCompletionTime" label="预计完成时间" style={{ marginBottom: 0 }}>
              <DatePicker style={{ width: '100%' }} allowClear
                disabledDate={(current: Dayjs) => current.startOf('day').isBefore(shanghaiToday())} />
            </Form.Item>
            <Form.Item name="dispatchDate" label="下发日期" style={{ marginBottom: 0 }}>
              <DatePicker style={{ width: '100%' }} placeholder="可由匹配计划自动补齐" />
            </Form.Item>
            <Form.Item name="deadlineDate" label="截止日期" style={{ marginBottom: 0 }}>
              <DatePicker style={{ width: '100%' }} placeholder="预计类无计划时必填" />
            </Form.Item>
            <Form.Item name="completionTime" label="完成时间" dependencies={['focus']} rules={[requiredWhenCompleted('请选择完成时间')]} style={{ marginBottom: 0 }}>
              <DatePicker
                style={{ width: '100%' }}
                disabledDate={(current: Dayjs) => current.startOf('day').isAfter(dayjs().startOf('day'))}
              />
            </Form.Item>
            <Form.Item name="contact" label="客户对接人" dependencies={['focus']} rules={[requiredWhenCompleted('请填写客户对接人')]} style={{ marginBottom: 0 }}>
              <Input />
            </Form.Item>
            {editingVisit && <>
              <Form.Item name="visitEmailFeedbackTime" label="回访录音上传时间" style={{ marginBottom: 0 }}>
                <DatePicker style={{ width: '100%' }} />
              </Form.Item>
              <Form.Item name="visitContactPerson" label="接触人员" style={{ marginBottom: 0 }}>
                <Input maxLength={200} />
              </Form.Item>
              <Form.Item name="visitContactLevel" label="级别" style={{ marginBottom: 0 }}>
                <Input maxLength={100} />
              </Form.Item>
              <Form.Item name="visitContactDepartment" label="部门" style={{ marginBottom: 0 }}>
                <Input maxLength={200} />
              </Form.Item>
              <Form.Item name="visitContactMethod" label="接触形式" style={{ marginBottom: 0 }}>
                <Input maxLength={100} placeholder="如吃饭、聊天、会议" />
              </Form.Item>
              <Form.Item name="visitEmailContent" label="回访内容" style={{ marginBottom: 0, gridColumn: '1 / -1' }}>
                <Input.TextArea rows={4} maxLength={10000} showCount />
              </Form.Item>
            </>}
            <Form.Item name="remainingIssues" label="遗留事项" style={{ marginBottom: 0, gridColumn: '1 / -1' }}>
              <Input.TextArea rows={4} autosize={{ minRows: 4, maxRows: 12 }} showCount maxLength={1000} placeholder="请输入遗留事项（最多1000字）" />
            </Form.Item>
          </div>
        </Form>
      </Modal>
      <ImportResultModal open={!!importResult} result={importResult} onClose={() => setImportResult(null)} />
    </SemiDataPage>
  );
}
