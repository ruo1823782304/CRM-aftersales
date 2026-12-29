import { getInfo } from '../../api/auth';
import { forecastDiffColumns } from '../../api/forecast';
import request from '../../utils/request';
import { getLastYearSamePeriodLabel } from '../../utils/timeLabels';
import { formatBusinessDate, isBusinessDateField } from '../../utils/businessDates';
import { anomalyDisplayRows } from '../Dashboard/components/AnomalyStatsTable';
import { UNCLASSIFIED } from '../Dashboard/anomalyTaxonomy';
import { normalizeBusinessLeadAnalysisRows } from '../Dashboard/components/BusinessLeadAnalysisTable';
import { PROMOTION_PERIODS, promotionAnalysisRows, promotionPeriodMetrics } from '../Dashboard/components/BusinessPromotionPanel';
import { cashForecastViewRows } from '../Dashboard/components/ChangeForecastTable';
import { contractForecastRows, contractPeriodForecastRows, DEFAULT_CONTRACT_FOCUS } from '../Dashboard/components/ContractPanel';
import { BOSS_SECTIONS, buildBossRows, completedPeriods, getCompletedHistoryUpload, loadTaggedRows } from '../TaskSummary/completedAnalysisData';
import { MARKET_PERIODS, marketPromotionMetrics, marketPromotionRows } from '../Dashboard/components/MarketPromotionPanel';
import { visibleStatisticRows } from '../Dashboard/utils/statistics';
import type { DashboardMetric } from '../Dashboard/components/DashboardMetricCards';
import { handoverMetrics } from '../Dashboard/components/HandoverPanel';
import { ISSUE_COHORTS, ISSUE_STATUS_COLS, issueStatusRows, issueManagerRows, issueMetrics } from '../Dashboard/components/IssuePanel';
import { mojiadiMetrics } from '../Dashboard/components/MojiadiPanel';
import { mojiadiAdjustmentRows } from '../Dashboard/components/MojiadiAdjustmentTable';
import { businessLeadMetrics } from '../Dashboard/components/BusinessLeadPanel';
import { businessLeadConditionData, businessLeadStakeData } from '../Dashboard/components/BusinessLeadConditionTable';
import { DASHBOARD_CLASSIFICATION_DIMENSIONS, dashboardClassificationFields } from '../Dashboard/components/DashboardClassification';

type Value = string | number | null;
type Cell = { value: Value; drill?: string; tone?: 'increase' | 'decrease'; analysis?: string };
type ReportRow = { cells: Cell[]; summary?: boolean; children?: ReportRow[]; expanded?: boolean };
type ReportMetric = Omit<DashboardMetric, 'detail'> & { drill?: string; analysis?: string };
type ReportView = { label: string; rows: ReportRow[]; note?: string; columns?: string[]; columnKeys?: string[]; actions?: Cell[] };
type ReportAnalysis = { dimensions: [string, string][]; fields: { key: string; title: string }[] };
type ReportTable = {
  id: string;
  columnKeys?: string[];
  title: string;
  heading?: string;
  note?: string;
  columns?: string[];
  rows?: ReportRow[];
  metrics?: ReportMetric[];
  money?: 'fixed' | 'ungrouped';
  views?: ReportView[];
  collapsible?: boolean;
};
export type ReportDetail = { columnKeys?: string[]; columns: string[]; rows: Value[][]; total: number; error?: string; balanceDetails?: Record<number, ReportDetail>; classifications?: Record<string, { rows: Record<string, any>[]; total: Record<string, any> }>; classificationValues?: Record<string, string[]> };
export type Report = {
  department: string;
  date: string;
  generatedAt?: string;
  objective?: string;
  readOnly?: boolean;
  columnWidths?: Record<string, Record<string, number>>;
  mindMap?: string;
  analyses?: Record<string, ReportAnalysis>;
  sections: { title: string; subtitle: string; mindMap?: boolean; groups: { title?: string; tableTabs?: string[]; tables: ReportTable[] }[] }[];
};

