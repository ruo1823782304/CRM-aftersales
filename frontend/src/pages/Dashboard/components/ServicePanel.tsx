import React, { useEffect, useState } from 'react';
import { Row, Col, Table, Spin, Empty, Tag, Progress } from 'antd';
import AnomalyCharts from './AnomalyCharts';
import { getServiceStats } from '../../../api/dashboard';

const ServicePanel: React.FC = () => {
  const [data, setData] = useState<any>(null);
  const [loading, setLoading] = useState(true);

  useEffect(() => {
    setLoading(true);
    getServiceStats()
      .then((res: any) => setData(res.data))
      .catch(() => {})
      .finally(() => setLoading(false));
  }, []);

  if (loading) return <div style={{ textAlign: 'center', padding: 40 }}><Spin /></div>;
  if (!data) return <Empty />;

  const { progressByManager = [], anomalyStats = [], anomalyTrend = [] } = data;

  const totalCustomers = progressByManager.reduce((s: number, r: any) => s + (Number(r.customerCount) || 0), 0);
  const anomalyCount = anomalyStats.reduce((s: number, r: any) => s + (Number(r.count) || 0), 0);

  const progressColumns = [
    { title: '客户经理', dataIndex: 'responsible', width: 80 },
    { title: '客户数', dataIndex: 'customerCount', width: 60, align: 'right' as const },
    {
      title: '回访',
      key: 'visit',
      width: 120,
      render: (_: any, r: any) => {
        const done = Number(r.visitDone) || 0;
        const expected = Number(r.visitExpected) || 0;
        const pct = expected > 0 ? Math.round(done / expected * 100) : 0;
        return <Progress percent={pct} size="small" format={() => `${done}/${expected}`} />;
      },
    },
    {
      title: '巡检',
      key: 'inspection',
      width: 120,
      render: (_: any, r: any) => {
        const done = Number(r.inspectionDone) || 0;
        const expected = Number(r.inspectionExpected) || 0;
        const pct = expected > 0 ? Math.round(done / expected * 100) : 0;
        return <Progress percent={pct} size="small" format={() => `${done}/${expected}`} />;
      },
    },
    {
      title: '问题追踪',
      key: 'issueTracking',
      width: 120,
      render: (_: any, r: any) => {
        const done = Number(r.issueTrackingDone) || 0;
        const expected = Number(r.issueTrackingExpected) || 0;
        const pct = expected > 0 ? Math.round(done / expected * 100) : 0;
        return <Progress percent={pct} size="small" format={() => `${done}/${expected}`} />;
      },
    },
    {
      title: '服务报告',
      key: 'serviceReport',
      width: 120,
      render: (_: any, r: any) => {
        const done = Number(r.serviceReportDone) || 0;
        const expected = Number(r.serviceReportExpected) || 0;
        const pct = expected > 0 ? Math.round(done / expected * 100) : 0;
        return <Progress percent={pct} size="small" format={() => `${done}/${expected}`} />;
      },
    },
  ];

  return (
    <div>
      <Row gutter={16} style={{ marginBottom: 16 }}>
        <Col span={8}>
          <div className="stat-mini-card">
            <div className="stat-value" style={{ color: '#0071e3' }}>
              {totalCustomers}
            </div>
            <div className="stat-label">服务客户总数</div>
          </div>
        </Col>
        <Col span={8}>
          <div className="stat-mini-card">
            <div className="stat-value" style={{ color: '#52C41A' }}>
              {progressByManager.length}
            </div>
            <div className="stat-label">客户经理数</div>
          </div>
        </Col>
        <Col span={8}>
          <div className="stat-mini-card">
            <div className="stat-value" style={{ color: '#FF4D4F' }}>
              {anomalyCount}
            </div>
            <div className="stat-label">异常数量</div>
          </div>
        </Col>
      </Row>

      <div className="chart-container" style={{ marginBottom: 16 }}>
        <div className="chart-title">客户经理服务完成进度</div>
        {progressByManager.length > 0 ? (
          <Table
            dataSource={progressByManager.map((r: any, i: number) => ({ ...r, key: i }))}
            columns={progressColumns}
            pagination={false}
            size="small"
            className="anomaly-detail-table"
            scroll={{ x: 700 }}
          />
        ) : <Empty description="暂无数据" />}
      </div>

      {anomalyStats.length > 0 && (
        <Row gutter={16} style={{ marginBottom: 16 }}>
          <Col span={24}>
            <div className="chart-container">
              <div className="chart-title">服务异常统计</div>
              <Table
                dataSource={anomalyStats.map((r: any, i: number) => ({ ...r, key: i }))}
                columns={[
                  { title: '服务类型', dataIndex: 'serviceType', width: 120 },
                  { title: '异常类别', dataIndex: 'category', width: 100,
                    render: (v: string) => <Tag color="orange">{v}</Tag> },
                  { title: '数量', dataIndex: 'count', width: 80, align: 'right' as const },
                ]}
                pagination={false}
                size="small"
                className="anomaly-detail-table"
              />
            </div>
          </Col>
        </Row>
      )}

      <AnomalyCharts trendData={anomalyTrend} />
    </div>
  );
};

export default ServicePanel;
