import React, { useState } from 'react';
import ModuleStatsCard from './components/ModuleStatsCard';
import { DashboardDetailDrawer } from './components/DashboardDetailDrawer';
import type { DashboardDetailRequest } from './components/DashboardDetailContext';
import './styles/dashboard.css';

const Dashboard: React.FC = () => {
  const [detailRequest, setDetailRequest] = useState<DashboardDetailRequest | null>(null);

  return (
    <div className="dashboard-page">
      {/* Card 1: 模块统计（已完成已内联进各面板顶部） */}
      <ModuleStatsCard onOpenDetail={setDetailRequest} />
      <DashboardDetailDrawer request={detailRequest} onClose={() => setDetailRequest(null)} />
    </div>
  );
};

export default Dashboard;
