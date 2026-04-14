import request from '../utils/request';

export interface CustomerServiceQuery {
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
