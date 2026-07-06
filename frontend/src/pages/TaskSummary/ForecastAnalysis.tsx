import { useCallback, useEffect, useState } from 'react';
import {
  App, Button, DatePicker, Empty, Input, Select, Space, Spin, Table, Tabs, Tag, Typography, Upload,
} from 'antd';
import {
  UploadOutlined, ReloadOutlined, ExportOutlined, SearchOutlined, SyncOutlined,
} from '@ant-design/icons';
import dayjs, { type Dayjs } from 'dayjs';
import {
  FORECAST_SHEETS, FORECAST_STATUS,
  importForecastData, getForecastMonths, getForecastSheetData, getForecastSheetColumns,
  updateForecastStatus, syncForecastCompleted, getForecastOverview, getForecastSummary,
  getForecastDiff, exportForecast,
  getForecastPivotData, getForecastPivotFields, getForecastPivotConfig, saveForecastPivotConfig,
} from '../../api/forecast';
import { getImportErrorMessage } from '../../utils/importError';
import PivotTable from '../../components/PivotTable';
import type { FieldDef, PivotConfig } from '../../components/PivotTable/types';
import { EMPTY_CONFIG } from '../../components/PivotTable/types';
import '../Dashboard/styles/dashboard.css';
import './weekly-analysis.css';

const { Title, Text } = Typography;

const money = (value: any) => (Number(value) || 0).toLocaleString('zh-CN', {
  minimumFractionDigits: 2,
  maximumFractionDigits: 2,
});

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

const emptySheetStates = (): Record<string, SheetState> => {
  const init: Record<string, SheetState> = {};
  FORECAST_SHEETS.forEach(s => { init[s.key] = { data: [], columns: [], loading: false, loaded: false }; });
  return init;
};

function filterForecastRows(rows: Record<string, any>[], manager: string, customerName: string) {
  const managerText = manager.trim();
  const customerText = customerName.trim();
  return rows.filter(row => {
    const person = String(row['客户经理'] || row['开票责任人'] || row['回款责任人'] || row['售前经理'] || '');
    const customer = String(row['客户名称'] || row['实际客户名称'] || '');
    return (!managerText || person.includes(managerText)) && (!customerText || customer.includes(customerText));
  });
}

export default function ForecastAnalysis() {
  const { message } = App.useApp();
  const [months, setMonths] = useState<string[]>([]);
  const [selectedMonth, setSelectedMonth] = useState<string>('');
  const [uploadMonth, setUploadMonth] = useState<Dayjs>(dayjs());
  const [uploading, setUploading] = useState(false);
  const [syncing, setSyncing] = useState(false);

  const loadMonths = useCallback(async (preferMonth?: string) => {
    try {
      const res = await getForecastMonths();
      const list = res.data || [];
      setMonths(list);
      setSelectedMonth(prev => preferMonth || prev || list[0] || '');
    } catch {}
  }, []);

  useEffect(() => { loadMonths(); }, [loadMonths]);

  const handleUpload = async (file: File) => {
    const month = uploadMonth.format('YYYY-MM');
    setUploading(true);
    const formData = new FormData();
    formData.append('file', file);
    try {
      await importForecastData(formData, month);
      message.success(`已导入 ${month} 预测数据`);
      await loadMonths(month);
    } catch (err: any) {
      message.error(getImportErrorMessage(err));
    }
    setUploading(false);
    return false;
  };

  const handleSync = async () => {
    if (!selectedMonth) { message.warning('请先选择预测月份'); return; }
    setSyncing(true);
    try {
      const res = await syncForecastCompleted(selectedMonth);
      message.success(`同步完成，命中并更新 ${res.data?.matched || 0} 条为「已完成」`);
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
      const res: any = await exportForecast(selectedMonth);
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
          <Button icon={<SyncOutlined />} loading={syncing} onClick={handleSync}>同步已完成</Button>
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
                uploadMonth={uploadMonth}
                setUploadMonth={setUploadMonth}
                uploading={uploading}
                onUpload={handleUpload}
                refreshKey={refreshKey}
              />
            ),
          },
          {
            key: 'analysis',
            label: '预测分析',
            children: <AnalysisPanel month={selectedMonth} refreshKey={refreshKey} />,
          },
          {
            key: 'pivot',
            label: '高级透视',
            children: <PivotPanel month={selectedMonth} refreshKey={refreshKey} />,
          },
        ]}
      />
    </div>
  );
}

