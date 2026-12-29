import request from '../utils/request';

export interface ScopeOption {
  value: string;
  label: string;
}

export interface ScopeInfo {
  roleLevel: string;
  namedPersonnelScope: boolean;
  isLeader: boolean;
  canDelete: boolean;
  canNote: boolean;
  canConclude: boolean;
  canImportAnnualTask: boolean;
  canImportCompleted: boolean;
  canSystemSettings: boolean;
  canViewUserSettings: boolean;
  canViewUserRoleSettings: boolean;
  canProjectForecast: boolean;
  canDepartmentReport: boolean;
  deptId: number | null;
  currentUserId: number | null;
  scopeOptions: ScopeOption[];
  defaultScope: string;
  writableAll: boolean;
  writableUserIds: number[];
  moduleWritableUserIds: Record<string, number[]>;
  delegatedOwnerNames: string[];
}

export const getScopeInfo = () =>
  request.get<any, ScopeInfo>('/crm/scope/info');

export interface ManagerOption {
  userId: number;
  nickName: string;
  deptId?: number;
  deptName?: string;
}

export const getVisibleManagers = (module?: string) =>
  request.get<any, ManagerOption[]>('/crm/scope/managers', { params: module ? { module } : undefined });

export const getCreateOwners = (module?: string) =>
  request.get<any, { data: ManagerOption[] }>('/crm/scope/createOwners', { params: module ? { module } : undefined });
