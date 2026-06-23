import request from '../utils/request';

export interface AnomalyQuery {
  customerName?: string;
  productMode?: string;
  anomalyCategory?: string;
  responsible?: string;
  pageNum?: number;
  pageSize?: number;
}

export const listAnomalies = (params: AnomalyQuery) =>
  request.get<any, { rows: any[]; total: number }>('/crm/contractAnomaly/list', { params });

export const getAnomaly = (id: number) =>
  request.get<any, { data: any }>(`/crm/contractAnomaly/${id}`);

export const submitProgress = (data: {
  id: number;
  anomalyCategory: string;
  anomalyDetail: string;
  progress: string;
  // C-3：已超期异常填写的预售信息，后端写回关联合同
  presaleSigned?: string;
  presaleExpireDate?: string | null;
}) => request.put('/crm/contractAnomaly/progress', data);

export const submitNote = (data: { id: number; leaderNote: string }) =>
  request.put('/crm/contractAnomaly/note', data);

export const dispatchAnomaly = (id: number, leaderNote: string) =>
  request.put(`/crm/contractAnomaly/dispatch/${id}`, { leaderNote });

// C-2 选项 b：领导确认特殊异常（合同「特殊异常确认」置已确认，当前异常收口为已办结）
export const confirmSpecialAnomaly = (id: number) =>
  request.put(`/crm/contractAnomaly/confirmSpecial/${id}`);

export const exportContractAnomalies = (params: AnomalyQuery) =>
  request.get('/crm/contractAnomaly/export', { params, responseType: 'blob' });

export const generateAnomalies = () =>
  request.get('/crm/contractAnomaly/generate');
