import ManagerFilter from '../../components/ManagerFilter';
import { useContext } from 'react';
import { FieldRuleContext } from '../../contexts/FieldRuleContext';
import { usePermission, useCanWriteRow } from '../../contexts/PermissionContext';
import useRecordSort from '../../hooks/useRecordSort';
import { useCallback, useEffect, useMemo, useRef, useState } from 'react';
import {
  App, Button, DatePicker, Drawer, Form, Modal, Select, Space, Table, Tabs, Tag, Typography,
} from 'antd';
import { Button as SemiButton, Input as SemiInput, Select as SemiSelect } from '@douyinfe/semi-ui';
import { IconDelete, IconDownload, IconImport, IconSearch } from '@douyinfe/semi-icons';
import dayjs from 'dayjs';
import type { ColumnsType } from '../../components/SemiAntCompat';
import ColumnFreezeControl, { useColumnFreeze } from '../../components/ColumnFreezeControl';
import FreezableTable from '../../components/FreezableTable';
import {
  normalizeSemiValue, SemiDataPage, SemiFilterGrid, SemiFilterItem,
  SemiStickyFilter, SemiTableCard, SemiToolbar,
} from '../../components/SemiDataPage';
import {
  PROJECT_FORECAST_STATUS, deleteProjectForecasts, downloadProjectForecastTemplate,
  getProjectForecastDetail, getProjectForecastOptions, getProjectForecastSummary,
  importProjectForecasts, listProjectForecasts, updateProjectForecastProgress,
  type ProjectForecast, type ProjectForecastOptions, type ProjectForecastQuery,
} from '../../api/projectForecast';
import { submitWeek } from '../../api/weeklyReport';
import useWeeklySubmitStatus from '../../hooks/useWeeklySubmitStatus';
import { showImportError } from '../../utils/importError';
import '../Dashboard/styles/dashboard.css';
import './weekly-analysis.css';

const { Title, Text } = Typography;

const STATUS_COLOR: Record<string, string> = {
  '待完成': 'blue', '已完成': 'green', '不可完成': 'red', '逾期': 'orange',
};

const defaultWidths: Record<string, number> = {
  completeStatus: 110, clueName: 220, customerName: 220, forecastAction: 300,
  plannedActionDate: 140, actionMethod: 130, customerContact: 150,
  actualCompleteDate: 140, customerManager: 120,
};

type FilterState = {
  clueName: string;
  customerName: string;
  completeStatus?: string;
  customerManagerUserId?: string;
};

const initialFilters: FilterState = { clueName: '', customerName: '' };

const formatDate = (value?: string) => value ? dayjs(value).format('YYYY-MM-DD') : '-';

const downloadBlob = (data: unknown, fileName: string) => {
  const blob = data instanceof Blob ? data : new Blob([data as BlobPart]);
  const url = URL.createObjectURL(blob);
  const anchor = document.createElement('a');
  anchor.href = url;
  anchor.download = fileName;
  anchor.click();
  URL.revokeObjectURL(url);
};

export default function ProjectForecastTracking() {
  const [refreshKey, setRefreshKey] = useState(0);
  return (
    <SemiDataPage>
      <div className="weekly-analysis-page dashboard-page">
        <div className="weekly-analysis-header">
          <div>
            <Title level={4} style={{ margin: 0, color: '#1d1d1f', fontWeight: 700 }}>线索动作预测</Title>
            <Text type="secondary">线索动作预测填报 · 完成进度分析 · 明细下钻</Text>
          </div>
        </div>
        <Tabs
          defaultActiveKey="fill"
          items={[
            {
              key: 'fill', label: '预测填报',
              children: <ForecastFill refreshKey={refreshKey} onChanged={() => setRefreshKey(key => key + 1)} />,
            },
            {
              key: 'analysis', label: '预测分析',
              children: <ForecastProgress refreshKey={refreshKey} />,
            },
          ]}
        />
      </div>
    </SemiDataPage>
  );
}