type SourceRow = Record<string, unknown>;
type DetailColumn = { key: string; title: string };
type Filters = Record<string, string | number | undefined>;
const monthlyDetailColumns = [
  { key: 'completeStatus', title: '完成情况' },
  { key: 'customerName', title: '客户名称' },
  { key: 'category', title: '类别' },
  { key: 'productOrPaymentType', title: '产品/款项类型' },
  { key: 'contractNo', title: '合同编号' },
  { key: 'responsible', title: '责任人' },
  { key: 'predictedAmount', title: '预测维护金额' },
  { key: 'actualAmount', title: '实际签署金额' },
];

const cell = (value: Value, summary = false): Cell => ({ value: summary && typeof value === 'string' ? value.replace(/^(汇总|小计|合计)(?=$|[（(])/, '总计') : value });
const number = (value: unknown) => Number(value) || 0;

function projectDetail(rows: SourceRow[], columns: DetailColumn[], total = rows.length): ReportDetail {
  return {
    columnKeys: columns.map(column => column.key),
    columns: columns.map(column => column.title),
    rows: rows.map(row => columns.map(({ key }) => {
      const value = isBusinessDateField(key) ? formatBusinessDate(row[key]) : row[key];
      if (key === 'starred' && value != null && value !== '') return Number(value) === 1 ? '★ 已标星' : '未标星';
      return typeof value === 'string' || typeof value === 'number' ? value : value == null ? null : String(value);
    })),
    total,
    ...(rows.some(row => Array.isArray(row.balanceDetails)) ? { balanceDetails: Object.fromEntries(rows.flatMap((row, index) =>
      Array.isArray(row.balanceDetails) ? [[index, projectDetail(row.balanceDetails, columns.map(column => column.key === 'amount'
        ? { ...column, title: '计入剩余开票金额（元）' } : column))]] : [])) } : {}),
  };
}

export function reportError(error: unknown): string {
  const response = (error as { response?: { status?: number } } | null)?.response;
  return response?.status === 403 || (error instanceof Error && /没有权限|无权|权限不足/.test(error.message))
    ? '当前账号无权查看这项数据。' : '数据加载失败，请重试。';
}

export type ReportReader = (url: string, params?: Record<string, unknown>) => Promise<{ data: any }>;
export type ReportGeneration = { id: string; deptId: number; department: string; date: string; generatedAt: string };

export async function collectReportDetails(drills: Map<string, { load: () => Promise<ReportDetail> }>, signal: AbortSignal, progress: (done: number, total: number) => void) {
  const queue = [...drills];
  const details: Record<string, ReportDetail> = {};
  let done = 0;
  let failed = false;
  await Promise.all(Array.from({ length: Math.min(4, queue.length) }, async () => {
    while (queue.length && !signal.aborted && !failed) {
      const [id, drill] = queue.shift()!;
      try {
        const detail = await drill.load();
        if (detail.error || detail.rows.length !== detail.total) throw new Error('明细未收齐，请重新生成；原有档案保持不变。');
        details[id] = detail;
        if (!failed) progress(++done, drills.size);
      } catch (error) { failed = true; throw error; }
    }
  }));
  if (signal.aborted) throw new Error('已取消生成');
  return details;
}

export async function loadDepartmentReport(generation?: ReportGeneration, source?: ReportReader) {
  const read: ReportReader = source || ((url, params) => request.get(url, { params }));
  // 与首页使用同一聚合入口；同次生成复用响应，卡片和下钻固定在服务端部门范围内。
  const overviewReads = new Map<string, Promise<{ data: any }>>();
  const overview = (moduleType: string) => {
    if (!overviewReads.has(moduleType)) overviewReads.set(moduleType, moduleType === 'contract'
      ? read('/crm/dashboard/contractOverview', { focusRanges: DEFAULT_CONTRACT_FOCUS.join(',') })
      : read('/crm/dashboard/overview', { moduleType, ...(moduleType === 'business_promotion' ? { promotionType: '制度升级' } : {}) }));
    return overviewReads.get(moduleType)!;
  };
  const getForecastFilterOptions = () => read('/crm/forecast/filterOptions');
  const getForecastDiff = (month: string) => read('/crm/forecast/analysis/diff', { month });
  const getForecastDiffDetails = (month: string, category: string | undefined, metricKey: string) => read('/crm/forecast/analysis/diff/detail', { month, category, metricKey });
  const failures: string[] = [];
  const reportFocusRanges = DEFAULT_CONTRACT_FOCUS;
  const now = new Date(`${generation?.date || new Intl.DateTimeFormat('sv-SE', { timeZone: 'Asia/Shanghai', dateStyle: 'short' }).format(new Date())}T12:00:00`);
  const { permissions } = await getInfo();
  const allowed = (permission: string) => Boolean(permissions?.includes('*:*:*') || permissions?.includes(permission));
  const canDashboard = allowed('system:dashboard:list');
  const canCompleted = allowed('system:completed:list');
  const canForecast = allowed('system:forecast:list');
  const analyses: Record<string, ReportAnalysis> = {};
  const drills = new Map<string, { load: () => Promise<ReportDetail> }>();

  function drill(value: number, key: string, load: () => Promise<ReportDetail>): Cell {
    if (!drills.has(key)) drills.set(key, { load });
    return { value, drill: key };
  }

  function dashboard(value: number, moduleType: string, metricKey: string, filters: Filters = {}): Cell {
    const dimensions = DASHBOARD_CLASSIFICATION_DIMENSIONS[moduleType];
    const analysis = dimensions && filters.completedAnalysis !== 'true' ? `${moduleType}/${metricKey}` : undefined;
    if (analysis) analyses[analysis] = { dimensions, fields: dashboardClassificationFields({ moduleType, metricKey }) };
    const query = { ...filters, ...(analysis ? { classification: 'true' } : {}) };
    return { ...drill(value, `${moduleType}/${metricKey}/${JSON.stringify(query)}`, async () => {
      const { data } = await read(filters.completedAnalysis === 'true' ? '/crm/completed/analysisDetail' : '/crm/dashboard/detail', { moduleType, metricKey, includeTotal: true, ...query });
      const rows = data.rows || [];
      const columns = data.columns?.length ? data.columns
        : Array.from(new Set(rows.flatMap(Object.keys))).filter(key => key !== 'id').map(key => ({ key, title: key }));
      if (analysis && (!data.classifications || !data.classificationValues || dimensions.some(([field]) =>
        !data.classifications[field] || data.classificationValues[field]?.length !== rows.length))) throw new Error('分类图表未收齐，请重新生成。');
      return { ...projectDetail(rows, columns, data.total), ...(analysis ? { classifications: data.classifications, classificationValues: data.classificationValues } : {}) };
    }), analysis };
  }

  function metricCards(metrics: DashboardMetric[]): ReportMetric[] {
    return metrics.map(({ detail, ...metric }) => {
      const { drill, analysis } = detail ? dashboard(metric.value, detail.moduleType, detail.metricKey, detail.filters) : {};
      return { ...metric, drill, analysis };
    });
  }

  async function table(id: string, title: string, permitted: boolean, load: () => Promise<Partial<ReportTable>>): Promise<ReportTable> {
    if (!permitted) { failures.push(`${title}（当前账号无权查看这项数据）`); return { id, title, note: '当前账号无权查看这项数据。' }; }
    try { return { id, title, ...await load() }; }
    catch (error) { failures.push(`${title}（${reportError(error)}）`); return { id, title, note: reportError(error) }; }
  }

  const completedSource = () => Promise.all([
    read('/crm/completed/latest'), getCompletedHistoryUpload(now, () => read('/crm/completed/uploads')),
  ]);
  let completedRead: ReturnType<typeof completedSource> | undefined;
  const completedTables = BOSS_SECTIONS.map(section => table(`completed/${section.sheet}`, section.title, canCompleted, async () => {
    const source = await (completedRead ||= completedSource());
    const upload = source[0].data;
    if (!upload?.id) return { note: '暂无已完成数据，请先在「已完成填报」中上传数据。' };
    const sheets = section.sheets || [section.sheet];
    const readSheet = (uploadId: number, sheetType: string) => read('/crm/completed/sheetData', { uploadId, sheetType });
    const [currentRows, historyRows] = await Promise.all([
      loadTaggedRows(upload.id, sheets, readSheet),
      source[1]?.id ? loadTaggedRows(source[1].id, sheets, readSheet) : Promise.resolve([]),
    ]);
    const module = ({ xinqian: 'contract', kaipiao: 'invoice', huikuan: 'payment' } as const)[section.sheet as 'xinqian' | 'kaipiao' | 'huikuan'];
    const periods = completedPeriods(section.sheet, now);
    return {
      money: 'fixed', columnKeys: ['category', ...periods.map(period => period.key), 'lastYearSamePeriod', 'yearOverYear'],
      columns: [section.title, ...periods.map(period => period.title), getLastYearSamePeriodLabel(now), '同比变化（元）'],
      rows: buildBossRows(section, currentRows, historyRows, '', '', now).map(row => {
        const category = row.isSummary ? undefined : row.category;
        const diff = row.thisYearSamePeriod - row.lastYearSamePeriod;
        return { summary: row.isSummary, cells: [cell(row.category, row.isSummary),
          ...periods.map(({ key }) => dashboard(row[key], module, `${module}_completed`, { category, period: key, completedAnalysis: 'true' })),
          cell(row.hasHistory ? row.lastYearSamePeriod : '缺同期数据'),
          !row.hasHistory ? cell('缺同期数据') : diff ? { value: diff, tone: diff > 0 ? 'increase' as const : 'decrease' as const } : cell(0),
        ] };
      }),
    };
  }));

  const monthly = table('forecast/monthly', '月度预测比对', canForecast, async () => {
    const defaultMonth = new Intl.DateTimeFormat('sv-SE', { timeZone: 'Asia/Shanghai', year: 'numeric', month: '2-digit' }).format(now);
    const options = await getForecastFilterOptions();
    const month = options?.data?.currentMonth || defaultMonth;
    const { data } = await getForecastDiff(month);
    const columns = forecastDiffColumns(data);
    const makeRow = (values: unknown[], category?: string): ReportRow => ({
      summary: category == null,
      cells: [cell(category ?? '总计'), ...columns.map(({ key }, index) => drill(
        number(values[index]), `monthly/${JSON.stringify([category, key])}`, async () => {
          const { data: rows } = await getForecastDiffDetails(month, category, key);
          return projectDetail((rows || []).map((row: SourceRow) => ({ ...row })), monthlyDetailColumns.filter(column =>
            column.key !== 'predictedAmount' || !['lastYearMonthCompleted', 'lastYearCompleted'].includes(key)));
        },
      ))],
    });
    return {
      title: `${data?.year || month.slice(0, 4)}年截止目前预测和同期差异情况（新签）【单位：元】`,
      heading: '月度预测比对',
      money: 'ungrouped',
      columnKeys: ['category', ...columns.map(column => column.key)],
      columns: ['类别', ...columns.map(column => column.title)],
      rows: [
        ...(data?.rows || []).map((row: SourceRow) => makeRow(columns.map(({ key }) => row[key]), String(row.category))),
        ...(data?.total ? [makeRow(data.total)] : []),
      ],
    };
  });

  const contractForecast = table('forecast/contract', '新签 2、4、6 预测', canDashboard, async () => {
    const { data } = await overview('contract');
    const rows = contractForecastRows(data.forecast || [], reportFocusRanges).map(row => {
        const value = (amount: number) => dashboard(amount, 'contract', 'contract_forecast', {
          focusRanges: reportFocusRanges.join(','), ...(row.isSummary ? {} : { focus: row.focus }),
        });
        const label = row.focus + (data.focusDateLabels?.[row.focus] ? `（${data.focusDateLabels[row.focus]}）` : '');
        return { summary: row.isSummary, cells: [cell(label, row.isSummary), value(row.estimatedAmount), value(row.customerCount), value(row.productCount)] };
      });
    const periodViews = ['month', 'nextWeek'].map(period => ({
      label: period === 'nextWeek' ? '下周预测' : '本月预测',
      columns: ['预测分类', period === 'month' ? '预测维护金额' : '预计/实际签署金额', '客户数', '产品数'],
      columnKeys: ['focus', 'estimatedAmount', 'customerCount', 'productCount'],
      note: period === 'month' ? '按预测填报月份取当月预测新签的预测维护金额；维护/制度包/商务对应维护合同/制度合同/商务合同，金额单位为元。'
        : `按预计签署时间统计维护、制度包和商务；下周为最近周五至下周四（${data.periodDateLabels?.[period] || '-'}）。`,
      rows: contractPeriodForecastRows(data.categoryPeriodForecast || [], period).map((row: any) => {
        const value = (amount: number) => dashboard(amount, 'contract', 'contract_category_period_forecast', {
          period, ...(row.category === '合计' ? {} : { category: row.category }),
        });
        return { summary: row.category === '合计', cells: [cell(row.category, row.category === '合计'), value(number(row.amount)), value(number(row.customerCount)), value(number(row.productCount))] };
      }),
    }));
    return {
      note: '来源：首页新签看板；范围：本次汇报部门与首页新签授权人员的交集。关注档位仅含维护，沿用台账关注标识；日期为按维护开始时间计算的参考范围，不重新归档。',
      columnKeys: ['focus', 'estimatedAmount', 'customerCount', 'productCount'],
      columns: ['关注区间', '预测维护金额', '客户数', '产品数'], rows,
      views: [{ label: '新签维护 2、4、6 预测', rows }, ...periodViews],
    };
  });

  const cashForecast = (['invoice', 'payment'] as const).map(module => table(`forecast/${module}`, `${module === 'invoice' ? '开票' : '回款'}预测`, canDashboard, async () => {
    const { data } = await overview(module);
    const views = ['246', 'month', 'nextWeek'].map(view => {
      const period = view !== '246';
      const makeRow = (row: any): ReportRow => {
        const filters = { ...(period ? { period: view } : {}), ...(row.isSummary ? {} : period ? { category: row.category } : { needChange: row.needChange }),
          ...(!period && !row.isGroup ? { focus: row.focus } : {}) };
        const value = (amount: number, forecastSource?: string, completionGroup?: string) => dashboard(amount, module, `${module}_${period ? 'period_forecast' : 'forecast'}`, { ...filters, ...(forecastSource ? { forecastSource } : {}), ...(completionGroup ? { completionGroup } : {}) });
        return { summary: row.isGroup || row.isSummary, cells: [cell(row.label, row.isSummary),
          ...(module === 'invoice' && view === 'month' ? [value(row.stockAmount, 'stock'), value(row.newSignAmount, 'newSign')] : []),
          value(row.amount), ...(view === 'month' ? [value(row.actualAmount, undefined, 'done'), value(row.remainingAmount, undefined, 'remaining')] : []),
          value(row.customerCount), value(row.roundCount)], children: row.children?.map(makeRow) };
      };
      return { label: view === '246' ? '维护关注档位预测' : view === 'nextWeek' ? '下周预测' : '本月预测',
        ...(module === 'invoice' && view === 'month' ? { columnKeys: ['label', 'stockAmount', 'newSignAmount', 'amount', 'actualAmount', 'remainingAmount', 'customerCount', 'roundCount'],
          columns: ['预测分类', '存量预测开票金额', '新签预测开票金额', '预计开票总额', '实际开票金额', '剩余开票金额', '客户数', '开票笔次'] } :
          module === 'payment' && view === 'month' ? { columnKeys: ['label', 'amount', 'actualAmount', 'remainingAmount', 'customerCount', 'roundCount'], columns: ['预测分类', '预计回款金额', '实际回款金额', '剩余回款金额', '客户数', '回款笔次'] } : {}),
        rows: cashForecastViewRows(data.forecast || [], data.categoryPeriodForecast || [], view).map(makeRow),
        note: view === 'month' ? module === 'invoice' ? '取预测填报当月数据：存量取应付金额，新签取预计开票金额，按四类款项合并汇总，金额单位为元。实际开票金额＝预测存量开票中已完成的应付金额＋与预测新签合同编号一致的已完成填报开票应付金额（按开票类型分类，空缺或无法识别时沿用开票大类；同一开票记录不因多条产品预测重复计入）；剩余开票金额＝预计开票总额－实际开票金额。'
          : '取预测填报当月预测存量回款的应付金额，按款项类型分类，金额单位为元。实际金额取完成情况为“已完成”的上述预测金额，剩余金额取其余全部状态（含空白）的上述预测金额；预计金额＝实际金额＋剩余金额。'
          : period ? `按预计时间统计；下周为最近周五至下周四（${data.periodDateLabels?.[view] || '-'}）；总计仅包含当前期间。` : undefined };
    });
    return { columnKeys: ['label', 'amount', 'customerCount', 'roundCount'], columns: ['预测分类', `${module === 'invoice' ? '开票' : '回款'}金额`, '客户数', `${module === 'invoice' ? '开票' : '回款'}笔次`], rows: views[0].rows, views };
  }));

  const issues = table('issue/status', '问题受理', canDashboard, async () => {
    const { data } = await overview('issue');
    return { metrics: metricCards(issueMetrics(data.keyMetrics || {})) };
  });

  const issueAnomalies = table('issue/anomaly', '异常统计', canDashboard, async () => {
    const { data: issue } = await overview('issue');
    const data = issue.anomalies;
    return {
      collapsible: true,
      columnKeys: ['situation', 'count'],
      columns: ['具体分类', '异常问题数量'],
      rows: anomalyDisplayRows('issue', data?.rows || []).map(row => ({
        summary: row.isSummary,
        cells: [cell(row.sub, row.isSummary), dashboard(row.isSummary ? data.totalCount : row.count, 'issue', 'issue_classified',
          row.isSummary || row.sub === UNCLASSIFIED ? {} : { anomalySituation: row.sub })],
      })),
    };
  });

  const issueSummary = table('issue/summary', '问题汇总', canDashboard, async () => {
    const { data } = await overview('issue');
    return { collapsible: true, columnKeys: ['status', 'count'], columns: ['问题状态', '数量'],
      note: '新增与历史沿用问题留存性质；本周关闭统计全部关闭状态，不限关闭时间；每个问题编号只保留最新记录，旧状态单列。',
      views: ISSUE_COHORTS.map(cohort => ({ label: cohort,
        rows: issueStatusRows(data.statusSummary || [], cohort).map(row => ({ summary: row.isSummary,
          cells: [cell(row.status, row.isSummary), dashboard(row.count, 'issue', 'issue_total', {
            ...(cohort === '全部' ? {} : { cohort }), ...(row.isSummary ? {} : { status: row.status }), showCounts: 1,
          })],
        })),
      })),
    };
  });
  const issueManagers = table('issue/managers', '问题处理情况', canDashboard, async () => {
    const { data } = await overview('issue');
    return { collapsible: true,
      columnKeys: ['manager', 'cohort', 'total', ...ISSUE_STATUS_COLS.map(column => column.key)],
      columns: ['客户经理', '问题来源', '问题数量', ...ISSUE_STATUS_COLS.map(column => column.label)],
      views: ISSUE_COHORTS.map(cohort => {
        const rows = issueManagerRows(data.byManager || [], cohort);
        const total = Object.fromEntries(['total', ...ISSUE_STATUS_COLS.map(column => column.key)]
          .map(key => [key, rows.reduce((sum, row) => sum + Number(row[key]), 0)]));
        return { label: cohort, rows: [...rows, { ...total, manager: '总计', cohort, isSummary: true }].map((row: any) => {
          const filters = { ...(row.isSummary ? cohort === '全部' ? {} : { cohort } : { manager: row.manager, cohort: row.cohort }), showCounts: 1 };
          return { summary: row.isSummary, cells: [cell(row.manager), cell(row.cohort), dashboard(row.total, 'issue', 'issue_total', filters),
            ...ISSUE_STATUS_COLS.map(column => dashboard(row[column.key], 'issue', 'issue_total', { ...filters,
              ...(column.key === 'legacy' ? { legacyStatus: 'true' } : { status: column.label }),
            })),
          ] };
        }) };
      }),
    };
  });

  const periods = [{ key: 'week', label: '本周', field: 'thisWeek' }, { key: 'month', label: '本月', field: 'thisMonth' }, { key: 'year', label: '本年', field: 'thisYear' }];
  const handover = table('handover/status', '结项转售后按周／月／年项目统计', canDashboard, async () => {
    const { data } = await overview('handover');
    return {
      metrics: metricCards(handoverMetrics(data.periodStats)), collapsible: true,
      columnKeys: ['status', 'count', 'anomalyCount'], columns: ['流程状态', '项目数', '异常数'],
      note: '本周按关注标识“本周新增”；本月、本年按流程到达时间归属。完成数为对应范围内当前已办结数。',
      views: periods.map(({ key: period, label }) => {
        const rows = visibleStatisticRows(data.periodStats?.[period] || [], ['count', 'anomalyCount']);
        const total = { status: '总计', isSummary: true,
          count: rows.reduce((sum: number, row: any) => sum + Number(row.count), 0),
          anomalyCount: rows.reduce((sum: number, row: any) => sum + Number(row.anomalyCount), 0) };
        return { label, rows: [...rows, total].map((row: any) => {
          const filters = { period, ...(row.isSummary ? {} : { status: row.status }) };
          return { summary: row.isSummary,
            cells: [cell(row.status), dashboard(number(row.count), 'handover', 'handover_total', filters),
              dashboard(number(row.anomalyCount), 'handover', 'handover_anomaly', filters)],
          };
        }),
          actions: [{ ...dashboard(0, 'handover', 'handover_total', { period, historicalOverdue: 'true' }), value: '查看本期前历史超期未处理' }],
        };
      }),
    };
  });

  const mojiadi = table('mojiadi/metrics', '摸家底按周／月／年调整统计', canDashboard, async () => {
    const { data } = await overview('mojiadi');
    return { metrics: metricCards(mojiadiMetrics(data.adjustmentStats || [])), collapsible: true,
      note: '按调整类型统计全部调整（含新增、修改、删除）；本周按关注标识“本周新增”，本月、本年按首次创建时间归属。',
      views: periods.map(({ key: period, label, field }) => ({ label, columns: ['维护类型', '调整内容', label], columnKeys: ['maintainType', 'adjustContent', field],
        rows: mojiadiAdjustmentRows(data.adjustmentStats || [], period).map(row => ({ summary: row.total,
          cells: [cell(row.maintainType, row.total), cell(row.adjustContent), dashboard(row[field as 'thisWeek' | 'thisMonth' | 'thisYear'], 'mojiadi', 'mojiadi_adjustments',
            row.total ? { period } : { period, maintainType: row.maintainType, adjustContent: row.adjustContent })],
        })),
      })),
    };
  });

  const leads = table('lead/status', '线索跟进统计', canDashboard, async () => {
    const { data } = await overview('business_lead');
    const statusRows = visibleStatisticRows(normalizeBusinessLeadAnalysisRows(data.analysisStats), ['outputAmount', 'count']).map(row => {
      const value = (amount: number) => row.isSummary ? dashboard(amount, 'business_lead', 'business_lead_total')
        : dashboard(amount, 'business_lead', 'business_lead_analysis', { statusCategory: row.statusCategory });
      return { summary: row.isSummary, cells: [cell(row.statusCategory, row.isSummary), value(row.outputAmount), value(row.count)] };
    });
    const conditions = businessLeadConditionData(data.conditionStats);
    const conditionView = (label: string, source: { conditionKey: string; label: string; counts: Record<string, number> }[], values: string[]): ReportView => ({
      label, columns: [label === '当前累计五桩' ? '桩子' : '条件', ...values], columnKeys: ['label', ...values],
      rows: visibleStatisticRows(source.map(row => ({ ...row, ...row.counts })), values).map(row => ({
        cells: [cell(row.label), ...values.map(conditionValue => dashboard(row.counts[conditionValue], 'business_lead', 'business_lead_condition', { conditionKey: row.conditionKey, conditionValue }))],
      })),
    });
    return {
      metrics: metricCards(businessLeadMetrics(data.overview)), collapsible: true,
      views: [{ label: '按跟进状态统计', rows: statusRows }, conditionView('当前累计五桩', businessLeadStakeData(data.conditionStats), ['已打桩', '未填写']),
        conditionView('按线索条件统计', conditions.rows, conditions.values)],
      columnKeys: ['statusCategory', 'outputAmount', 'count'],
      columns: ['状态分类', '产出（万元）', '数量'],
      rows: statusRows,
    };
  });

  const promotions = table('promotion-period/制度升级', '制度升级期间统计', canDashboard, async () => {
    const { data } = await overview('business_promotion');
    const periodRows = PROMOTION_PERIODS.map(period => ({ ...period, rows: promotionAnalysisRows(data.periodAnalysis || [], period.key) }));
    const columns = ['发文名称 / 跟进状态', '客户数', '产品数', '成交价（元）', '已完成客户数', '已完成成交价（元）'];
    const columnKeys = ['publicationFollowStatus', 'customerCount', 'productCount', 'dealPrice', 'completedCustomerCount', 'completedDealPrice'];
    const makeRow = (row: any, period: string): ReportRow => ({
      summary: row.isSummary,
      expanded: row.publicationName != null && row.followStatus == null ? false : undefined,
      cells: [cell(row.label, row.isSummary), ...columnKeys.slice(1).map(key => dashboard(number(row[key]), 'business_promotion', 'business_promotion_period', {
        promotionType: '制度升级', period, publicationName: row.publicationName, followStatus: row.followStatus,
        ...(['completedCustomerCount', 'completedDealPrice'].includes(key) ? { completed: 'true' } : {}),
      }))],
      children: row.followStatus == null ? row.children?.map((child: any) => makeRow(child, period)) : undefined,
    });
    return { columns, columnKeys,
      metrics: metricCards(promotionPeriodMetrics(data.periodAnalysis || [], '制度升级')),
      note: '按通知时间划分：本周为最近周五之前7天，月、年为自然期间；已完成为已签署合同或已签署预售。',
      views: periodRows.map(period => ({ label: period.label, rows: period.rows.map(row => makeRow(row, period.key)) })) };
  }).then(result => [result]);

  const marketPromotion = table('market/analysis', '市场调研推广任务统计', canDashboard, async () => {
    const { data } = await overview('market_promotion');
    const makeRow = (row: any, period: string): ReportRow => ({ summary: row.isSummary,
      cells: [cell(row.label, row.isSummary), ...['taskCount', 'managerCount', 'customerCount', 'recordCount'].map(key => dashboard(number(row[key]), 'market_promotion', 'market_promotion_followup', {
        period, taskName: row.taskName, serviceManager: row.serviceManager, customerName: row.customerName,
      }))], children: row.children?.map((child: any) => makeRow(child, period)),
    });
    return { collapsible: true, columnKeys: ['label', 'taskCount', 'managerCount', 'customerCount', 'recordCount'], columns: ['任务名称 / 客户经理 / 机构名称', '任务数', '客户经理数', '机构数', '调研记录数'],
      metrics: metricCards(marketPromotionMetrics(data.periodStats || [])),
      views: MARKET_PERIODS.map(period => ({ label: period.label, rows: [
        ...marketPromotionRows((data.analysisStats || []).filter((row: any) => row.period === period.key)),
        { ...(data.periodStats || []).find((row: any) => row.period === period.key), label: '总计', isSummary: true },
      ].map(row => makeRow(row, period.key)) })),
    };
  });

  const [
    completed, monthlyTable, rolling, daily, leadsTable, publicationTables, marketTable,
  ] = await Promise.all([
    Promise.all(completedTables), monthly, Promise.all([contractForecast, ...cashForecast]),
    Promise.all([issues, issueAnomalies, issueSummary, issueManagers, handover, mojiadi]), leads, promotions, marketPromotion,
  ]);
  const report: Report = {
    analyses,
    department: generation?.department || '客服二部',
    generatedAt: generation?.generatedAt || now.toISOString(),
    date: generation?.date || new Intl.DateTimeFormat('sv-SE', { timeZone: 'Asia/Shanghai', dateStyle: 'short' }).format(now),
    sections: [
      { title: '其他', subtitle: '可编辑脑图与汇报提纲', mindMap: true, groups: [] },
      {
        title: '经营数据', subtitle: '已完成、预测数',
        groups: [
          { title: '已完成', tables: completed },
          { title: '预测数', tableTabs: ['月度预测比对', '246新签预测', '开票预测', '回款预测'], tables: [monthlyTable, { ...rolling[0], heading: '246预测' }, ...rolling.slice(1)] },
        ],
      },
      { title: '客服日常', subtitle: '问题、结项转售后与摸家底', groups: [
        { title: '问题', tables: daily.slice(0, 4) },
        { title: '结项转售后', tables: [daily[4]] },
        { title: '摸家底', tables: [daily[5]] },
      ] },
      {
        title: '市场工作', subtitle: '全量线索、制度升级与市场专题',
        groups: [{ title: '全量线索', tables: [leadsTable] }, { title: '制度升级', tables: publicationTables }, { title: '市场调研推广', tables: [marketTable] }],
      },
    ],
  };
  if (generation && failures.length) throw new Error('部门汇报数据读取失败：' + failures.join('、'));
  return { report, drills, canExport: canDashboard || canForecast || canCompleted };
}
