import { useCallback, useEffect, useMemo, useState } from 'react';
import {
  App, Button, Empty, Input, Select, Space, Spin, Table, Tabs, Tag, Typography, Upload,
} from 'antd';
import {
  UploadOutlined, ReloadOutlined, ExportOutlined, SearchOutlined, SyncOutlined, DeleteOutlined,
} from '@ant-design/icons';
import dayjs from 'dayjs';
import {
  FORECAST_SHEETS, FORECAST_STATUS,
  importForecastData, getForecastMonths, getForecastSheetData, getForecastSheetColumns,
  updateForecastStatus, syncForecastCompleted, getForecastOverview, getForecastSummary,
  getForecastDiff, exportForecast,
  getForecastPivotData, getForecastPivotFields, getForecastPivotConfig, saveForecastPivotConfig,
  deleteForecastRows, getForecastFilterOptions,
  type ForecastFilterParams,
} from '../../api/forecast';
import { getImportErrorMessage } from '../../utils/importError';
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
  managerOptions?: any[];
  groupOptions?: any[];
  currentMonth?: string;
}

const emptySheetStates = (): Record<string, SheetState> => {
  const init: Record<string, SheetState> = {};
  FORECAST_SHEETS.forEach(s => { init[s.key] = { data: [], columns: [], loading: false, loaded: false }; });
  return init;
};

function filterForecastRows(rows: Record<string, any>[], customerName: string) {
  const customerText = customerName.trim();
  return rows.filter(row => {
    const customer = String(row['客户名称'] || row['实际客户名称'] || '');
    return !customerText || customer.includes(customerText);
  });
}

function withoutThousandSeparator(config: PivotConfig): PivotConfig {
  return {
    ...config,
    values: (config.values || []).map(value => (
      value.format?.kind === 'number'
        ? { ...value, format: { ...value.format, thousand: false } }
        : value
    )),
  };
}

