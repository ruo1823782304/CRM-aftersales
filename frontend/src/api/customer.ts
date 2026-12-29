import type { SortQuery } from '../hooks/useRecordSort';
import request from '../utils/request';

export interface CustomerQuery extends SortQuery {
  customerName?: string;
  customerType?: string;
  customerManager?: string;
  customerLevel?: string;
  customerArea?: string;
  productModule?: string;
  isPaidModule?: string;
  pageNum?: number;
  pageSize?: number;
}

/** 客户列表 */
export const listCustomers = (params: CustomerQuery) =>
  request.get<any, { rows: any[]; total: number }>('/crm/customer/list', { params });

/** 客户详情 */
export const getCustomer = (id: number) =>
  request.get<any, { data: any }>(`/crm/customer/${id}`);

/** 新增客户 */
export const addCustomer = (data: any) =>
  request.post('/crm/customer', data);

/** 修改客户 */
export const updateCustomer = (data: any) =>
  request.put('/crm/customer', data);

/** 删除客户 */
export const deleteCustomer = (ids: number[]) =>
  request.delete(`/crm/customer/${ids.join(',')}`);

/** 导出客户 */
export const exportCustomer = (params: CustomerQuery, ids?: number[]) =>
  request.post('/crm/customer/export', null, {
    params: { ...params, ...(ids?.length ? { ids: ids.join(',') } : {}) },
    responseType: 'blob',
  });

/** 导入客户 */
export const importCustomer = (file: File) => {
  const formData = new FormData();
  formData.append('file', file);
  return request.post('/crm/customer/importData', formData, { timeout: 300000 });
};

/** 下载导入模板 */
export const importCustomerTemplate = () =>
  request.get('/crm/customer/importTemplate', { responseType: 'blob' });

/** 获取所有客户名称（下拉用） */
export const getCustomerNames = () =>
  request.get<any, any>('/crm/customer/names');

/** 获取所有客户列表（不分页，数据分配用） */
export const listAllCustomers = () =>
  request.get<any, { rows: any[]; total: number }>('/crm/customer/list', {
    params: { pageNum: 1, pageSize: 99999 },
  });
