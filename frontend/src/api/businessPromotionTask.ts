import request from '../utils/request';

export const listBusinessPromotionTasks = (params: any) =>
  request.get<any, { rows: any[]; total: number }>('/crm/businessPromotionTask/list', { params });
export const createBusinessPromotionTask = (data: any) => request.post('/crm/businessPromotionTask', data);
export const getBusinessPromotionTaskOptions = () =>
  request.get<any, { data: { productModules: string[]; versions: string[]; customerTypes: string[] } }>('/crm/businessPromotionTask/options');
export const listBusinessPromotionTaskDetails = (taskId: number, params: any) =>
  request.get<any, { rows: any[]; total: number }>(`/crm/businessPromotionTask/details/${taskId}`, { params });
export const listBusinessPromotionMyTasks = (params: any) =>
  request.get<any, { rows: any[]; total: number }>('/crm/businessPromotionTask/myTasks', { params });
export const dispatchBusinessPromotionTasks = (detailIds: number[]) =>
  request.put('/crm/businessPromotionTask/dispatch', { detailIds });
export const deleteBusinessPromotionTaskDetails = (ids: number[]) =>
  request.delete(`/crm/businessPromotionTask/details/${ids.join(',')}`);
export const discardBusinessPromotionTasks = (detailIds: number[], reason: string) =>
  request.put('/crm/businessPromotionTask/discard', { detailIds, reason });
