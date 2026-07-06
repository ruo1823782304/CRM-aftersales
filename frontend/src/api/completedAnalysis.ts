import request from '../utils/request';

export type CompletedAnalysisParams = {
  moduleType?: string;
  range?: string;
  year?: number;
  manager?: string;
  customerName?: string;
  metricKey?: string;
};

/** 获取已完成数据视图聚合数据 */
export const getOverview = (params: CompletedAnalysisParams) =>
  request.get<any, { data: any }>('/crm/completedAnalysis/overview', { params });

/** 获取关键数字下钻明细 */
export const getDetail = (params: CompletedAnalysisParams) =>
  request.get<any, { data: { rows: any[]; total: number; generatedAt: string } }>('/crm/completedAnalysis/detail', { params });

/** 导出当前下钻明细 */
export const exportDetail = (params: CompletedAnalysisParams) =>
  request.get('/crm/completedAnalysis/export', { params, responseType: 'blob' });

/** 获取某sheet全部数据用于透视 */
export const getPivotData = (sheetType: string) =>
  request.get<any, { data: any[] }>(`/crm/completedAnalysis/pivotData/${sheetType}`);

/** 获取某sheet的字段列表 */
export const getPivotFields = (sheetType: string) =>
  request.get<any, { data: any[] }>(`/crm/completedAnalysis/pivotFields/${sheetType}`);

/** 加载透视配置 */
export const getPivotConfig = (sheetType: string) =>
  request.get<any, { data: any }>(`/crm/completedAnalysis/pivotConfig/${sheetType}`);

/** 保存透视配置 */
export const savePivotConfig = (sheetType: string, configJson: string) =>
  request.put(`/crm/completedAnalysis/pivotConfig/${sheetType}`, { configJson });
