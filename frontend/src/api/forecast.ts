import request from '../utils/request';

/** 完成情况枚举 */
export const FORECAST_STATUS = ['预测本月完成', '已完成', '本月不可完成'] as const;
export type ForecastStatus = typeof FORECAST_STATUS[number];
export const FORECAST_REPORTING_TIMES = ['月初预测', '月中预测'] as const;

/** 预测 sheet 类型 */
export const FORECAST_SHEETS = [
  { key: 'xinqian', label: '预测新签' },
  { key: 'kaipiao_stock', label: '预测存量开票' },
  { key: 'huikuan_stock', label: '预测存量回款' },
] as const;

export interface ForecastFilterParams {
  managerUserIds?: number[];
  deptIds?: number[];
}

export type ForecastMetricKey = 'predicted' | 'done' | 'pending' | 'cannot' | 'diff' | 'outsideDone' | 'totalDone';
export type ForecastSummaryMetricKey = 'estimatedAmount' | 'invoiceAmount' | 'payableAmount' | 'income';
export type ForecastDiffMetricKey = 'monthForecast' | 'monthForecastDone' | 'monthForecastPending' | 'lastYearMonthCompleted' | 'monthDiff' | 'yearToDateForecast' | 'lastYearCompleted' | 'diff';

export function forecastDiffColumns(diff?: Record<string, string | undefined>): { key: ForecastDiffMetricKey; title: string }[] {
  const monthForecastLabel = diff?.monthForecastLabel || `${diff?.monthLabel || ''}月预测`;
  return [
    { key: 'monthForecast', title: monthForecastLabel },
    { key: 'monthForecastDone', title: `${monthForecastLabel}已完成数据` },
    { key: 'monthForecastPending', title: `${monthForecastLabel}未完成数据` },
    { key: 'lastYearMonthCompleted', title: diff?.lastYearMonthCompletedLabel || `${diff?.lastYearMonthLabel || ''}月已完成` },
    { key: 'monthDiff', title: diff?.monthDiffLabel || '差值（本月预测-上年同月完成）' },
    { key: 'yearToDateForecast', title: diff?.forecastRangeLabel || '截止目前预测' },
    { key: 'lastYearCompleted', title: diff?.lastYearRangeLabel || '同期完成' },
    { key: 'diff', title: '差异（截止目前预测-同期完成）' },
  ];
}

export interface ForecastProgressDetail {
  id: string;
  source: string;
  completeStatus: string;
  customerName?: string;
  category?: string;
  productOrPaymentType?: string;
  contractNo?: string;
  paymentRound?: string;
  responsible?: string;
  predictedAmount?: number | null;
  actualAmount?: number | null;
  amount?: number | null;
}

const withFilters = (params: Record<string, any>, filters?: ForecastFilterParams) => {
  const next = { ...params };
  if (filters?.managerUserIds?.length) next.managerUserIds = filters.managerUserIds.join(',');
  if (filters?.deptIds?.length) next.deptIds = filters.deptIds.join(',');
  return next;
};

/** 上传预测数据（3 张表） */
export const importForecastData = (formData: FormData, forecastMonth: string) =>
  request.post<any, { data: any }>('/crm/forecast/importData', formData, {
    params: { forecastMonth },
    headers: { 'Content-Type': 'multipart/form-data' },
    timeout: 300000,
  });

/** 预测月份列表 */
export const getForecastMonths = () =>
  request.get<any, { data: string[] }>('/crm/forecast/months');

/** 某月某 sheet 明细 */
export const getForecastSheetData = (month: string, sheetType: string, filters?: ForecastFilterParams) =>
  request.get<any, { data: any[] }>('/crm/forecast/sheetData', { params: withFilters({ month, sheetType }, filters) });

/** 某 sheet 列定义 */
export const getForecastSheetColumns = (sheetType: string) =>
  request.get<any, { data: any[] }>(`/crm/forecast/sheetColumns/${sheetType}`);

/** 修改单行完成情况 */
export const updateForecastStatus = (id: number, status: string) =>
  request.put('/crm/forecast/status', { id, status });

