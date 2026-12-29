import type { SortQuery } from '../hooks/useRecordSort';
import request from '../utils/request';

export interface CustomerServiceQuery extends SortQuery {
  customerName?: string;
  responsible?: string;
  customerGrade?: string;
  serviceYear?: number;
  pageNum?: number;
  pageSize?: number;
}

export const listCustomerServices = (params: CustomerServiceQuery) =>
  request.get<any, { rows: any[]; total: number }>('/crm/customerService/list', { params });

export const getCustomerService = (id: number) =>
  request.get(`/crm/customerService/${id}`);

export const addCustomerService = (data: any) =>
  request.post('/crm/customerService', data);

export const updateCustomerService = (data: any) =>
  request.put('/crm/customerService', data);

export const deleteCustomerServices = (ids: number[]) =>
  request.delete(`/crm/customerService/${ids.join(',')}`);

export const exportCustomerServices = (params: CustomerServiceQuery, ids?: number[]) =>
  request.get('/crm/customerService/export', {
    params: ids && ids.length ? { ids: ids.join(',') } : params,
    responseType: 'blob',
  });

export const downloadServiceTemplate = () =>
  request.get('/crm/customerService/importTemplate', { responseType: 'blob' });

export const importCustomerServices = (formData: FormData) =>
  request.post<any, any>('/crm/customerService/importData', formData, {
    headers: { 'Content-Type': 'multipart/form-data' },
    timeout: 300000,
  });

export interface CustomerServiceTaskPreview {
  requirementCount?: number;
  desiredTaskCount: number;
  newTaskCount: number;
  linkableCount: number;
  unmatchedCount: number;
  legacyCount: number;
  linkMissingCount?: number;
  replaceExistingCount?: number;
  unmatchedNoPlanCount?: number;
  unmatchedExcessCount?: number;
  unmatchedOccupiedCount?: number;
  createdCount?: number;
  linkedCount?: number;
  replacedTaskCount?: number;
  alreadyLinkedCount?: number;
  pendingTaskCount?: number;
  futureTaskCount?: number;
  unableToLinkCount?: number;
  confirmedRequirementCount?: number;
  focusRecalculatedCount?: number;
}

export const previewCustomerServiceTasks = (year: number) =>
  request.get<any, { data: CustomerServiceTaskPreview }>('/crm/customerService/taskPreview', { params: { year } });

export const generateCustomerServiceTasks = (year: number) =>
  request.post<any, { data: CustomerServiceTaskPreview }>('/crm/customerService/generateTasks', null, { params: { year } });
