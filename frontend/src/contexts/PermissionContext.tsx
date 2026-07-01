import React, { createContext, useContext, useState, useEffect } from 'react';
import { getScopeInfo, type ScopeOption } from '../api/scope';

export interface PermissionState {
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
  isLeader: false,
  canDelete: false,
  canNote: false,
  canConclude: false,
  canImportAnnualTask: false,
  canSystemSettings: false,
  canViewUserSettings: false,
  canViewUserRoleSettings: false,
  deptId: null,
  currentUserId: null,
  scopeOptions: [],
  defaultScope: 'self',
  writableAll: false,
  writableUserIds: [],
  loaded: false,
};

const PermissionContext = createContext<PermissionState>(defaultState);

export function PermissionProvider({ children }: { children: React.ReactNode }) {
  const [state, setState] = useState<PermissionState>(defaultState);

  useEffect(() => {
    getScopeInfo()
      .then((res: any) => {
        const data = res.data || res;
        setState({
          roleLevel: data.roleLevel || 'staff',
          isLeader: !!data.isLeader,
          canDelete: !!data.canDelete,
          canNote: !!data.canNote,
          canConclude: !!data.canConclude,
          canImportAnnualTask: !!data.canImportAnnualTask,
          canSystemSettings: !!data.canSystemSettings,
          canViewUserSettings: !!data.canViewUserSettings,
          canViewUserRoleSettings: !!data.canViewUserRoleSettings,
          deptId: data.deptId ?? null,
          currentUserId: data.currentUserId ?? null,
          scopeOptions: data.scopeOptions || [],
          defaultScope: data.defaultScope || 'all',
          writableAll: !!data.writableAll,
          writableUserIds: data.writableUserIds || [],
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
