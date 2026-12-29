import TableGuide from '../../components/TableGuide';
import { SemiFilterGrid, SemiFilterItem } from '../../components/SemiDataPage';
import ListFilterControl from '../../components/ListFilterControl';
import { defaultManagerFilter, filterValues } from '../../utils/listFilters';
import { usePermission } from '../../contexts/PermissionContext';
import ManagerFilter from '../../components/ManagerFilter';
import useRecordSort, { compareRecordValues } from '../../hooks/useRecordSort';
import { useCallback, useEffect, useMemo, useRef, useState } from 'react';
import {
  App, AutoComplete, Button, DatePicker, Drawer, Empty, Form, Input, InputNumber, Modal, Select, Space, Spin, Table, Tabs, Tag, Typography, Upload,
} from 'antd';
import {
  UploadOutlined, ReloadOutlined, ExportOutlined, SearchOutlined, SyncOutlined, DeleteOutlined, EditOutlined, PlusOutlined,
} from '@ant-design/icons';
import dayjs from 'dayjs';
import {
  FORECAST_SHEETS, FORECAST_STATUS, FORECAST_REPORTING_TIMES, createForecastRow,
  importForecastData, getForecastMonths, getForecastSheetData, getForecastSheetColumns,
  updateForecastStatus, updateForecastRow, syncForecastCompleted, getForecastOverview, getForecastSummary,
  forecastDiffColumns, getForecastDiff, getForecastProgressDetails, getForecastSummaryDetails, getForecastDiffDetails, exportForecast,
  getForecastPivotData, getForecastPivotFields, getForecastPivotConfig, saveForecastPivotConfig,
  deleteForecastRows, getForecastFilterOptions,
  type ForecastFilterParams, type ForecastMetricKey, type ForecastSummaryMetricKey,
  type ForecastDiffMetricKey, type ForecastProgressDetail,
} from '../../api/forecast';
import { showImportError } from '../../utils/importError';
import { formatBusinessDate, isBusinessDateField } from '../../utils/businessDates';
import PivotTable from '../../components/PivotTable';
import type { FieldDef, PivotConfig } from '../../components/PivotTable/types';
import { EMPTY_CONFIG } from '../../components/PivotTable/types';
import '../Dashboard/styles/dashboard.css';
import './weekly-analysis.css';

const { Title, Text } = Typography;

const money = (value: any) => {
  const num = Number(value) || 0;
  const fixed = num.toFixed(2);
  return fixed.endsWith('.00') ? fixed.slice(0, -3) : fixed.replace(/0+$/, '').replace(/\.$/, '');
};

function DrilldownAmount({ value, onClick, label }: { value: any; onClick: () => void; label: string }) {
  return (
    <Button
      type="link"
      size="small"
      title={`下钻查看${label}明细`}
      aria-label={`下钻查看${label}明细`}
      style={{ padding: 0, height: 'auto', fontVariantNumeric: 'tabular-nums' }}
      onClick={onClick}
    >
      {money(value)}
    </Button>
  );
}

const STATUS_COLOR: Record<string, string> = {
  '预测本月完成': 'blue',
  '已完成': 'green',
  '本月不可完成': 'red',
};

interface SheetState {
  data: Record<string, any>[];
  columns: any[];
  loading: boolean;
  loaded: boolean;
}

interface FilterOptions {
  roleLevel?: string;
  canAggregate?: boolean;
  canDelete?: boolean;
  canManage?: boolean;
  managerOptions?: any[];
  groupOptions?: any[];
  currentMonth?: string;
  editablePreviousMonth?: boolean;
}

const emptySheetStates = (): Record<string, SheetState> => {
  const init: Record<string, SheetState> = {};
  FORECAST_SHEETS.forEach(s => { init[s.key] = { data: [], columns: [], loading: false, loaded: false }; });
  return init;
};

function filterForecastRows(rows: Record<string, any>[], customerName: string, completeStatus: string) {
  const customerText = customerName.trim();
  const statuses = filterValues(completeStatus);
  return rows.filter(row => {
    const customer = String(row['客户名称'] || row['实际客户名称'] || '');
    return (!customerText || customer.includes(customerText))
      && (!statuses.length || statuses.includes(row._status));
  });
}

function normalizeForecastPivotConfig(config: PivotConfig): PivotConfig {
  const status = (value: string) => value === '预计可完成' || value === '预测可完成' ? FORECAST_STATUS[0] : value;
  const remap = <T extends { field: string; title?: string; values?: string[]; selected?: string[];
    options?: { value: string; label: string }[] },>(items: T[] = []): T[] => {
    items = items || [];
    const hasStatus = items.some(item => item.field === '完成情况');
    return items.filter(item => !hasStatus || item.field !== '关注标识').map(item => item.field !== '关注标识' ? item : {
      ...item, field: '完成情况',
      ...(item.title === '关注标识' ? { title: '完成情况' } : {}),
      ...(item.values ? { values: item.values.map(status) } : {}),
      ...(item.selected ? { selected: item.selected.map(status) } : {}),
      ...(item.options ? { options: item.options.map(option => ({ value: status(option.value), label: status(option.label) })) } : {}),
    });
  };
  return {
    ...config,
    rows: remap(config.rows), cols: remap(config.cols),
    filters: remap(config.filters), slicers: remap(config.slicers),
    values: remap(config.values).map(value => (
      value.format?.kind === 'number'
        ? { ...value, format: { ...value.format, thousand: false } }
        : value
    )),
  };
}