function ForecastFill({ refreshKey, onChanged }: { refreshKey: number; onChanged: () => void }) {
  const { fields: configuredFields, filterOptions: configuredFilters } = useContext(FieldRuleContext);
  const permission = usePermission();
  const canWriteRow = useCanWriteRow();
  const { modal, message } = App.useApp();
  const { submitted, refreshSubmitStatus, markSubmitted } = useWeeklySubmitStatus('project_forecast');
  const [editForm] = Form.useForm();
  const [filters, setFilters] = useState<FilterState>(initialFilters);
  const [query, setQuery] = useState<ProjectForecastQuery>({});
  const [rows, setRows] = useState<ProjectForecast[]>([]);
  const [total, setTotal] = useState(0);
  const [pageNum, setPageNum] = useState(1);
  const [pageSize, setPageSize] = useState(20);
  const sorting = useRecordSort(() => setPageNum(1));
  const [loading, setLoading] = useState(false);
  const [uploading, setUploading] = useState(false);
  const [options, setOptions] = useState<ProjectForecastOptions>({ managerOptions: [], canDelete: false });
  const [selectedRowKeys, setSelectedRowKeys] = useState<React.Key[]>([]);
  const [editOpen, setEditOpen] = useState(false);
  const [editing, setEditing] = useState<ProjectForecast | null>(null);
  const fileInputRef = useRef<HTMLInputElement>(null);
  const searchCardRef = useRef<HTMLDivElement>(null);
  const [searchBarH, setSearchBarH] = useState(128);
  const currentActionTitle = '预测动作';

  const [colWidths, setColWidths] = useState<Record<string, number>>(() => {
    try {
      const saved = localStorage.getItem('crm_project_forecast_col_widths');
      return saved ? { ...defaultWidths, ...JSON.parse(saved) } : defaultWidths;
    } catch { return defaultWidths; }
  });

  useEffect(() => {
    const element = searchCardRef.current;
    if (!element) return;
    const observer = new ResizeObserver(() => setSearchBarH(element.offsetHeight));
    observer.observe(element);
    setSearchBarH(element.offsetHeight);
    return () => observer.disconnect();
  }, []);

  useEffect(() => {
    getProjectForecastOptions().then(res => setOptions(res.data || { managerOptions: [], canDelete: false }));
    refreshSubmitStatus();
  }, [refreshSubmitStatus]);

  const fetchRows = useCallback(() => {
    const isCurrent = sorting.beginRequest();
    setLoading(true);
    listProjectForecasts({ ...sorting.query, ...query, pageNum, pageSize })
      .then(res => { if (!isCurrent()) return; setRows(res.rows || []); setTotal(res.total || 0); })
      .catch(() => {})
      .finally(() => { if (isCurrent()) setLoading(false); });
  }, [sorting.query, sorting.beginRequest, pageNum, pageSize, query]);

  useEffect(() => { fetchRows(); }, [fetchRows, refreshKey]);

  const handleSearch = () => {
    setPageNum(1);
    setQuery({
      clueName: filters.clueName.trim() || undefined,
      customerName: filters.customerName.trim() || undefined,
      completeStatus: filters.completeStatus,
      'params[dataScope]': filters.customerManagerUserId ? `user:${filters.customerManagerUserId}` : undefined,
    });
  };

  const handleResize = useCallback((key: string) => (_: unknown, data: { size: { width: number } }) => {
    setColWidths(previous => {
      const next = { ...previous, [key]: Math.max(70, data.size.width) };
      localStorage.setItem('crm_project_forecast_col_widths', JSON.stringify(next));
      return next;
    });
  }, []);

  const openEdit = (record: ProjectForecast) => {
    setEditing(record);
    editForm.setFieldsValue({
      completeStatus: record.completeStatus,
      actualCompleteDate: record.actualCompleteDate ? dayjs(record.actualCompleteDate) : null,
    });
    setEditOpen(true);
  };

  const saveEdit = async () => {
    if (!editing) return;
    const values = await editForm.validateFields();
    const actualDate = values.actualCompleteDate ? values.actualCompleteDate.format('YYYY-MM-DD') : undefined;
    if (values.completeStatus === '已完成' && !actualDate) {
      message.warning('完成情况为已完成时，实际完成日期必填');
      return;
    }
    if (actualDate && values.completeStatus !== '已完成') {
      message.warning('填写实际完成日期后，完成情况必须为已完成');
      return;
    }
    await updateProjectForecastProgress({
      id: editing.id, completeStatus: values.completeStatus, actualCompleteDate: actualDate,
    });
    message.success('线索动作预测进度已更新');
    setEditOpen(false);
    setEditing(null);
    fetchRows();
    refreshSubmitStatus();
    onChanged();
  };

  const handleSubmitWeek = () => submitWeek('project_forecast').then(({ data }) => {
    if (data.submitted) markSubmitted();
  }).catch(() => { /* 请求拦截器显示校验或提交失败原因。 */ });

  const handleTemplate = async () => {
    const blob = await downloadProjectForecastTemplate();
    downloadBlob(blob, '线索动作预测导入模板.xlsx');
  };

  const handleFileChange = (event: React.ChangeEvent<HTMLInputElement>) => {
    const file = event.target.files?.[0];
    event.target.value = '';
    if (!file) return;
    modal.confirm({
      title: '上传线索动作预测数据',
      content: '将按“线索名称”新增或覆盖线索动作预测数据，确认继续？',
      okText: '确认上传', cancelText: '取消',
      onOk: async () => {
        setUploading(true);
        const formData = new FormData();
        formData.append('file', file);
        try {
          const res = await importProjectForecasts(formData);
          message.success(`上传完成：新增 ${res.data?.inserted || 0} 条，更新 ${res.data?.updated || 0} 条`);
          setSelectedRowKeys([]);
          fetchRows();
          refreshSubmitStatus();
          onChanged();
        } catch (error: any) {
          showImportError(error, content => modal.error({
            title: '线索动作预测数据上传失败',
            content,
          }), '请检查文件内容后重试');
        } finally {
          setUploading(false);
        }
      },
    });
  };

  const handleDelete = () => {
    if (!selectedRowKeys.length) return;
    modal.confirm({
      title: '确认删除',
      content: `确定删除选中的 ${selectedRowKeys.length} 条线索动作预测数据吗？`,
      okButtonProps: { danger: true },
      onOk: async () => {
        await deleteProjectForecasts(selectedRowKeys as number[]);
        message.success(`已删除 ${selectedRowKeys.length} 条线索动作预测数据`);
        setSelectedRowKeys([]);
        fetchRows();
        refreshSubmitStatus();
        onChanged();
      },
    });
  };

  const col = (key: keyof ProjectForecast, title: string, extra: Record<string, unknown> = {}) => ({
    title, dataIndex: key, key, width: colWidths[key] || 120,
    onHeaderCell: () => ({ width: colWidths[key] || 120, onResize: handleResize(key) }),
    ...extra,
  });

  const columns: ColumnsType<ProjectForecast> = useMemo(() => [
    col('completeStatus', '完成情况', {
      render: (value: string) => <Tag color={STATUS_COLOR[value] || 'default'}>{value || '-'}</Tag>,
    }),
    col('clueName', '线索名称', { ellipsis: true }),
    col('customerName', '客户名称', { ellipsis: true }),
    col('forecastAction', currentActionTitle, { ellipsis: true }),
    col('plannedActionDate', '预计行动日期', { render: formatDate }),
    col('actionMethod', '行动方式'),
    col('customerContact', '客户方联系人', { ellipsis: true }),
    col('actualCompleteDate', '实际完成日期', { render: formatDate }),
    col('customerManager', '客户经理'),
    {
      title: '操作', key: 'actions', width: 90, fixed: 'right',
      render: (_: unknown, record: ProjectForecast) => (
        (!permission.namedPersonnelScope || canWriteRow(record.customerManagerUserId)) && (<SemiButton theme="borderless" size="small" type="primary" onClick={() => openEdit(record)}>编辑</SemiButton>)
      ),
    },
  ], [colWidths, currentActionTitle, permission]);

  const {
    freezeOptions, frozenColumnKeys, draftFrozenColumnKeys,
    setDraftFrozenColumnKeys, confirmFrozenColumns,
  } = useColumnFreeze<ProjectForecast>('crm_project_forecast_freeze_columns', columns);
  const totalWidth = Object.values(colWidths).reduce((sum, width) => sum + width, 0) + 90;

  return (
    <>
      <input ref={fileInputRef} type="file" accept=".xlsx,.xls" style={{ display: 'none' }} onChange={handleFileChange} />
      <SemiStickyFilter ref={searchCardRef}>
        <SemiFilterGrid>
          <SemiFilterItem label="线索名称" name="clueName">
            <SemiInput showClear placeholder="请输入线索名称" value={filters.clueName}
              onChange={value => setFilters(previous => ({ ...previous, clueName: value }))} />
          </SemiFilterItem>
          <SemiFilterItem label="客户名称" name="customerName">
            <SemiInput showClear placeholder="请输入客户名称" value={filters.customerName}
              onChange={value => setFilters(previous => ({ ...previous, customerName: value }))} />
          </SemiFilterItem>
          <SemiFilterItem label="完成情况" name="completeStatus">
            <SemiSelect showClear placeholder="全部" value={filters.completeStatus}
              optionList={(configuredFilters?.completeStatus ?? PROJECT_FORECAST_STATUS).map(value => ({ label: value, value }))}
              onChange={value => setFilters(previous => ({ ...previous, completeStatus: normalizeSemiValue(value) }))} />
          </SemiFilterItem>
          <SemiFilterItem label="客户经理">
            <ManagerFilter options={options.managerOptions} value={filters.customerManagerUserId}
              onChange={value => setFilters(prev => ({ ...prev, customerManagerUserId: value || undefined }))} />
          </SemiFilterItem>
        </SemiFilterGrid>
        <SemiToolbar
          actions={<>
            <SemiButton theme="solid" type="primary" icon={<IconSearch />} onClick={handleSearch}>查询</SemiButton>
            <SemiButton theme="solid" type={submitted ? 'primary' : 'warning'}
              style={submitted ? { backgroundColor: '#52c41a', borderColor: '#52c41a' } : undefined}
              onClick={handleSubmitWeek}>提交本周数据</SemiButton>
            <SemiButton theme="light" type="secondary" icon={<IconDownload />} onClick={handleTemplate}>模板下载</SemiButton>
            <SemiButton theme="light" type="secondary" icon={<IconImport />} loading={uploading}
              onClick={() => fileInputRef.current?.click()}>上传线索动作预测数据</SemiButton>
            {options.canDelete && (
              <SemiButton theme="light" type="danger" icon={<IconDelete />} disabled={!selectedRowKeys.length}
                onClick={handleDelete}>删除</SemiButton>
            )}
          </>}
          freeze={<ColumnFreezeControl options={freezeOptions} value={draftFrozenColumnKeys}
            appliedCount={frozenColumnKeys.length} onChange={setDraftFrozenColumnKeys} onConfirm={confirmFrozenColumns} />}
        />
      </SemiStickyFilter>
      <SemiTableCard>
        <FreezableTable<ProjectForecast> recordSort={sorting}
          size="small"
          sticky={{ offsetHeader: searchBarH + 6 }}
          rowSelection={options.canDelete ? { selectedRowKeys, onChange: setSelectedRowKeys } : undefined}
          columns={columns}
          freezeOptions={freezeOptions}
          frozenColumnKeys={frozenColumnKeys}
          dataSource={rows}
          rowKey="id"
          loading={loading}
          scrollX={totalWidth}
          topOffset={searchBarH}
          compactBottomArea
          pagination={{
            current: pageNum, pageSize, total, showSizeChanger: true,
            pageSizeOptions: ['20', '50', '100'], showTotal: count => `共 ${count} 条`,
            onChange: (page, size) => { setPageNum(page); setPageSize(size); },
          }}
        />
      </SemiTableCard>

      <Modal title="编辑线索动作预测进度" open={editOpen} destroyOnHidden
        onCancel={() => { setEditOpen(false); setEditing(null); }}
        footer={<Space><Button type="primary" onClick={saveEdit}>保存</Button><Button onClick={() => setEditOpen(false)}>取消</Button></Space>}>
        <Form form={editForm} layout="vertical" style={{ marginTop: 16 }}>
          <Form.Item name="completeStatus" label={configuredFields.completeStatus?.label ?? "完成情况"} rules={[{ required: true, message: '请选择完成情况' }]}>
            <Select options={(configuredFilters?.completeStatus ?? PROJECT_FORECAST_STATUS).map(value => ({ label: value, value }))} />
          </Form.Item>
          <Form.Item name="actualCompleteDate" label={configuredFields.actualCompleteDate?.label ?? "实际完成日期"}>
            <DatePicker style={{ width: '100%' }} format="YYYY-MM-DD" />
          </Form.Item>
        </Form>
      </Modal>
    </>
  );
}

