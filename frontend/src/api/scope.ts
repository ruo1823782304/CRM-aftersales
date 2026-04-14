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
  deptId: number | null;
  scopeOptions: ScopeOption[];
  defaultScope: string;
}

export const getScopeInfo = () =>
  request.get<any, ScopeInfo>('/crm/scope/info');