export default function ForecastAnalysis() {
  const { modal, message } = App.useApp();
  const [months, setMonths] = useState<string[]>([]);
  const [selectedMonth, setSelectedMonth] = useState<string>('');
  const [filterOptions, setFilterOptions] = useState<FilterOptions>({});
  const [selectedManagerIds, setSelectedManagerIds] = useState<number[]>([]);
  const [selectedDeptIds, setSelectedDeptIds] = useState<number[]>([]);
  const [uploading, setUploading] = useState(false);
  const [syncing, setSyncing] = useState(false);
  const currentMonth = filterOptions.currentMonth || dayjs().format('YYYY-MM');
  const readOnly = !!selectedMonth && selectedMonth !== currentMonth;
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

  const handleUpload = async (file: File) => {
    const month = currentMonth;
    setUploading(true);
    const formData = new FormData();
    formData.append('file', file);
    try {
      await importForecastData(formData, month);
      message.success(`已导入 ${month} 预测数据`);
      await loadMonths(month);
      setRefreshKey(k => k + 1);
    } catch (err: any) {
      const errMsg = getImportErrorMessage(err, '上传预测数据失败');
      modal.error({
        title: '预测数据上传失败',
        content: errMsg,
      });
    }
    setUploading(false);
    return false;
  };

  const handleSync = async () => {
    if (!selectedMonth) { message.warning('请先选择预测月份'); return; }
    if (readOnly) { message.warning('历史月份仅支持查看，不能同步已完成'); return; }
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
  const isGroupFilter = ['manager', 'director', 'admin', 'sysadmin'].includes(filterOptions.roleLevel || '');
  const isTeamLead = filterOptions.roleLevel === 'team_lead';

  return (
    <div className="weekly-analysis-page dashboard-page">
      <div className="weekly-analysis-header">
        <div>
          <Title level={4} style={{ margin: 0, color: '#1d1d1f', fontWeight: 700 }}>预测分析</Title>
          <Text type="secondary">月度预测填报 · 进度分析 · 与已完成动态联动</Text>
        </div>
        <Space wrap>
          <span style={{ color: '#6b7280' }}>预测月份</span>
          <Select
            style={{ width: 130 }}
            value={selectedMonth || undefined}
            placeholder="选择月份"
            onChange={setSelectedMonth}
            options={months.map(m => ({ label: m, value: m }))}
            notFoundContent="暂无数据"
          />
          {isTeamLead && (
            <Select
              mode="multiple"
              allowClear
              maxTagCount="responsive"
              style={{ minWidth: 220 }}
              placeholder="筛选客户经理"
              value={selectedManagerIds}
              onChange={setSelectedManagerIds}
              options={managerOptions}
            />
          )}
          {isGroupFilter && (
            <Select
              mode="multiple"
              allowClear
              maxTagCount="responsive"
              style={{ minWidth: 220 }}
              placeholder="筛选组别"
              value={selectedDeptIds}
              onChange={setSelectedDeptIds}
              options={groupOptions}
            />
          )}
          <Button icon={<SyncOutlined />} loading={syncing} onClick={handleSync} disabled={!selectedMonth || readOnly}>对齐已完成</Button>
          <Button icon={<ExportOutlined />} onClick={handleExport} disabled={!selectedMonth}>导出</Button>
          <Button icon={<ReloadOutlined />} onClick={() => { loadMonths(); setRefreshKey(k => k + 1); }}>刷新</Button>
        </Space>
      </div>

      <Tabs
        defaultActiveKey="fill"
        items={[
          {
            key: 'fill',
            label: '预测填报',
            children: (
              <FillPanel
                month={selectedMonth}
                currentMonth={currentMonth}
                readOnly={readOnly}
                filters={filterParams}
                canDelete={!!filterOptions.canDelete}
                uploading={uploading}
                onUpload={handleUpload}
                refreshKey={refreshKey}
                onChanged={() => setRefreshKey(k => k + 1)}
              />
            ),
          },
          {
            key: 'analysis',
            label: '预测分析',
            children: <AnalysisPanel month={selectedMonth} filters={filterParams} refreshKey={refreshKey} />,
          },
          {
            key: 'pivot',
            label: '高级透视',
            children: <PivotPanel month={selectedMonth} filters={filterParams} refreshKey={refreshKey} />,
          },
        ]}
      />
    </div>
  );
}

/* ============================ 填报 ============================ */

function FillPanel({ month, currentMonth, readOnly, filters, canDelete, uploading, onUpload, refreshKey, onChanged }: {
  month: string;
  currentMonth: string;
  readOnly: boolean;
  filters: ForecastFilterParams;
  canDelete: boolean;
  uploading: boolean;
  onUpload: (file: File) => Promise<boolean>;
  refreshKey: number;
  onChanged: () => void;
}) {
  const { message } = App.useApp();
  const [activeSheet, setActiveSheet] = useState<string>(FORECAST_SHEETS[0].key);
  const [sheetStates, setSheetStates] = useState<Record<string, SheetState>>(emptySheetStates);
  const [customerFilter, setCustomerFilter] = useState('');
  const [selectedRowKeys, setSelectedRowKeys] = useState<number[]>([]);
  const [deleting, setDeleting] = useState(false);

  const loadSheet = useCallback(async (sheetKey: string) => {
    if (!month) return;
    setSheetStates(prev => ({ ...prev, [sheetKey]: { ...prev[sheetKey], loading: true } }));
    try {
      const [dataRes, colRes] = await Promise.all([
        getForecastSheetData(month, sheetKey, filters),
        getForecastSheetColumns(sheetKey),
      ]);
      const rawColumns = (colRes.data || []).map((c: any) => ({
        title: c.title, dataIndex: c.dataIndex || c.title, key: c.key || c.title, width: 140, ellipsis: true,
      }));
      const data = (dataRes.data || []).map((row: any, idx: number) => {
        let parsed: Record<string, any> = {};
        try { if (row.dataJson) parsed = JSON.parse(row.dataJson); } catch {}
        return { ...parsed, _id: row.id, _status: row.completeStatus, _rowKey: idx };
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
    if (month) loadSheet(activeSheet);
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [month, refreshKey, filters]);

  const handleTabChange = (key: string) => {
    setActiveSheet(key);
    setSelectedRowKeys([]);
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

  const buildColumns = (sheetKey: string, rawColumns: any[]) => ([
    {
      title: '完成情况',
      dataIndex: '_status',
      key: '_status',
      width: 150,
      fixed: 'left' as const,
      render: (status: string, record: any) => (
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
    ...rawColumns,
  ]);

  if (!month) {
    return (
      <div className="dashboard-glass-card">
        <UploadBar currentMonth={currentMonth} disabled={readOnly} uploading={uploading} onUpload={onUpload} />
        <Empty description="暂无预测数据，请选择月份并上传预测表" style={{ padding: '48px 0' }} />
      </div>
    );
  }

  return (
    <div className="dashboard-glass-card">
      <UploadBar currentMonth={currentMonth} disabled={readOnly} uploading={uploading} onUpload={onUpload} />
      <Space wrap style={{ marginBottom: 16 }}>
        <Input allowClear prefix={<SearchOutlined />} placeholder="客户名称" value={customerFilter} onChange={(e) => setCustomerFilter(e.target.value)} style={{ width: 220 }} />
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
      </Space>
      <Tabs
        activeKey={activeSheet}
        onChange={handleTabChange}
        type="card"
        items={FORECAST_SHEETS.map(s => {
          const st = sheetStates[s.key];
          const filteredData = filterForecastRows(st?.data || [], customerFilter);
          return {
            key: s.key,
            label: <span>{s.label}{st?.loaded ? <span style={{ color: '#8c8c8c', marginLeft: 4 }}>({filteredData.length})</span> : null}</span>,
            children: (
              <Spin spinning={st?.loading || false}>
                {st?.loaded ? (
                  filteredData.length > 0 ? (
                    (() => {
                      const columns = buildColumns(s.key, st.columns);
                      const scrollX = Math.max(900, columns.reduce((sum, col) => sum + (Number(col.width) || 140), 0));
                      return (
                    <Table
                      columns={columns}
                      dataSource={filteredData}
                      rowKey="_id"
                      size="small"
                      bordered
                      rowSelection={canDelete && !readOnly ? {
                        selectedRowKeys,
                        onChange: (keys) => setSelectedRowKeys(keys as number[]),
                      } : undefined}
                      scroll={{ x: scrollX }}
                      pagination={filteredData.length > 50 ? { pageSize: 50, showSizeChanger: true, showTotal: t => `共 ${t} 条` } : false}
                    />
                      );
                    })()
                  ) : <Empty description="该表暂无数据" />
                ) : <div style={{ textAlign: 'center', padding: 40, color: '#8c8c8c' }}>加载中...</div>}
              </Spin>
            ),
          };
        })}
      />
    </div>
  );
}

function UploadBar({ currentMonth, disabled, uploading, onUpload }: {
  currentMonth: string;
  disabled: boolean;
  uploading: boolean;
  onUpload: (file: File) => Promise<boolean>;
}) {
  return (
    <Space wrap style={{ marginBottom: 16 }}>
      <span style={{ color: '#6b7280' }}>上传月份</span>
      <Tag color={disabled ? 'default' : 'blue'}>{currentMonth}</Tag>
      <Upload showUploadList={false} accept=".xlsx,.xls" beforeUpload={(file) => { onUpload(file); return false; }} disabled={disabled}>
        <Button icon={<UploadOutlined />} type="primary" loading={uploading} disabled={disabled}>上传预测数据</Button>
      </Upload>
      <Tag color={disabled ? 'orange' : 'blue'}>{disabled ? '历史月份只读' : '按业务主键导入，已有数据更新，无数据新增'}</Tag>
    </Space>
  );
}

/* ============================ 分析 ============================ */

function AnalysisPanel({ month, filters, refreshKey }: { month: string; filters: ForecastFilterParams; refreshKey: number }) {
  const [loading, setLoading] = useState(false);
  const [overview, setOverview] = useState<any>(null);
  const [summary, setSummary] = useState<any>(null);
  const [diff, setDiff] = useState<any>(null);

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

  if (!month) return <div className="dashboard-glass-card"><Empty description="请选择预测月份" style={{ padding: '48px 0' }} /></div>;

  const overviewCols = [
    { title: '类别', dataIndex: 'label', key: 'label', width: 120 },
    { title: '预测完成', dataIndex: 'predicted', key: 'predicted', align: 'right' as const, render: money },
    { title: '已完成', dataIndex: 'done', key: 'done', align: 'right' as const, render: money },
    { title: '待完成', dataIndex: 'pending', key: 'pending', align: 'right' as const, render: money },
    { title: '不可完成', dataIndex: 'cannot', key: 'cannot', align: 'right' as const, render: money },
    { title: '差值(预测-已完成)', dataIndex: 'diff', key: 'diff', align: 'right' as const, render: money },
  ];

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
            className="anomaly-detail-table"
            scroll={{ x: 860 }}
          />
        </div>

        <SummaryTable title="全年可计入收入汇总" table={summary?.xinqian} />
        <SummaryTable title="存量开票收入汇总" table={summary?.kaipiao} />
        <SummaryTable title="存量回款汇总" table={summary?.huikuan} />

        <div className="chart-container weekly-section">
          <div className="chart-title">{diff?.year || ''}年预测和同期差异情况（新签）【单位：元】</div>
          <Table
            rowKey="category"
            dataSource={diff?.rows || []}
            columns={[
              { title: '类别', dataIndex: 'category', key: 'category', width: 120 },
              { title: `${diff?.monthLabel || ''}月预测`, dataIndex: 'monthForecast', key: 'monthForecast', align: 'right' as const, render: money },
              { title: `${diff?.lastYearMonthLabel || ''}月完成`, dataIndex: 'lastYearCompleted', key: 'lastYearCompleted', align: 'right' as const, render: money },
              { title: '差异（本月-同期）', dataIndex: 'diff', key: 'diff', align: 'right' as const, render: money },
            ]}
            size="small" pagination={false} bordered
            className="anomaly-detail-table"
            scroll={{ x: 720 }}
            summary={() => diff?.total ? (
              <Table.Summary.Row className="subtotal-row">
                <Table.Summary.Cell index={0}>合计</Table.Summary.Cell>
                {diff.total.map((v: any, i: number) => (
                  <Table.Summary.Cell index={i + 1} key={i} align="right">{money(v)}</Table.Summary.Cell>
                ))}
              </Table.Summary.Row>
            ) : null}
          />
        </div>
      </div>
    </Spin>
  );
}

function SummaryTable({ title, table }: { title: string; table: any }) {
  if (!table) return null;
  const columns: string[] = table.columns || [];
  const cols = columns.map((c: string, i: number) => i === 0
    ? { title: c, dataIndex: 'category', key: 'category', width: 140 }
    : { title: c, dataIndex: `col${i}`, key: `col${i}`, align: 'right' as const, render: money });
  const scrollX = Math.max(720, cols.length * 140);
  return (
    <div className="chart-container weekly-section">
      <div className="chart-title">{title}【单位：元】</div>
      <Table
        rowKey="category"
        dataSource={table.rows || []}
        columns={cols}
        size="small" pagination={false} bordered
        className="anomaly-detail-table"
        scroll={{ x: scrollX }}
        summary={() => (table.total && table.total.length) ? (
          <Table.Summary.Row className="subtotal-row">
            <Table.Summary.Cell index={0}>总计</Table.Summary.Cell>
            {table.total.map((v: any, i: number) => (
              <Table.Summary.Cell index={i + 1} key={i} align="right">{money(v)}</Table.Summary.Cell>
            ))}
          </Table.Summary.Row>
        ) : null}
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
      config = withoutThousandSeparator(config);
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
        tabPosition="left"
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
              ) : <Empty description="点击左侧数据表加载透视数据" />}
            </Spin>
          ),
        }))}
      />
    </div>
  );
}
