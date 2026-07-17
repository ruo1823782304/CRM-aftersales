import request from '../utils/request';

export type WeeklyAnalysisParams = {
  moduleType?: string;
  range?: string;
  year?: number;
  manager?: string;
  customerName?: string;
  metricKey?: string;
  status?: string;
  focus?: string;
  needChange?: string;
  anomalyCategory?: string;
  anomalyDetail?: string;
  anomalySituation?: string;
  adjustType?: string;
  projectName?: string;
  serviceType?: string;
};

/** 获取老板周会视角聚合数据 */
export const getOverview = (params: WeeklyAnalysisParams) =>
  request.get<any, { data: any }>('/crm/weeklyAnalysis/overview', { params });

/** 获取关键数字下钻明细 */
export const getDetail = (params: WeeklyAnalysisParams) =>
  request.get<any, { data: { rows: any[]; total: number; generatedAt: string } }>('/crm/weeklyAnalysis/detail', { params });

/** 导出当前下钻明细 */
export const exportDetail = (params: WeeklyAnalysisParams) =>
  request.get('/crm/weeklyAnalysis/export', { params, responseType: 'blob' });

/** 获取模块原始数据 */
export const getPivotData = (moduleType: string) =>
  request.get<any, { data: any[] }>(`/crm/weeklyAnalysis/pivotData/${moduleType}`);

/** 获取模块字段列表 */
export const getPivotFields = (moduleType: string) =>
  request.get<any, { data: any[] }>(`/crm/weeklyAnalysis/pivotFields/${moduleType}`);

/** 加载透视配置 */
export const getPivotConfig = (moduleType: string) =>
  request.get<any, { data: any }>(`/crm/weeklyAnalysis/pivotConfig/${moduleType}`);

/** 保存透视配置 */
export const savePivotConfig = (moduleType: string, configJson: string) =>
  request.put(`/crm/weeklyAnalysis/pivotConfig/${moduleType}`, { configJson });
