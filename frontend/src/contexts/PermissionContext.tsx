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
  scopeOptions: ScopeOption[];
  defaultScope: string;
  loaded: boolean;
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
  scopeOptions: [],
  defaultScope: 'self',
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
          scopeOptions: data.scopeOptions || [],
          defaultScope: data.defaultScope || 'all',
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
