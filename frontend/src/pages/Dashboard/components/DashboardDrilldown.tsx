import React from 'react';
import { useDashboardDetail } from './DashboardDetailContext';
import DashboardLabel from './DashboardLabel';
import type { DetailGroup } from '../utils/detailGroups';

interface DashboardDrilldownProps {
  value: number | string;
  moduleType: string;
  title: string;
  metricKey?: string;
  filters?: Record<string, string | number | undefined>;
  strong?: boolean;
  groupBy?: DetailGroup;
}

const DashboardDrilldown: React.FC<DashboardDrilldownProps> = ({ value, moduleType, title, metricKey, filters, strong, groupBy }) => {
  const openDetail = useDashboardDetail();
  if (!openDetail) return <span>{value}</span>;
  return (
    <button
      type="button"
      className="dashboard-drilldown"
      style={{ fontWeight: strong ? 700 : 400 }}
      onClick={() => openDetail({ moduleType, title, metricKey, filters, groupBy })}
    >
      {value == null || typeof value === 'number' && !Number.isFinite(value) ? '—' : typeof value === 'number' ? value.toLocaleString('zh-CN') : <DashboardLabel>{value}</DashboardLabel>}
    </button>
  );
};

export default DashboardDrilldown;
