import request from '../utils/request';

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
