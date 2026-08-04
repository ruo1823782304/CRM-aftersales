import React, { useEffect, useState } from 'react';
import { Table, Spin, Empty } from 'antd';
import AnomalyStatsTable from './AnomalyStatsTable';
import SectionHeader from './SectionHeader';
import { exportTableToCsv } from '../utils/exportTable';
import { getIssueStats } from '../../../api/dashboard';

/** 问题状态固定顺序 */
const STATUS_ORDER = ['技术支持处理中', '客户验证中', '研发处理中', '客服沟通中', '已解决', '挂起'];
/** byManager 返回的状态列 key（与后端 SUM(CASE...) 别名一致） */
const STATUS_COLS: { key: string; label: string }[] = [
  { key: 'techSupport', label: '技术支持处理中' },
  { key: 'customerVerify', label: '客户验证中' },
  { key: 'rdProcessing', label: '研发处理中' },
  { key: 'serviceComm', label: '客服沟通中' },
  { key: 'resolved', label: '已解决' },
  { key: 'suspended', label: '挂起' },
];

const DEFAULT_ISSUE_STATS = {
  anomalyStats: [],
  anomalyDetails: [],
  statusSummary: [],
  byManager: [],
};

const IssuePanel: React.FC = () => {
  const [data, setData] = useState<any>(null);
  const [loading, setLoading] = useState(true);

  useEffect(() => {
    let cancelled = false;
    setLoading(true);
    getIssueStats()
      .then((res: any) => {
        if (!cancelled) setData(res.data || DEFAULT_ISSUE_STATS);
      })
      .catch(() => {
        if (!cancelled) setData(DEFAULT_ISSUE_STATS);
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

  const { statusSummary = [], byManager = [] } = data;

  // 问题汇总：按固定状态顺序补齐，缺档补 0
  const summaryMap: Record<string, number> = {};
  statusSummary.forEach((r: any) => { summaryMap[r.status] = Number(r.count) || 0; });
  const summaryRows = STATUS_ORDER.map((status, i) => ({
    key: i,
    status,
    count: summaryMap[status] || 0,
  }));
  const statusTotal = summaryRows.reduce((total, row) => total + row.count, 0);
  const summaryRowsWithTotal = [
    ...summaryRows,
    { key: 'summary', status: '汇总', count: statusTotal, isSummary: true },
  ];

  const managerRows = byManager.map((r: any, i: number) => ({ ...r, key: i }));

  return (
    <div>
      {/* ① 异常统计 */}
      <AnomalyStatsTable module="issue" />

      {/* ① 问题汇总 */}
      <div className="chart-container" style={{ marginBottom: 16 }}>
        <SectionHeader
          title="问题汇总"
          onExport={() => exportTableToCsv('问题汇总', [
            { title: '问题状态', get: (r: any) => r.status },
            { title: '数量', get: (r: any) => r.count },
          ], summaryRowsWithTotal)}
        />
        <Table
          dataSource={summaryRowsWithTotal}
          columns={[
            { title: '问题状态', dataIndex: 'status', width: 200 },
            { title: '数量', dataIndex: 'count', align: 'right' as const },
          ]}
          pagination={false}
          size="small"
          className="anomaly-detail-table"
          rowClassName={(row: any) => row.isSummary ? 'subtotal-row' : ''}
        />
      </div>

      {/* ② 问题处理情况 */}
      <div className="chart-container">
        <SectionHeader
          title="问题处理情况"
          onExport={() => exportTableToCsv('问题处理情况', [
            { title: '客户经理', get: (r: any) => r.manager },
            { title: '问题数量', get: (r: any) => Number(r.total) || 0 },
            ...STATUS_COLS.map((c) => ({ title: c.label, get: (r: any) => Number(r[c.key]) || 0 })),
          ], managerRows)}
        />
        {managerRows.length > 0 ? (
          <Table
            dataSource={managerRows}
            columns={[
              { title: '客户经理', dataIndex: 'manager', width: 100, fixed: 'left' as const },
              { title: '问题数量', dataIndex: 'total', width: 90, align: 'right' as const },
              ...STATUS_COLS.map((c) => ({
                title: c.label,
                dataIndex: c.key,
                align: 'right' as const,
                render: (v: number) => Number(v) || 0,
              })),
            ]}
            pagination={false}
            size="small"
            className="anomaly-detail-table"
            scroll={{ x: 800 }}
          />
        ) : <Empty description="暂无数据" />}
      </div>
    </div>
  );
};

export default IssuePanel;
