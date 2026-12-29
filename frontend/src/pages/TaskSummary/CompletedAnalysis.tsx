import { useCallback, useEffect, useMemo, useRef, useState } from 'react';
import ManagerFilter from '../../components/ManagerFilter';
import { usePermission } from '../../contexts/PermissionContext';
import { defaultManagerFilter } from '../../utils/listFilters';
import { getVisibleManagers, type ManagerOption } from '../../api/scope';
import { useNavigate } from 'react-router-dom';
import {
  App, Button, Drawer, Empty, Input, Space, Spin, Table, Tabs, Tag, Typography,
} from 'antd';
import { DownloadOutlined, ExportOutlined, ReloadOutlined, SearchOutlined } from '@ant-design/icons';
import { exportTableToCsv } from '../Dashboard/utils/exportTable';
import PivotTable from '../../components/PivotTable';
import type { FieldDef, PivotConfig } from '../../components/PivotTable/types';
import { EMPTY_CONFIG } from '../../components/PivotTable/types';
import {
  getPivotConfig,
  getPivotData,
  getPivotFields,
  savePivotConfig,
} from '../../api/completedAnalysis';
import { exportCompleted, getLatestUpload } from '../../api/completed';
import { getLastYearSamePeriodLabel } from '../../utils/timeLabels';
import {
  BOSS_SECTIONS, buildBossRows, completedDataSource, completedPeriods, filterCompletedDrillRows,
  formatMonthDay, getCompletedDetailColumns, getCompletedDetailValue, getCompletedHistoryUpload, loadTaggedRows, thisWeekLabelOf,
  type BossRow, type BossSection, type DrillPeriod,
} from './completedAnalysisData';
import '../Dashboard/styles/dashboard.css';
import './weekly-analysis.css';

const { Title, Text } = Typography;

const SHEETS = [
  { key: 'xinqian_standard', label: '新签-标准维护' },
  { key: 'xinqian_product', label: '新签制度包-产品维度' },
  { key: 'xinqian_work_order', label: '新签-工单' },
  { key: 'xinqian_commerce', label: '新签商务明细表-产品维度' },
  { key: 'kaipiao', label: '开票' },
  { key: 'huikuan', label: '回款' },
];

interface SheetState {
  data: Record<string, any>[];
  fields: FieldDef[];
  config: PivotConfig;
  loading: boolean;
  loaded: boolean;
}

const money = (value: any) => (Number(value) || 0).toLocaleString('zh-CN', {
  minimumFractionDigits: 2,
  maximumFractionDigits: 2,
});

const downloadBlob = (blob: Blob, fileName: string) => {
  const url = URL.createObjectURL(blob);
  const a = document.createElement('a');
  a.href = url;
  a.download = fileName;
  a.click();
  URL.revokeObjectURL(url);
};