export default function ForecastAnalysis({ mode }: { mode: 'fill' | 'analysis' }) {
  const { modal, message } = App.useApp();
  const permission = usePermission();
  const [months, setMonths] = useState<string[]>([]);
  const [selectedMonth, setSelectedMonth] = useState<string>('');
  const [filterOptions, setFilterOptions] = useState<FilterOptions>({});
  const [selectedManagerIds, setSelectedManagerIds] = useState<number[]>(() => {
    const manager = defaultManagerFilter(permission);
    return manager === 'all' ? [] : manager.split(',').map(Number);
  });
  const [selectedDeptIds, setSelectedDeptIds] = useState<number[]>([]);
  const [uploading, setUploading] = useState(false);
  const [syncing, setSyncing] = useState(false);
  const currentMonth = filterOptions.currentMonth || dayjs().format('YYYY-MM');
  const previousMonth = dayjs(`${currentMonth}-01`).subtract(1, 'month').format('YYYY-MM');
  const readOnly = !permission.isLeader || (!!selectedMonth && selectedMonth !== currentMonth
    && !(filterOptions.editablePreviousMonth && selectedMonth === previousMonth));
  const importDisabled = selectedMonth !== currentMonth;
  const canManage = permission.isLeader && !!filterOptions.canManage;
  const replacesAllOnImport = ['manager', 'director', 'admin', 'sysadmin']
    .includes(filterOptions.roleLevel || '');
  const filterParams = useMemo<ForecastFilterParams>(() => ({
    managerUserIds: selectedManagerIds,
    deptIds: selectedDeptIds,
  }), [selectedManagerIds, selectedDeptIds]);

  const loadMonths = useCallback(async (preferMonth?: string) => {
    try {
      const res = await getForecastMonths();
      const list = Array.from(new Set([currentMonth, ...(res.data || [])]));
      setMonths(list);
      const fallback = preferMonth || list[0] || currentMonth;
      setSelectedMonth(prev => preferMonth || prev || fallback);
    } catch {}
  }, [currentMonth]);

  useEffect(() => {
    getForecastFilterOptions().then(res => {
      setFilterOptions(res.data || {});
      const month = res.data?.currentMonth || dayjs().format('YYYY-MM');
      setSelectedMonth(prev => prev || month);
    }).catch(() => {});
  }, []);

  useEffect(() => { loadMonths(); }, [loadMonths]);

  const performUpload = async (file: File) => {
    const month = currentMonth;
    setUploading(true);
    const formData = new FormData();
    formData.append('file', file);
    try {
      const res = await importForecastData(formData, month);
      const inserted = Number(res.data?.inserted || 0);
      const updated = Number(res.data?.updated || 0);
      message.success(res.data?.mode === 'incremental'
        ? `增量导入完成：新增 ${inserted} 条，修改 ${updated} 条`
        : `全量替换完成：导入 ${inserted} 条`);
      await loadMonths(month);
      setRefreshKey(k => k + 1);
    } catch (err: any) {
      showImportError(err, content => modal.error({
        title: '预测数据上传失败',
        content,
      }), '上传预测数据失败');
    }
    setUploading(false);
  };

  const handleUpload = async (file: File) => {
    if (replacesAllOnImport) {
      modal.confirm({
        title: '确认全量替换本月预测数据',
        content: `本次导入会清除 ${currentMonth} 的全部预测数据（不区分创建人），再建立部门经理与管理员共用的共享快照。`,
        okText: '确认导入',
        cancelText: '取消',
        okButtonProps: { danger: true },
        onOk: () => performUpload(file),
      });
      return false;
    }
    await performUpload(file);
    return false;
  };

  const handleSync = async () => {
    if (!selectedMonth) { message.warning('请先选择预测月份'); return; }
    if (readOnly) { message.warning('该月份已过修改期限，不能同步已完成'); return; }
    setSyncing(true);
    try {
      const res = await syncForecastCompleted(selectedMonth);
      const source = res.data?.completedFileName ? `，来源：${res.data.completedFileName}` : '';
      message.success(`同步完成，命中并更新 ${res.data?.matched || 0} 条为「已完成」${source}`);
      // 触发子组件刷新
      setRefreshKey(k => k + 1);
    } catch (err: any) {
      message.error(err?.msg || err?.message || '同步失败');
    }
    setSyncing(false);
  };

  const handleExport = async () => {
    if (!selectedMonth) { message.warning('请先选择预测月份'); return; }
    try {
      const res: any = await exportForecast(selectedMonth, filterParams);
      const blob = new Blob([res], { type: 'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet' });
      const url = URL.createObjectURL(blob);
      const a = document.createElement('a');
      a.href = url;
      a.download = `月度预测_${selectedMonth}.xlsx`;
      a.click();
      URL.revokeObjectURL(url);
    } catch {}
  };

  const [refreshKey, setRefreshKey] = useState(0);
  const managerOptions = (filterOptions.managerOptions || []).map((item: any) => ({
    label: item.nickName || item.userName || item.label || item.name,
    value: item.userId || item.value || item.id,
  })).filter((item: any) => item.value);
  const groupOptions = (filterOptions.groupOptions || []).map((item: any) => ({
    label: item.deptName || item.label || item.name,
    value: item.deptId || item.value || item.id,
  })).filter((item: any) => item.value);
  const isGroupFilter = ['manager', 'director', 'admin', 'sysadmin', 'data_entry'].includes(filterOptions.roleLevel || '');
  const isTeamLead = filterOptions.roleLevel === 'team_lead';

  const monthSelect = <Select
        style={{ width: mode === 'fill' ? '100%' : 130 }}
        value={selectedMonth || undefined}
        placeholder="选择月份"
        onChange={setSelectedMonth}
        options={months.map(m => ({ label: m, value: m }))}
        notFoundContent="暂无数据"
      />;
  const managerSelect = <ManagerFilter options={managerOptions.map(item => ({ userId: Number(item.value), nickName: item.label }))}
          value={selectedManagerIds.length ? selectedManagerIds.join(',') : 'all'}
          onChange={value => setSelectedManagerIds(value === 'all' ? [] : value.split(',').map(Number))} />;
  const groupSelect = <ListFilterControl name="deptIds"><Select
          mode="multiple"
          allowClear
          maxTagCount="responsive"
          style={mode === 'fill' ? { width: '100%' } : { minWidth: 220 }}
          placeholder="筛选组别"
          value={selectedDeptIds}
          onChange={value => setSelectedDeptIds(value.map(Number))}
          options={groupOptions}
        /></ListFilterControl>;
  const scopeFilters = mode === 'fill' ? <>
    <SemiFilterItem label="预测月份">{monthSelect}</SemiFilterItem>
    {(isTeamLead || isGroupFilter) && <SemiFilterItem label="客户经理">{managerSelect}</SemiFilterItem>}
    {isGroupFilter && <SemiFilterItem label="组别">{groupSelect}</SemiFilterItem>}
  </> : <>
    <span style={{ color: '#6b7280' }}>预测月份</span>
    {monthSelect}
    {(isTeamLead || isGroupFilter) && <div style={{ minWidth: 220 }}>{managerSelect}</div>}
    {isGroupFilter && groupSelect}
  </>;
  const actions = (
    <Space wrap={mode !== 'fill'}>
      <TableGuide guideKey="forecast" />
      {permission.isLeader && <Button icon={<ExportOutlined />} onClick={handleExport} disabled={!selectedMonth}>导出</Button>}
      {mode === 'fill' && canManage && <Button icon={<SyncOutlined />} loading={syncing} onClick={handleSync} disabled={!selectedMonth || readOnly}>对齐已完成</Button>}
      <Button icon={<ReloadOutlined />} onClick={() => { loadMonths(); setRefreshKey(k => k + 1); }}>刷新</Button>
    </Space>
  );

  return (
    <div className={`weekly-analysis-page dashboard-page forecast-analysis-page${mode === 'fill' ? ' crm-fixed-page' : ''}`}>
      {mode === 'analysis' && <div className="weekly-analysis-header">
        <div>
          <Title level={4} style={{ margin: 0, color: '#1d1d1f', fontWeight: 700 }}>预测分析</Title>
          <Text type="secondary">进度分析 · 与已完成动态联动</Text>
        </div>
        <Space wrap>{scopeFilters}{actions}</Space>
      </div>}

      {mode === 'fill' ? <FillPanel
        scopeFilters={scopeFilters}
        controls={actions}
        month={selectedMonth}
        currentMonth={currentMonth}
        readOnly={readOnly}
        importDisabled={importDisabled}
        filters={filterParams}
        canDelete={permission.isLeader && !!filterOptions.canDelete}
        canManage={canManage}
        replacesAllOnImport={replacesAllOnImport}
        uploading={uploading}
        onUpload={handleUpload}
        refreshKey={refreshKey}
        onChanged={() => setRefreshKey(k => k + 1)}
      /> : <Tabs
        defaultActiveKey="analysis"
        items={[
          {
            key: 'analysis',
            label: '预测分析',
            children: <AnalysisPanel month={selectedMonth} filters={filterParams} refreshKey={refreshKey} />,
          },
          canManage ? {
            key: 'pivot',
            label: '高级透视',
            children: <PivotPanel month={selectedMonth} filters={filterParams} refreshKey={refreshKey} />,
          } : null,
        ].filter(Boolean) as any}
      />}
    </div>
  );
}

