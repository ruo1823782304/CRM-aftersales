import request from '../utils/request';

export interface PatchTaskQuery {
  productModule?: string;
  patchVersion?: string;
  status?: string;
  year?: number;
  pageNum?: number;
  pageSize?: number;
}

export interface PatchTaskDetailQuery {
  status?: string;
  productModule?: string;
  customerName?: string;
  pageNum?: number;
  pageSize?: number;
}

export const listPatchTasks = (params: PatchTaskQuery) =>
  request.get<any, { rows: any[]; total: number }>('/crm/patchTask/list', { params });

export const getPatchTask = (id: number) =>
  request.get<any, { data: any }>(`/crm/patchTask/${id}`);

export const createPatchTask = (data: {
  productModule: string;
  patchVersion: string;
  version: string;
  opsPatchVersion?: string;
  suggestUpdateTime: string;
  targetUserIds: number[];
}) => request.post<any, { msg: string }>('/crm/patchTask', data);

export const getPatchTaskDetails = (taskId: number, params?: { pageNum?: number; pageSize?: number }) =>
  request.get<any, { rows: any[]; total: number }>(`/crm/patchTask/details/${taskId}`, { params });

export const getMyPatchTasks = (params?: PatchTaskDetailQuery) =>
  request.get<any, { rows: any[]; total: number }>('/crm/patchTask/myTasks', { params });

export const confirmPatchTaskDetails = (detailIds: number[]) =>
  request.put<any, { msg: string }>('/crm/patchTask/confirm', { detailIds });

export const deletePatchTasks = (ids: number[]) =>
  request.delete(`/crm/patchTask/${ids.join(',')}`);

export const getDeptUserTree = () =>
  request.get<any, { data: any[] }>('/crm/patchTask/deptUserTree');
