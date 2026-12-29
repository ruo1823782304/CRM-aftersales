import type { SortQuery } from '../hooks/useRecordSort';
import request from '../utils/request';

export interface BidInfoQuery extends SortQuery {
  customerName?: string;
  bidMonth?: string;
  leadName?: string;
  bidYear?: number | string;
  pageNum?: number;
  pageSize?: number;
}

export const listBidInfo = (params: BidInfoQuery) =>
  request.get<any, { rows: any[]; total: number }>('/crm/bidInfo/list', { params });
export const getBidReconciliation = () =>
  request.get<unknown, { data: Record<string, string | number | null>[] }>('/crm/bidInfo/reconciliation');
export const getSignedBidReconciliation = () =>
  request.get<unknown, { data: Record<string, string | number | null>[] }>('/crm/bidInfo/signedReconciliation');
export const addBidInfo = (data: any) => request.post('/crm/bidInfo', data);
export const updateBidInfo = (data: any) => request.put('/crm/bidInfo', data);
export const deleteBidInfo = (ids: number[]) => request.delete(`/crm/bidInfo/${ids.join(',')}`);
export const exportBidInfo = (params: BidInfoQuery, ids?: number[]) =>
  request.get('/crm/bidInfo/export', {
    params: ids?.length ? { ids: ids.join(',') } : params,
    responseType: 'blob',
  });
export const downloadBidTemplate = () =>
  request.get('/crm/bidInfo/template', { responseType: 'blob' });
export const importBidInfo = (data: FormData) =>
  request.post<any, any>('/crm/bidInfo/import', data, {
    headers: { 'Content-Type': 'multipart/form-data' }, timeout: 300000,
  });
export const downloadBidHistoryTemplate = () =>
  request.get('/crm/bidInfo/historyTemplate', { responseType: 'blob' });
export const importBidHistory = (data: FormData) =>
  request.post<any, any>('/crm/bidInfo/historyImport', data, {
    headers: { 'Content-Type': 'multipart/form-data' }, timeout: 300000,
  });
