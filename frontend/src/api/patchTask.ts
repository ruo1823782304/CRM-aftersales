import type { SortQuery } from '../hooks/useRecordSort';
import request from '../utils/request';

export interface PatchTaskQuery extends SortQuery {
  productModule?: string;
  patchVersion?: string;
  status?: string;
  year?: number;
  pageNum?: number;
  pageSize?: number;
}

export interface PatchTaskDetailQuery extends SortQuery {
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
  versions: string[];
  suggestUpdateTime?: string | null;
  customerTypes: string[];
}) => request.post<any, { msg: string }>('/crm/patchTask', data);

export const getPatchTaskOptions = () =>
  request.get<any, { data: { productModules: string[]; versions: string[]; customerTypes: string[] } }>('/crm/patchTask/options');

export const getPatchTaskDetails = (taskId: number, params?: { pageNum?: number; pageSize?: number }) =>
  request.get<any, { rows: any[]; total: number }>(`/crm/patchTask/details/${taskId}`, { params });

export const getMyPatchTasks = (params?: PatchTaskDetailQuery) =>
  request.get<any, { rows: any[]; total: number }>('/crm/patchTask/myTasks', { params });

export const dispatchPatchTaskDetails = (detailIds: number[]) =>
  request.put<any, { msg: string }>('/crm/patchTask/dispatch', { detailIds });

export const deletePatchTaskDetails = (ids: number[]) =>
  request.delete<any, { msg: string }>(`/crm/patchTask/details/${ids.join(',')}`);

export const discardPatchTaskDetails = (detailIds: number[], reason: string) =>
  request.put<any, { msg: string }>('/crm/patchTask/discard', { detailIds, reason });

export const deletePatchTasks = (ids: number[]) =>
  request.delete(`/crm/patchTask/${ids.join(',')}`);
