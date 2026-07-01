import React, { useEffect, useState } from 'react';
import { Table, Spin, Empty } from 'antd';
import AnomalyStatsTable from './AnomalyStatsTable';
import SectionHeader from './SectionHeader';
import { exportTableToCsv } from '../utils/exportTable';
import { getServiceStats } from '../../../api/dashboard';

const num = (value: any) => Number(value) || 0;

const DEFAULT_SERVICE_STATS = {
  progressByManager: [],
  anomalyStats: [],
  anomalyTrend: [],
};

const ServicePanel: React.FC = () => {
  const [data, setData] = useState<any>(null);
  const [loading, setLoading] = useState(true);

  useEffect(() => {
    let cancelled = false;
    setLoading(true);
    getServiceStats()
      .then((res: any) => {
        if (!cancelled) setData(res.data || DEFAULT_SERVICE_STATS);
      })
      .catch(() => {
        if (!cancelled) setData(DEFAULT_SERVICE_STATS);
      })
      .finally(() => {
        if (!cancelled) setLoading(false);
      });

    return () => {
      cancelled = true;
    };
  }, []);

  if (loading) return <div style={{ textAlign: 'center', padding: 40 }}><Spin /></div>;
  if (!data) return <Empty />;

  const { progressByManager = [] } = data;
  const progressRows = progressByManager.map((r: any, i: number) => {
    const expected = num(r.visitExpected) + num(r.inspectionExpected) + num(r.issueTrackingExpected) + num(r.serviceReportExpected);
    const done = num(r.visitDone) + num(r.inspectionDone) + num(r.issueTrackingDone) + num(r.serviceReportDone);
    return {
      ...r,
      key: i,
      pendingCount: Math.max(expected - done, 0),
      overduePending: num(r.overduePending),
      visitOverdue: num(r.visitOverdue),
      inspectionOverdue: num(r.inspectionOverdue),
      issueTrackingOverdue: num(r.issueTrackingOverdue),
      serviceReportOverdue: num(r.serviceReportOverdue),
    };
  });

  return (
    <div>
      <div className="chart-container" style={{ marginBottom: 16 }}>
        <SectionHeader
          title="人员进度"
          onExport={() => exportTableToCsv('客户服务人员进度', [
            { title: '责任人', get: (r: any) => r.responsible },
            { title: '客户数', get: (r: any) => num(r.customerCount) },
            { title: '回访应完成', get: (r: any) => num(r.visitExpected) },
            { title: '回访已完成', get: (r: any) => num(r.visitDone) },
            { title: '巡检应完成', get: (r: any) => num(r.inspectionExpected) },
            { title: '巡检已完成', get: (r: any) => num(r.inspectionDone) },
            { title: '问题追踪应完成', get: (r: any) => num(r.issueTrackingExpected) },
            { title: '问题追踪已完成', get: (r: any) => num(r.issueTrackingDone) },
            { title: '服务报告应完成', get: (r: any) => num(r.serviceReportExpected) },
            { title: '服务报告已完成', get: (r: any) => num(r.serviceReportDone) },
            { title: '待完成', get: (r: any) => r.pendingCount },
            { title: '超期待完成(合计)', get: (r: any) => r.overduePending },
            { title: '回访超期', get: (r: any) => r.visitOverdue },
            { title: '巡检超期', get: (r: any) => r.inspectionOverdue },
            { title: '问题追踪超期', get: (r: any) => r.issueTrackingOverdue },
            { title: '服务报告超期', get: (r: any) => r.serviceReportOverdue },
          ], progressRows)}
        />
        {progressRows.length > 0 ? (
          <Table
            dataSource={progressRows}
            columns={[
              { title: '责任人', dataIndex: 'responsible', width: 90, fixed: 'left' as const },
              { title: '客户数', dataIndex: 'customerCount', width: 70, align: 'right' as const },
              { title: '回访应完成', dataIndex: 'visitExpected', align: 'right' as const },
              { title: '回访已完成', dataIndex: 'visitDone', align: 'right' as const },
              { title: '巡检应完成', dataIndex: 'inspectionExpected', align: 'right' as const },
              { title: '巡检已完成', dataIndex: 'inspectionDone', align: 'right' as const },
              { title: '问题追踪应完成', dataIndex: 'issueTrackingExpected', align: 'right' as const },
              { title: '问题追踪已完成', dataIndex: 'issueTrackingDone', align: 'right' as const },
              { title: '服务报告应完成', dataIndex: 'serviceReportExpected', align: 'right' as const },
              { title: '服务报告已完成', dataIndex: 'serviceReportDone', align: 'right' as const },
              { title: '待完成', dataIndex: 'pendingCount', align: 'right' as const },
              {
                title: '超期待完成',
                children: [
                  { title: '合计', dataIndex: 'overduePending', align: 'right' as const, width: 70 },
                  { title: '回访', dataIndex: 'visitOverdue', align: 'right' as const, width: 70 },
                  { title: '巡检', dataIndex: 'inspectionOverdue', align: 'right' as const, width: 70 },
                  { title: '问题追踪', dataIndex: 'issueTrackingOverdue', align: 'right' as const, width: 80 },
                  { title: '服务报告', dataIndex: 'serviceReportOverdue', align: 'right' as const, width: 80 },
                ],
              },
            ]}
            pagination={false}
            size="small"
            className="anomaly-detail-table"
            scroll={{ x: 1600 }}
          />
        ) : <Empty description="暂无数据" />}
      </div>

      <AnomalyStatsTable module="service" />
    </div>
  );
};

export default ServicePanel;
