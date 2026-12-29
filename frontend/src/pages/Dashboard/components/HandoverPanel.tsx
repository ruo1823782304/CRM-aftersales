import Table from './DashboardTable';
import React, { useState } from 'react';
import { Empty } from 'antd';
import { DashboardSegmented as Segmented } from './DashboardLabel';
import AnomalyStatsTable from './AnomalyStatsTable';
import SectionHeader from './SectionHeader';
import { exportTableToCsv } from '../utils/exportTable';
import DashboardWorkspace, { WorkspaceMetrics, DashboardSection } from './DashboardWorkspace';
import { visibleStatisticRows, statisticSummary } from '../utils/statistics';
import DashboardDrilldown from './DashboardDrilldown';
import { useDashboardDetail } from './DashboardDetailContext';

const ADJUST_TYPES = ['本周新增', '历史完成'];
const FLOW_STATUSES = ['待处理', '已办结', '已打回'];

export function handoverStatusRows(statusStats: { adjustType?: string; status?: string; projectName?: string; count?: number }[]) {
  const tableRows = ADJUST_TYPES.map(adjustType => {
    const children = FLOW_STATUSES.map(status => {
      const source = statusStats.filter((r: any) => (r.adjustType === '本周新增' ? '本周新增' : '历史完成') === adjustType && r.status === status);
      const projectMap: Record<string, number> = {};
      source.forEach((row: any) => { projectMap[row.projectName || '未填写'] = (projectMap[row.projectName || '未填写'] ?? 0) + (row.count == null ? NaN : Number(row.count)); });
      const projectChildren = adjustType === '本周新增'
        ? Object.entries(projectMap).map(([projectName, count]) => ({ key: `${adjustType}_${status}_${projectName}`, label: projectName, adjustType, flowStatus: status, projectName, count }))
        : undefined;
      return {
        key: `${adjustType}_${status}`,
        label: status,
        adjustType,
        flowStatus: status,
        count: source.reduce((sum: number, row: any) => sum + (row.count == null ? NaN : Number(row.count)), 0),
        children: projectChildren,
      };
    });
    return {
      key: adjustType,
      label: adjustType,
      adjustType,
      count: children.reduce((sum, row) => sum + row.count, 0),
      children,
      isGroup: true,
    };
  });
  return tableRows;
}

export function handoverMetrics(periodStats: Record<string, any[]> = {}) {
  return ['week', 'month', 'year'].map(key => {
    const stats = periodStats?.[key] || [];
    const title = ({ week: '本周', month: '本月', year: '本年' } as Record<string, string>)[key];
    const completed = stats.find((row: any) => row.status === '已办结');
    return { key, label: key === 'week' ? '本周新增项目数' : `${title}到达流程数`, value: stats.reduce((sum: number, row: any) => sum + (row.count == null ? NaN : Number(row.count)), 0), unit: '项',
      note: `已办结 ${statisticSummary(completed ? completed.count : 0, '项')} / 异常 ${statisticSummary(stats.reduce((sum: number, row: any) => sum + (row.anomalyCount == null ? NaN : Number(row.anomalyCount)), 0), '项')}`, detail: { moduleType: 'handover', metricKey: 'handover_period', title, filters: { period: key } } };
  });
}

