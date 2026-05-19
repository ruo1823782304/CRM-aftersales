import React, { useEffect, useState } from 'react';
import { Row, Col, Spin } from 'antd';
import GlassCard from './GlassCard';
import CompletedTable from './CompletedTable';
import { getCompletedStats } from '../../../api/dashboard';

const CompletedStatsCard: React.FC = () => {
  const [data, setData] = useState<any>(null);
  const [loading, setLoading] = useState(true);

  useEffect(() => {
    setLoading(true);
    getCompletedStats()
      .then((res: any) => setData(res.data))
      .catch(() => {})
      .finally(() => setLoading(false));
  }, []);

  return (
    <GlassCard title="已完成统计">
      {loading ? (
        <div style={{ textAlign: 'center', padding: 60 }}>
          <Spin size="large" />
        </div>
      ) : (
        <Row gutter={24}>
          <Col span={24}>
            <CompletedTable data={data} loading={false} />
          </Col>
        </Row>
      )}
    </GlassCard>
  );
};

export default CompletedStatsCard;