/** 修改当前月预测行的客户名称/产品模块 */
export const updateForecastRow = (id: number, customerName: string, productModule: string | undefined, reportingTime: string, contractType?: string, paymentType?: string) =>
  request.put('/crm/forecast/row', { id, customerName, productModule, reportingTime,
    ...(contractType === undefined ? {} : { contractType }), ...(paymentType === undefined ? {} : { paymentType }) });

export const createForecastRow = (forecastMonth: string, sheetType: string, values: Record<string, any>) =>
  request.post('/crm/forecast/row', { forecastMonth, sheetType, values });

/** 同步已完成 */
export const syncForecastCompleted = (month: string) =>
  request.post<any, { data: { matched: number; completedFileName?: string } }>('/crm/forecast/syncCompleted', null, { params: { month } });

/** 兼容旧汇总入口（当前共享快照无需手工汇总） */
export const consolidateForecast = (forecastMonth: string, deptIds?: number[]) =>
  request.post<any, { data: any }>('/crm/forecast/consolidate', null, {
    params: withFilters({ forecastMonth }, { deptIds }),
  });

/** 删除预测明细 */
export const deleteForecastRows = (ids: number[]) =>
  request.delete(`/crm/forecast/${ids.join(',')}`);

/** 筛选选项 */
export const getForecastFilterOptions = () =>
  request.get<any, { data: any }>('/crm/forecast/filterOptions');

/** 预测进度概览 */
export const getForecastOverview = (month: string, filters?: ForecastFilterParams) =>
  request.get<any, { data: any }>('/crm/forecast/analysis/overview', { params: withFilters({ month }, filters) });

/** 预测进度金额下钻明细 */
export const getForecastProgressDetails = (
  month: string,
  groupKey: string,
  categoryKey: string | undefined,
  metricKey: ForecastMetricKey,
  filters?: ForecastFilterParams,
) => request.get<any, { data: ForecastProgressDetail[] }>('/crm/forecast/analysis/detail', {
  params: withFilters({ month, groupKey, categoryKey, metricKey }, filters),
});

/** 汇总 */
export const getForecastSummary = (month: string, filters?: ForecastFilterParams) =>
  request.get<any, { data: any }>('/crm/forecast/analysis/summary', { params: withFilters({ month }, filters) });

/** 汇总表金额下钻明细 */
export const getForecastSummaryDetails = (
  month: string,
  sheetType: string,
  category: string | undefined,
  metricKey: ForecastSummaryMetricKey,
  filters?: ForecastFilterParams,
) => request.get<any, { data: ForecastProgressDetail[] }>('/crm/forecast/analysis/summary/detail', {
  params: withFilters({ month, sheetType, category, metricKey }, filters),
});

/** 差异 */
export const getForecastDiff = (month: string, filters?: ForecastFilterParams) =>
  request.get<any, { data: any }>('/crm/forecast/analysis/diff', { params: withFilters({ month }, filters) });

/** 新签同期差异金额下钻明细 */
export const getForecastDiffDetails = (
  month: string,
  category: string | undefined,
  metricKey: ForecastDiffMetricKey,
  filters?: ForecastFilterParams,
) => request.get<any, { data: ForecastProgressDetail[] }>('/crm/forecast/analysis/diff/detail', {
  params: withFilters({ month, category, metricKey }, filters),
});

/** 透视数据 */
export const getForecastPivotData = (month: string, sheetType: string, filters?: ForecastFilterParams) =>
  request.get<any, { data: any[] }>('/crm/forecast/pivotData', { params: withFilters({ month, sheetType }, filters) });

/** 透视字段 */
export const getForecastPivotFields = (sheetType: string) =>
  request.get<any, { data: any[] }>(`/crm/forecast/pivotFields/${sheetType}`);

/** 加载透视配置 */
export const getForecastPivotConfig = (sheetType: string) =>
  request.get<any, { data: any }>(`/crm/forecast/pivotConfig/${sheetType}`);

/** 保存透视配置 */
export const saveForecastPivotConfig = (sheetType: string, configJson: string) =>
  request.put(`/crm/forecast/pivotConfig/${sheetType}`, { configJson });

/** 导出当月预测 */
export const exportForecast = (month: string, filters?: ForecastFilterParams) =>
  request.get('/crm/forecast/export', { params: withFilters({ month }, filters), responseType: 'blob' });
