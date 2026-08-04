import { useCallback, useEffect, useState } from 'react';
import { useNavigate } from 'react-router-dom';
import {
  App, Button, Drawer, Empty, Input, Space, Spin, Table, Tabs, Tag, Typography,
} from 'antd';
import { DownloadOutlined, ExportOutlined, MergeCellsOutlined, ReloadOutlined, SearchOutlined } from '@ant-design/icons';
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
import { consolidateCompleted, exportCompleted, getLatestUpload, getSheetData, getUploadList } from '../../api/completed';
import { getMonthRange, isInLastYearSamePeriod, getLastYearSamePeriodLabel } from '../../utils/timeLabels';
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

// 新签按 sheet 归类的行顺序（与首页看板同口径）
const XINQIAN_SHEETS = ['xinqian_standard', 'xinqian_product', 'xinqian_work_order', 'xinqian_commerce'];
// 各区块固定行顺序（与导出 Excel 一致）：无数据也按此顺序占位，额外大类追加在后
const XINQIAN_ROW_ORDER = ['标准维护', '制度升级', '非专职商务'];
const KAIPIAO_ROW_ORDER = ['标准维护', '制度升级', '非专职商务', '项目尾款'];
const HUIKUAN_ROW_ORDER = ['标准维护', '制度升级', '非专职商务', '项目尾款'];

const BOSS_SECTIONS = [
  { sheet: 'xinqian', sheets: XINQIAN_SHEETS, title: '已完成新签', unitTitle: '已完成新签【单位：元】', mode: 'xinqian', rowOrder: XINQIAN_ROW_ORDER },
  { sheet: 'kaipiao', title: '已完成开票', unitTitle: '已完成开票【单位：元】', mode: 'category', rowOrder: KAIPIAO_ROW_ORDER },
  { sheet: 'huikuan', title: '已完成回款', unitTitle: '已完成回款【单位：元】', mode: 'category', rowOrder: HUIKUAN_ROW_ORDER },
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
  sheets?: string[];
  title: string;
  unitTitle: string;
  mode: string;
  rowOrder?: string[];
};

type BossRow = {
  key: string;
  category: string;
  thisWeek: number;
  biWeek: number;
  thisMonth: number;
  thisYear: number;
  lastYearSamePeriod: number;
  isSummary?: boolean;
};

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

function thisWeekLabelOf(sheet: string) {
  if (sheet === 'kaipiao') return '本周开票';
  if (sheet === 'huikuan') return '本周回款';
  return '本周签署';
}

// 把 createTime（"yyyy-MM-dd HH:mm:ss"）格式化为 M.D，如 6.1
function formatMonthDay(createTime: any): string {
  const text = String(createTime ?? '').slice(0, 10);
  const [, m, d] = text.split('-');
  return m && d ? `${Number(m)}.${Number(d)}` : '';
}

function completedBiWeekRangeDates(now: Date = new Date()) {
  const d = new Date(now.getFullYear(), now.getMonth(), now.getDate());
  const day = d.getDay();
  const diffToFriday = day >= 5 ? day - 5 : day + 2;
  const end = new Date(d);
  end.setDate(d.getDate() - diffToFriday);
  const start = new Date(end);
  start.setDate(end.getDate() - 14);
  return { start, end };
}

function getCompletedBiWeekRange(now: Date = new Date()) {
  const { start, end } = completedBiWeekRangeDates(now);
  return `${start.getFullYear()}.${start.getMonth() + 1}.${start.getDate()}-${end.getFullYear()}.${end.getMonth() + 1}.${end.getDate()}`;
}

function isInCompletedBiWeek(date: Date, now: Date = new Date()) {
  const { start, end } = completedBiWeekRangeDates(now);
  end.setHours(23, 59, 59, 999);
  return date >= start && date <= end;
}

// 已完成快照数据来源说明：汇总（组长及以上）与个人上传文案不同
function completedDataSource(uploadInfo: any): string {
  const md = formatMonthDay(uploadInfo?.createTime);
  const name = uploadInfo?.uploaderName || '';
  return uploadInfo?.status === '已汇总'
    ? `数据来源：${md}汇总${name}提交已完成数据`
    : `数据来源：${md}${name}提交已完成数据`;
}

