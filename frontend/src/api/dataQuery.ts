import request from '../utils/request';

export interface DataQueryColumn {
  columnName: string;
  columnLabel: string;
  dataType: string;
  dateColumn: boolean;
}

export interface DataQueryTable {
  tableKey: string;
  tableName: string;
  tableLabel: string;
  columns: DataQueryColumn[];
  timeColumns: DataQueryColumn[];
  defaultTimeColumn?: string;
  supportsCustomerFilter: boolean;
  supportsManagerFilter: boolean;
}

export interface DataQueryParams {
  tableKey?: string;
  customerName?: string;
  managerUserId?: number;
  managerName?: string;
  timeColumn?: string;
  beginTime?: string;
  endTime?: string;
  dataScope?: string;
  pageNum?: number;
  pageSize?: number;
}

export interface DataQueryResult {
  tableKey: string;
  tableLabel: string;
  columns: DataQueryColumn[];
  rows: Record<string, any>[];
  total: number;
  pageNum: number;
  pageSize: number;
}

export const getDataQueryTables = () =>
  request.get<any, { data: DataQueryTable[] }>('/crm/dataQuery/tables');

export const queryData = (params: DataQueryParams) =>
  request.get<any, { data: DataQueryResult }>('/crm/dataQuery/list', { params });

export const exportDataQuery = (params: DataQueryParams) =>
  request.get<any, Blob>('/crm/dataQuery/export', {
    params,
    responseType: 'blob',
    timeout: 300000,
  });
