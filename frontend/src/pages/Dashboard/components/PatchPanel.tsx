import React, { useEffect, useState } from 'react';
import { Row, Col, Table, Spin, Empty, Tag } from 'antd';
import {
  BarChart, Bar, XAxis, YAxis, CartesianGrid, Tooltip, Legend, ResponsiveContainer,
} from 'recharts';
import AnomalyCharts from './AnomalyCharts';
import AnomalyDetailSection from './AnomalyDetailSection';
import { getPatchStats } from '../../../api/dashboard';

const PatchPanel: React.FC = () => {
  const [data, setData] = useState<any>(null);
  const [loading, setLoading] = useState(true);

  useEffect(() => {
    setLoading(true);
    getPatchStats()
      .then((res: any) => setData(res.data))
      .catch(() => {})
      .finally(() => setLoading(false));
  }, []);

  if (loading) return <div style={{ textAlign: 'center', padding: 40 }}><Spin /></div>;
  if (!data) return <Empty />;

  const { monthlyStats = [], anomalyStats = [], anomalyDetails = [], anomalyTrend = [] } = data;

  const totalShould = monthlyStats.reduce((s: number, r: any) => s + (Number(r.shouldPush) || 0), 0);
  const totalPushed = monthlyStats.reduce((s: number, r: any) => s + (Number(r.pushed) || 0), 0);
  const anomalyCount = anomalyStats.reduce((s: number, r: any) => s + (Number(r.count) || 0), 0);
    const anomalyDetailColumns = [
    { title: '\u8d1f\u8d23\u4eba', dataIndex: 'responsible', width: 80 },
    { title: '\u5ba2\u6237\u540d\u79f0', dataIndex: 'customerName', width: 180, ellipsis: true },
    { title: '\u8865\u4e01\u7248\u672c', dataIndex: 'patchVersion', width: 150, ellipsis: true },
    { title: '\u5f02\u5e38\u7c7b\u522b', dataIndex: 'anomalyCategory', width: 80 },
    { title: '\u60c5\u51b5', dataIndex: 'situation', ellipsis: true },
  ];

  return (
    <div>
      <Row gutter={16} style={{ marginBottom: 16 }}>
        <Col span={6}>
          <div className="stat-mini-card">
            <div className="stat-value" style={{ color: '#0071e3' }}>
              {totalShould}
            </div>
            <div className="stat-label">应推送数</div>
          </div>
        </Col>
        <Col span={6}>
          <div className="stat-mini-card">
            <div className="stat-value" style={{ color: '#52C41A' }}>
              {totalPushed}
            </div>
            <div className="stat-label">已推送数</div>
          </div>
        </Col>
        <Col span={6}>
          <div className="stat-mini-card">
            <div className="stat-value" style={{ color: '#FAAD14' }}>
              {totalShould - totalPushed}
            </div>
            <div className="stat-label">待推送数</div>
          </div>
        </Col>
        <Col span={6}>
          <div className="stat-mini-card">
            <div className="stat-value" style={{ color: '#FF4D4F' }}>
              {anomalyCount}
            </div>
            <div className="stat-label">异常数量</div>
          </div>
        </Col>
      </Row>

      <Row gutter={16} style={{ marginBottom: 16 }}>
        <Col span={12}>
          <div className="chart-container">
            <div className="chart-title">月度应推送 vs 已推送</div>
            <ResponsiveContainer width="100%" height={240}>
              <BarChart data={monthlyStats}>
                <CartesianGrid strokeDasharray="3 3" stroke="#f0f0f0" />
                <XAxis dataKey="month" fontSize={11} />
                <YAxis fontSize={11} />
                <Tooltip />
                <Legend />
                <Bar dataKey="shouldPush" name="应推送" fill="#86868b" radius={[4, 4, 0, 0]} />
                <Bar dataKey="pushed" name="已推送" fill="#52C41A" radius={[4, 4, 0, 0]} />
              </BarChart>
            </ResponsiveContainer>
          </div>
        </Col>
        <Col span={12}>
          <div className="chart-container">
            <div className="chart-title">异常类型统计</div>
            {anomalyStats.length > 0 ? (
              <Table
                dataSource={anomalyStats.map((r: any, i: number) => ({ ...r, key: i }))}
                columns={[
                  { title: '异常类别', dataIndex: 'category', width: 120,
                    render: (v: string) => <Tag color="red">{v}</Tag> },
                  { title: '数量', dataIndex: 'count', width: 80, align: 'right' as const },
                ]}
                pagination={false}
                size="small"
                className="anomaly-detail-table"
              />
            ) : <Empty description="暂无异常" />}
          </div>
        </Col>
      </Row>

      {anomalyDetails.length > 0 && (
        <AnomalyDetailSection details={anomalyDetails} columns={anomalyDetailColumns} scroll={{ x: 600 }} />
      )}

      <AnomalyCharts trendData={anomalyTrend} />
    </div>
  );
};

export default PatchPanel;