export default function CompletedAnalysis() {
  const { message } = App.useApp();
  const permission = usePermission();
  const [manager, setManager] = useState(() => defaultManagerFilter(permission));
  const [managers, setManagers] = useState<ManagerOption[]>([]);
  useEffect(() => {
    if (permission.isLeader) getVisibleManagers().then((res: any) => setManagers(res.data || res || [])).catch(() => {});
  }, [permission.isLeader]);
  const managerNames = useMemo(() => !permission.isLeader || manager === 'all' ? '' : managers
    .filter(item => manager.split(',').includes(String(item.userId))).map(item => item.nickName), [manager, managers, permission.isLeader]);
  const [customerName, setCustomerName] = useState('');
  const [loading, setLoading] = useState(false);
  const [downloading, setDownloading] = useState(false);
  const [uploadInfo, setUploadInfo] = useState<any>(null);
  const [sections, setSections] = useState<Record<string, BossRow[]>>({});
  // 各 section 当前快照原始行（含 __sheet 标记），供明细穿透使用
  const [rawSections, setRawSections] = useState<Record<string, any[]>>({});
  const loadSequence = useRef(0);
  const [drill, setDrill] = useState<{ open: boolean; title: string; rows: any[]; sheet: string }>({
    open: false, title: '', rows: [], sheet: '',
  });

  const loadBossView = useCallback(async () => {
    const sequence = ++loadSequence.current;
    setLoading(true);
    try {
      const latestRes: any = await getLatestUpload();
      if (sequence !== loadSequence.current) return;
      const currentUpload = latestRes.data;
      setUploadInfo(currentUpload || null);
      if (!currentUpload?.id) {
        setSections({});
        setRawSections({});
        return;
      }

      const historyUpload = await getCompletedHistoryUpload();

      const nextSections: Record<string, BossRow[]> = {};
      const nextRaw: Record<string, any[]> = {};
      await Promise.all(BOSS_SECTIONS.map(async section => {
        const sheets = section.sheets || [section.sheet];
        const [currentRows, lastYearRows] = await Promise.all([
          loadTaggedRows(currentUpload.id, sheets),
          historyUpload?.id ? loadTaggedRows(historyUpload.id, sheets) : Promise.resolve([]),
        ]);
        nextSections[section.sheet] = buildBossRows(section, currentRows, lastYearRows, managerNames, customerName);
        nextRaw[section.sheet] = currentRows;
      }));
      if (sequence !== loadSequence.current) return;
      setSections(nextSections);
      setRawSections(nextRaw);
    } finally {
      if (sequence === loadSequence.current) setLoading(false);
    }
  }, [customerName, managerNames]);

  // 明细穿透：按 section + 大类 + 时间维度过滤原始行，弹出明细
  const openDrill = useCallback((section: BossSection, category: string, period: 'thisWeek' | 'biWeek' | 'thisMonth' | 'thisYear') => {
    const now = new Date();
    const periodLabel = period === 'thisWeek'
      ? thisWeekLabelOf(section.sheet)
      : { biWeek: '双周', thisMonth: '本月', thisYear: '本年' }[period];
    const rows = filterCompletedDrillRows(section, rawSections[section.sheet] || [], category, period, managerNames, customerName, now);
    setDrill({
      open: true,
      title: `${section.title} · ${category} · ${periodLabel}（${rows.length} 条）`,
      rows,
      sheet: section.sheet,
    });
  }, [rawSections, managerNames, customerName]);

  const handleDownloadLatest = useCallback(async () => {
    if (!uploadInfo?.id) {
      message.warning('请先导入已完成数据');
      return;
    }
    setDownloading(true);
    try {
      const blob = await exportCompleted(uploadInfo.id) as unknown as Blob;
      const md = formatMonthDay(uploadInfo.createTime) || '最新';
      downloadBlob(blob, `已完成汇总_${md}.xlsx`);
    } catch {
      message.error('下载失败');
    } finally {
      setDownloading(false);
    }
  }, [message, uploadInfo]);

  useEffect(() => {
    loadBossView();
    return () => { loadSequence.current++; };
  }, [loadBossView]);

  return (
    <div className="weekly-analysis-page dashboard-page">
      <div className="weekly-analysis-header">
        <div>
          <Title level={4} style={{ margin: 0, color: '#1d1d1f', fontWeight: 700 }}>已完成分析</Title>
          <Text type="secondary">已完成数据视图 · 高级透视 · 已完成快照</Text>
        </div>
        <Space wrap>
          {permission.isLeader && <div className="weekly-filter-input"><ManagerFilter value={manager} options={managers} onChange={setManager} /></div>}
          <Input allowClear prefix={<SearchOutlined />} placeholder="客户名称" value={customerName} onChange={(e) => setCustomerName(e.target.value)} className="weekly-filter-input" />
          {permission.isLeader && <Button icon={<DownloadOutlined />} loading={downloading} disabled={!uploadInfo?.id} onClick={handleDownloadLatest}>下载</Button>}
          <Button icon={<ReloadOutlined />} onClick={loadBossView}>刷新</Button>
        </Space>
      </div>

      <Tabs
        defaultActiveKey="dashboard"
        items={[
          {
            key: 'dashboard',
            label: '已完成数据视图',
            children: (
              <Spin spinning={loading}>
                <div className="dashboard-glass-card weekly-main-card">
                  <div className="weekly-meta-row">
                    {uploadInfo ? (
                      <Tag color="green">{completedDataSource(uploadInfo)}</Tag>
                    ) : (
                      <Tag color="default">暂无已完成快照</Tag>
                    )}
                    <span>同期列读取：历史导入-{new Date().getFullYear() - 1}</span>
                  </div>

                  {uploadInfo ? (
                    <div style={{ display: 'grid', gap: 16 }}>
                      {BOSS_SECTIONS.map(section => (
                        <CompletedBossTable
                          key={section.sheet}
                          title={section.title}
                          unitTitle={section.unitTitle}
                          rows={sections[section.sheet] || buildBossRows(section, [], [], managerNames, customerName)}
                          sheet={section.sheet}
                          onDrill={(category, period) => openDrill(section, category, period)}
                          onExport={permission.isLeader ? () => exportBossSection(section, sections[section.sheet] || []) : undefined}
                        />
                      ))}
                    </div>
                  ) : (
                    <Empty description="暂无已完成数据，请先在「已完成汇总」中上传数据" style={{ padding: '56px 0' }} />
                  )}
                </div>
              </Spin>
            ),
          },
          {
            key: 'advanced',
            label: '高级透视',
            children: <AdvancedPivotAnalysis />,
          },
        ]}
      />

      <DrillDrawer
        open={drill.open}
        title={drill.title}
        rows={drill.rows}
        sheet={drill.sheet}
        onClose={() => setDrill(d => ({ ...d, open: false }))}
      />
    </div>
  );
}