const HandoverContent: React.FC<{ data: any }> = ({ data }) => {
  const openDetail = useDashboardDetail();
  const [period, setPeriod] = useState('week');
  const { statusStats = [], anomalyByManager = [] } = data;

  // ① 按人异常明细：谁 / 客户 / 项目 / 异常原因
  const anomalyRows = (anomalyByManager || []).map((r: any, i: number) => ({ ...r, key: i }));

  // ② 结项转售后情况（按关注标识 + 流程状态）
  const tableRows = visibleStatisticRows(handoverStatusRows(statusStats), ['count']);

  const periodSource = data.periodStats?.[period] || [];
  const periodRows = visibleStatisticRows(periodSource, ['count', 'anomalyCount']);
  const periodLabel = ({ week: '本周', month: '本月', year: '本年' } as Record<string, string>)[period];
  const periodCompleted = periodSource.find((row: any) => row.status === '已办结');
  return (
    <div>
      <WorkspaceMetrics generatedAt={data.generatedAt} metrics={handoverMetrics(data.periodStats)} />
      <DashboardSection title="结项转售后按周／月／年项目统计" dimension="流程状态" caption={`${periodLabel}已办结`} summary={statisticSummary(periodCompleted ? periodCompleted.count : 0, '项')}>
        <SectionHeader title="结项转售后按周／月／年项目统计" onExport={() => exportTableToCsv('结项期间分析_' + periodLabel, [{ title: '流程状态', get: row => row.status }, { title: '项目数', get: row => row.count }, { title: '异常数', get: row => row.anomalyCount }], periodRows)} />
        <Segmented aria-label="结项期间" value={period} onChange={setPeriod} options={[{ label: '本周', value: 'week' }, { label: '本月', value: 'month' }, { label: '本年', value: 'year' }]} />
        <p>本周按关注标识“本周新增”；本月、本年按流程到达时间归属。完成数为对应范围内当前已办结数。</p>
        <Table<any> tableKey={`handover/period/${period}`} rowKey="status" dataSource={periodRows} pagination={false} size="small" bordered columns={[
          { title: '流程状态', dataIndex: 'status' },
          { title: '项目数', dataIndex: 'count', align: 'right', render: (v, row) => <DashboardDrilldown value={v} moduleType="handover" metricKey="handover_total" title="结项期间明细" filters={{ period, status: row.status }} /> },
          { title: '异常数', dataIndex: 'anomalyCount', align: 'right', render: (v, row) => <DashboardDrilldown value={v} moduleType="handover" metricKey="handover_anomaly" title="结项期间异常明细" filters={{ period, status: row.status }} /> },
        ]} />
        <DashboardDrilldown value="查看本期前历史超期未处理" moduleType="handover" metricKey="handover_total" title="历史超期结项明细" filters={{ period, historicalOverdue: 'true' }} />
      </DashboardSection>
      {/* ① 按人异常明细（异常放上面：谁/客户/项目/异常原因） */}
      <DashboardSection title="结项异常明细（按人）" caption="涉及项目" summary={statisticSummary(data.anomalies.totalCount, '项')} danger={data.anomalies.totalCount > 0}>
        <SectionHeader
          title="结项异常明细（按人）"
          onExport={() => exportTableToCsv('结项异常明细(按人)', [
            { title: '责任人', get: (r: any) => r.responsible },
            { title: '客户名称', get: (r: any) => r.customerName },
            { title: '项目名称', get: (r: any) => r.projectName },
            { title: '异常原因', get: (r: any) => r.situation },
          ], anomalyRows)}
        />
        {anomalyRows.length > 0 ? (
          <Table tableKey="handover/anomaly-managers"
            rowKey="key"
            dataSource={anomalyRows}
            columns={[
              { title: '责任人', dataIndex: 'responsible', width: 110 },
              { title: '客户名称', dataIndex: 'customerName', width: 220 },
              { title: '项目名称', dataIndex: 'projectName', width: 240 },
              {
                title: '异常原因', dataIndex: 'situation', width: 140,
                render: (v: string, r: any) => (
                  <button type="button" className="dashboard-drilldown"
                    onClick={() => openDetail?.({ moduleType: 'handover', metricKey: 'handover_anomaly', title: '结项异常明细', filters: { projectName: r.projectName, customerName: r.customerName, manager: r.responsible } })}
                    title="点击查看结项明细"
                  >
                    {v}
                  </button>
                ),
              },
            ]}
            pagination={false}
            size="small"
            bordered
            className="anomaly-detail-table"
            scroll={{ x: 710 }}
          />
        ) : <Empty description="暂无结项异常" />}
      </DashboardSection>

      {/* ② 异常统计（按情况汇总，可下钻） */}
      <DashboardSection title="异常统计" dimension="异常情况" caption="异常项目" summary={statisticSummary(data.anomalies.totalCount, '项')} danger={data.anomalies.totalCount > 0}>
        <AnomalyStatsTable module="handover" suppliedRows={data.anomalies.rows} suppliedTotal={data.anomalies.totalCount} suppliedCustomerTotal={data.anomalies.totalCustomerCount} />
      </DashboardSection>

      {/* ③ 结项转售后情况（数据统计放下面） */}
      <DashboardSection title="结项转售后情况" dimension="关注分类 / 状态" caption="当前项目" summary={statisticSummary(data.keyMetrics?.totalCount, '项')}>
        <SectionHeader
          title="结项转售后情况"
          onExport={() => exportTableToCsv('结项转售后情况', [
            { title: '分类', get: (r: any) => r.adjustType || r.label },
            { title: '流程状态', get: (r: any) => r.flowStatus || '' },
            { title: '项目名称', get: (r: any) => r.projectName || '' },
            { title: '项目数量', get: (r: any) => r.count },
          ], tableRows.flatMap((row: any) => [row, ...(row.children || []).flatMap((child: any) => [child, ...(child.children || [])])]))}
        />
        <Table tableKey="handover/status"
          rowKey="key"
          dataSource={tableRows}
          columns={[
            { title: '业务分类 / 流程状态 / 项目', dataIndex: 'label', width: 220,
              render: (v: string, r: any) => (r.isGroup ? <span style={{ fontWeight: 700 }}>{v}</span> : v) },
            { title: '项目数量', dataIndex: 'count', align: 'right' as const,
              render: (v: number, r: any) => <DashboardDrilldown value={v} moduleType="handover" metricKey="handover_total" title={`${r.label}结项明细`} filters={{ adjustType: r.adjustType, status: r.flowStatus, projectName: r.projectName }} strong={r.isGroup} /> },
          ]}
          pagination={false}
          size="small"
          bordered
          className="anomaly-detail-table"
          defaultExpandAllRows
          rowClassName={(r: any) => (r.isGroup ? 'subtotal-row' : '')}
        />
      </DashboardSection>
    </div>
  );
};

export default function HandoverPanel() {
  return <DashboardWorkspace moduleType="handover" label="结项转售后">{data => <HandoverContent data={data} />}</DashboardWorkspace>;
}
