import request from '../utils/request';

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
