import type { SortQuery } from '../hooks/useRecordSort';
import request from '../utils/request';

export interface ContractQuery extends SortQuery {
  customerName?: string;
  productMode?: string;
  focus?: string;
  responsible?: string;
  'params[dataScope]'?: string;
  pageNum?: number;
  pageSize?: number;
}

export const listContracts = (params: ContractQuery) =>
  request.get<any, { rows: any[]; total: number }>('/crm/contract/list', { params });

export const getContract = (id: number) =>
  request.get<any, { data: any }>(`/crm/contract/${id}`);

export const addContract = (data: any) =>
  request.post('/crm/contract', data);

export const updateContract = (data: any) =>
  request.put('/crm/contract', data);

export const exportContracts = (params: ContractQuery, ids?: number[]) =>
  request.get('/crm/contract/export', {
    params: ids && ids.length ? { ids: ids.join(',') } : params,
    responseType: 'blob',
  });

export const downloadContractTemplate = () =>
  request.get('/crm/contract/importTemplate', { responseType: 'blob' });

export const importContracts = (formData: FormData) =>
  request.post<any, any>('/crm/contract/importData', formData, {
    headers: { 'Content-Type': 'multipart/form-data' },
    timeout: 300000,
  });

export const deleteContracts = (ids: number[]) =>
  request.delete(`/crm/contract/${ids.join(',')}`);

export const getProductModes = () =>
  request.get<any, { data: string[] }>('/crm/contract/productModes');
