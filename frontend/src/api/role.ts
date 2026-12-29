import type { SortQuery } from '../hooks/useRecordSort';
import request from '../utils/request';

export interface RoleQuery extends SortQuery {
  roleName?: string;
  roleKey?: string;
  status?: string;
  pageNum?: number;
  pageSize?: number;
}

/** 角色列表 */
export const listRoles = (params: RoleQuery) =>
  request.get<any, { rows: any[]; total: number }>('/system/role/list', { params });

/** 角色详情 */
export const getRole = (roleId: number) =>
  request.get<any, any>(`/system/role/${roleId}`);

/** 新增角色 */
export const addRole = (data: any) =>
  request.post('/system/role', data);

/** 修改角色 */
export const updateRole = (data: any) =>
  request.put('/system/role', data);

/** 删除角色 */
export const deleteRole = (roleIds: number[]) =>
  request.delete(`/system/role/${roleIds.join(',')}`);
