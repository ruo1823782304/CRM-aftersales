import request from '../utils/request';

export interface TodoQuery {
  customerName?: string;
  category?: string;
  responsible?: string;
  todoStatus?: string;
  startTime?: string;
  endTime?: string;
  pageNum?: number;
  pageSize?: number;
}

export interface TodoItem {
  id: number;
  category: string;
  subType: string;
  sourceType: string;
  todoStatus: string;
  customerName: string;
  responsible: string;
  createTime: string;
}

export const listTodos = (params: TodoQuery) =>
  request.get<any, { rows: TodoItem[]; total: number }>('/crm/todo/list', { params });
