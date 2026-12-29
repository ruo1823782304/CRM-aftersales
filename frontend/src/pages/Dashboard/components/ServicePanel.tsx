import Table from './DashboardTable';
import React, { useState } from 'react';
import { DashboardSegmented as Segmented } from './DashboardLabel';
import DashboardWorkspace, { WorkspaceMetrics as DashboardMetricCards, DashboardSection } from './DashboardWorkspace';
import { statisticSummary, visibleStatisticRows } from '../utils/statistics';
import DashboardDrilldown from './DashboardDrilldown';
import SectionHeader from './SectionHeader';
import { exportTableToCsv } from '../utils/exportTable';

const num = (value: any) => Number(value) || 0;
const SERVICE_ORDER = ['回访', '巡检', '问题追踪记录表', '服务报告'];

const ServicePanel: React.FC = () => <DashboardWorkspace moduleType="service" label="客户关怀">{data => <ServiceContent data={data} />}</DashboardWorkspace>;

const ServiceContent: React.FC<{ data: any }> = ({ data }) => {
  const [period, setPeriod] = useState('week');
  const [forecastView, setForecastView] = useState('nextWeekForecast');
  const weekPlanAvailable = Number(data.weekSubmissionCount) > 0;
  const forecastTitle = ({ nextWeekForecast: '下周预测', nextMonthForecast: '下月预测', quarterForecast: '本季预测' } as Record<string, string>)[forecastView];
  const moduleMap: Record<string, any> = {};
  (data.moduleStats || []).forEach((row: any) => { moduleMap[row.serviceType] = row; });
  const moduleRows = [...new Set([...SERVICE_ORDER, ...Object.keys(moduleMap)])].map((serviceType) => ({
    key: serviceType, serviceType,
    nextWeekForecast: moduleMap[serviceType] ? Number(moduleMap[serviceType].nextWeekForecast ?? NaN) : 0,
    nextMonthForecast: moduleMap[serviceType] ? Number(moduleMap[serviceType].nextMonthForecast ?? NaN) : 0,
    quarterForecast: moduleMap[serviceType] ? Number(moduleMap[serviceType].quarterForecast ?? NaN) : 0,
  }));
  const periodMap = new Map((data.periodStats?.[period] || []).map((row: any) => [row.serviceType, row]));
  const periodRows = visibleStatisticRows([...new Set([...SERVICE_ORDER, ...periodMap.keys() as Iterable<string>])].map(serviceType => ({ key: serviceType, serviceType, ...(periodMap.get(serviceType) as any || { expected: 0, completed: 0, pending: 0, backlog: 0 }), ...(period === 'week' && !weekPlanAvailable ? { expected: null, pending: null } : {}) })), ['expected', 'completed', 'pending', 'backlog']);
  const periodTitle = ({ week: '本周', month: '本月', quarter: '本季', year: '本年' } as Record<string, string>)[period];
  const rate = (row: any) => num(row.expected) ? (num(row.completed) / num(row.expected) * 100).toFixed(1) + '%' : '-';
  const managerRows = visibleStatisticRows((data.progressByManager || []).map((row: any, index: number) => ({ ...row, key: index })), ['customerCount', 'expectedTaskCount', 'doneTaskCount', 'pendingTaskCount', 'overduePending', 'visitOverdue', 'inspectionOverdue', 'issueTrackingOverdue', 'serviceReportOverdue']);
  const forecastRows = visibleStatisticRows(moduleRows, [forecastView]);
  const forecastTotal = moduleRows.reduce((sum, row) => sum + Number((row as any)[forecastView]), 0);
  const pendingTotal = periodRows.reduce((sum, row) => sum + (row.pending == null ? NaN : Number(row.pending)), 0);
  const overdueTotal = managerRows.reduce((sum, row) => sum + (row.overduePending == null ? NaN : Number(row.overduePending)), 0);

  const taskLink = (value: number, row: any, taskMetric: string, label: string) => (
    <DashboardDrilldown value={value} moduleType="service" metricKey={taskMetric === 'backlog' ? 'service_backlog' : ['expected', 'completed', 'pending'].includes(taskMetric) ? 'service_period' : 'service_tasks'} title={`${row.serviceType}${label}任务明细`} filters={{ serviceType: row.serviceType, taskMetric, period }} />
  );
  const managerLink = (value: number, row: any, managerMetric?: string, serviceType?: string, customer = false) => (
    <DashboardDrilldown value={value} moduleType="service" groupBy={customer ? 'customer' : 'raw'} metricKey="service_tasks" title={`${row.responsible}客户关怀任务明细`} filters={{ manager: row.responsible, managerMetric, serviceType, planYear: new Date().getFullYear() }} />
  );

  return (
    <div>
        <DashboardMetricCards generatedAt={data.generatedAt} metrics={['week', 'month', 'year'].map(key => {
          const totals = (data.periodStats[key] || []).reduce((acc: any, row: any) => ({ expected: acc.expected + num(row.expected), completed: acc.completed + num(row.completed) }), { expected: 0, completed: 0 });
          const title = ({ week: '本周', month: '本月', year: '本年' } as Record<string, string>)[key];
          return { key, label: `${title}应完成任务`, value: key === 'week' && !weekPlanAvailable ? null : totals.expected, unit: '项', note: `${key === 'week' && !weekPlanAvailable ? '周期首日无提交快照；' : ''}已完成 ${totals.completed} 项`, detail: { moduleType: 'service', metricKey: 'service_period', title: `${title}应完成任务`, filters: { period: key } } };
        })} />

      <DashboardSection title="客户关怀按周／月／季／年任务统计" dimension="服务模块" caption={`${periodTitle}待完成任务数`} summary={statisticSummary(pendingTotal, '项')}>
      <div className="chart-container" style={{ marginBottom: 16 }}>
        <SectionHeader title="客户关怀按周／月／季／年任务统计" onExport={() => exportTableToCsv('客户关怀模块统计_' + periodTitle, [
          { title: '服务模块', get: row => row.serviceType },
          { title: '应完成', get: row => row.expected }, { title: '已完成', get: row => row.completed },
          { title: '待完成', get: row => row.pending }, { title: '历史积压', get: row => row.backlog }, { title: '完成率', type: 'percent', get: rate },
        ], periodRows)} />
        <div style={{ marginBottom: 12, overflowX: 'auto' }}>
          <Segmented aria-label="客户关怀统计期间" value={period} onChange={setPeriod}
            options={[{ label: '本周', value: 'week' }, { label: '本月', value: 'month' }, { label: '本季', value: 'quarter' }, { label: '本年', value: 'year' }]} />
        </div>
        <p className="dashboard-metric-meta">本周为最近周五之前的周五至周四。应完成取周期首日最后一次成功提交、预计完成时间落在该周期的计划；已完成独立取当前关注标识“本周新增”，不限完成日期。{weekPlanAvailable ? `周期首日已留存${data.weekSubmissionCount}人的提交快照，仅统计已留存的计划。` : '周期首日无提交快照，无法还原应完成数。'}月、季、年仍按截止日期（未填时取预计完成时间或计划月份月末）；历史积压单独列示。</p>
        <Table tableKey={`service/periods/${period}`} rowKey="key" dataSource={periodRows} pagination={false} size="small" bordered
          className="anomaly-detail-table" columns={[
            { title: '服务模块', dataIndex: 'serviceType', width: 180 },
            { title: '应完成', dataIndex: 'expected', align: 'right', render: (v, r) => period === 'week' && !weekPlanAvailable ? '无快照' : taskLink(v, r, 'expected', '应完成') },
            { title: '已完成', dataIndex: 'completed', align: 'right', render: (v, r) => taskLink(v, r, 'completed', '已完成') },
            { title: '待完成', dataIndex: 'pending', align: 'right', render: (v, r) => period === 'week' && !weekPlanAvailable ? '无快照' : taskLink(v, r, 'pending', '待完成') },
            { title: '历史积压', dataIndex: 'backlog', align: 'right', render: (v, r) => taskLink(v, r, 'backlog', '历史积压') },
            { title: '完成率', key: 'completionRate', align: 'right', render: (_, r) => rate(r) },
          ]} />
      </div>
      </DashboardSection>
      <DashboardSection title="客户关怀下周／下月／本季任务预测" dimension="服务模块" caption={`${forecastTitle}任务数`} summary={statisticSummary(forecastTotal, '项')}>
      <div className="chart-container" style={{ marginBottom: 16 }}>
        <SectionHeader title="客户关怀下周／下月／本季任务预测" onExport={() => exportTableToCsv(`客户关怀_${forecastTitle}`, [
          { title: '服务模块', get: row => row.serviceType }, { title: forecastTitle + '任务数', get: row => row[forecastView] },
        ], forecastRows)} />
        <Segmented aria-label="客户关怀预测期间" value={forecastView} onChange={setForecastView}
          options={[{ label: '下周预测', value: 'nextWeekForecast' }, { label: '下月预测', value: 'nextMonthForecast' }, { label: '本季预测', value: 'quarterForecast' }]} />
        <Table tableKey={`service/forecast/${forecastView}`} rowKey="key" dataSource={forecastRows} pagination={false} size="small" bordered
          className="anomaly-detail-table" columns={[
            { title: '服务模块', dataIndex: 'serviceType', width: 180 },
            { title: forecastTitle + '任务数', dataIndex: forecastView, align: 'right', render: (v, r) => taskLink(v, r, forecastView, forecastTitle) },
          ]} />
      </div>
      </DashboardSection>
      <DashboardSection title="按责任人统计" caption="本年超期待完成任务数" summary={statisticSummary(overdueTotal, '项')} danger={overdueTotal > 0}>
      <div className="chart-container" style={{ marginBottom: 16 }}>
        <SectionHeader
          title="按责任人统计"
          onExport={() => exportTableToCsv('客户关怀责任人统计', [
            { title: '责任人', get: (row: any) => row.responsible }, { title: '客户数', get: (row: any) => row.customerCount },
            { title: '应完成任务数', get: (row: any) => row.expectedTaskCount }, { title: '已完成任务数', get: (row: any) => row.doneTaskCount },
            { title: '待完成任务数', get: (row: any) => row.pendingTaskCount }, { title: '超期待完成任务数', get: (row: any) => row.overduePending },
            { title: '回访超期', get: (row: any) => row.visitOverdue }, { title: '巡检超期', get: (row: any) => row.inspectionOverdue },
            { title: '问题追踪超期', get: (row: any) => row.issueTrackingOverdue }, { title: '服务报告超期', get: (row: any) => row.serviceReportOverdue },
          ], managerRows)}
        />
        <Table tableKey="service/managers"
          rowKey="key"
          dataSource={managerRows}
          pagination={false}
          size="small"
          className="anomaly-detail-table"
          scroll={{ x: 1200 }}
          columns={[
            { title: '责任人', dataIndex: 'responsible', width: 100, fixed: 'left' as const },
            { title: '客户数', dataIndex: 'customerCount', align: 'right' as const, render: (v: number, r: any) => managerLink(v, r, undefined, undefined, true) },
            { title: '应完成任务数', dataIndex: 'expectedTaskCount', align: 'right' as const, render: (v: number, r: any) => managerLink(v, r) },
            { title: '已完成任务数', dataIndex: 'doneTaskCount', align: 'right' as const, render: (v: number, r: any) => managerLink(v, r, 'done') },
            { title: '待完成任务数', dataIndex: 'pendingTaskCount', align: 'right' as const, render: (v: number, r: any) => managerLink(v, r, 'pending') },
            { title: '超期待完成任务数', dataIndex: 'overduePending', align: 'right' as const, render: (v: number, r: any) => managerLink(v, r, 'overdue') },
            { title: '回访超期', dataIndex: 'visitOverdue', align: 'right' as const, render: (v: number, r: any) => managerLink(v, r, 'overdue', '回访') },
            { title: '巡检超期', dataIndex: 'inspectionOverdue', align: 'right' as const, render: (v: number, r: any) => managerLink(v, r, 'overdue', '巡检') },
            { title: '问题追踪超期', dataIndex: 'issueTrackingOverdue', align: 'right' as const, render: (v: number, r: any) => managerLink(v, r, 'overdue', '问题追踪记录表') },
            { title: '服务报告超期', dataIndex: 'serviceReportOverdue', align: 'right' as const, render: (v: number, r: any) => managerLink(v, r, 'overdue', '服务报告') },
          ]}
        />
      </div>
      </DashboardSection>
    </div>
  );
};

export default ServicePanel;
