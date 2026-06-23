import React from 'react';
import { Typography } from 'antd';
import ModuleStatsCard from './components/ModuleStatsCard';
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

      {/* Card 1: 模块统计（已完成已内联进各面板顶部） */}
      <ModuleStatsCard />
    </div>
  );
};

export default Dashboard;
