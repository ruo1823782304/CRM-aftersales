import Table from './DashboardTable';
import React, { useState } from 'react';
import { Button } from '@douyinfe/semi-ui';
import { DashboardSegmented as Segmented } from './DashboardLabel';
import type { DashboardMetric } from './DashboardMetricCards';
import DashboardWorkspace, { WorkspaceMetrics as DashboardMetricCards, DashboardSection } from './DashboardWorkspace';
import { statisticSummary, visibleStatisticRows } from '../utils/statistics';
import DashboardDrilldown from './DashboardDrilldown';
import AnomalyStatsTable from './AnomalyStatsTable';
import SectionHeader from './SectionHeader';
import { useDashboardDetail } from './DashboardDetailContext';
import { exportTableToCsv } from '../utils/exportTable';
import DashboardLabel from './DashboardLabel';

const num = (value: any) => Number(value) || 0;
export const patchPeriods = [
  { key: 'week', title: '本周' }, { key: 'month', title: '本月' }, { key: 'year', title: '本年' },
];
export const patchTaskColumns = patchPeriods.flatMap(period => [
  { key: `${period.key}ShouldPush`, title: `${period.title}应推（任务）`, period: period.key, pushStatus: undefined },
  { key: `${period.key}Pushed`, title: `${period.title}已推（任务）`, period: period.key, pushStatus: 'pushed' },
  { key: `${period.key}NotPushed`, title: `${period.title}未推（任务）`, period: period.key, pushStatus: 'not_pushed' },
]);
export const patchPushColumns = patchTaskColumns.filter(column => column.pushStatus !== 'pushed').map(column => ({
  ...column, title: column.title.replace('应推（任务）', '应推送（任务）').replace('未推（任务）', '未推送（任务，不含确认不推送）'),
}));

export const patchCompletionRate = (row: any, period = 'year') => num(row[`${period}ShouldPush`]) > 0
  ? `${(num(row[`${period}Pushed`]) / num(row[`${period}ShouldPush`]) * 100).toFixed(1)}%` : '-';

export function patchMetrics(totals: any = {}): DashboardMetric[] {
  return patchPeriods.map(({ key, title }) => ({
    key, label: `${title}补丁推送`, value: num(totals[`${key}ShouldCustomers`]), unit: '个客户',
    note: `${num(totals[`${key}ProductCount`])} 个产品 / ${num(totals[`${key}PatchCount`])} 个补丁；应推 ${num(totals[`${key}ShouldPush`])} 项，已推 ${num(totals[`${key}Pushed`])} 项（${num(totals[`${key}PushedCustomers`])} 个客户）`,
  }));
}

export function patchPeriodNote(data: any, period?: string): string {
  return `${patchPeriods.filter(item => !period || item.key === period).map(({ key, title }) => `${title}：${data.periodRanges?.[key] || '日期范围未返回'}`).join('；')}。按下发通知时间（空时取创建时间）归属；确认不推送不计应推、未推。客户数按期间去重，表格任务数按实际记录计；未填版本号不计补丁数，可查看任务明细。`;
}

export function patchVersionRows(data: any): any[] {
  const versions = data.versionStats || [];
  // ponytail: 模块只有少量固定大类，逐组筛选版本；大类显著增多时改为一次 Map 分组。
  const rows = (data.patchModuleStats || []).map((row: any) => {
    const children = versions.filter((version: any) => version.productModule === row.productModule).map((version: any) => ({
      ...version, key: `${row.productModule}-${version.patchVersion}`, label: version.patchVersion,
    }));
    return {
      ...row, key: `module-${row.productModule}`, label: row.productModule, isGroup: true,
      children, patchVersionCount: children.filter((child: any) => child.patchVersion && child.patchVersion !== '未填写').length,
    };
  });
  return [...rows, { ...data.periodTotals, key: 'summary', label: '汇总', isSummary: true,
    patchVersionCount: new Set(versions.filter((row: any) => row.patchVersion && row.patchVersion !== '未填写').map((row: any) => row.patchVersion)).size,
  }];
}

export function patchCustomerRows(data: any): any[] {
  return [...(data.customerStats || []).map((row: any) => ({ ...row, key: `customer-${row.customerName}`, label: row.customerName })),
    { ...data.periodTotals, key: 'summary', label: '合计', isSummary: true }];
}

export function patchRowFilters(row: any) {
  return { productModule: row.productModule, patchVersion: row.patchVersion, customerName: row.customerName };
}

const PatchPanel: React.FC = () => <DashboardWorkspace moduleType="patch" label="补丁推送">{data => <PatchContent data={data} />}</DashboardWorkspace>;

