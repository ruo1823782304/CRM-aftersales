import React, { createContext, useContext, useState, useEffect } from 'react';
import { getScopeInfo, type ScopeOption } from '../api/scope';
import { defaultListScope, defaultManagerFilter, setListFilterRole } from '../utils/listFilters';

export interface PermissionState {
  roleLevel: string;
  canTableSettings: boolean;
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
  canAiAgent: boolean;
  canAiAgentManage: boolean;
  canAiAgentSchedule: boolean;
  deptId: number | null;
  currentUserId: number | null;
  scopeOptions: ScopeOption[];
  defaultScope: string;
  writableAll: boolean;
  writableUserIds: number[];
  moduleWritableUserIds: Record<string, number[]>;
  delegatedOwnerNames: string[];
  loaded: boolean;
}

/** 当前用户能否写入（编辑/导入/新增）责任人为 respUserId 的数据。
 *  respUserId 缺失时返回 true（不隐藏按钮，由后端兜底拦截）。 */
export function canWriteRow(perm: PermissionState, respUserId?: number | null): boolean {
  if (perm.writableAll) return true;
  if (respUserId == null) return true;
  return perm.writableUserIds.includes(respUserId);
}

const defaultState: PermissionState = {
  roleLevel: 'staff',
  canTableSettings: false,
  namedPersonnelScope: false,
  isLeader: false,
  canDelete: false,
  canNote: false,
  canConclude: false,
  canImportAnnualTask: false,
  canImportCompleted: false,
  canSystemSettings: false,
  canViewUserSettings: false,
  canViewUserRoleSettings: false,
  canProjectForecast: false,
  canDepartmentReport: false,
  canAiAgent: false,
  canAiAgentManage: false,
  canAiAgentSchedule: false,
  deptId: null,
  currentUserId: null,
  scopeOptions: [],
  defaultScope: 'self',
  writableAll: false,
  writableUserIds: [],
  moduleWritableUserIds: {},
  delegatedOwnerNames: [],
  loaded: false,
};

const PermissionContext = createContext<PermissionState>(defaultState);

export function PermissionProvider({ children }: { children: React.ReactNode }) {
  const [state, setState] = useState<PermissionState>(defaultState);

  useEffect(() => {
    getScopeInfo()
      .then((res: any) => {
        const data = res.data || res;
        setListFilterRole(data.roleLevel || 'staff', defaultManagerFilter(data));
        setState({
          roleLevel: data.roleLevel || 'staff',
          canTableSettings: !!data.canTableSettings,
          namedPersonnelScope: !!data.namedPersonnelScope,
          isLeader: !!data.isLeader,
          canDelete: !!data.canDelete,
          canNote: !!data.canNote,
          canConclude: !!data.canConclude,
          canImportAnnualTask: !!data.canImportAnnualTask,
          canImportCompleted: !!data.canImportCompleted,
          canSystemSettings: !!data.canSystemSettings,
          canViewUserSettings: !!data.canViewUserSettings,
          canViewUserRoleSettings: !!data.canViewUserRoleSettings,
          canProjectForecast: !!data.canProjectForecast,
          canDepartmentReport: !!data.canDepartmentReport,
          canAiAgent: !!data.canAiAgent,
          canAiAgentManage: !!data.canAiAgentManage,
          canAiAgentSchedule: !!data.canAiAgentSchedule,
          deptId: data.deptId ?? null,
          currentUserId: data.currentUserId ?? null,
          scopeOptions: data.scopeOptions || [],
          defaultScope: defaultListScope(data.roleLevel || 'staff'),
          writableAll: !!data.writableAll,
          writableUserIds: data.writableUserIds || [],
          moduleWritableUserIds: data.moduleWritableUserIds || {},
          delegatedOwnerNames: data.delegatedOwnerNames || [],
          loaded: true,
        });
      })
      .catch(() => {
        setState({ ...defaultState, loaded: true });
      });
  }, []);

  return (
    <PermissionContext.Provider value={state}>
      {children}
    </PermissionContext.Provider>
  );
}

export function usePermission() {
  return useContext(PermissionContext);
}

/** 返回判断函数：传入某行责任人 user_id，返回当前用户能否写入（编辑/导入/新增）该行。 */
export function useCanWriteRow() {
  const perm = useContext(PermissionContext);
  return (respUserId?: number | null) => canWriteRow(perm, respUserId);
}

/** 在通用写入范围上叠加指定业务模块的实名豁免。 */
export function useCanWriteModuleRow(module: string) {
  const perm = useContext(PermissionContext);
  return (respUserId?: number | null) => {
    if (canWriteRow(perm, respUserId)) return true;
    if (respUserId == null) return true;
    return (perm.moduleWritableUserIds[module] || []).includes(respUserId);
  };
}