function ForecastProgress({ refreshKey }: { refreshKey: number }) {
  const [loading, setLoading] = useState(false);
  const [summary, setSummary] = useState<Array<{ completeStatus: string; customerCount: number }>>([]);
  const [detailOpen, setDetailOpen] = useState(false);
  const [detailLoading, setDetailLoading] = useState(false);
  const [detailTitle, setDetailTitle] = useState('');
  const [detailRows, setDetailRows] = useState<ProjectForecast[]>([]);

  const loadSummary = useCallback(() => {
    setLoading(true);
    getProjectForecastSummary()
      .then(res => setSummary(res.data || []))
      .finally(() => setLoading(false));
  }, []);

  useEffect(() => { loadSummary(); }, [loadSummary, refreshKey]);

  const openDetail = async (status: string) => {
    setDetailTitle(`线索动作预测 · ${status}明细`);
    setDetailRows([]);
    setDetailOpen(true);
    setDetailLoading(true);
    try {
      const res = await getProjectForecastDetail(status);
      setDetailRows(res.data || []);
    } finally {
      setDetailLoading(false);
    }
  };

  const detailColumns = [
    { title: '完成情况', dataIndex: 'completeStatus', width: 100,
      render: (value: string) => <Tag color={STATUS_COLOR[value] || 'default'}>{value}</Tag> },
    { title: '线索名称', dataIndex: 'clueName', width: 200, ellipsis: true },
    { title: '客户名称', dataIndex: 'customerName', width: 200, ellipsis: true },
    { title: '预测动作', dataIndex: 'forecastAction', width: 280, ellipsis: true },
    { title: '预计行动日期', dataIndex: 'plannedActionDate', width: 130, render: formatDate },
    { title: '行动方式', dataIndex: 'actionMethod', width: 120 },
    { title: '客户方联系人', dataIndex: 'customerContact', width: 140 },
    { title: '实际完成日期', dataIndex: 'actualCompleteDate', width: 130, render: formatDate },
    { title: '客户经理', dataIndex: 'customerManager', width: 110 },
  ];

  return (
    <>
      <div className="dashboard-glass-card chart-container weekly-section">
        <div className="chart-title">线索动作预测进度</div>
        <Table
          size="small"
          loading={loading}
          rowKey="completeStatus"
          pagination={false}
          dataSource={summary}
          columns={[
            { title: '完成情况', dataIndex: 'completeStatus', width: 220,
              render: (value: string) => value === '合计' ? <strong>{value}</strong> : value },
            { title: '客户数', dataIndex: 'customerCount', align: 'right',
              render: (value: number, record) => (
                <Button type="link" size="small" style={{ padding: 0, height: 'auto' }}
                  onClick={() => openDetail(record.completeStatus)}>{Number(value || 0)}</Button>
              ) },
          ]}
          rowClassName={record => record.completeStatus === '合计' ? 'subtotal-row' : ''}
        />
      </div>

      <Drawer title={detailTitle} open={detailOpen} onClose={() => setDetailOpen(false)} width="80%" rootClassName="crm-drilldown-drawer">
        <Table<ProjectForecast>
          size="small" rowKey="id" loading={detailLoading} dataSource={detailRows}
          columns={detailColumns} scroll={{ x: 1410, y: '100%' }}
          pagination={{ pageSize: 20, showSizeChanger: true, pageSizeOptions: [20, 50, 100],
            showTotal: count => `共 ${count} 条` }}
        />
      </Drawer>
    </>
  );
}
