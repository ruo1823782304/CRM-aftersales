import React, { useEffect, useState } from 'react';
import { Row, Col, Table, Spin, Empty } from 'antd';
import {
  BarChart, Bar, XAxis, YAxis, CartesianGrid, Tooltip, Legend, ResponsiveContainer,
} from 'recharts';
import AnomalyCharts from './AnomalyCharts';
import AnomalyDetailSection from './AnomalyDetailSection';
import { getContractStats } from '../../../api/dashboard';

const ContractPanel: React.FC = () => {
  const [data, setData] = useState<any>(null);
  const [loading, setLoading] = useState(true);

  useEffect(() => {
    setLoading(true);
    getContractStats()
      .then((res: any) => setData(res.data))
      .catch(() => {})
      .finally(() => setLoading(false));
  }, []);

  if (loading) return <div style={{ textAlign: 'center', padding: 40 }}><Spin /></div>;
  if (!data) return <Empty />;

  const { monthlyStats = [], yearSummary = {}, anomalyByCategory = [], anomalyDetails = [], anomalyTrend = [] } = data;

  const signedAmt = Number(yearSummary.signedAmount) || 0;
  const unsignedAmt = Number(yearSummary.unsignedAmount) || 0;
    const anomalyDetailColumns = [
    { title: '\u5ba2\u6237\u7ecf\u7406', dataIndex: 'responsible', width: 90 },
    { title: '\u5ba2\u6237\u540d\u79f0', dataIndex: 'customerName', width: 180, ellipsis: true },
    { title: '\u4ea7\u54c1\u6a21\u5757\u6570\u91cf', dataIndex: 'productCount', width: 100, align: 'right' as const },
    { title: '\u5f02\u5e38\u7c7b\u522b', dataIndex: 'anomalyCategory', width: 100, ellipsis: true },
    { title: '\u5f02\u5e38\u660e\u7ec6', dataIndex: 'anomalyDetail', ellipsis: true },
    { title: '\u9884\u8ba1\u7ef4\u62a4\u91d1\u989d\uff08\u603b\u6570\uff09', dataIndex: 'estimatedAmount', width: 150, align: 'right' as const,
      render: (v: number) => Number(v)?.toLocaleString() },
    { title: '\u5dee\u5f02\u91d1\u989d', dataIndex: 'diffAmount', width: 110, align: 'right' as const,
      render: (v: number) => Number(v)?.toLocaleString() },
  ];

  return (
    <div>
      {/* 上部：统计数据 */}
      <Row gutter={16} style={{ marginBottom: 16 }}>
        <Col span={6}>
          <div className="stat-mini-card">
            <div className="stat-value" style={{ color: '#0071e3' }}>
              {(signedAmt + unsignedAmt).toLocaleString()}
            </div>
            <div className="stat-label">全年任务金额</div>
          </div>
        </Col>
        <Col span={6}>
          <div className="stat-mini-card">
            <div className="stat-value" style={{ color: '#52C41A' }}>
              {signedAmt.toLocaleString()}
            </div>
            <div className="stat-label">已签署金额</div>
          </div>
        </Col>
        <Col span={6}>
          <div className="stat-mini-card">
            <div className="stat-value" style={{ color: '#FAAD14' }}>
              {unsignedAmt.toLocaleString()}
            </div>
            <div className="stat-label">待签署金额</div>
          </div>
        </Col>
        <Col span={6}>
          <div className="stat-mini-card">
            <div className="stat-value" style={{ color: '#FF4D4F' }}>
              {anomalyByCategory.length}
            </div>
            <div className="stat-label">异常分类数</div>
          </div>
        </Col>
      </Row>

      {/* 下部：图表 */}
      <Row gutter={16} style={{ marginBottom: 16 }}>
        <Col span={12}>
          <div className="chart-container">
            <div className="chart-title">月度预计 vs 已签署金额</div>
            <ResponsiveContainer width="100%" height={240}>
              <BarChart data={monthlyStats}>
                <CartesianGrid strokeDasharray="3 3" stroke="#f0f0f0" />
                <XAxis dataKey="month" fontSize={11} />
                <YAxis fontSize={11} />
                <Tooltip formatter={(v: number) => v?.toLocaleString()} />
                <Legend />
                <Bar dataKey="estimated" name="预计金额" fill="#86868b" radius={[4, 4, 0, 0]} />
                <Bar dataKey="actual" name="已签署" fill="#0071e3" radius={[4, 4, 0, 0]} />
              </BarChart>
            </ResponsiveContainer>
          </div>
        </Col>
        <Col span={12}>
          {anomalyByCategory.length > 0 ? (
            <div className="chart-container">
              <div className="chart-title">异常维护分类统计</div>
              <Table
                dataSource={anomalyByCategory.map((r: any, i: number) => ({ ...r, key: i }))}
                columns={[
                  { title: '异常类别', dataIndex: 'category', width: 80 },
                  { title: '异常明细', dataIndex: 'detail', ellipsis: true },
                  { title: '产品数', dataIndex: 'productCount', width: 70, align: 'right' as const },
                  { title: '金额', dataIndex: 'totalAmount', width: 100, align: 'right' as const,
                    render: (v: number) => Number(v)?.toLocaleString() },
                ]}
                pagination={false}
                size="small"
                className="anomaly-detail-table"
              />
            </div>
          ) : (
            <div className="chart-container">
              <div className="chart-title">异常维护分类统计</div>
              <Empty description="暂无异常" />
            </div>
          )}
        </Col>
      </Row>

      {anomalyDetails.length > 0 && (
        <AnomalyDetailSection details={anomalyDetails} columns={anomalyDetailColumns} scroll={{ x: 900 }} />
      )}

      <AnomalyCharts trendData={anomalyTrend} />
    </div>
  );
};

export default ContractPanel;
