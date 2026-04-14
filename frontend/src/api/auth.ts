import request from '../utils/request';

export interface LoginParams {
  username: string;
  password: string;
  code?: string;
  uuid?: string;
}

export const login = (data: LoginParams) =>
  request.post<any, { token: string }>('/login', data);

export const logout = () => request.post('/logout');

export const getInfo = () => request.get<any, { user: any; roles: string[]; permissions: string[] }>('/system/user/getInfo');
