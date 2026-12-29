import type { SortQuery } from '../hooks/useRecordSort';
import request from '../utils/request';

export interface OperationLogQuery extends SortQuery {
  user?: string;
  beginTime?: string;
  endTime?: string;
  content?: string;
  pageNum?: number;
  pageSize?: number;
}

export interface OperationLogItem {
  operId: number;
  user: string;
  operTime: string;
  operationContent: string;
}

export const listOperationLogs = (params: OperationLogQuery) =>
  request.get<any, { rows: OperationLogItem[]; total: number }>('/crm/operation-log/list', { params });
