import { useCallback, useEffect, useState } from 'react';
import {
  Button, Empty, Input, Space, Spin, Table, Tabs, Tag, Typography,
} from 'antd';
import { ReloadOutlined, SearchOutlined } from '@ant-design/icons';
import PivotTable from '../../components/PivotTable';
import type { FieldDef, PivotConfig } from '../../components/PivotTable/types';
import { EMPTY_CONFIG } from '../../components/PivotTable/types';
import {
  getPivotConfig,
  getPivotData,
  getPivotFields,
  savePivotConfig,
} from '../../api/completedAnalysis';
import { getLatestUpload, getSheetData, getUploadList } from '../../api/completed';
import '../Dashboard/styles/dashboard.css';
import './weekly-analysis.css';

const { Title, Text } = Typography;

const SHEETS = [
  { key: 'xinqian_standard', label: '新签-标准维护' },
  { key: 'xinqian_product', label: '新签制度包-产品维度' },
  { key: 'xinqian_work_order', label: '新签-工单' },
  { key: 'xinqian_commerce', label: '新签-商务' },
  { key: 'kaipiao', label: '开票' },
  { key: 'huikuan', label: '回款' },
];

const BOSS_SECTIONS = [
  { sheet: 'xinqian_standard', title: '已完成新签', unitTitle: '已完成新签【单位：元】', mode: 'single', rowLabel: '标准维护' },
  { sheet: 'kaipiao', title: '已完成开票', unitTitle: '已完成开票【单位：元】', mode: 'category' },
  { sheet: 'huikuan', title: '已完成回款', unitTitle: '已完成回款【单位：元】', mode: 'category' },
  { sheet: 'xinqian_product', title: '已完成制度包', unitTitle: '已完成制度包【单位：元】', mode: 'single', rowLabel: '制度包' },
  { sheet: 'xinqian_work_order', title: '已完成工单', unitTitle: '已完成工单【单位：元】', mode: 'single', rowLabel: '工单' },
  { sheet: 'xinqian_commerce', title: '已完成商务', unitTitle: '已完成商务【单位：元】', mode: 'single', rowLabel: '商务' },
];

interface SheetState {
  data: Record<string, any>[];
  fields: FieldDef[];
  config: PivotConfig;
  loading: boolean;
  loaded: boolean;
}

type BossSection = {
  sheet: string;
  title: string;
  unitTitle: string;
  mode: string;
  rowLabel?: string;
};

type BossRow = {
  key: string;
  category: string;
  thisWeek: number;
  thisMonth: number;
  thisYear: number;
  lastYearSamePeriod: number;
  isSummary?: boolean;
};

const money = (value: any) => (Number(value) || 0).toLocaleString('zh-CN', {
  minimumFractionDigits: 2,
  maximumFractionDigits: 2,
});

