import request from '../utils/request';

/** 完成情况枚举 */
export const FORECAST_STATUS = ['预测本月完成', '已完成', '本月不可完成'] as const;
export type ForecastStatus = typeof FORECAST_STATUS[number];

/** 预测 sheet 类型 */
export const FORECAST_SHEETS = [
  { key: 'xinqian', label: '新签' },
  { key: 'kaipiao_stock', label: '存量开票' },
  { key: 'huikuan_stock', label: '存量回款' },
] as const;

export interface ForecastFilterParams {
  managerUserIds?: number[];
  deptIds?: number[];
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

/** 同步已完成 */
export const syncForecastCompleted = (month: string) =>
  request.post<any, { data: { matched: number; completedFileName?: string } }>('/crm/forecast/syncCompleted', null, { params: { month } });

/** 汇总预测数据 */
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

/** 汇总 */
export const getForecastSummary = (month: string, filters?: ForecastFilterParams) =>
  request.get<any, { data: any }>('/crm/forecast/analysis/summary', { params: withFilters({ month }, filters) });

/** 差异 */
export const getForecastDiff = (month: string, filters?: ForecastFilterParams) =>
  request.get<any, { data: any }>('/crm/forecast/analysis/diff', { params: withFilters({ month }, filters) });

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