export default function CompletedAnalysis() {
  const { modal, message } = App.useApp();
  const [manager, setManager] = useState('');
  const [customerName, setCustomerName] = useState('');
  const [loading, setLoading] = useState(false);
  const [downloading, setDownloading] = useState(false);
  const [uploadInfo, setUploadInfo] = useState<any>(null);
  const [sections, setSections] = useState<Record<string, BossRow[]>>({});
  // 各 section 当前快照原始行（含 __sheet 标记），供明细穿透使用
  const [rawSections, setRawSections] = useState<Record<string, any[]>>({});
  const [drill, setDrill] = useState<{ open: boolean; title: string; rows: any[]; sheet: string }>({
    open: false, title: '', rows: [], sheet: '',
  });

  const loadBossView = useCallback(async () => {
    setLoading(true);
    try {
      const latestRes: any = await getLatestUpload();
      const currentUpload = latestRes.data;
      setUploadInfo(currentUpload || null);
      if (!currentUpload?.id) {
        setSections({});
        setRawSections({});
        return;
      }

      const lastYear = new Date().getFullYear() - 1;
      const uploadListRes: any = await getUploadList();
      const historyUpload = (uploadListRes.data || []).find((item: any) => item.status === `历史导入-${lastYear}`);

      const nextSections: Record<string, BossRow[]> = {};
      const nextRaw: Record<string, any[]> = {};
      await Promise.all(BOSS_SECTIONS.map(async section => {
        const sheets = section.sheets || [section.sheet];
        const [currentRows, lastYearRows] = await Promise.all([
          loadTaggedRows(currentUpload.id, sheets),
          historyUpload?.id ? loadTaggedRows(historyUpload.id, sheets) : Promise.resolve([]),
        ]);
        nextSections[section.sheet] = buildBossRows(section, currentRows, lastYearRows, manager, customerName);
        nextRaw[section.sheet] = currentRows;
      }));
      setSections(nextSections);
      setRawSections(nextRaw);
    } finally {
      setLoading(false);
    }
  }, [customerName, manager]);

  // 明细穿透：按 section + 大类 + 时间维度过滤原始行，弹出明细
  const openDrill = useCallback((section: BossSection, category: string, period: 'thisWeek' | 'biWeek' | 'thisMonth' | 'thisYear') => {
    const now = new Date();
    const periodLabel = period === 'thisWeek'
      ? thisWeekLabelOf(section.sheet)
      : { biWeek: '双周', thisMonth: '本月', thisYear: '本年' }[period];
    const rows = (rawSections[section.sheet] || []).filter(row => {
      const sheet = row.__sheet || section.sheet;
      if (!matchesFilters(sheet, row, manager, customerName)) return false;
      if (categoryOf(section, sheet, row) !== category) return false;
      if (period === 'thisWeek') return isThisWeekByNature(sheet, row);
      const date = dateOf(sheet, row);
      if (!date) return period === 'thisYear';
      if (period === 'biWeek') return isInCompletedBiWeek(date, now);
      if (period === 'thisMonth') return date.getFullYear() === now.getFullYear() && date.getMonth() === now.getMonth();
      return date.getFullYear() === now.getFullYear();
    });
    setDrill({
      open: true,
      title: `${section.title} · ${category} · ${periodLabel}（${rows.length} 条）`,
      rows,
      sheet: section.sheet,
    });
  }, [rawSections, manager, customerName]);

  // 汇总下级上传的已完成数据到当前账号，成功后刷新已完成数据视图
  const handleConsolidate = useCallback(() => {
    modal.confirm({
      title: '汇总确认',
      content: '确认将下级上传的已完成数据汇总到当前账号下？',
      okText: '确认汇总',
      cancelText: '取消',
      onOk() {
        return consolidateCompleted().then(() => {
          message.success('汇总完成');
          loadBossView();
        });
      },
    });
  }, [modal, message, loadBossView]);

  const handleDownloadLatest = useCallback(async () => {
    if (!uploadInfo?.id) {
      message.warning('请先汇总生成Excel');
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
  }, [loadBossView]);

  return (
    <div className="weekly-analysis-page dashboard-page">
      <div className="weekly-analysis-header">
        <div>
          <Title level={4} style={{ margin: 0, color: '#1d1d1f', fontWeight: 700 }}>已完成分析</Title>
          <Text type="secondary">已完成数据视图 · 高级透视 · 已完成快照</Text>
        </div>
        <Space wrap>
          <Input allowClear prefix={<SearchOutlined />} placeholder="责任人" value={manager} onChange={(e) => setManager(e.target.value)} className="weekly-filter-input" />
          <Input allowClear prefix={<SearchOutlined />} placeholder="客户名称" value={customerName} onChange={(e) => setCustomerName(e.target.value)} className="weekly-filter-input" />
          <Button type="primary" icon={<MergeCellsOutlined />} onClick={handleConsolidate}>汇总</Button>
          <Button icon={<DownloadOutlined />} loading={downloading} disabled={!uploadInfo?.id} onClick={handleDownloadLatest}>下载</Button>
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
                          rows={sections[section.sheet] || buildBossRows(section, [], [], manager, customerName)}
                          thisWeekLabel={thisWeekLabelOf(section.sheet)}
                          onDrill={(category, period) => openDrill(section, category, period)}
                          onExport={() => exportBossSection(section, sections[section.sheet] || [])}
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

// 加载并合并多个 sheet 的行，给每行打上来源 sheet（__sheet），供按行归类/取值
async function loadTaggedRows(uploadId: number, sheetTypes: string[]) {
  const all = await Promise.all(sheetTypes.map(async (sheetType) => {
    const res: any = await getSheetData(uploadId, sheetType);
    return (res.data || []).map((row: any) => {
      let parsed: any = {};
      try {
        parsed = row.dataJson ? JSON.parse(row.dataJson) : {};
      } catch {
        parsed = {};
      }
      parsed.__sheet = sheetType;
      return parsed;
    });
  }));
  return all.flat();
}

function buildBossRows(section: BossSection, currentRows: any[], lastYearRows: any[], manager: string, customerName: string) {
  const now = new Date();
  const groups: Record<string, BossRow> = {};
  const ensureRow = (category: string) => {
    groups[category] ||= {
      key: category,
      category,
      thisWeek: 0,
      biWeek: 0,
      thisMonth: 0,
      thisYear: 0,
      lastYearSamePeriod: 0,
    };
    return groups[category];
  };

  // 按区块固定行顺序占位（无数据也显示），额外大类在累加时按出现顺序追加在后
  (section.rowOrder || []).forEach(ensureRow);

  currentRows.forEach(row => {
    const sheet = row.__sheet || section.sheet;
    if (!matchesFilters(sheet, row, manager, customerName)) return;
    const target = ensureRow(categoryOf(section, sheet, row));
    const amount = amountOf(sheet, row);
    const date = dateOf(sheet, row);
    if (isThisWeekByNature(sheet, row)) target.thisWeek += amount; // 本周：性质含"本周"
    if (date) {
      if (isInCompletedBiWeek(date, now)) target.biWeek += amount;
      if (date.getFullYear() === now.getFullYear() && date.getMonth() === now.getMonth()) target.thisMonth += amount;
      if (date.getFullYear() === now.getFullYear()) target.thisYear += amount;
    } else {
      target.thisYear += amount;
    }
  });

  lastYearRows.forEach(row => {
    const sheet = row.__sheet || section.sheet;
    if (!matchesFilters(sheet, row, manager, customerName)) return;
    const date = dateOf(sheet, row);
    // 去年同期：去年年初 ~ 去年「上周五同月日」（相对今天）
    if (!date || !isInLastYearSamePeriod(date, now)) return;
    ensureRow(categoryOf(section, sheet, row)).lastYearSamePeriod += amountOf(sheet, row);
  });

  const rows = Object.values(groups);
  const total = rows.reduce<BossRow>((sum, row) => ({
    key: 'total',
    category: '小计(元)',
    thisWeek: sum.thisWeek + row.thisWeek,
    biWeek: sum.biWeek + row.biWeek,
    thisMonth: sum.thisMonth + row.thisMonth,
    thisYear: sum.thisYear + row.thisYear,
    lastYearSamePeriod: sum.lastYearSamePeriod + row.lastYearSamePeriod,
    isSummary: true,
  }), {
    key: 'total',
    category: '小计(元)',
    thisWeek: 0,
    biWeek: 0,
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

function categoryOf(section: BossSection, sheet: string, row: any) {
  if (section.mode === 'xinqian') {
    if (sheet === 'xinqian_standard') return '标准维护';
    if (sheet === 'xinqian_product') return '制度升级';
    return '非专职商务'; // xinqian_work_order / xinqian_commerce
  }
  if (sheet === 'kaipiao') return mapCategory(row['开票大类'] || '其他');
  if (sheet === 'huikuan') return mapCategory(row['回款大类'] || '其他');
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
  if (sheet === 'kaipiao') return String(row['客户经理'] || row['开票责任人'] || row['售前经理'] || '');
  if (sheet === 'huikuan') return String(row['客户经理'] || row['回款责任人'] || row['售前经理'] || '');
  return String(row['客服专员'] || '');
}

function customerOf(sheet: string, row: any) {
  if (sheet === 'xinqian_product' || sheet === 'xinqian_commerce') return String(row['实际客户名称'] || row['客户名称'] || '');
  return String(row['客户名称'] || '');
}

// 本周改为按已完成数据的"性质"字段判定：性质值含"本周"即计入（本周签署/本周开票/本周回款）
// 注意排除"本月签署（非本周）"——它也含子串"本周"（在"非本周"中），不能计入本周
function isThisWeekByNature(sheet: string, row: any) {
  const field = sheet === 'kaipiao' ? '开票性质' : sheet === 'huikuan' ? '回款性质' : '新签性质';
  const nature = String(row[field] ?? '');
  return nature.includes('本周') && !nature.includes('非本周');
}

type DrillPeriod = 'thisWeek' | 'biWeek' | 'thisMonth' | 'thisYear';

function CompletedBossTable({ title, unitTitle, rows, thisWeekLabel, onDrill, onExport }: {
  title: string;
  unitTitle: string;
  rows: BossRow[];
  thisWeekLabel: string;
  onDrill: (category: string, period: DrillPeriod) => void;
  onExport: () => void;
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
        <Button size="small" icon={<ExportOutlined />} onClick={onExport}>导出</Button>
      </div>
      <Table
        rowKey="key"
        dataSource={rows}
        columns={[
          { title, dataIndex: 'category', key: 'category', width: 160 },
          { title: thisWeekLabel, dataIndex: 'thisWeek', key: 'thisWeek', align: 'right' as const, render: drillCell('thisWeek') },
          { title: `双周（${getCompletedBiWeekRange()}）`, dataIndex: 'biWeek', key: 'biWeek', align: 'right' as const, render: drillCell('biWeek') },
          { title: `本月（${getMonthRange()}）`, dataIndex: 'thisMonth', key: 'thisMonth', align: 'right' as const, render: drillCell('thisMonth') },
          { title: `本年（${new Date().getFullYear()}年）`, dataIndex: 'thisYear', key: 'thisYear', align: 'right' as const, render: drillCell('thisYear') },
          { title: getLastYearSamePeriodLabel(), dataIndex: 'lastYearSamePeriod', key: 'lastYearSamePeriod', align: 'right' as const, render: money },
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

// 导出某个 section 的已完成数据视图聚合表为 CSV
function exportBossSection(section: BossSection, rows: BossRow[]) {
  exportTableToCsv(section.title, [
    { title: section.title, get: (r: BossRow) => r.category },
    { title: thisWeekLabelOf(section.sheet), get: (r: BossRow) => r.thisWeek },
    { title: `双周（${getCompletedBiWeekRange()}）`, get: (r: BossRow) => r.biWeek },
    { title: `本月（${getMonthRange()}）`, get: (r: BossRow) => r.thisMonth },
    { title: `本年（${new Date().getFullYear()}年）`, get: (r: BossRow) => r.thisYear },
    { title: getLastYearSamePeriodLabel(), get: (r: BossRow) => r.lastYearSamePeriod },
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
  // 取所有行键的并集作为列（排除内部标记 __sheet），优先把合同编号/客户名称放前面
  const keys = Array.from(new Set(rows.flatMap(r => Object.keys(r || {})))).filter(k => k !== '__sheet');
  const PRIORITY = ['合同编号', '客户名称', '实际客户名称', '客户经理', '客服专员', '开票责任人', '回款责任人'];
  keys.sort((a, b) => {
    const ia = PRIORITY.indexOf(a); const ib = PRIORITY.indexOf(b);
    if (ia !== -1 || ib !== -1) return (ia === -1 ? 99 : ia) - (ib === -1 ? 99 : ib);
    return 0;
  });
  const columns = keys.map(key => ({
    title: key === '回款笔次' && sheet === 'kaipiao' ? '开票笔次' : key,
    dataIndex: key,
    key,
    width: ['客户名称', '实际客户名称', '合同名称', '产品名称'].includes(key) ? 200 : 130,
    ellipsis: true,
    render: (value: any) => {
      if (key === '合同编号' && value) {
        return (
          <span style={{ cursor: 'pointer', color: '#0071e3' }}
            onClick={() => navigate(`/contract/list?contractNo=${encodeURIComponent(String(value))}`)}
            title="跳转到合同新签">
            {value}
          </span>
        );
      }
      return value ?? '-';
    },
  }));
  return (
    <Drawer title={title} open={open} onClose={onClose} width={920} destroyOnHidden>
      <Table
        rowKey={(_, i) => String(i)}
        dataSource={rows}
        columns={columns}
        size="small"
        bordered
        pagination={{ pageSize: 20, showSizeChanger: true }}
        scroll={{ x: 'max-content' }}
      />
    </Drawer>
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

  // Tabs 的 onChange 不会在首个默认激活的标签上触发，需主动加载第一个数据表
  useEffect(() => {
    loadSheet(SHEETS[0].key);
    // eslint-disable-next-line react-hooks/exhaustive-deps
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