function CompletedBossTable({ title, unitTitle, rows, sheet, onDrill, onExport }: {
  title: string;
  unitTitle: string;
  rows: BossRow[];
  sheet: string;
  onDrill: (category: string, period: DrillPeriod) => void;
  onExport?: () => void;
}) {
  // 金额单元格：非小计行且金额>0 时渲染为蓝色可点击，穿透对应明细
  const drillCell = (period: DrillPeriod) => (value: any, row: BossRow) => {
    const v = Number(value) || 0;
    if (row.isSummary || v <= 0) return money(value);
    return (
      <span style={{ cursor: 'pointer', color: '#0071e3' }} onClick={() => onDrill(row.category, period)} title="点击查看明细">
        {money(value)}
      </span>
    );
  };
  return (
    <div className="chart-container weekly-section">
      <div className="chart-title-row" style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center' }}>
        <div className="chart-title">{unitTitle}</div>
        {onExport && <Button size="small" icon={<ExportOutlined />} onClick={onExport}>导出</Button>}
      </div>
      <Table
        rowKey="key"
        dataSource={rows}
        columns={[
          { title, dataIndex: 'category', key: 'category', width: 160 },
          ...completedPeriods(sheet).map(({ key, title }) => ({
            title, dataIndex: key, key, align: 'right' as const, render: drillCell(key),
          })),
          { title: getLastYearSamePeriodLabel(), dataIndex: 'lastYearSamePeriod', key: 'lastYearSamePeriod', align: 'right' as const,
            render: (value: number, row: BossRow) => row.hasHistory ? money(value) : '缺同期数据' },
          { title: '同比变化（元）', key: 'yearOverYear', align: 'right' as const, render: (_: unknown, row: BossRow) => {
            if (!row.hasHistory) return '缺同期数据';
            const diff = row.thisYearSamePeriod - row.lastYearSamePeriod;
            if (diff === 0) return money(0);
            return <span style={{ color: diff > 0 ? '#237804' : '#a8071a' }}>
              {diff > 0 ? '↑ ' : '↓ '}{money(diff)}
            </span>;
          } },
        ]}
        size="small"
        pagination={false}
        bordered
        className="anomaly-detail-table"
        rowClassName={(row) => row.isSummary ? 'subtotal-row' : ''}
        scroll={{ x: 'max-content' }}
      />
    </div>
  );
}

// 导出某个 section 的已完成数据视图聚合表为 xlsx
function exportBossSection(section: BossSection, rows: BossRow[]) {
  exportTableToCsv(section.title, [
    { title: section.title, get: (r: BossRow) => r.category },
    ...completedPeriods(section.sheet).map(({ key, title }) => ({ title, get: (row: BossRow) => row[key] })),
    { title: getLastYearSamePeriodLabel(), get: (r: BossRow) => r.hasHistory ? r.lastYearSamePeriod : '缺同期数据' },
    { title: '同比变化（元）', get: (r: BossRow) => r.hasHistory ? r.thisYearSamePeriod - r.lastYearSamePeriod : '缺同期数据' },
  ], rows);
}