/* ============================ 填报 ============================ */

function FillPanel({ month, uploadMonth, setUploadMonth, uploading, onUpload, refreshKey }: {
  month: string;
  uploadMonth: Dayjs;
  setUploadMonth: (d: Dayjs) => void;
  uploading: boolean;
  onUpload: (file: File) => Promise<boolean>;
  refreshKey: number;
}) {
  const { message } = App.useApp();
  const [activeSheet, setActiveSheet] = useState<string>(FORECAST_SHEETS[0].key);
  const [sheetStates, setSheetStates] = useState<Record<string, SheetState>>(emptySheetStates);
  const [managerFilter, setManagerFilter] = useState('');
  const [customerFilter, setCustomerFilter] = useState('');

  const loadSheet = useCallback(async (sheetKey: string) => {
    if (!month) return;
    setSheetStates(prev => ({ ...prev, [sheetKey]: { ...prev[sheetKey], loading: true } }));
    try {
      const [dataRes, colRes] = await Promise.all([
        getForecastSheetData(month, sheetKey),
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
  }, [month]);

  // 月份/刷新变化时，重置缓存并加载当前 sheet
  useEffect(() => {
    setSheetStates(emptySheetStates());
    if (month) loadSheet(activeSheet);
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [month, refreshKey]);

  const handleTabChange = (key: string) => {
    setActiveSheet(key);
    if (!sheetStates[key]?.loaded) loadSheet(key);
  };

  const handleStatusChange = async (sheetKey: string, rowKey: number, id: number, status: string) => {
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
        <UploadBar uploadMonth={uploadMonth} setUploadMonth={setUploadMonth} uploading={uploading} onUpload={onUpload} />
        <Empty description="暂无预测数据，请选择月份并上传预测表" style={{ padding: '48px 0' }} />
      </div>
    );
  }

  return (
    <div className="dashboard-glass-card">
      <UploadBar uploadMonth={uploadMonth} setUploadMonth={setUploadMonth} uploading={uploading} onUpload={onUpload} />
      <Space wrap style={{ marginBottom: 16 }}>
        <Input allowClear prefix={<SearchOutlined />} placeholder="客户经理" value={managerFilter} onChange={(e) => setManagerFilter(e.target.value)} style={{ width: 180 }} />
        <Input allowClear prefix={<SearchOutlined />} placeholder="客户名称" value={customerFilter} onChange={(e) => setCustomerFilter(e.target.value)} style={{ width: 220 }} />
      </Space>
      <Tabs
        activeKey={activeSheet}
        onChange={handleTabChange}
        type="card"
        items={FORECAST_SHEETS.map(s => {
          const st = sheetStates[s.key];
          const filteredData = filterForecastRows(st?.data || [], managerFilter, customerFilter);
          return {
            key: s.key,
            label: <span>{s.label}{st?.loaded ? <span style={{ color: '#8c8c8c', marginLeft: 4 }}>({filteredData.length})</span> : null}</span>,
            children: (
              <Spin spinning={st?.loading || false}>
                {st?.loaded ? (
                  filteredData.length > 0 ? (
                    <Table
                      columns={buildColumns(s.key, st.columns)}
                      dataSource={filteredData}
                      rowKey="_rowKey"
                      size="small"
                      bordered
                      scroll={{ x: 'max-content' }}
                      pagination={filteredData.length > 50 ? { pageSize: 50, showSizeChanger: true, showTotal: t => `共 ${t} 条` } : false}
                    />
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

function UploadBar({ uploadMonth, setUploadMonth, uploading, onUpload }: {
  uploadMonth: Dayjs;
  setUploadMonth: (d: Dayjs) => void;
  uploading: boolean;
  onUpload: (file: File) => Promise<boolean>;
}) {
  return (
    <Space wrap style={{ marginBottom: 16 }}>
      <span style={{ color: '#6b7280' }}>上传月份</span>
      <DatePicker picker="month" value={uploadMonth} onChange={(d) => d && setUploadMonth(d)} allowClear={false} style={{ width: 130 }} />
      <Upload showUploadList={false} accept=".xlsx,.xls" beforeUpload={(file) => { onUpload(file); return false; }}>
        <Button icon={<UploadOutlined />} type="primary" loading={uploading}>上传预测数据</Button>
      </Upload>
      <Tag color="blue">导入新签/存量开票/存量回款 3 张表；同人同月覆盖</Tag>
    </Space>
  );
}

/* ============================ 分析 ============================ */

function AnalysisPanel({ month, refreshKey }: { month: string; refreshKey: number }) {
  const [loading, setLoading] = useState(false);
  const [overview, setOverview] = useState<any>(null);
  const [summary, setSummary] = useState<any>(null);
  const [diff, setDiff] = useState<any>(null);

  const load = useCallback(async () => {
    if (!month) { setOverview(null); setSummary(null); setDiff(null); return; }
    setLoading(true);
    try {
      const [o, s, d] = await Promise.all([
        getForecastOverview(month),
        getForecastSummary(month),
        getForecastDiff(month),
      ]);
      setOverview(o.data); setSummary(s.data); setDiff(d.data);
    } catch {
      setOverview(null); setSummary(null); setDiff(null);
    }
    setLoading(false);
  }, [month]);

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
            scroll={{ x: 'max-content' }}
          />
        </div>

        <SummaryTable title="新签及新签开票收入汇总" table={summary?.xinqian} />
        <SummaryTable title="存量开票收入汇总" table={summary?.kaipiao} />
        <SummaryTable title="存量回款汇总" table={summary?.huikuan} />

        <div className="chart-container weekly-section">
          <div className="chart-title">{diff?.year || ''}年预测和同期差异情况（新签）【单位：元】</div>
          <Table
            rowKey="category"
            dataSource={diff?.rows || []}
            columns={[
              { title: '类别', dataIndex: 'category', key: 'category', width: 120 },
              { title: '已完成累计', dataIndex: 'doneAccum', key: 'doneAccum', align: 'right' as const, render: money },
              { title: '本月预测', dataIndex: 'monthForecast', key: 'monthForecast', align: 'right' as const, render: money },
              { title: `${diff?.year || ''}年预计完成`, dataIndex: 'predicted', key: 'predicted', align: 'right' as const, render: money },
              { title: `${(diff?.year || 1) - 1}年同期`, dataIndex: 'lastYearSame', key: 'lastYearSame', align: 'right' as const, render: money },
              { title: '差异', dataIndex: 'diff', key: 'diff', align: 'right' as const, render: money },
            ]}
            size="small" pagination={false} bordered
            className="anomaly-detail-table"
            scroll={{ x: 'max-content' }}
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
  return (
    <div className="chart-container weekly-section">
      <div className="chart-title">{title}【单位：元】</div>
      <Table
        rowKey="category"
        dataSource={table.rows || []}
        columns={cols}
        size="small" pagination={false} bordered
        className="anomaly-detail-table"
        scroll={{ x: 'max-content' }}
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

function PivotPanel({ month, refreshKey }: { month: string; refreshKey: number }) {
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
        getForecastPivotData(month, sheetKey),
        getForecastPivotFields(sheetKey),
        getForecastPivotConfig(sheetKey).catch(() => ({ data: null })),
      ]);
      let config = EMPTY_CONFIG;
      if (configRes.data?.configJson) { try { config = JSON.parse(configRes.data.configJson); } catch {} }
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
  }, [month]);

  // 月份/刷新变化：重置加载状态
  useEffect(() => {
    setStates(prev => {
      const next = { ...prev };
      FORECAST_SHEETS.forEach(s => { next[s.key] = { ...next[s.key], loaded: false }; });
      return next;
    });
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [month, refreshKey]);

  const handleConfigChange = useCallback((sheetKey: string, config: PivotConfig) => {
    setStates(prev => ({ ...prev, [sheetKey]: { ...prev[sheetKey], config } }));
    saveForecastPivotConfig(sheetKey, JSON.stringify(config)).catch(() => {});
  }, []);

  const [active, setActive] = useState<string>(FORECAST_SHEETS[0].key);
  useEffect(() => {
    if (month && !states[active]?.loaded) loadSheet(active);
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [month, active, refreshKey]);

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
