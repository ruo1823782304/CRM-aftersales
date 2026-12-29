import ManagerFilter from '../../components/ManagerFilter';
import useRecordSort from '../../hooks/useRecordSort';
import React, { useState, useEffect, useCallback, useRef } from 'react';
import dayjs from 'dayjs';
import { ADJUST_CONTENT_OPTIONS, MAINTAIN_TYPE_OPTIONS } from './options';
import { App, Form, Input, Select, Button, Space, Modal, DatePicker, Tag } from '../../components/SemiAntCompat';
import { IconSearch, IconExport, IconImport, IconDownload, IconDelete, IconPlus } from '@douyinfe/semi-icons';
import { Button as SemiButton, Input as SemiInput, Select as SemiSelect } from '@douyinfe/semi-ui';
import type { ColumnsType } from '../../components/SemiAntCompat';
import {
  listMojiadis, updateMojiadi, addMojiadi, completeOwnMojiadis,
  updateMojiadiFocus, exportMojiadis, downloadMojiadiTemplate, importMojiadis, deleteMojiadis,
} from '../../api/mojiadi';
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

type MojiadiRecord = any;

export const FOCUS_OPTIONS = ['本周新增', '历史完成'];
export const MAJOR_VERSION_OPTIONS = ['UPRR', 'UPS', 'NUPS', 'OA', '其他'];
export const USAGE_OPTIONS = ['在用', '停用', '未维护'];
export const REMARK_OPTIONS = [
  '停用-历史客户暂无法考证', '停用-与用户确认产品停用', '在用-有在建项目', '在用-免费维护期',
  '在用-正常签署有偿维保', '在用-仅签署驻场维保', '在用-正常签署有偿维保及驻场维保',
  '在用-既无在建项目也无维保，与用户确认产品在用',
];

const focusColor: Record<string, string> = { '本周新增': 'orange', '历史完成': 'default' };

const DATE_KEYS = ['beforeConfirmDate', 'afterConfirmDate', 'maintainStartTime', 'maintainEndTime'];

const defaultWidths: Record<string, number> = {
  focusType: 100, maintainType: 130, adjustContent: 130, serviceManager: 100,
  beforeCustomerName: 160, beforeProductName: 140, beforeMajorVersion: 90, beforeMinorVersion: 90,
  beforeUsageStatus: 90, beforeConfirmDate: 120, beforeOurConfirmer: 110, beforeCustomerConfirmer: 110, beforeRemark: 200,
  afterCustomerName: 160, afterProductName: 140, afterMajorVersion: 90, afterMinorVersion: 90,
  afterUsageStatus: 90, afterConfirmDate: 120, afterOurConfirmer: 110, afterCustomerConfirmer: 110, afterRemark: 200,
  maintainStartTime: 120, maintainEndTime: 120,
};

const D_FMT = 'YYYY-MM-DD';
const fmtDate = (v: any) => (v ? dayjs(v).format(D_FMT) : null);
const showDate = (v: any) => (v ? dayjs(v).format(D_FMT) : '-');

type MojiadiFilterState = {
  focusType?: string;
  maintainType?: string;
  serviceManager: string;
  customerName: string;
  productName: string;
};

const initialFilters: MojiadiFilterState = {
  focusType: undefined,
  maintainType: undefined,
  serviceManager: '',
  customerName: '',
  productName: '',
};

