import React, { useEffect, useState } from 'react';
import { Row, Col, Spin, Empty } from 'antd';
import {
  LineChart, Line, XAxis, YAxis, CartesianGrid, Tooltip, ResponsiveContainer,
} from 'recharts';
import { useNavigate } from 'react-router-dom';
import GlassCard from './GlassCard';
import { getInvoiceChangeStats, getPaymentChangeStats } from '../../../api/dashboard';
import { usePermission } from '../../../contexts/PermissionContext';

type ModuleKey = 'invoice' | 'payment';

interface ChangeStats {
  statusCount: { '待处理'?: number; '处理中'?: number; '已办结'?: number };
  total: number;
  monthly: Array<{ month: string; count: number }>;
}

const moduleLabel: Record<ModuleKey, string> = {
  invoice: '开票',
  payment: '回款',
};

const ChangeStatsCard: React.FC = () => {
  const navigate = useNavigate();
  const { isLeader } = usePermission();
  const [activeModule, setActiveModule] = useState<ModuleKey>('invoice');
  const [data, setData] = useState<ChangeStats | null>(null);
  const [loading, setLoading] = useState(true);

  useEffect(() => {
    setLoading(true);
    const fetcher = activeModule === 'invoice' ? getInvoiceChangeStats : getPaymentChangeStats;
    fetcher()
      .then((res: any) => setData(res.data))
      .catch(() => setData(null))
      .finally(() => setLoading(false));
  }, [activeModule]);

  const pending = data?.statusCount?.['待处理'] ?? 0;
  const processing = data?.statusCount?.['处理中'] ?? 0;
  const concluded = data?.statusCount?.['已办结'] ?? 0;
  const total = data?.total ?? 0;

  const handlePendingClick = () => {
    const category = encodeURIComponent(moduleLabel[activeModule]);
    navigate(`/todo?category=${category}&todoStatus=${encodeURIComponent('待处理')}`);
  };

  const selector = (
    <div className="module-selector" style={{ marginBottom: 0, width: 180 }}>
      {(['invoice', 'payment'] as ModuleKey[]).map((key) => (
        <button
          key={key}
          className={`module-btn${activeModule === key ? ' active' : ''}`}
          onClick={() => setActiveModule(key)}
        >
          {moduleLabel[key]}
        </button>
      ))}
    </div>
  );

  return (
    <GlassCard title="变更统计" extra={selector}>
      {loading ? (
        <div style={{ textAlign: 'center', padding: 60 }}>
          <Spin size="large" />
        </div>
      ) : !data ? (
        <Empty />
      ) : (
        <>
          <Row gutter={16} style={{ marginBottom: 16 }}>
            <Col span={isLeader ? 6 : 8}>
              <div className="stat-mini-card">
                <div className="stat-value" style={{ color: '#0071e3' }}>{total}</div>
                <div className="stat-label">总变更次数</div>
              </div>
            </Col>
            <Col span={isLeader ? 6 : 8}>
              <div className="stat-mini-card">
                <div className="stat-value" style={{ color: '#52C41A' }}>{concluded}</div>
                <div className="stat-label">已办结</div>
              </div>
            </Col>
            <Col span={isLeader ? 6 : 8}>
              <div className="stat-mini-card">
                <div className="stat-value" style={{ color: '#1890FF' }}>{processing}</div>
                <div className="stat-label">处理中</div>
              </div>
            </Col>
            {isLeader && (
              <Col span={6}>
                <div
                  className="stat-mini-card"
                  style={{ cursor: 'pointer' }}
                  onClick={handlePendingClick}
                  title="点击查看待处理变更记录"
                >
                  <div className="stat-value" style={{ color: '#FAAD14' }}>{pending}</div>
                  <div className="stat-label">待处理（点击查看）</div>
                </div>
              </Col>
            )}
          </Row>

          <div className="chart-container">
            <div className="chart-title">近 6 个月变更趋势</div>
            <ResponsiveContainer width="100%" height={240}>
              <LineChart data={data.monthly}>
                <CartesianGrid strokeDasharray="3 3" stroke="#f0f0f0" />
                <XAxis dataKey="month" fontSize={11} />
                <YAxis fontSize={11} allowDecimals={false} />
                <Tooltip />
                <Line
                  type="monotone"
                  dataKey="count"
                  name={`${moduleLabel[activeModule]}变更次数`}
                  stroke="#0071e3"
                  strokeWidth={2}
                  dot={{ r: 4 }}
                  activeDot={{ r: 6 }}
                />
              </LineChart>
            </ResponsiveContainer>
          </div>
        </>
      )}
    </GlassCard>
  );
};

export default ChangeStatsCard;
