import request from '../utils/request';

/** 获取提交进度矩阵 */
export const getMatrix = (weekKey?: string) =>
  request.get<any, { data: any[] }>('/crm/weekly/matrix', { params: { weekKey } });

/** 获取各模块汇总统计 */
export const getModuleSummary = (weekKey?: string) =>
  request.get<any, { data: any[] }>('/crm/weekly/moduleSummary', { params: { weekKey } });

/** 获取趋势数据 */
export const getTrend = (weeks = 12) =>
  request.get<any, { data: any[] }>('/crm/weekly/trend', { params: { weeks } });

/** 执行汇总。force=false 时若有人未完成全部模块则返回 needConfirm + 人员名单且不实际汇总；force=true 强制汇总 */
export const consolidate = (weekKey?: string, force = false) =>
  request.post<any, { data: any }>('/crm/weekly/consolidate', null, { params: { weekKey, force } });

/** 获取快照详情 */
export const getSnapshot = (id: number) =>
  request.get<any, { data: any }>(`/crm/weekly/snapshot/${id}`);

/** 下载汇总Excel */
export const downloadSnapshot = (id: number) =>
  request.get(`/crm/weekly/snapshot/${id}/download`, { responseType: 'blob' });

/** 提交给上级 */
export const submitToSuperior = (id: number) =>
  request.put(`/crm/weekly/snapshot/${id}/submit`);

/** 获取下属列表 */
export const getSubordinates = () =>
  request.get<any, { data: any[] }>('/crm/weekly/subordinates');

/** 获取当前周标识 */
export const getCurrentWeek = () =>
  request.get<any, { data: string }>('/crm/weekly/currentWeek');

/** 获取当前用户指定模块的本周提交状态 */
export const getSubmitStatus = (moduleType: string) =>
  request.get<any, { data: { weekKey: string; submitted: boolean } }>('/crm/weekly/submitStatus', { params: { moduleType } });

/** 提交本周数据（按模块），提交后周报矩阵该格置绿 */
export const submitWeek = (moduleType: string) =>
  request.post('/crm/weekly/submit', null, { params: { moduleType } });