export default function MojiadiList() {
  const { modal, message } = App.useApp();
  const { submitted: weekSubmitted, refreshSubmitStatus, markSubmitted } = useWeeklySubmitStatus('mojiadi');
  const { canDelete, roleLevel } = usePermission();
  const canWriteRow = useCanWriteRow();
  const [modalForm] = Form.useForm();
  const [dataSource, setDataSource] = useState<MojiadiRecord[]>([]);
  const [total, setTotal] = useState(0);
  const [loading, setLoading] = useState(false);
  const [pageNum, setPageNum] = useState(1);
  const [pageSize, setPageSize] = useState(20);
  const sorting = useRecordSort(() => setPageNum(1));
  const [modalOpen, setModalOpen] = useState(false);
  const [modalMode, setModalMode] = useState<'add' | 'edit'>('edit');
  const [currentRecord, setCurrentRecord] = useState<MojiadiRecord | null>(null);
  const [focusEditRecord, setFocusEditRecord] = useState<MojiadiRecord | null>(null);
  const [focusEditValue, setFocusEditValue] = useState<string>();
  const [searchParams, setSearchParams] = useState<Record<string, any>>({});
  const [filters, setFilters] = useState<MojiadiFilterState>(initialFilters);
  const [selectedRowKeys, setSelectedRowKeys] = useState<React.Key[]>([]);
  const [downloading, setDownloading] = useState<'export' | 'template' | null>(null);

  const [colWidths, setColWidths] = useState<Record<string, number>>(() => {
    try {
      const saved = localStorage.getItem('crm_mojiadi_col_widths');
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
        localStorage.setItem('crm_mojiadi_col_widths', JSON.stringify(next));
        return next;
      });
    }, []
  );

  const fetchData = useCallback((params: Record<string, any> = searchParams) => {
    const isCurrent = sorting.beginRequest();
    setLoading(true);
    listMojiadis({ ...sorting.query, pageNum, pageSize, ...params })
      .then(res => { if (!isCurrent()) return; setDataSource(res.rows); setTotal(res.total); })
      .catch(() => {})
      .finally(() => { if (!isCurrent()) return; setLoading(false); refreshSubmitStatus(); });
  }, [sorting.query, sorting.beginRequest, pageNum, pageSize, searchParams, refreshSubmitStatus]);

  useEffect(() => { fetchData(); }, [fetchData]);

  const handleSearch = () => {
    const params: Record<string, any> = {};
    if (filters.focusType) params.focusType = filters.focusType;
    if (filters.maintainType) params.maintainType = filters.maintainType;
    params['params[dataScope]'] = filters.serviceManager ? `user:${filters.serviceManager}` : undefined;
    if (filters.customerName.trim()) params.beforeCustomerName = filters.customerName.trim();
    if (filters.productName.trim()) params.beforeProductName = filters.productName.trim();
    setPageNum(1);
    setSearchParams(params);
  };

  const fileInputRef = useRef<HTMLInputElement>(null);
  const [importResult, setImportResult] = useState<ImportResult | null>(null);

  const triggerDownload = (blob: Blob, filename: string) => {
    const url = URL.createObjectURL(blob);
    const a = document.createElement('a');
    a.href = url;
    a.download = filename;
    a.style.display = 'none';
    document.body.appendChild(a);
    a.click();
    document.body.removeChild(a);
    window.setTimeout(() => URL.revokeObjectURL(url), 100);
  };

  const handleExport = async () => {
    setDownloading('export');
    try {
      const ids = selectedRowKeys.length ? (selectedRowKeys as number[]) : undefined;
      const blob = await exportMojiadis(searchParams, ids);
      if (!(blob instanceof Blob)) {
        throw new Error('导出响应格式异常');
      }
      triggerDownload(blob, ids ? `摸家底数据_选中${ids.length}条.xlsx` : '摸家底数据.xlsx');
    } catch (err: any) {
      message.error(err?.message || '导出失败，请稍后重试');
    } finally {
      setDownloading(null);
    }
  };

  const handleTemplateExport = async () => {
    setDownloading('template');
    try {
      const blob = await downloadMojiadiTemplate();
      if (!(blob instanceof Blob)) {
        throw new Error('模板响应格式异常');
      }
      triggerDownload(blob, '摸家底导入模板.xlsx');
    } catch (err: any) {
      message.error(err?.message || '模板导出失败，请稍后重试');
    } finally {
      setDownloading(null);
    }
  };

  const handleImport = () => fileInputRef.current?.click();

  const handleFileChange = async (e: React.ChangeEvent<HTMLInputElement>) => {
    const file = e.target.files?.[0];
    if (!file) return;
    const fd = new FormData();
    fd.append('file', file);
    e.target.value = '';
    try {
      const res = await importMojiadis(fd);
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
    modalForm.setFieldValue('focusType', '本周新增');
    setModalOpen(true);
  };

  const openEditModal = (record: MojiadiRecord) => {
    setModalMode('edit');
    setCurrentRecord(record);
    const patch: Record<string, any> = { ...record };
    DATE_KEYS.forEach(k => { patch[k] = record[k] ? dayjs(record[k]) : undefined; });
    modalForm.setFieldsValue(patch);
    setModalOpen(true);
  };

  const closeModal = () => { setModalOpen(false); setCurrentRecord(null); modalForm.resetFields(); };

  const handleFocusSave = async () => {
    if (!focusEditRecord || !focusEditValue) { message.warning('请选择关注标识'); return; }
    await updateMojiadiFocus(focusEditRecord.id, focusEditValue);
    message.success('关注标识修改成功');
    setFocusEditRecord(null);
    setFocusEditValue(undefined);
    fetchData();
  };

  const handleSave = async () => {
    const values = modalForm.getFieldsValue();
    const payload: Record<string, any> = { ...values };
    DATE_KEYS.forEach(k => { payload[k] = fmtDate(values[k]); });
    if (modalMode === 'add') {
      await addMojiadi(payload);
      message.success('新增成功');
    } else {
      await updateMojiadi({ ...currentRecord, ...payload });
      message.success('保存成功');
    }
    closeModal();
    fetchData();
  };

  const handleSubmitWeek = () => submitWeek('mojiadi').then(({ data }) => {
    if (data.submitted) markSubmitted();
  }).catch(() => { /* 请求拦截器显示校验或提交失败原因。 */ });

  const handleCompleteOwn = () => {
    modal.confirm({
      title: '一键修为历史完成',
      content: `确认将${['admin', 'sysadmin'].includes(roleLevel) ? '全部可管理范围内' : roleLevel === 'data_entry' ? '所属部门内' : '客户经理为你本人'}、关注标识为「本周新增」的全部记录改为「历史完成」？`,
      okText: '确认修改',
      cancelText: '取消',
      async onOk() {
        const result = await completeOwnMojiadis();
        message.success(result.msg);
        if (result.data > 0) {
          setSelectedRowKeys([]);
          if (pageNum === 1) fetchData();
          else setPageNum(1);
        }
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
        return deleteMojiadis(ids).then(() => {
          message.success(`已删除 ${ids.length} 条记录`);
          setSelectedRowKeys([]);
          fetchData();
        });
      },
    });
  };

  const col = (key: string, title: string, extra: object = {}) => ({
    title, dataIndex: key, key, width: colWidths[key],
    onHeaderCell: (column: any) => ({ width: column.width, onResize: handleResize(key) }),
    ...extra,
  });

  const textCol = (key: string, title: string) => col(key, title, { render: (v: string) => v || '-' });
  const dateCol = (key: string, title: string) => col(key, title, { render: showDate });

  const columns: ColumnsType<MojiadiRecord> = [
    col('focusType', '关注标识', {
      render: (v: string) => (v ? <Tag color={focusColor[v] || 'default'}>{v}</Tag> : '-'),
    }),
    textCol('maintainType', '摸家底维护类型'),
    textCol('adjustContent', '调整内容'),
    textCol('serviceManager', '客户经理'),
    {
      title: <span className="mojiadi-group-label">调整前</span>,
      onHeaderCell: () => ({ scope: 'colgroup', className: 'mojiadi-group-header mojiadi-group-before' }),
      children: [
        textCol('beforeCustomerName', '客户名称'),
        textCol('beforeProductName', '产品名称'),
        textCol('beforeMajorVersion', '大版本'),
        textCol('beforeMinorVersion', '小版本'),
        textCol('beforeUsageStatus', '在用状态'),
        dateCol('beforeConfirmDate', '确认日期'),
        textCol('beforeOurConfirmer', '我方确认人'),
        textCol('beforeCustomerConfirmer', '客户方确认人'),
        textCol('beforeRemark', '备注说明'),
      ],
    },
    {
      title: <span className="mojiadi-group-label">调整后</span>,
      onHeaderCell: () => ({ scope: 'colgroup', className: 'mojiadi-group-header mojiadi-group-after' }),
      children: [
        textCol('afterCustomerName', '客户名称'),
        textCol('afterProductName', '产品名称'),
        textCol('afterMajorVersion', '大版本'),
        textCol('afterMinorVersion', '小版本'),
        textCol('afterUsageStatus', '在用状态'),
        dateCol('afterConfirmDate', '确认日期'),
        textCol('afterOurConfirmer', '我方确认人'),
        textCol('afterCustomerConfirmer', '客户方确认人'),
        textCol('afterRemark', '备注说明'),
        dateCol('maintainStartTime', '维护开始时间'),
        dateCol('maintainEndTime', '维护结束时间'),
      ],
    },
    {
      title: '操作', width: 80, fixed: 'right',
      render: (_: any, record: MojiadiRecord) => {
        // 历史完成数据仅开放关注标识，其他字段仍保持原权限
        const locked = record.focusType === '历史完成' && roleLevel !== 'admin' && roleLevel !== 'sysadmin';
        return (
          <div className="semi-contract-row-actions">
            {canWriteRow((record as any).responsibleUserId) && (locked ? (
              <SemiButton theme="borderless" size="small" type="primary" onClick={() => { setFocusEditRecord(record); setFocusEditValue(record.focusType); }}>修改标识</SemiButton>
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
  } = useColumnFreeze<MojiadiRecord>('crm_mojiadi_freeze_columns', columns);

  const totalWidth = Object.values(colWidths).reduce((a, b) => a + b, 0) + 80;
  const selectionWidth = 48;
  const frozenWidth = frozenColumnKeys.reduce((width, key) => width + (colWidths[key] ?? 0),
    frozenColumnKeys.length ? selectionWidth : 0);

  const renderTextItem = (name: string, label: string, width = 200) => (
    <Form.Item name={name} label={label} style={{ marginBottom: 0, width }}>
      <Input />
    </Form.Item>
  );
  const renderSelectItem = (name: string, label: string, options: string[], width = 200) => (
    <Form.Item name={name} label={label} style={{ marginBottom: 0, width }}>
      <Select allowClear>
        {options.map(s => <Select.Option key={s} value={s}>{s}</Select.Option>)}
      </Select>
    </Form.Item>
  );
  const renderDateItem = (name: string, label: string, width = 200) => (
    <Form.Item name={name} label={label} style={{ marginBottom: 0, width }}>
      <DatePicker style={{ width: '100%' }} />
    </Form.Item>
  );
  const sectionLabel = (text: string) => (
    <div style={{ fontWeight: 600, color: '#1677ff', borderLeft: '3px solid #1677ff', paddingLeft: 8, margin: '4px 0' }}>{text}</div>
  );

  return (
    <SemiDataPage>
      <input ref={fileInputRef} type="file" accept=".xlsx,.xls" style={{ display: 'none' }} onChange={handleFileChange} />

      <SemiStickyFilter ref={searchCardRef}>
        <SemiFilterGrid>
          <SemiFilterItem label="关注标识" name="focusType">
            <SemiSelect
              placeholder="全部"
              showClear
              value={filters.focusType}
              onChange={(value) => setFilters((prev) => ({ ...prev, focusType: normalizeSemiValue(value) }))}
              optionList={FOCUS_OPTIONS.map((value) => ({ label: value, value }))}
            />
          </SemiFilterItem>
          <SemiFilterItem label="摸家底维护类型" name="maintainType">
            <SemiSelect
              placeholder="全部"
              showClear
              value={filters.maintainType}
              onChange={(value) => setFilters((prev) => ({ ...prev, maintainType: normalizeSemiValue(value) }))}
              optionList={MAINTAIN_TYPE_OPTIONS.map((value) => ({ label: value, value }))}
            />
          </SemiFilterItem>
          <SemiFilterItem label="客户经理">
            <ManagerFilter value={filters.serviceManager} onChange={(value) => setFilters((prev) => ({ ...prev, serviceManager: value }))} />
          </SemiFilterItem>
          <SemiFilterItem label="客户名称" name="customerName">
            <SemiInput
              placeholder="调整前/后客户名称"
              showClear
              value={filters.customerName}
              onChange={(value) => setFilters((prev) => ({ ...prev, customerName: value }))}
            />
          </SemiFilterItem>
          <SemiFilterItem label="产品名称" name="productName">
            <SemiInput
              placeholder="调整前/后产品名称"
              showClear
              value={filters.productName}
              onChange={(value) => setFilters((prev) => ({ ...prev, productName: value }))}
            />
          </SemiFilterItem>
        </SemiFilterGrid>
        <SemiToolbar
          actions={
            <>
              <SemiButton theme="solid" type="primary" icon={<IconSearch />} onClick={handleSearch}>查询</SemiButton>
              <SemiButton theme="solid" type={weekSubmitted ? 'primary' : 'warning'} style={weekSubmitted ? { backgroundColor: '#52c41a', borderColor: '#52c41a' } : undefined} onClick={handleSubmitWeek}>提交本周数据</SemiButton>
              <SemiButton theme="light" type="secondary" onClick={handleCompleteOwn}>一键修为历史完成</SemiButton>
              <SemiButton theme="light" type="secondary" icon={<IconPlus />} onClick={openAddModal}>新增</SemiButton>
              <SemiButton
                theme="light"
                type="secondary"
                icon={<IconExport />}
                loading={downloading === 'export'}
                disabled={!!downloading}
                onClick={handleExport}
              >
                导出
              </SemiButton>
              <SemiButton
                theme="light"
                type="secondary"
                icon={<IconDownload />}
                loading={downloading === 'template'}
                disabled={!!downloading}
                onClick={handleTemplateExport}
              >
                模板导出
              </SemiButton>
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
        <FreezableTable<MojiadiRecord> recordSort={sorting}
          className="mojiadi-list-table"
          style={{ '--mojiadi-frozen-width': `${frozenWidth}px` } as React.CSSProperties}
          sticky={{ offsetHeader: searchBarH + 6 }}
          rowSelection={{ selectedRowKeys, onChange: setSelectedRowKeys, width: selectionWidth }}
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
        title={modalMode === 'add' ? '新增摸家底' : '修改摸家底'}
        open={modalOpen}
        onCancel={closeModal}
        width={920}
        destroyOnHidden
        footer={<Space><Button type="primary" onClick={handleSave}>保存</Button><Button onClick={closeModal}>取消</Button></Space>}
      >
        <Form form={modalForm} layout="vertical" style={{ marginTop: 8 }}>
          <Space direction="vertical" size="middle" style={{ width: '100%' }}>
            <Space size="middle" wrap style={{ width: '100%' }}>
              {renderSelectItem('focusType', '关注标识', FOCUS_OPTIONS, 160)}
              {renderSelectItem('maintainType', '摸家底维护类型', MAINTAIN_TYPE_OPTIONS, 200)}
              {renderSelectItem('adjustContent', '调整内容', ADJUST_CONTENT_OPTIONS, 200)}
              {renderTextItem('serviceManager', '客户经理', 160)}
            </Space>

            {sectionLabel('调整前')}
            <Space size="middle" wrap style={{ width: '100%' }}>
              {renderTextItem('beforeCustomerName', '客户名称', 280)}
              {renderTextItem('beforeProductName', '产品名称', 240)}
              {renderSelectItem('beforeMajorVersion', '大版本', MAJOR_VERSION_OPTIONS, 140)}
              {renderTextItem('beforeMinorVersion', '小版本', 140)}
              {renderSelectItem('beforeUsageStatus', '在用状态', USAGE_OPTIONS, 140)}
              {renderDateItem('beforeConfirmDate', '确认日期', 160)}
              {renderTextItem('beforeOurConfirmer', '我方确认人', 160)}
              {renderTextItem('beforeCustomerConfirmer', '客户方确认人', 160)}
              {renderSelectItem('beforeRemark', '备注说明', REMARK_OPTIONS, 420)}
            </Space>

            {sectionLabel('调整后')}
            <Space size="middle" wrap style={{ width: '100%' }}>
              {renderTextItem('afterCustomerName', '客户名称', 280)}
              {renderTextItem('afterProductName', '产品名称', 240)}
              {renderSelectItem('afterMajorVersion', '大版本', MAJOR_VERSION_OPTIONS, 140)}
              {renderTextItem('afterMinorVersion', '小版本', 140)}
              {renderSelectItem('afterUsageStatus', '在用状态', USAGE_OPTIONS, 140)}
              {renderDateItem('afterConfirmDate', '确认日期', 160)}
              {renderTextItem('afterOurConfirmer', '我方确认人', 160)}
              {renderTextItem('afterCustomerConfirmer', '客户方确认人', 160)}
              {renderSelectItem('afterRemark', '备注说明', REMARK_OPTIONS, 420)}
              {renderDateItem('maintainStartTime', '维护开始时间', 160)}
              {renderDateItem('maintainEndTime', '维护结束时间', 160)}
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
          {FOCUS_OPTIONS.map(s => <Select.Option key={s} value={s}>{s}</Select.Option>)}
        </Select>
      </Modal>
      <ImportResultModal open={!!importResult} result={importResult} onClose={() => setImportResult(null)} />
    </SemiDataPage>
  );
}