/* ============================ 填报 ============================ */

export function ForecastSheetTable({ columns, data, customerFilter, statusFilter, rowSelection }: {
  columns: any[];
  data: Record<string, any>[];
  customerFilter: string;
  statusFilter: string;
  rowSelection?: React.ComponentProps<typeof Table>['rowSelection'];
}) {
  const [pageNum, setPageNum] = useState(1);
  const getValue = useCallback((row: Record<string, any>, field: string) => {
    const value = row[field];
    const column = columns.find(column => column.dataIndex === field);
    if (column?.type === 'date' || isBusinessDateField(field)) return formatBusinessDate(value);
    if (column?.type === 'number' && value != null && value !== '') {
      const number = Number(String(value).replace(/[,，]/g, ''));
      if (Number.isFinite(number)) return number;
    }
    return value;
  }, [columns]);
  const filterOptions = useMemo(() => Object.fromEntries(columns.filter(column => column.dataIndex).map(column => [column.dataIndex,
    [...new Set(data.map(row => String(getValue(row, column.dataIndex) ?? '')))]
      .sort((a, b) => compareRecordValues(a, b, 'asc')),
  ])), [columns, data, getValue]);
  const sorting = useRecordSort(() => setPageNum(1), filterOptions);
  const rows = sorting.sortRows(filterForecastRows(data, customerFilter, statusFilter), getValue);
  useEffect(() => { setPageNum(1); }, [data, customerFilter, statusFilter]);
  return <Table
    className="crm-fixed-table"
    columns={sorting.columns(columns)} dataSource={rows} rowKey="_id" size="small" bordered sticky
    rowSelection={rowSelection}
    scroll={{ x: columns.reduce((sum, column) => sum + (Number(column.width) || 140), rowSelection ? 32 : 0), y: '100%' }}
    pagination={data.length > 50 ? { current: pageNum, defaultPageSize: 50, pageSizeOptions: [20, 50, 100],
      onChange: setPageNum, showSizeChanger: true, showTotal: total => `共 ${total} 条` } : false}
  />;
}

