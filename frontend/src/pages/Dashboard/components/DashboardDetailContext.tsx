import React, { createContext, useContext } from 'react';
import type { DetailGroup } from '../utils/detailGroups';

export interface DashboardDetailRequest {
  moduleType: string;
  metricKey?: string;
  title: string;
  groupBy?: DetailGroup;
  filters?: Record<string, string | number | undefined>;
}

const DashboardDetailContext = createContext<((request: DashboardDetailRequest) => void) | null>(null);

export const DashboardDetailProvider = DashboardDetailContext.Provider;

export const useDashboardDetail = () => useContext(DashboardDetailContext);