const PatchContent: React.FC<{ data: any }> = ({ data }) => {
  const openDetail = useDashboardDetail();
  const [period, setPeriod] = useState('week');
  const [pagination, setPagination] = useState({ current: 1, pageSize: 20 });
  const [dimension, setDimension] = useState<'customer' | 'patch' | 'execution'>('customer');
  const periodTitle = patchPeriods.find(item => item.key === period)?.title;
  const periodFields = ['ShouldPush', 'Pushed', 'NotPushed', 'PatchCount', 'ShouldCustomers', 'ProductCount'].map(field => `${period}${field}`);
  const customers = visibleStatisticRows(patchCustomerRows(data), periodFields);
  const rows = dimension === 'execution' ? customers : visibleStatisticRows(patchVersionRows(data), periodFields)
    .map(row => ({ ...row, patchVersionCount: row[`${period}PatchCount`] }));
  const periodLink = (value: any, row: any, period: string, pushStatus?: string, groupBy: 'customer' | 'patch' | 'raw' = 'raw') => (
    <DashboardDrilldown value={value} moduleType="patch" metricKey="patch_period"
      groupBy={groupBy}
      title={`${row.label} · ${patchPeriods.find(item => item.key === period)?.title} · ${pushStatus === 'pushed' ? '已推送' : pushStatus === 'not_pushed' ? '未推送' : '应推送'}任务明细`}
      filters={{ ...patchRowFilters(row), period, pushStatus }} strong={row.isGroup || row.isSummary} />
  );
  const taskColumns = patchTaskColumns.filter(column => column.period === period).map(({ key, title, period, pushStatus }) => ({
    title, dataIndex: key, key, width: 145, align: 'right' as const,
    render: (value: any, row: any) => periodLink(value, row, period, pushStatus),
  }));
  const patchColumns = patchPeriods.filter(item => item.key === period).map(({ key, title }) => ({
    title: `${title}应推送（补丁）`, dataIndex: `${key}PatchCount`, key: `${key}PatchCount`, width: 190, align: 'right' as const,
    render: (value: any, row: any) => periodLink(value, row, key, undefined, 'patch'),
  }));
  const pushColumns = patchPushColumns.filter(column => column.period === period).map(({ key, title, period, pushStatus }) => ({
    title, dataIndex: key, key, width: 190, align: 'right' as const,
    render: (value: any, row: any) => periodLink(value, row, period, pushStatus),
  }));
  const versionColumns = dimension === 'patch' ? patchColumns : [...pushColumns,
    { title: `${periodTitle}完成率`, dataIndex: 'completionRate', key: 'completionRate', width: 110, align: 'right' as const,
      render: (_value: any, row: any) => patchCompletionRate(row, period) }];
  const exportRows = (name: string, firstTitle: string, columns: { title: string; key: string }[], source: any[]) =>
    exportTableToCsv(name, [{ title: firstTitle, get: row => row.label },
      ...columns.map(column => ({ title: column.title, type: column.key === 'completionRate' ? 'percent' as const : 'auto' as const, get: (row: any) => column.key === 'completionRate' ? patchCompletionRate(row, period) : row[column.key] }))], source);

  return <div>
    <DashboardMetricCards generatedAt={data.generatedAt} metrics={patchMetrics(data.periodTotals).map(metric => ({ ...metric, detail: { moduleType: 'patch', metricKey: 'patch_period', title: metric.label, filters: { period: metric.key } } }))} />
    <DashboardSection title="补丁推送按周／月／年分类统计" dimension="产品模块" caption={`${periodTitle}应推任务数`} summary={statisticSummary(data.periodTotals[`${period}ShouldPush`], '项')}>
    <div className="chart-container" style={{ marginBottom: 16 }}>
      <SectionHeader title="补丁推送按周／月／年分类统计" />
      <Segmented aria-label="补丁推送期间" value={period} onChange={setPeriod} options={patchPeriods.map(item => ({ label: item.title, value: item.key }))} />
      <Table tableKey={`patch/period/${period}`} rowKey="productModule" size="small" bordered pagination={false}
        dataSource={visibleStatisticRows(data.patchModuleStats || [], periodFields)}
        columns={[{ title: '产品模块', dataIndex: 'productModule' },
          ...[{ field: 'PatchCount', label: '补丁数' }, { field: 'ShouldCustomers', label: '应推客户数' }, { field: 'ShouldPush', label: '应推任务数' }, { field: 'Pushed', label: '已推任务数', pushStatus: 'pushed' }, { field: 'NotPushed', label: '未推任务数', pushStatus: 'not_pushed' }].map(item => ({
            title: item.label, key: item.field, align: 'right' as const,
            render: (_: any, row: any) => periodLink(row[`${period}${item.field}`], { ...row, label: row.productModule }, period, item.pushStatus,
              item.field === 'ShouldCustomers' ? 'customer' : item.field === 'PatchCount' ? 'patch' : 'raw'),
          }))]} />
    </div>
    <p><DashboardLabel>{patchPeriodNote(data, period)}</DashboardLabel></p>
    <Button theme="borderless" onClick={() => openDetail?.({ moduleType: 'patch', metricKey: 'patch_no_push', title: '确认不推送任务明细（全部期间）' })}>查看确认不推送记录 →</Button>

    </DashboardSection>
    <DashboardSection title="补丁推送按周／月／年任务统计" dimension={dimension === 'customer' ? '推送任务' : dimension === 'patch' ? '补丁版本' : '具体客户'} caption={`${periodTitle}未推任务数`} summary={statisticSummary(data.periodTotals[`${period}NotPushed`], '项')}>
    <div className="chart-container" style={{ marginBottom: 16 }}>
      <Segmented aria-label="补丁统计期间" value={period} onChange={setPeriod} options={patchPeriods.map(item => ({ label: item.title, value: item.key }))} />
      <SectionHeader title="补丁推送按周／月／年任务统计"
        onExport={() => exportRows(`补丁统计_${periodTitle}_${dimension === 'customer' ? '按推送任务维度统计' : dimension === 'patch' ? '按补丁发版情况统计' : '按具体客户统计'}`,
          dimension === 'execution' ? '客户名称' : '模块大类／补丁版本号', dimension === 'execution' ? taskColumns : versionColumns,
          rows.flatMap(row => [row, ...(row.children || []).map((child: any) => ({ ...child, label: `${row.label} / ${child.label}` }))]))} />
      <div style={{ marginBottom: 12, overflowX: 'auto' }}>
        <Segmented aria-label="补丁统计维度" value={dimension}
          options={[{ label: '按推送任务维度统计', value: 'customer' }, { label: '按补丁发版情况统计', value: 'patch' }, { label: '按具体客户统计', value: 'execution' }]}
          onChange={value => setDimension(value as typeof dimension)} />
      </div>
      {dimension !== 'execution' ? <Table tableKey={`patch/version/${dimension}/${period}`} rowKey="key" dataSource={rows} pagination={false} size="small" bordered
        className="anomaly-detail-table dashboard-patch-version-table"
        rowClassName={row => row.isGroup || row.isSummary ? 'subtotal-row' : ''}
        expandable={{ indentSize: 0 }} scroll={{ x: dimension === 'customer' ? 950 : 530 }}
        columns={[{ title: '模块大类／补丁版本号', dataIndex: 'label', key: 'label', width: 340, fixed: 'left' as const,
          render: (value: string, row: any) => <div className="dashboard-patch-version-label" title={value}>{value}
            {(row.isGroup || row.isSummary) && <span className="dashboard-patch-version-count">{row.patchVersionCount} 个补丁版本</span>}
          </div> }, ...versionColumns]} />
      : <Table tableKey={`patch/customer-execution/${period}`} rowKey="key" dataSource={customers.slice(0, -1)} size="small" bordered className="anomaly-detail-table"
        pagination={{ ...pagination, onChange: (current, pageSize) => setPagination({ current, pageSize }), showSizeChanger: true, pageSizeOptions: [20, 50, 100], showTotal: total => `共 ${total} 个客户` }}
        scroll={{ x: 790 }} columns={[{ title: '客户名称', dataIndex: 'label', key: 'label', width: 340, fixed: 'left' as const }, ...taskColumns]}
        summary={() => <Table.Summary fixed><Table.Summary.Row className="subtotal-row">
          <Table.Summary.Cell index={0}>合计</Table.Summary.Cell>
          {patchTaskColumns.filter(column => column.period === period).map((column, index) => <Table.Summary.Cell key={column.key} index={index + 1} align="right">
            {periodLink(data.periodTotals[column.key], customers[customers.length - 1], column.period, column.pushStatus)}
          </Table.Summary.Cell>)}
        </Table.Summary.Row></Table.Summary>} />}
    </div>
    </DashboardSection>
    <DashboardSection title="异常统计" dimension="异常分类" caption="异常推送任务数" summary={statisticSummary(data.anomalies?.totalCount, '项')} danger={Number(data.anomalies?.totalCount) > 0}>
    <AnomalyStatsTable module="patch" suppliedRows={data.anomalies?.rows} suppliedTotal={data.anomalies?.totalCount} suppliedCustomerTotal={data.anomalies?.totalCustomerCount} />
    </DashboardSection>
  </div>;
};

export default PatchPanel;