function FillPanel({ scopeFilters, controls, month, currentMonth, readOnly, importDisabled, filters, canDelete, canManage, replacesAllOnImport, uploading, onUpload, refreshKey, onChanged }: {
  scopeFilters: React.ReactNode;
  controls: React.ReactNode;
  month: string;
  currentMonth: string;
  readOnly: boolean;
  importDisabled: boolean;
  filters: ForecastFilterParams;
  canDelete: boolean;
  canManage: boolean;
  replacesAllOnImport: boolean;
  uploading: boolean;
  onUpload: (file: File) => Promise<boolean>;
  refreshKey: number;
  onChanged: () => void;
}) {
  const { message } = App.useApp();
  const [activeSheet, setActiveSheet] = useState<string>(FORECAST_SHEETS[0].key);
  const [sheetStates, setSheetStates] = useState<Record<string, SheetState>>(emptySheetStates);
  const [customerFilter, setCustomerFilter] = useState('');
  const [statusFilter, setStatusFilter] = useState('');
  const [selectedRowKeys, setSelectedRowKeys] = useState<number[]>([]);
  const [deleting, setDeleting] = useState(false);
  const [editRecord, setEditRecord] = useState<Record<string, any> | null>(null);
  const [editCustomerName, setEditCustomerName] = useState('');
  const [editProductModule, setEditProductModule] = useState('');
  const [editReportingTime, setEditReportingTime] = useState('');
  const [editContractType, setEditContractType] = useState('');
  const [editing, setEditing] = useState(false);
  const [createTarget, setCreateTarget] = useState<{ month: string; sheetType: string } | null>(null);
  const [createForm] = Form.useForm();
  const [creating, setCreating] = useState(false);
  const createPending = useRef(false);
  const createContractType = Form.useWatch('合同类型', createForm);

  const loadSheet = useCallback(async (sheetKey: string) => {
    if (!month) return;
    setSheetStates(prev => ({ ...prev, [sheetKey]: { ...prev[sheetKey], loading: true } }));
    try {
      const [dataRes, colRes] = await Promise.all([
        getForecastSheetData(month, sheetKey, filters),
        getForecastSheetColumns(sheetKey),
      ]);
      const rawColumns = (colRes.data || []).filter((c: any) => c.hidden !== 'true').map((c: any) => ({
        ...c,
        title: c.title, dataIndex: c.dataIndex || c.title, key: c.key || c.title, width: 140, ellipsis: true,
        ...(c.type === 'date' || isBusinessDateField(c.dataIndex || c.key || c.title)
          ? { render: (value: any) => formatBusinessDate(value) } : {}),
        ...(c.title === '全年可确认收入' ? { render: (value: any) => value == null || value === '' ? '' : money(value) } : {}),
        ...(c.title === '年度维护占比' ? { render: (value: any) => value == null || value === '' ? '' : `${(Number(value) * 100).toFixed(2)}%` } : {}),
      }));
      const data = (dataRes.data || []).map((row: any, idx: number) => {
        let parsed: Record<string, any> = {};
        try { if (row.dataJson) parsed = JSON.parse(row.dataJson); } catch {}
        return {
          ...parsed,
          _id: row.id,
          _status: row.completeStatus,
          _sheetType: row.sheetType,
          _customerName: row.customerName,
          _productModule: row.productModule,
          _rowKey: idx,
        };
      });
      setSheetStates(prev => ({ ...prev, [sheetKey]: { data, columns: rawColumns, loading: false, loaded: true } }));
    } catch {
      setSheetStates(prev => ({ ...prev, [sheetKey]: { ...prev[sheetKey], loading: false } }));
    }
  }, [month, filters]);

  // 月份/刷新变化时，重置缓存并加载当前 sheet
  useEffect(() => {
    setSheetStates(emptySheetStates());
    setSelectedRowKeys([]);
    setCreateTarget(null);
    setEditRecord(null);
    if (month) loadSheet(activeSheet);
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [month, refreshKey, filters]);

  const handleTabChange = (key: string) => {
    setActiveSheet(key);
    setSelectedRowKeys([]);
    setCreateTarget(null);
    setEditRecord(null);
    if (!sheetStates[key]?.loaded) loadSheet(key);
  };

  const handleStatusChange = async (sheetKey: string, rowKey: number, id: number, status: string) => {
    if (readOnly) { message.warning('历史月份仅支持查看，不能修改完成情况'); return; }
    try {
      await updateForecastStatus(id, status);
      setSheetStates(prev => ({
        ...prev,
        [sheetKey]: {
          ...prev[sheetKey],
          data: prev[sheetKey].data.map(r => r._rowKey === rowKey ? { ...r, _status: status } : r),
        },
      }));
      message.success('已更新完成情况');
    } catch (err: any) {
      message.error(err?.msg || err?.message || '更新失败');
    }
  };

  const handleDelete = async () => {
    if (!selectedRowKeys.length) { message.warning('请先选择要删除的数据'); return; }
    if (readOnly) { message.warning('历史月份仅支持查看，不能删除'); return; }
    setDeleting(true);
    try {
      await deleteForecastRows(selectedRowKeys);
      message.success(`已删除 ${selectedRowKeys.length} 条预测数据`);
      setSelectedRowKeys([]);
      await loadSheet(activeSheet);
      onChanged();
    } catch (err: any) {
      message.error(err?.msg || err?.message || '删除失败');
    }
    setDeleting(false);
  };

  const openEdit = (record: Record<string, any>) => {
    setEditRecord(record);
    setEditCustomerName(String(record._customerName || record['客户名称'] || ''));
    setEditProductModule(String(record._productModule || record['产品模块'] || ''));
    setEditReportingTime(String(record['预测填报时间'] || ''));
    setEditContractType(String(record[record._sheetType === 'xinqian' ? '合同类型' : '款项类型'] || ''));
  };

  const handleEdit = async () => {
    if (!editRecord) return;
    if (!editCustomerName.trim()) { message.warning('请输入客户名称'); return; }
    if (editRecord._sheetType === 'xinqian' && !editProductModule.trim()) {
      message.warning('请输入产品模块');
      return;
    }
    setEditing(true);
    try {
      await updateForecastRow(editRecord._id, editCustomerName, editProductModule, editReportingTime,
        editRecord._sheetType === 'xinqian' ? editContractType : undefined, editRecord._sheetType === 'xinqian' ? undefined : editContractType);
      message.success('预测信息已更新');
      setEditRecord(null);
      onChanged();
    } catch (err: any) {
      message.error(err?.msg || err?.message || '更新失败');
    } finally {
      setEditing(false);
    }
  };

  const openCreate = () => {
    if (!canManage || readOnly || !month || !sheetStates[activeSheet]?.loaded) return;
    createForm.resetFields();
    createForm.setFieldsValue({ 完成情况: FORECAST_STATUS[0] });
    setCreateTarget({ month, sheetType: activeSheet });
  };

  const handleCreate = async () => {
    if (!createTarget || !canManage || readOnly || createPending.current) return;
    createPending.current = true;
    setCreating(true);
    try {
      const values = await createForm.validateFields();
      const payload = Object.fromEntries(Object.entries(values).map(([key, value]) => [key,
        dayjs.isDayjs(value) ? value.format('YYYY-MM-DD') : value ?? '',
      ]));
      await createForecastRow(createTarget.month, createTarget.sheetType, payload);
      message.success('新增成功');
      setCreateTarget(null);
      onChanged();
    } catch { /* 表单和统一请求拦截器显示错误，失败时保留填写内容。 */ }
    finally { createPending.current = false; setCreating(false); }
  };

  const buildColumns = (sheetKey: string, rawColumns: any[]) => ([
    {
      title: '完成情况',
      dataIndex: '_status',
      key: '_status',
      width: 150,
      fixed: 'left' as const,
      render: (status: string, record: any) => !canManage ? <Tag color={STATUS_COLOR[status]}>{status}</Tag> : (
        <Select
          size="small"
          style={{ width: 130 }}
          value={status}
          disabled={readOnly}
          onChange={(val) => handleStatusChange(sheetKey, record._rowKey, record._id, val)}
          options={FORECAST_STATUS.map(s => ({
            value: s,
            label: <Tag color={STATUS_COLOR[s]} style={{ marginInlineEnd: 0 }}>{s}</Tag>,
          }))}
        />
      ),
    },
    ...rawColumns.filter(column => column.dataIndex !== '完成情况'),
    ...(canManage ? [{
      title: '操作',
      key: '_operation',
      sortable: false,
      width: 80,
      fixed: 'right' as const,
      render: (_: any, record: any) => (
        <Button type="link" size="small" icon={<EditOutlined />} disabled={readOnly} onClick={() => openEdit(record)}>
          编辑
        </Button>
      ),
    }] : []),
  ]);

  return (
    <div className="forecast-fill-workspace crm-fixed-page" style={{ paddingTop: 20 }}>
      <div className="forecast-fill-header">
        <span className="forecast-fill-title">预测填报</span>
        {canManage && <UploadBar currentMonth={currentMonth} disabled={importDisabled} replaceAll={replacesAllOnImport} uploading={uploading} onUpload={onUpload}
          onAdd={openCreate} addDisabled={readOnly || !month || !sheetStates[activeSheet]?.loaded} />}
        <div className="forecast-fill-actions">
          {controls}
          {canDelete && (
            <Button
              danger
              icon={<DeleteOutlined />}
              loading={deleting}
              disabled={readOnly || !selectedRowKeys.length}
              onClick={handleDelete}
            >
              删除选中
            </Button>
          )}
        </div>
      </div>
      <div className="dashboard-glass-card forecast-fill-card crm-fixed-page">
      <div className="forecast-fill-filter-row">
      <SemiFilterGrid>
        <SemiFilterItem label="客户名称"><AutoComplete allowClear placeholder="客户名称" value={customerFilter} onChange={setCustomerFilter} style={{ width: '100%' }}
          options={[...new Set(Object.values(sheetStates).flatMap(sheet => sheet.data.map(row => String(row['客户名称'] || row['实际客户名称'] || row._customerName || ''))))]
            .filter(value => value && value.includes(customerFilter)).slice(0, 50).map(value => ({ value }))} /></SemiFilterItem>
        <SemiFilterItem label="完成情况"><ListFilterControl name="completeStatus"><Select
          allowClear
          placeholder="完成情况"
          value={statusFilter || undefined}
          onChange={(value) => setStatusFilter(value || '')}
          style={{ width: '100%' }}
          options={FORECAST_STATUS.map(status => ({ label: status, value: status }))}
        /></ListFilterControl></SemiFilterItem>
        {scopeFilters}
      </SemiFilterGrid>
      </div>
      {!month ? <Empty description="暂无预测数据，请选择月份并上传预测表" style={{ padding: '48px 0' }} /> : <Tabs
        className="crm-fixed-tabs"
        activeKey={activeSheet}
        onChange={handleTabChange}
        type="card"
        items={FORECAST_SHEETS.map(s => {
          const st = sheetStates[s.key];
          const filteredData = filterForecastRows(st?.data || [], customerFilter, statusFilter);
          return {
            key: s.key,
            label: <span>{s.label}{st?.loaded ? <span style={{ color: '#8c8c8c', marginLeft: 4 }}>({filteredData.length})</span> : null}</span>,
            children: (
              <Spin spinning={st?.loading || false} wrapperClassName="crm-fixed-loading">
                {st?.loaded ? (
                  st.data.length > 0 ? (
                    <ForecastSheetTable
                      columns={buildColumns(s.key, st.columns)}
                      data={st.data}
                      customerFilter={customerFilter}
                      statusFilter={statusFilter}
                      rowSelection={canDelete && !readOnly ? {
                        selectedRowKeys,
                        onChange: (keys) => setSelectedRowKeys(keys as number[]),
                      } : undefined}
                    />
                  ) : <Empty description="该表暂无数据" />
                ) : <div style={{ textAlign: 'center', padding: 40, color: '#8c8c8c' }}>加载中...</div>}
              </Spin>
            ),
          };
        })}
      />}
      </div>
      <Modal
        title="编辑预测信息"
        open={!!editRecord}
        confirmLoading={editing}
        onOk={handleEdit}
        onCancel={() => setEditRecord(null)}
        destroyOnHidden
      >
        <Space direction="vertical" style={{ width: '100%' }} size={16}>
          <label>
            <div style={{ marginBottom: 6 }}>客户名称</div>
            <Input value={editCustomerName} onChange={(e) => setEditCustomerName(e.target.value)} placeholder="须精确匹配有效客户主数据" />
          </label>
          {editRecord?._sheetType === 'xinqian' && (
            <label>
              <div style={{ marginBottom: 6 }}>产品模块</div>
              <Input value={editProductModule} onChange={(e) => setEditProductModule(e.target.value)} />
            </label>
          )}
          <label>
            <div style={{ marginBottom: 6 }}>{editRecord?._sheetType === 'xinqian' ? '合同类型' : '款项类型'}</div>
            <Select aria-label={editRecord?._sheetType === 'xinqian' ? '合同类型' : '款项类型'} allowClear style={{ width: '100%' }} value={editContractType || undefined}
              onChange={value => setEditContractType(value || '')} options={(sheetStates[editRecord?._sheetType || activeSheet]?.columns
                .find(column => column.dataIndex === (editRecord?._sheetType === 'xinqian' ? '合同类型' : '款项类型'))?.options || '').split(',').filter(Boolean).map((value: string) => ({ label: value, value }))} />
          </label>
          <label>
            <div style={{ marginBottom: 6 }}>预测填报时间</div>
            <Select aria-label="预测填报时间" allowClear style={{ width: '100%' }} value={editReportingTime || undefined}
              onChange={value => setEditReportingTime(value || '')} options={FORECAST_REPORTING_TIMES.map(value => ({ label: value, value }))} />
          </label>
        </Space>
      </Modal>
      <Modal title={`新增${FORECAST_SHEETS.find(sheet => sheet.key === createTarget?.sheetType)?.label || '预测'}`}
        open={!!createTarget} onOk={handleCreate} confirmLoading={creating} width={760}
        onCancel={() => { if (!createPending.current) setCreateTarget(null); }} destroyOnHidden
        bodyStyle={{ maxHeight: 'calc(100vh - 260px)', overflowY: 'auto' }}>
        <Form form={createForm} layout="vertical" preserve={false}>
          <div className="crm-service-edit-grid">
            {(sheetStates[createTarget?.sheetType || activeSheet]?.columns || []).map(column => {
              const name = column.dataIndex;
              const required = ['客户名称', '客户经理', ...(createTarget?.sheetType === 'xinqian'
                ? ['产品模块', '合同类型', '预测维护金额'] : ['回款笔次'])].includes(name);
              const calculated = createTarget?.sheetType === 'xinqian' && (name === '年度维护占比'
                || (name === '全年可确认收入' && createContractType === '维护合同'));
              const options: readonly string[] | null = column.options ? column.options.split(',') : name === '预测填报时间' ? FORECAST_REPORTING_TIMES : name === '完成情况' ? FORECAST_STATUS : null;
              return <Form.Item key={name} name={name} label={column.title} rules={required ? [{ required: true, message: `请填写${column.title}` }] : []}>
                {options ? <Select allowClear options={options.map(value => ({ label: value, value }))} />
                  : column.type === 'date' ? <DatePicker format="YYYY-MM-DD" style={{ width: '100%' }} />
                  : column.type === 'number' ? <InputNumber stringMode disabled={calculated} placeholder={calculated ? '保存后自动计算' : undefined} style={{ width: '100%' }} />
                  : <Input />}
              </Form.Item>;
            })}
          </div>
        </Form>
      </Modal>
    </div>
  );
}

function UploadBar({ currentMonth, disabled, replaceAll, uploading, onUpload, onAdd, addDisabled }: {
  currentMonth: string;
  disabled: boolean;
  replaceAll: boolean;
  uploading: boolean;
  onUpload: (file: File) => Promise<boolean>;
  onAdd?: () => void;
  addDisabled?: boolean;
}) {
  return (
    <Space className="forecast-fill-upload">
      <span style={{ color: '#6b7280' }}>上传月份</span>
      <Tag color={disabled ? 'default' : 'blue'}>{currentMonth}</Tag>
      <Upload showUploadList={false} accept=".xlsx,.xls" beforeUpload={(file) => { onUpload(file); return false; }} disabled={disabled}>
        <Button icon={<UploadOutlined />} type="primary" loading={uploading} disabled={disabled}>上传预测数据</Button>
      </Upload>
      <Tag color={disabled ? 'orange' : replaceAll ? 'red' : 'blue'}>
        {disabled ? '仅当前月份可导入' : replaceAll ? '导入后全量替换本月共享数据' : '按业务主键增量修改或新增'}
      </Tag>
      {onAdd && <Button icon={<PlusOutlined />} onClick={onAdd} disabled={addDisabled}>新增</Button>}
    </Space>
  );
}

/* ============================ 分析 ============================ */

function AnalysisPanel({ month, filters, refreshKey }: { month: string; filters: ForecastFilterParams; refreshKey: number }) {
  const { message } = App.useApp();
  const [loading, setLoading] = useState(false);
  const [overview, setOverview] = useState<any>(null);
  const [summary, setSummary] = useState<any>(null);
  const [diff, setDiff] = useState<any>(null);
  const [detailOpen, setDetailOpen] = useState(false);
  const [detailLoading, setDetailLoading] = useState(false);
  const [detailTitle, setDetailTitle] = useState('');
  const [detailGroupKey, setDetailGroupKey] = useState('');
  const [detailRows, setDetailRows] = useState<ForecastProgressDetail[]>([]);

  const load = useCallback(async () => {
    if (!month) { setOverview(null); setSummary(null); setDiff(null); return; }
    setLoading(true);
    try {
      const [o, s, d] = await Promise.all([
        getForecastOverview(month, filters),
        getForecastSummary(month, filters),
        getForecastDiff(month, filters),
      ]);
      setOverview(o.data); setSummary(s.data); setDiff(d.data);
    } catch {
      setOverview(null); setSummary(null); setDiff(null);
    }
    setLoading(false);
  }, [month, filters]);

  useEffect(() => { load(); }, [load, refreshKey]);

  const openProgressDetail = async (record: any, metricKey: ForecastMetricKey, metricLabel: string) => {
    setDetailTitle(`${record.label} · ${metricLabel}`);
    setDetailGroupKey(record.groupKey);
    setDetailRows([]);
    setDetailOpen(true);
    setDetailLoading(true);
    try {
      const res = await getForecastProgressDetails(
        month, record.groupKey, record.categoryKey || undefined, metricKey, filters,
      );
      setDetailRows(res.data || []);
    } catch {
      setDetailRows([]);
      message.error('下钻明细加载失败');
    } finally {
      setDetailLoading(false);
    }
  };

  const openSummaryDetail = async (
    sheetType: string,
    tableTitle: string,
    category: string | undefined,
    metricKey: ForecastSummaryMetricKey,
    metricLabel: string,
  ) => {
    setDetailTitle(`${tableTitle} · ${category || '总计'} · ${metricLabel}`);
    setDetailGroupKey(sheetType);
    setDetailRows([]);
    setDetailOpen(true);
    setDetailLoading(true);
    try {
      const res = await getForecastSummaryDetails(month, sheetType, category, metricKey, filters);
      setDetailRows(res.data || []);
    } catch {
      setDetailRows([]);
      message.error('下钻明细加载失败');
    } finally {
      setDetailLoading(false);
    }
  };

  const openDiffDetail = async (
    category: string | undefined,
    metricKey: ForecastDiffMetricKey,
    metricLabel: string,
  ) => {
    setDetailTitle(`预测和同期差异 · ${category || '合计'} · ${metricLabel}`);
    setDetailGroupKey('xinqian');
    setDetailRows([]);
    setDetailOpen(true);
    setDetailLoading(true);
    try {
      const res = await getForecastDiffDetails(month, category, metricKey, filters);
      setDetailRows(res.data || []);
    } catch {
      setDetailRows([]);
      message.error('下钻明细加载失败');
    } finally {
      setDetailLoading(false);
    }
  };

  if (!month) return <div className="dashboard-glass-card"><Empty description="请选择预测月份" style={{ padding: '48px 0' }} /></div>;

  const metricColumn = (title: string, dataIndex: ForecastMetricKey, width = 150) => ({
    title,
    dataIndex,
    key: dataIndex,
    width,
    align: 'right' as const,
    render: (value: any, record: any) => {
      if (dataIndex === 'outsideDone' && record.groupKey === 'income') return '/';
      return <DrilldownAmount value={value} label={`${record.label}${title}`} onClick={() => openProgressDetail(record, dataIndex, title)} />;
    },
  });

  const overviewCols = [
    { title: '类别', dataIndex: 'label', key: 'label', width: 150 },
    metricColumn('预测完成', 'predicted'),
    metricColumn('预测-已完成', 'done'),
    metricColumn('预测-待完成', 'pending'),
    metricColumn('预测-不可完成', 'cannot'),
    metricColumn('差值（预测-已完成）', 'diff', 180),
    metricColumn('预测外已完成', 'outsideDone'),
    metricColumn('总计已完成', 'totalDone'),
  ];

  const detailColumns: any[] = [
    { title: '来源', dataIndex: 'source', key: 'source', width: 120, fixed: 'left' as const },
    { title: '完成情况', dataIndex: 'completeStatus', key: 'completeStatus', width: 130 },
    { title: '客户名称', dataIndex: 'customerName', key: 'customerName', width: 180, ellipsis: true },
    { title: '类别', dataIndex: 'category', key: 'category', width: 120 },
    { title: '产品/款项类型', dataIndex: 'productOrPaymentType', key: 'productOrPaymentType', width: 160, ellipsis: true },
    { title: '合同编号', dataIndex: 'contractNo', key: 'contractNo', width: 160, ellipsis: true,
      render: (value: any) => value || '/' },
    ...(detailGroupKey === 'xinqian' ? [] : [{
      title: detailGroupKey === 'huikuan_stock' ? '回款笔次' : '开票笔次',
      dataIndex: 'paymentRound', key: 'paymentRound', width: 150, ellipsis: true,
      render: (value: any) => value || '/',
    }]),
    { title: '责任人', dataIndex: 'responsible', key: 'responsible', width: 100 },
    { title: '计入当前值', dataIndex: 'amount', key: 'amount', width: 130, align: 'right' as const,
      render: (value: any) => value == null ? '/' : <strong>{money(value)}</strong> },
    { title: detailGroupKey === 'xinqian' ? '预测维护金额' : '预测金额', dataIndex: 'predictedAmount', key: 'predictedAmount', width: 120, align: 'right' as const,
      render: (value: any) => value == null ? '/' : money(value) },
    { title: detailGroupKey === 'xinqian' ? '预计/实际签署金额' : '实际金额', dataIndex: 'actualAmount', key: 'actualAmount', width: 150, align: 'right' as const,
      render: (value: any) => value == null ? '/' : money(value) },
  ];
  const detailAmountColumnIndex = detailColumns.findIndex(column => column.dataIndex === 'amount');
  const detailAmountTotal = detailRows.reduce((total, row) => total + (Number(row.amount) || 0), 0);
  const diffMetricColumns = forecastDiffColumns(diff);

  return (
    <Spin spinning={loading}>
      <div className="dashboard-glass-card weekly-main-card" style={{ display: 'grid', gap: 16 }}>
        <div className="chart-container weekly-section">
          <div className="chart-title">本月预测进度【单位：元】</div>
          <Table
            rowKey="key"
            dataSource={overview?.categories || []}
            columns={overviewCols}
            size="small" pagination={false} bordered
            className="anomaly-detail-table forecast-progress-table forecast-summary-values-table"
            rowClassName={(record: any) => {
              if (record.label === '存量开票' || record.label === '新签开票') return 'forecast-secondary-row';
              return record.categoryKey == null ? 'forecast-primary-row' : 'forecast-child-row';
            }}
            scroll={{ x: 1250 }}
            expandable={{ indentSize: 24 }}
          />
        </div>

        <CombinedSummaryTable summary={summary} onDrillDown={openSummaryDetail} />

        <div className="chart-container weekly-section">
          <div className="chart-title">{diff?.year || ''}年截止目前预测和同期差异情况（新签）【单位：元】</div>
          <Table
            rowKey="category"
            dataSource={diff?.rows || []}
            columns={[
              { title: '类别', dataIndex: 'category', key: 'category', width: 120 },
              ...diffMetricColumns.map((column) => ({
                title: column.title,
                dataIndex: column.key,
                key: column.key,
                align: 'right' as const,
                render: (value: any, record: any) => (
                  <DrilldownAmount
                    value={value}
                    label={`${record.category}${column.title}`}
                    onClick={() => openDiffDetail(record.category, column.key, column.title)}
                  />
                ),
              })),
            ]}
            size="small" pagination={false} bordered
            className="anomaly-detail-table forecast-summary-values-table"
            scroll={{ x: 1540 }}
            summary={() => diff?.total ? (
              <Table.Summary.Row className="subtotal-row">
                <Table.Summary.Cell index={0}>合计</Table.Summary.Cell>
                {diff.total.map((v: any, i: number) => (
                  <Table.Summary.Cell index={i + 1} key={i} align="right">
                    <DrilldownAmount
                      value={v}
                      label={`合计${diffMetricColumns[i]?.title || ''}`}
                      onClick={() => openDiffDetail(undefined, diffMetricColumns[i].key, diffMetricColumns[i].title)}
                    />
                  </Table.Summary.Cell>
                ))}
              </Table.Summary.Row>
            ) : null}
          />
        </div>

        <Drawer
          title={`数据下钻：${detailTitle}`}
          open={detailOpen}
          onClose={() => setDetailOpen(false)}
          width="80%"
          rootClassName="crm-drilldown-drawer"
          destroyOnHidden
        >
          <Spin spinning={detailLoading}>
            {detailRows.length ? (
              <Table
                rowKey="id"
                dataSource={detailRows}
                columns={detailColumns}
                size="small"
                scroll={{ x: 'max-content', y: '100%' }}
                pagination={{
                  pageSize: 20,
                  showSizeChanger: true,
                  showTotal: total => `共 ${total} 条`,
                }}
                summary={() => (
                  <Table.Summary.Row className="subtotal-row">
                    <Table.Summary.Cell index={0} colSpan={detailAmountColumnIndex}>明细合计</Table.Summary.Cell>
                    <Table.Summary.Cell index={detailAmountColumnIndex} align="right">
                      <strong>{money(detailAmountTotal)}</strong>
                    </Table.Summary.Cell>
                    <Table.Summary.Cell
                      index={detailAmountColumnIndex + 1}
                      colSpan={detailColumns.length - detailAmountColumnIndex - 1}
                    />
                  </Table.Summary.Row>
                )}
              />
            ) : (
              <Empty description="暂无明细" />
            )}
          </Spin>
        </Drawer>
      </div>
    </Spin>
  );
}

function CombinedSummaryTable({ summary, onDrillDown }: {
  summary: any;
  onDrillDown: (
    sheetType: string,
    tableTitle: string,
    category: string | undefined,
    metricKey: ForecastSummaryMetricKey,
    metricLabel: string,
  ) => void;
}) {
  const groups = [
    { key: 'xinqian', title: '新签预测', tableTitle: '全年可计入收入汇总', sheetType: 'xinqian', table: summary?.xinqian,
      metrics: [['maintenanceAmount', 'estimatedAmount'], ['invoiceOrPayableAmount', 'invoiceAmount'], ['incomeAmount', 'income']] },
    { key: 'kaipiao', title: '存量开票', tableTitle: '存量开票收入汇总', sheetType: 'kaipiao_stock', table: summary?.kaipiao,
      metrics: [['invoiceOrPayableAmount', 'payableAmount'], ['incomeAmount', 'income']] },
    { key: 'huikuan', title: '存量回款', tableTitle: '存量回款汇总', sheetType: 'huikuan_stock', table: summary?.huikuan,
      metrics: [['paymentPayableAmount', 'payableAmount']] },
  ] as const;
  const amountFields = ['maintenanceAmount', 'invoiceOrPayableAmount', 'incomeAmount', 'paymentPayableAmount'] as const;
  const availableGroups = groups.filter(group => group.table);
  if (!availableGroups.length) return null;

  const totals = Object.fromEntries(amountFields.map(field => [field, 0])) as Record<(typeof amountFields)[number], number>;
  const rows: any[] = [];
  availableGroups.forEach(group => {
    const values = (group.table?.total || []) as any[];
    const groupRow: any = {
      key: `${group.key}-group`,
      category: group.title,
      rowType: 'group',
      sheetType: group.sheetType,
      tableTitle: group.tableTitle,
      detailCategory: undefined,
      metricKeys: {},
    };
    group.metrics.forEach(([field, metricKey], index) => {
      groupRow[field] = values[index];
      groupRow.metricKeys[field] = metricKey;
      totals[field] += Number(values[index]) || 0;
    });
    const children = (group.table?.rows || []).map((source: any, rowIndex: number) => {
      const row: any = { key: `${group.key}-${rowIndex}`, category: source.category,
        rowType: 'detail', sheetType: group.sheetType, tableTitle: group.tableTitle,
        detailCategory: source.category, metricKeys: {} };
      group.metrics.forEach(([field, metricKey], index) => {
        row[field] = source[`col${index + 1}`];
        row.metricKeys[field] = metricKey;
      });
      return row;
    });
    if (children.length) groupRow.children = children;
    rows.push(groupRow);
  });
  rows.push({ key: 'forecast-income-total', category: '合计', rowType: 'total', ...totals, metricKeys: {} });
  const metricColumn = (title: string, field: string) => ({
    title, dataIndex: field, key: field, align: 'right' as const, width: 220,
    render: (value: any, record: any) => record.rowType === 'total' ? (
      <strong>{money(value)}</strong>
    ) : record.metricKeys[field] ? (
      <DrilldownAmount value={value} label={`${record.tableTitle}${record.detailCategory || '总计'}${title}`}
        onClick={() => onDrillDown(record.sheetType, record.tableTitle, record.detailCategory, record.metricKeys[field], title)} />
    ) : null,
  });
  return (
    <div className="chart-container weekly-section">
      <div className="chart-title">本月预测收入情况【单位：元】</div>
      <Table
        rowKey="key"
        dataSource={rows}
        columns={[
          { title: '合同/款项类型', dataIndex: 'category', key: 'category', width: 190, fixed: 'left' as const,
            render: (value: string, record: any) => record.rowType === 'total' ? <strong>{value}</strong> : value },
          metricColumn('预测维护金额', 'maintenanceAmount'),
          metricColumn('预计开票金额/存量开票应付金额', 'invoiceOrPayableAmount'),
          metricColumn('全年可确认收入/收入', 'incomeAmount'),
          metricColumn('存量回款应付金额', 'paymentPayableAmount'),
        ]}
        size="small" pagination={false} bordered
        className="anomaly-detail-table forecast-progress-table forecast-summary-values-table forecast-income-summary-table"
        scroll={{ x: 1100 }}
        expandable={{ indentSize: 24 }}
        rowClassName={(record: any) => record.rowType === 'detail'
          ? 'forecast-child-row'
          : `forecast-primary-row forecast-income-summary-${record.rowType}-row`}
      />
    </div>
  );
}

/* ============================ 高级透视 ============================ */

interface PivotSheetState {
  data: Record<string, any>[];
  fields: FieldDef[];
  config: PivotConfig;
  loading: boolean;
  loaded: boolean;
}

function PivotPanel({ month, filters, refreshKey }: { month: string; filters: ForecastFilterParams; refreshKey: number }) {
  const [states, setStates] = useState<Record<string, PivotSheetState>>(() => {
    const init: Record<string, PivotSheetState> = {};
    FORECAST_SHEETS.forEach(s => { init[s.key] = { data: [], fields: [], config: EMPTY_CONFIG, loading: false, loaded: false }; });
    return init;
  });

  const loadSheet = useCallback(async (sheetKey: string) => {
    if (!month) return;
    setStates(prev => ({ ...prev, [sheetKey]: { ...prev[sheetKey], loading: true } }));
    try {
      const [dataRes, fieldsRes, configRes] = await Promise.all([
        getForecastPivotData(month, sheetKey, filters),
        getForecastPivotFields(sheetKey),
        getForecastPivotConfig(sheetKey).catch(() => ({ data: null })),
      ]);
      let config = EMPTY_CONFIG;
      if (configRes.data?.configJson) { try { config = JSON.parse(configRes.data.configJson); } catch {} }
      config = normalizeForecastPivotConfig(config);
      setStates(prev => ({
        ...prev,
        [sheetKey]: {
          data: dataRes.data || [],
          fields: (fieldsRes.data || []).map((f: any) => ({ field: f.field, title: f.title, type: f.type || 'string' })),
          config, loading: false, loaded: true,
        },
      }));
    } catch {
      setStates(prev => ({ ...prev, [sheetKey]: { ...prev[sheetKey], loading: false } }));
    }
  }, [month, filters]);

  // 月份/刷新变化：重置加载状态
  useEffect(() => {
    setStates(prev => {
      const next = { ...prev };
      FORECAST_SHEETS.forEach(s => { next[s.key] = { ...next[s.key], loaded: false }; });
      return next;
    });
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [month, refreshKey, filters]);

  const handleConfigChange = useCallback((sheetKey: string, config: PivotConfig) => {
    config = normalizeForecastPivotConfig(config);
    setStates(prev => ({ ...prev, [sheetKey]: { ...prev[sheetKey], config } }));
    saveForecastPivotConfig(sheetKey, JSON.stringify(config)).catch(() => {});
  }, []);

  const [active, setActive] = useState<string>(FORECAST_SHEETS[0].key);
  useEffect(() => {
    if (month && !states[active]?.loaded) loadSheet(active);
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [month, active, refreshKey, filters]);

  if (!month) return <div className="dashboard-glass-card"><Empty description="请选择预测月份" style={{ padding: '48px 0' }} /></div>;

  return (
    <div className="dashboard-glass-card">
      <Tabs
        tabPosition="top"
        type="card"
        className="pivot-sheet-tabs"
        activeKey={active}
        onChange={(k) => { setActive(k); if (!states[k]?.loaded) loadSheet(k); }}
        items={FORECAST_SHEETS.map(s => ({
          key: s.key,
          label: s.label,
          children: (
            <Spin spinning={states[s.key]?.loading || false}>
              {states[s.key]?.loaded ? (
                states[s.key].data.length > 0 ? (
                  <PivotTable
                    data={states[s.key].data}
                    fields={states[s.key].fields}
                    initialConfig={states[s.key].config}
                    onConfigChange={(cfg) => handleConfigChange(s.key, cfg)}
                  />
                ) : <Empty description="该表暂无数据" />
              ) : <Empty description="点击上方工作表卡片加载透视数据" />}
            </Spin>
          ),
        }))}
      />
    </div>
  );
}
