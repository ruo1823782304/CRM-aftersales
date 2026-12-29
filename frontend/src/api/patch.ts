import type { SortQuery } from '../hooks/useRecordSort';
import request from '../utils/request';

export interface PatchQuery extends SortQuery {
  customerName?: string;
  productModule?: string;
  patchVersion?: string;
  receiverConfirmed?: string;
  updated?: string;
  updatedStatus?: string;
  patchPushStatus?: string;
  beginPatchPushTime?: string;
  endPatchPushTime?: string;
  beginSuggestUpdateTime?: string;
  endSuggestUpdateTime?: string;
  pageNum?: number;
  pageSize?: number;
}

export const listPatches = (params: PatchQuery) =>
  request.get<any, { rows: any[]; total: number }>('/crm/patch/list', { params });

export const getPatch = (id: number) =>
  request.get<any, { data: any }>(`/crm/patch/${id}`);

export const getPatchSuggestUpdateLock = (id: number) =>
  request.get<any, { data: { locked: boolean } }>(`/crm/patch/${id}/suggestUpdateLock`);

export const updatePatch = (data: any) =>
  request.put('/crm/patch', data);

export const exportPatches = (params: PatchQuery, ids?: number[]) =>
  request.get('/crm/patch/export', {
    params: { ...params, ids: ids?.join(',') },
    responseType: 'blob',
  });

export const downloadPatchTemplate = () =>
  request.get('/crm/patch/importTemplate', { responseType: 'blob' });

export const importPatches = (formData: FormData) =>
  request.post<any, any>('/crm/patch/importData', formData, { timeout: 300000 });

export const deletePatches = (ids: number[]) =>
  request.delete(`/crm/patch/${ids.join(',')}`);
