import React from 'react';
import { Typography } from 'antd';
import CompletedStatsCard from './components/CompletedStatsCard';
import ModuleStatsCard from './components/ModuleStatsCard';
import ChangeStatsCard from './components/ChangeStatsCard';
import './styles/dashboard.css';

const { Title } = Typography;

const Dashboard: React.FC = () => {
  return (
    <div className="dashboard-page">
      <div style={{ marginBottom: 20 }}>
        <Title level={4} style={{ margin: 0, color: '#1d1d1f', fontWeight: 700 }}>
          工作台
        </Title>
      </div>

      {/* Card 1: 模块异常统计 */}
      <ModuleStatsCard />

      {/* Card 2: 已完成统计 */}
      <CompletedStatsCard />

      {/* Card 3: 变更统计 */}
      <ChangeStatsCard />
    </div>
  );
};

export default Dashboard;
