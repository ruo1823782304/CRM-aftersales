import React, { useEffect, useState } from 'react';
import { Row, Col, Table, Spin, Empty } from 'antd';
import {
  PieChart, Pie, Cell, Tooltip, Legend, ResponsiveContainer,
} from 'recharts';
import AnomalyDetailSection from './AnomalyDetailSection';
import { getIssueStats } from '../../../api/dashboard';

const COLORS = ['#FF4D4F', '#FAAD14', '#0071e3', '#52C41A', '#722ED1', '#13C2C2'];

const IssuePanel: React.FC = () => {
  const [data, setData] = useState<any>(null);
  const [loading, setLoading] = useState(true);

  useEffect(() => {
    setLoading(true);
    getIssueStats()
      .then((res: any) => setData(res.data))
      .catch(() => {})
      .finally(() => setLoading(false));
  }, []);

  if (loading) return <div style={{ textAlign: 'center', padding: 40 }}><Spin /></div>;
  if (!data) return <Empty />;

  const { anomalyStats = [], anomalyDetails = [] } = data;
  const totalCount = anomalyStats.reduce((s: number, r: any) => s + (Number(r.count) || 0), 0);
    const anomalyDetailColumns = [
    { title: '\u8d1f\u8d23\u4eba', dataIndex: 'responsible', width: 80 },
    { title: '\u5ba2\u6237\u540d\u79f0', dataIndex: 'customerName', width: 150, ellipsis: true },
    { title: '\u95ee\u9898\u7f16\u53f7', dataIndex: 'issueNo', width: 120, ellipsis: true },
    { title: '\u6807\u9898', dataIndex: 'title', ellipsis: true },
    { title: '\u5f02\u5e38\u7c7b\u578b', dataIndex: 'anomalyType', width: 100, ellipsis: true },
  ];

  const pieData = anomalyStats.map((r: any) => ({
    name: r.category,
    value: Number(r.count) || 0,
  }));

  return (
    <div>
      <Row gutter={16} style={{ marginBottom: 16 }}>
        <Col span={8}>
          <div className="stat-mini-card">
            <div className="stat-value" style={{ color: '#FF4D4F' }}>
              {totalCount}
            </div>
            <div className="stat-label">异常问题总数</div>
          </div>
        </Col>
        <Col span={8}>
          <div className="stat-mini-card">
            <div className="stat-value" style={{ color: '#0071e3' }}>
              {anomalyStats.length}
            </div>
            <div className="stat-label">异常类型数</div>
          </div>
        </Col>
        <Col span={8}>
          <div className="stat-mini-card">
            <div className="stat-value" style={{ color: '#FAAD14' }}>
              {anomalyDetails.length}
            </div>
            <div className="stat-label">异常明细条数</div>
          </div>
        </Col>
      </Row>

      <Row gutter={16} style={{ marginBottom: 16 }}>
        <Col span={12}>
          <div className="chart-container">
            <div className="chart-title">按异常类型分布</div>
            {pieData.length > 0 ? (
              <ResponsiveContainer width="100%" height={240}>
                <PieChart>
                  <Pie
                    data={pieData}
                    dataKey="value"
                    nameKey="name"
                    cx="50%"
                    cy="50%"
                    outerRadius={80}
                    label={(p: any) => `${p.name} ${p.value}`}
                  >
                    {pieData.map((_: any, i: number) => (
                      <Cell key={i} fill={COLORS[i % COLORS.length]} />
                    ))}
                  </Pie>
                  <Tooltip />
                  <Legend />
                </PieChart>
              </ResponsiveContainer>
            ) : <Empty description="暂无数据" />}
          </div>
        </Col>
        <Col span={12}>
          <div className="chart-container">
            <div className="chart-title">异常类型统计表</div>
            {anomalyStats.length > 0 ? (
              <Table
                dataSource={anomalyStats.map((r: any, i: number) => ({ ...r, key: i }))}
                columns={[
                  { title: '异常类型', dataIndex: 'category', ellipsis: true },
                  { title: '数量', dataIndex: 'count', width: 80, align: 'right' as const },
                ]}
                pagination={false}
                size="small"
                className="anomaly-detail-table"
              />
            ) : <Empty description="暂无数据" />}
          </div>
        </Col>
      </Row>

      {anomalyDetails.length > 0 && (
        <AnomalyDetailSection details={anomalyDetails} columns={anomalyDetailColumns} scroll={{ x: 800 }} />
      )}
    </div>
  );
};

export default IssuePanel;
