import Table from './DashboardTable';
import React, { useState } from 'react';
import { Empty } from 'antd';
import { DashboardSegmented as Segmented } from './DashboardLabel';
import AnomalyStatsTable from './AnomalyStatsTable';
import SectionHeader from './SectionHeader';
import { exportTableToCsv } from '../utils/exportTable';
import type { DashboardMetric } from './DashboardMetricCards';
import DashboardWorkspace, { WorkspaceMetrics as DashboardMetricCards, DashboardSection } from './DashboardWorkspace';
import { statisticSummary, visibleStatisticRows } from '../utils/statistics';
import DashboardDrilldown from './DashboardDrilldown';

/** 问题状态固定顺序 */
export const ISSUE_STATUS_ORDER = ['待分配', '待解决', '待审核', '待验证', '审核打回到分配人', '验证打回到分配人', '关闭'];
/** byManager 返回的状态列 key（与后端 SUM(CASE...) 别名一致） */
export const ISSUE_STATUS_COLS: { key: string; label: string }[] = [
  { key: 'pendingAssignment', label: '待分配' },
  { key: 'pendingResolution', label: '待解决' },
  { key: 'pendingReview', label: '待审核' },
  { key: 'pendingVerification', label: '待验证' },
  { key: 'reviewReturned', label: '审核打回到分配人' },
  { key: 'verificationReturned', label: '验证打回到分配人' },
  { key: 'closed', label: '关闭' },
  { key: 'legacy', label: '存量旧状态/未填写' },
];

export function issueMetrics(keyMetrics: Record<string, unknown>): DashboardMetric[] {
  return [
    { key: 'total', label: '问题总数', value: Number(keyMetrics.totalCount) || 0, unit: '条', note: `${Number(keyMetrics.totalCustomerCount) || 0} 个客户 / ${Number(keyMetrics.totalProductCount) || 0} 个产品`, detail: { moduleType: 'issue', metricKey: 'issue_total', title: '售后问题明细' } },
    { key: 'weekNew', label: '本周新增问题数', value: Number(keyMetrics.weekNewCount) || 0, unit: '条', note: '问题留存性质＝新增问题（含关闭）', detail: { moduleType: 'issue', metricKey: 'issue_week_new', title: '本周新增问题明细' } },
    { key: 'historical', label: '历史问题数', value: Number(keyMetrics.historicalCount) || 0, unit: '条', note: '问题留存性质＝历史问题（含关闭）', detail: { moduleType: 'issue', metricKey: 'issue_historical', title: '历史问题明细' } },
    { key: 'weekClosed', label: '本周关闭', value: Number(keyMetrics.weekClosedCount) || 0, unit: '条', note: `本周关闭历史 ${Number(keyMetrics.weekClosedHistoricalCount) || 0} 个\n本周关闭新增 ${Number(keyMetrics.weekClosedNewCount) || 0} 个`, detail: { moduleType: 'issue', metricKey: 'issue_week_closed', title: '本周关闭问题明细' } },
    { key: 'pending', label: '进行中问题数量', value: Number(keyMetrics.pendingCount) || 0, unit: '条', note: `${Number(keyMetrics.pendingCustomerCount) || 0} 个客户 / ${Number(keyMetrics.pendingProductCount) || 0} 个产品`, tone: 'warning', detail: { moduleType: 'issue', metricKey: 'issue_pending', title: '进行中问题明细' } },
    { key: 'anomaly', label: '异常问题数量', value: Number(keyMetrics.anomalyCount) || 0, unit: '条', note: `${Number(keyMetrics.anomalyCustomerCount) || 0} 个客户 / ${Number(keyMetrics.anomalyProductCount) || 0} 个产品`, tone: 'danger', detail: { moduleType: 'issue', metricKey: 'issue_anomaly', title: '异常问题明细' } },
    { key: 'starred', label: '已标星问题数量', value: Number(keyMetrics.starredCount) || 0, unit: '条', note: `${Number(keyMetrics.starredCustomerCount) || 0} 个客户 / ${Number(keyMetrics.starredProductCount) || 0} 个产品`, detail: { moduleType: 'issue', metricKey: 'issue_starred', title: '已标星问题明细' } },
  ];
}

export const ISSUE_COHORTS = ['全部', '本周新增问题', '历史问题', '其他留存性质'];

export function issueStatusRows(statusSummary: any[], cohort = '全部'): { key: string | number; status: string; count: number; isSummary?: boolean }[] {
  // 问题汇总：按固定状态顺序补齐，缺档补 0
  const summaryMap: Record<string, number> = {};
  statusSummary.filter((r: any) => cohort === '全部' || r.cohort === cohort).forEach((r: any) => { summaryMap[r.status] = (summaryMap[r.status] ?? 0) + (r.count == null ? NaN : Number(r.count)); });
  const statusOrder = [...ISSUE_STATUS_ORDER, ...Object.keys(summaryMap).filter(status => !ISSUE_STATUS_ORDER.includes(status))];
  const summaryRows = statusOrder.map((status, i) => ({
    key: i,
    status,
    count: summaryMap[status] ?? 0,
  }));
  const statusTotal = summaryRows.reduce((total, row) => total + row.count, 0);
  return [
    ...visibleStatisticRows(summaryRows, ['count']),
    { key: 'summary', status: '汇总', count: statusTotal, isSummary: true },
  ];
}

export function issueManagerRows(byManager: any[], cohort = '全部') {
  return visibleStatisticRows(byManager.filter((r: any) => cohort === '全部' || r.cohort === cohort).map((r: any, i: number) => ({ ...r, key: i })), ['total', ...ISSUE_STATUS_COLS.map(column => column.key)]);
}

