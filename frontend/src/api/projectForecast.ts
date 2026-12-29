import type { SortQuery } from '../hooks/useRecordSort';
import request from '../utils/request';

export const PROJECT_FORECAST_STATUS = ['待完成', '已完成', '不可完成', '逾期'] as const;

export interface ProjectForecast {
  id: number;
  completeStatus: string;
  clueName: string;
  customerName: string;
  forecastAction?: string;
  plannedActionDate?: string;
  actionMethod?: string;
  customerContact?: string;
  actualCompleteDate?: string;
  customerManager: string;
  customerManagerUserId: number;
  customerManagerDeptId?: number;
}

export interface ProjectForecastQuery extends SortQuery {
  'params[dataScope]'?: string;
  completeStatus?: string;
  clueName?: string;
  customerName?: string;
  customerManagerUserId?: number;
  pageNum?: number;
  pageSize?: number;
}

export interface ProjectForecastOptions {
  managerOptions: Array<{ userId: number; nickName: string }>;
  canDelete: boolean;
}

export const listProjectForecasts = (params: ProjectForecastQuery) =>
  request.get<any, { rows: ProjectForecast[]; total: number }>('/crm/projectForecast/list', { params });

export const getProjectForecastOptions = () =>
  request.get<any, { data: ProjectForecastOptions }>('/crm/projectForecast/options');

export const downloadProjectForecastTemplate = () =>
  request.get('/crm/projectForecast/importTemplate', { responseType: 'blob' });

export const importProjectForecasts = (formData: FormData) =>
  request.post<any, { data: { inserted: number; updated: number; total: number } }>(
    '/crm/projectForecast/importData', formData,
    { headers: { 'Content-Type': 'multipart/form-data' }, timeout: 300000 },
  );

export const updateProjectForecastProgress = (data: {
  id: number;
  completeStatus: string;
  actualCompleteDate?: string;
}) => request.put('/crm/projectForecast', data);

export const deleteProjectForecasts = (ids: number[]) =>
  request.delete(`/crm/projectForecast/${ids.join(',')}`);

export const getProjectForecastSummary = () =>
  request.get<any, { data: Array<{ completeStatus: string; customerCount: number }> }>(
    '/crm/projectForecast/analysis/summary',
  );

export const getProjectForecastDetail = (completeStatus: string) =>
  request.get<any, { data: ProjectForecast[] }>('/crm/projectForecast/analysis/detail', {
    params: { completeStatus },
  });
