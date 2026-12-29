import type { SortQuery } from '../hooks/useRecordSort';
import request from '../utils/request';

export interface UserQuery extends SortQuery {
  deptId?: number;
  userName?: string;
  nickName?: string;
  status?: string;
  pageNum?: number;
  pageSize?: number;
}

/** 用户列表 */
export const listUsers = (params: UserQuery) =>
  request.get<any, { rows: any[]; total: number }>('/system/user/list', { params });

/** 用户详情（含 roles/posts） */
export const getUser = (userId?: number) =>
  request.get<any, any>(userId ? `/system/user/${userId}` : '/system/user/');

/** 当前登录用户资料 */
export const getCurrentUserProfile = () =>
  request.get<any, any>('/system/user/profile');

/** 当前登录用户修改资料 */
export const updateCurrentUserProfile = (data: any) =>
  request.put('/system/user/profile', data);

/** 当前登录用户修改密码 */
export const updateCurrentUserPassword = (oldPassword: string, newPassword: string) =>
  request.put('/system/user/profile/updatePwd', { oldPassword, newPassword });

/** 新增用户 */
export const addUser = (data: any) =>
  request.post('/system/user', data);

/** 修改用户 */
export const updateUser = (data: any) =>
  request.put('/system/user', data);

/** 删除用户 */
export const deleteUser = (userIds: number[]) =>
  request.delete(`/system/user/${userIds.join(',')}`);

/** 重置密码 */
export const resetUserPwd = (userId: number, password: string) =>
  request.put('/system/user/resetPwd', { userId, password });

/** 修改用户状态 */
export const changeUserStatus = (userId: number, status: string) =>
  request.put('/system/user/changeStatus', { userId, status });

/** 导出用户 */
export const exportUser = (params: UserQuery) =>
  request.post('/system/user/export', params, { responseType: 'blob' });

/** 导入用户 */
export const importUser = (file: File, updateSupport: boolean = false) => {
  const formData = new FormData();
  formData.append('file', file);
  formData.append('updateSupport', String(updateSupport));
  return request.post('/system/user/importData', formData);
};

/** 下载导入模板 */
export const importTemplate = () =>
  request.post('/system/user/importTemplate', {}, { responseType: 'blob' });

/** 部门树 */
export const getDeptTree = () =>
  request.get<any, any>('/system/user/deptTree');
