import request from '../utils/request';

export interface ScopeOption {
  value: string;
  label: string;
}

export interface ScopeInfo {
  roleLevel: string;
  isLeader: boolean;
  canDelete: boolean;
  canNote: boolean;
  canConclude: boolean;
  canImportAnnualTask: boolean;
  canSystemSettings: boolean;
  canViewUserSettings: boolean;
  canViewUserRoleSettings: boolean;
  deptId: number | null;
  currentUserId: number | null;
  scopeOptions: ScopeOption[];
  defaultScope: string;
  writableAll: boolean;
  writableUserIds: number[];
}

export const getScopeInfo = () =>
  request.get<any, ScopeInfo>('/crm/scope/info');

export interface ManagerOption {
  userId: number;
  nickName: string;
}

export const getVisibleManagers = () =>
  request.get<any, ManagerOption[]>('/crm/scope/managers');