const IssuePanel: React.FC = () => <DashboardWorkspace moduleType="issue" label="售后问题">{data => <IssueContent data={data} />}</DashboardWorkspace>;

const IssueContent: React.FC<{ data: any }> = ({ data }) => {
  const [cohort, setCohort] = useState('全部');
  const { statusSummary = [], byManager = [], keyMetrics = {} } = data;

  const summaryRowsWithTotal = issueStatusRows(statusSummary, cohort);
  const statusTotal = summaryRowsWithTotal[summaryRowsWithTotal.length - 1].count;
  const managerRows = issueManagerRows(byManager, cohort);
  const cohortFilter = cohort === '全部' ? {} : { cohort };

  return (
    <div>
      <DashboardMetricCards
        generatedAt={data.generatedAt}
        metrics={issueMetrics(keyMetrics)}
      />

      {/* ① 异常统计 */}
      <DashboardSection title="异常统计" dimension="异常情况" caption="异常问题数量" summary={statisticSummary(keyMetrics.anomalyCount, '条')} danger={Number(keyMetrics.anomalyCount) > 0}>
      <AnomalyStatsTable module="issue" suppliedRows={data.anomalies?.rows} suppliedTotal={data.anomalies?.totalCount} />
      </DashboardSection>
      <DashboardSection title="问题汇总" dimension="问题状态" caption={`${cohort}问题数量`} summary={statisticSummary(statusTotal, '条')}>

      <Segmented aria-label="问题留存性质分析" value={cohort} onChange={setCohort} options={ISSUE_COHORTS} />
      <p>新增与历史沿用导入的“问题留存性质”；本周关闭统计全部“关闭”状态的问题，不限关闭时间；关闭历史、新增分别按留存性质区分。每个问题编号只保留最新记录；旧状态单列，不映射为关闭。</p>
      {/* ① 问题汇总 */}
      <div className="chart-container" style={{ marginBottom: 16 }}>
        <SectionHeader
          title="问题汇总"
          onExport={() => exportTableToCsv(`问题汇总_${cohort}`,  [
            { title: '问题状态', get: (r: any) => r.status },
            { title: '数量', get: (r: any) => r.count },
          ], summaryRowsWithTotal)}
        />
        <Table tableKey={`issue/status/${cohort}`}
          dataSource={summaryRowsWithTotal}
          columns={[
            { title: '问题状态', dataIndex: 'status', width: 200, render: (value: string) => value === '已解决' ? <strong style={{ color: '#237804' }}>{value}</strong> : value },
            { title: '数量', dataIndex: 'count', align: 'right' as const,
              render: (value: number, row: any) => <DashboardDrilldown value={value} moduleType="issue" metricKey="issue_total" title={`${row.status}问题明细`} filters={row.isSummary ? { ...cohortFilter, showCounts: 1 } : { ...cohortFilter, status: row.status, showCounts: 1 }} strong={row.isSummary || row.status === '关闭'} /> },
          ]}
          pagination={false}
          size="small"
          className="anomaly-detail-table"
          rowClassName={(row: any) => row.isSummary ? 'subtotal-row' : ''}
        />
      </div>

      </DashboardSection>
      {/* ② 问题处理情况 */}
      <DashboardSection title="问题处理情况" dimension="客户经理" caption={`${cohort}问题数量`} summary={statisticSummary(statusTotal, '条')}>
      <Segmented aria-label="问题处理情况留存性质" value={cohort} onChange={setCohort} options={ISSUE_COHORTS} />
      <div className="chart-container">
        <SectionHeader
          title="问题处理情况"
          onExport={() => exportTableToCsv(`问题处理情况_${cohort}`,  [
            { title: '客户经理', get: (r: any) => r.manager },
            { title: '问题来源', get: (r: any) => r.cohort },
            { title: '问题数量', get: (r: any) => r.total },
            ...ISSUE_STATUS_COLS.map((c) => ({ title: c.label, get: (r: any) => r[c.key] })),
          ], managerRows)}
        />
        {managerRows.length > 0 ? (
          <Table tableKey={`issue/managers/${cohort}`}
            dataSource={managerRows}
            columns={[
              { title: '客户经理', dataIndex: 'manager', width: 100, fixed: 'left' as const },
              { title: '问题来源', dataIndex: 'cohort', width: 140 },
              { title: '问题数量', dataIndex: 'total', width: 90, align: 'right' as const,
                render: (value: number, row: any) => <DashboardDrilldown value={value} moduleType="issue" metricKey="issue_total" title={`${row.manager}问题明细`} filters={{ manager: row.manager, cohort: row.cohort, showCounts: 1 }} /> },
              ...ISSUE_STATUS_COLS.map((c) => ({
                title: c.key === 'closed' ? <strong style={{ color: '#237804' }}>{c.label}</strong> : c.label,
                dataIndex: c.key,
                align: 'right' as const,
                render: (value: number, row: any) => <DashboardDrilldown value={value} moduleType="issue" metricKey="issue_total" title={`${row.manager}-${c.label}明细`} filters={{ manager: row.manager, cohort: row.cohort, ...(c.key === 'legacy' ? { legacyStatus: 'true' } : { status: c.label }), showCounts: 1 }} strong={c.key === 'closed'} />,
              })),
            ]}
            pagination={false}
            size="small"
            className="anomaly-detail-table"
            scroll={{ x: 800 }}
          />
        ) : <Empty description="暂无数据" />}
      </div>
      </DashboardSection>
    </div>
  );
};

export default IssuePanel;