// 明细穿透抽屉：动态列展示原始行；合同编号可点击跳转到合同列表
function DrillDrawer({ open, title, rows, sheet, onClose }: {
  open: boolean;
  title: string;
  rows: any[];
  sheet: string;
  onClose: () => void;
}) {
  const navigate = useNavigate();
  const columns = getCompletedDetailColumns(rows, sheet).map(({ key, title }) => ({
    title,
    dataIndex: key,
    key,
    width: ['客户名称', '实际客户名称', '合同名称', '产品名称'].includes(key) ? 200 : 130,
    ellipsis: true,
    render: (_value: any, row: Record<string, unknown>) => {
      const value = getCompletedDetailValue(row, key, sheet);
      if (key === '合同编号' && value) {
        return (
          <span style={{ cursor: 'pointer', color: '#0071e3' }}
            onClick={() => navigate(`/contract/list?contractNo=${encodeURIComponent(String(value))}`)}
            title="跳转到合同新签">
            {String(value)}
          </span>
        );
      }
      return value == null ? '-' : String(value);
    },
  }));
  return (
    <Drawer title={title} open={open} onClose={onClose} width="80%" rootClassName="crm-drilldown-drawer" destroyOnHidden>
      <Table
        rowKey={(_, i) => String(i)}
        dataSource={rows}
        columns={columns}
        size="small"
        bordered
        pagination={{ pageSize: 20, showSizeChanger: true }}
        scroll={{ x: 'max-content', y: '100%' }}
      />
    </Drawer>
  );
}

function AdvancedPivotAnalysis() {
  const { isLeader } = usePermission();
  const [sheetStates, setSheetStates] = useState<Record<string, SheetState>>(() => {
    const init: Record<string, SheetState> = {};
    SHEETS.forEach(s => {
      init[s.key] = { data: [], fields: [], config: EMPTY_CONFIG, loading: false, loaded: false };
    });
    return init;
  });

  const loadSheet = useCallback(async (sheetKey: string) => {
    const state = sheetStates[sheetKey];
    if (state?.loaded) return;

    setSheetStates(prev => ({
      ...prev,
      [sheetKey]: { ...prev[sheetKey], loading: true },
    }));

    try {
      const [dataRes, fieldsRes, configRes] = await Promise.all([
        getPivotData(sheetKey),
        getPivotFields(sheetKey),
        getPivotConfig(sheetKey).catch(() => ({ data: null })),
      ]);

      let config = EMPTY_CONFIG;
      if (configRes.data?.configJson) {
        try {
          config = JSON.parse(configRes.data.configJson);
        } catch {}
      }

      setSheetStates(prev => ({
        ...prev,
        [sheetKey]: {
          data: dataRes.data || [],
          fields: (fieldsRes.data || []).map((f: any) => ({
            field: f.field,
            title: f.title,
            type: f.type || 'string',
          })),
          config,
          loading: false,
          loaded: true,
        },
      }));
    } catch {
      setSheetStates(prev => ({
        ...prev,
        [sheetKey]: { ...prev[sheetKey], loading: false },
      }));
    }
  }, [sheetStates]);

  const handleConfigChange = useCallback((sheetKey: string, config: PivotConfig) => {
    setSheetStates(prev => ({
      ...prev,
      [sheetKey]: { ...prev[sheetKey], config },
    }));
    if (isLeader) savePivotConfig(sheetKey, JSON.stringify(config)).catch(() => {});
  }, [isLeader]);

  // Tabs 的 onChange 不会在首个默认激活的标签上触发，需主动加载第一个数据表
  useEffect(() => {
    loadSheet(SHEETS[0].key);
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, []);

  return (
    <div className="dashboard-glass-card">
      <Tabs
        tabPosition="top"
        type="card"
        className="pivot-sheet-tabs"
        onChange={loadSheet}
        items={SHEETS.map(s => ({
          key: s.key,
          label: s.label,
          children: (
            <Spin spinning={sheetStates[s.key]?.loading || false}>
              {sheetStates[s.key]?.loaded ? (
                sheetStates[s.key].data.length > 0 ? (
                  <PivotTable
                    data={sheetStates[s.key].data}
                    fields={sheetStates[s.key].fields}
                    initialConfig={sheetStates[s.key].config}
                    onConfigChange={(cfg) => handleConfigChange(s.key, cfg)}
                  />
                ) : (
                  <Empty description="暂无数据，请先在「已完成汇总」中上传数据" />
                )
              ) : (
                <Empty description="点击上方工作表卡片加载透视数据" />
              )}
            </Spin>
          ),
        }))}
      />
    </div>
  );
}