export default function CompletedAnalysis() {
  const [manager, setManager] = useState('');
  const [customerName, setCustomerName] = useState('');
  const [loading, setLoading] = useState(false);
  const [uploadInfo, setUploadInfo] = useState<any>(null);
  const [sections, setSections] = useState<Record<string, BossRow[]>>({});

  const loadBossView = useCallback(async () => {
    setLoading(true);
    try {
      const latestRes: any = await getLatestUpload();
      const currentUpload = latestRes.data;
      setUploadInfo(currentUpload || null);
      if (!currentUpload?.id) {
        setSections({});
        return;
      }

      const lastYear = new Date().getFullYear() - 1;
      const uploadListRes: any = await getUploadList();
      const historyUpload = (uploadListRes.data || []).find((item: any) => item.status === `历史导入-${lastYear}`);

      const nextSections: Record<string, BossRow[]> = {};
      await Promise.all(BOSS_SECTIONS.map(async section => {
        const [currentRows, lastYearRows] = await Promise.all([
          loadParsedRows(currentUpload.id, section.sheet),
          historyUpload?.id ? loadParsedRows(historyUpload.id, section.sheet) : Promise.resolve([]),
        ]);
        nextSections[section.sheet] = buildBossRows(section, currentRows, lastYearRows, manager, customerName);
      }));
      setSections(nextSections);
    } finally {
      setLoading(false);
    }
  }, [customerName, manager]);

  useEffect(() => {
    loadBossView();
  }, [loadBossView]);

  return (
    <div className="weekly-analysis-page dashboard-page">
      <div className="weekly-analysis-header">
        <div>
          <Title level={4} style={{ margin: 0, color: '#1d1d1f', fontWeight: 700 }}>已完成分析</Title>
          <Text type="secondary">老板视图 · 高级透视 · 已完成快照</Text>
        </div>
        <Space wrap>
          <Input allowClear prefix={<SearchOutlined />} placeholder="责任人" value={manager} onChange={(e) => setManager(e.target.value)} className="weekly-filter-input" />
          <Input allowClear prefix={<SearchOutlined />} placeholder="客户名称" value={customerName} onChange={(e) => setCustomerName(e.target.value)} className="weekly-filter-input" />
          <Button icon={<ReloadOutlined />} onClick={loadBossView}>刷新</Button>
        </Space>
      </div>

      <Tabs
        defaultActiveKey="dashboard"
        items={[
          {
            key: 'dashboard',
            label: '老板视图',
            children: (
              <Spin spinning={loading}>
                <div className="dashboard-glass-card weekly-main-card">
                  <div className="weekly-meta-row">
                    {uploadInfo ? (
                      <Tag color="green">快照：{uploadInfo.fileName || '已完成数据'}</Tag>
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
                          rows={sections[section.sheet] || buildBossRows(section, [], [], manager, customerName)}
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
    </div>
  );
}

async function loadParsedRows(uploadId: number, sheetType: string) {
  const res: any = await getSheetData(uploadId, sheetType);
  return (res.data || []).map((row: any) => {
    try {
      return row.dataJson ? JSON.parse(row.dataJson) : {};
    } catch {
      return {};
    }
  });
}

function buildBossRows(section: BossSection, currentRows: any[], lastYearRows: any[], manager: string, customerName: string) {
  const now = new Date();
  const lastYear = now.getFullYear() - 1;
  const groups: Record<string, BossRow> = {};
  const ensureRow = (category: string) => {
    groups[category] ||= {
      key: category,
      category,
      thisWeek: 0,
      thisMonth: 0,
      thisYear: 0,
      lastYearSamePeriod: 0,
    };
    return groups[category];
  };

  if (section.mode === 'single') ensureRow(section.rowLabel || section.title.replace(/^已完成/, ''));

  currentRows.forEach(row => {
    if (!matchesFilters(section.sheet, row, manager, customerName)) return;
    const target = ensureRow(categoryOf(section, row));
    const amount = amountOf(section.sheet, row);
    const date = dateOf(section.sheet, row);
    if (date) {
      if (isSameWeek(date, now)) target.thisWeek += amount;
      if (date.getFullYear() === now.getFullYear() && date.getMonth() === now.getMonth()) target.thisMonth += amount;
      if (date.getFullYear() === now.getFullYear()) target.thisYear += amount;
    } else {
      target.thisYear += amount;
    }
  });

  lastYearRows.forEach(row => {
    if (!matchesFilters(section.sheet, row, manager, customerName)) return;
    const date = dateOf(section.sheet, row);
    if (!date || date.getFullYear() !== lastYear) return;
    ensureRow(categoryOf(section, row)).lastYearSamePeriod += amountOf(section.sheet, row);
  });

  const rows = Object.values(groups);
  const total = rows.reduce<BossRow>((sum, row) => ({
    key: 'total',
    category: '小计(元)',
    thisWeek: sum.thisWeek + row.thisWeek,
    thisMonth: sum.thisMonth + row.thisMonth,
    thisYear: sum.thisYear + row.thisYear,
    lastYearSamePeriod: sum.lastYearSamePeriod + row.lastYearSamePeriod,
    isSummary: true,
  }), {
    key: 'total',
    category: '小计(元)',
    thisWeek: 0,
    thisMonth: 0,
    thisYear: 0,
    lastYearSamePeriod: 0,
    isSummary: true,
  });
  return [...rows, total];
}

function matchesFilters(sheet: string, row: any, manager: string, customerName: string) {
  const managerText = manager.trim();
  const customerText = customerName.trim();
  const person = personOf(sheet, row);
  const customer = customerOf(sheet, row);
  return (!managerText || person.includes(managerText)) && (!customerText || customer.includes(customerText));
}

function categoryOf(section: BossSection, row: any) {
  if (section.mode === 'single') return section.rowLabel || section.title.replace(/^已完成/, '');
  if (section.sheet === 'kaipiao') return mapCategory(row['开票大类'] || '其他');
  if (section.sheet === 'huikuan') return mapCategory(row['回款大类'] || '其他');
  return section.title.replace(/^已完成/, '');
}

function mapCategory(raw: string) {
  return raw === '商务款项' ? '非专职商务' : raw;
}

function amountOf(sheet: string, row: any) {
  const raw = sheet === 'xinqian_standard'
    ? row['维护金额']
    : sheet === 'kaipiao'
      ? row['开票金额']
      : sheet === 'huikuan'
        ? row['回款金额']
        : row['售卖金额'];
  return Number(String(raw ?? '').replace(/,/g, '')) || 0;
}

function dateOf(sheet: string, row: any) {
  const raw = sheet === 'kaipiao'
    ? row['实开票时间']
    : sheet === 'huikuan'
      ? row['实回款时间']
      : row['合同签署时间'] || row['签署时间'];
  if (!raw) return null;
  const text = String(raw).replace(/\//g, '-').slice(0, 10);
  const date = new Date(`${text}T00:00:00`);
  return Number.isNaN(date.getTime()) ? null : date;
}

function personOf(sheet: string, row: any) {
  if (sheet === 'kaipiao') return String(row['开票责任人'] || row['客户经理'] || row['售前经理'] || '');
  if (sheet === 'huikuan') return String(row['回款责任人'] || row['客户经理'] || row['售前经理'] || '');
  return String(row['客服专员'] || '');
}

function customerOf(sheet: string, row: any) {
  if (sheet === 'xinqian_product' || sheet === 'xinqian_commerce') return String(row['实际客户名称'] || row['客户名称'] || '');
  return String(row['客户名称'] || '');
}

function isSameWeek(a: Date, b: Date) {
  const startOfWeek = (date: Date) => {
    const copy = new Date(date);
    const day = copy.getDay() || 7;
    copy.setHours(0, 0, 0, 0);
    copy.setDate(copy.getDate() - day + 1);
    return copy.getTime();
  };
  return startOfWeek(a) === startOfWeek(b);
}

function CompletedBossTable({ title, unitTitle, rows }: { title: string; unitTitle: string; rows: BossRow[] }) {
  return (
    <div className="chart-container weekly-section">
      <div className="chart-title-row">
        <div className="chart-title">{unitTitle}</div>
      </div>
      <Table
        rowKey="key"
        dataSource={rows}
        columns={[
          { title, dataIndex: 'category', key: 'category', width: 160 },
          { title: '本周', dataIndex: 'thisWeek', key: 'thisWeek', align: 'right' as const, render: money },
          { title: '本月', dataIndex: 'thisMonth', key: 'thisMonth', align: 'right' as const, render: money },
          { title: '本年', dataIndex: 'thisYear', key: 'thisYear', align: 'right' as const, render: money },
          { title: `${new Date().getFullYear() - 1}年同期`, dataIndex: 'lastYearSamePeriod', key: 'lastYearSamePeriod', align: 'right' as const, render: money },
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

function AdvancedPivotAnalysis() {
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
    savePivotConfig(sheetKey, JSON.stringify(config)).catch(() => {});
  }, []);

  return (
    <div className="dashboard-glass-card">
      <Tabs
        tabPosition="left"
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
                <Empty description="点击左侧数据表加载透视数据" />
              )}
            </Spin>
          ),
        }))}
      />
    </div>
  );
}
