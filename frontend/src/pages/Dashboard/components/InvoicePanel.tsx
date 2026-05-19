import React, { useEffect, useState } from 'react';
import { Row, Col, Table, Spin, Empty, Tag } from 'antd';
import {
  BarChart, Bar, XAxis, YAxis, CartesianGrid, Tooltip, Legend, ResponsiveContainer,
} from 'recharts';
import AnomalyCharts from './AnomalyCharts';
import AnomalyDetailSection from './AnomalyDetailSection';
import { getInvoiceStats } from '../../../api/dashboard';

const InvoicePanel: React.FC = () => {
  const [data, setData] = useState<any>(null);
  const [loading, setLoading] = useState(true);

  useEffect(() => {
    setLoading(true);
    getInvoiceStats()
      .then((res: any) => setData(res.data))
      .catch(() => {})
      .finally(() => setLoading(false));
  }, []);

  if (loading) return <div style={{ textAlign: 'center', padding: 40 }}><Spin /></div>;
  if (!data) return <Empty />;

  const { monthlyStats = [], yearSummary = {}, anomalyStats = [], anomalyDetails = [], anomalyTrend = [] } = data;

  const invoicedAmt = Number(yearSummary.invoicedAmount) || 0;
  const uninvoicedAmt = Number(yearSummary.uninvoicedAmount) || 0;
  const anomalyCount = anomalyStats.reduce((s: number, r: any) => s + (Number(r.count) || 0), 0);
    const anomalyDetailColumns = [
    { title: '\u8d1f\u8d23\u4eba', dataIndex: 'responsible', width: 80 },
    { title: '\u5ba2\u6237\u540d\u79f0', dataIndex: 'customerName', width: 180, ellipsis: true },
    { title: '\u56de\u6b3e\u7b14\u6b21', dataIndex: 'paymentRound', width: 150, ellipsis: true },
    { title: '\u91d1\u989d', dataIndex: 'amount', width: 100, align: 'right' as const,
      render: (v: number) => Number(v)?.toLocaleString() },
    { title: '\u5f02\u5e38\u7c7b\u522b', dataIndex: 'anomalyCategory', width: 80 },
    { title: '\u60c5\u51b5', dataIndex: 'situation', ellipsis: true },
  ];

  // 按月聚合 monthlyStats（可能有多个 paymentType）
  const monthMap: Record<string, { month: string; estimated: number; actual: number }> = {};
  monthlyStats.forEach((r: any) => {
    if (!monthMap[r.month]) monthMap[r.month] = { month: r.month, estimated: 0, actual: 0 };
    monthMap[r.month].estimated += Number(r.estimated) || 0;
    monthMap[r.month].actual += Number(r.actual) || 0;
  });
  const chartData = Object.values(monthMap).sort((a, b) => a.month.localeCompare(b.month));

  return (
    <div>
      <Row gutter={16} style={{ marginBottom: 16 }}>
        <Col span={6}>
          <div className="stat-mini-card">
            <div className="stat-value" style={{ color: '#0071e3' }}>
              {(invoicedAmt + uninvoicedAmt).toLocaleString()}
            </div>
            <div className="stat-label">全年任务金额</div>
          </div>
        </Col>
        <Col span={6}>
          <div className="stat-mini-card">
            <div className="stat-value" style={{ color: '#52C41A' }}>
              {invoicedAmt.toLocaleString()}
            </div>
            <div className="stat-label">已开票金额</div>
          </div>
        </Col>
        <Col span={6}>
          <div className="stat-mini-card">
            <div className="stat-value" style={{ color: '#FAAD14' }}>
              {uninvoicedAmt.toLocaleString()}
            </div>
            <div className="stat-label">待开票金额</div>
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
            <div className="chart-title">月度预计 vs 已开票金额</div>
            <ResponsiveContainer width="100%" height={240}>
              <BarChart data={chartData}>
                <CartesianGrid strokeDasharray="3 3" stroke="#f0f0f0" />
                <XAxis dataKey="month" fontSize={11} />
                <YAxis fontSize={11} />
                <Tooltip formatter={(v: number) => v?.toLocaleString()} />
                <Legend />
                <Bar dataKey="estimated" name="预计金额" fill="#86868b" radius={[4, 4, 0, 0]} />
                <Bar dataKey="actual" name="已开票" fill="#0071e3" radius={[4, 4, 0, 0]} />
              </BarChart>
            </ResponsiveContainer>
          </div>
        </Col>
        <Col span={12}>
          <div className="chart-container">
            <div className="chart-title">近6周异常统计</div>
            {anomalyStats.length > 0 ? (
              <Table
                dataSource={anomalyStats.map((r: any, i: number) => ({ ...r, key: i }))}
                columns={[
                  { title: '异常类别', dataIndex: 'category', width: 100,
                    render: (v: string) => <Tag color={v === '一类' ? 'red' : 'orange'}>{v}</Tag> },
                  { title: '数量', dataIndex: 'count', width: 70, align: 'right' as const },
                  { title: '涉及金额', dataIndex: 'totalAmount', width: 120, align: 'right' as const,
                    render: (v: number) => Number(v)?.toLocaleString() },
                ]}
                pagination={false}
                size="small"
                className="anomaly-detail-table"
              />
            ) : <Empty description="近6周无异常" />}
          </div>
        </Col>
      </Row>

      {anomalyDetails.length > 0 && (
        <AnomalyDetailSection details={anomalyDetails} columns={anomalyDetailColumns} scroll={{ x: 700 }} />
      )}

      <AnomalyCharts trendData={anomalyTrend} />
    </div>
  );
};

export default InvoicePanel;
