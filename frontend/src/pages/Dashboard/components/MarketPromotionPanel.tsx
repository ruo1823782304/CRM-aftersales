import React, { useState } from 'react';
import { DashboardSegmented as Segmented } from './DashboardLabel';
import DashboardWorkspace, { DashboardSection, WorkspaceMetrics } from './DashboardWorkspace';
import ContractDataTable from './ContractDataTable';
import DashboardDrilldown from './DashboardDrilldown';
import SectionHeader from './SectionHeader';
import { exportTableToCsv } from '../utils/exportTable';
import MarketResearchPivot from './MarketResearchPivot';

export const MARKET_PERIODS = [
  { key: 'all', label: '全部' }, { key: 'week', label: '本周' },
  { key: 'month', label: '本月' }, { key: 'year', label: '本年' },
];

export function marketPromotionRows(source: any[]) {
  const nodes = new Map<string, any>();
  const dimensions = ['taskName', 'serviceManager', 'customerName'];
  for (const row of source) {
    const path = dimensions.filter(field => row[field] !== undefined).map(field => row[field]);
    const key = JSON.stringify(path);
    nodes.set(key, { ...row, key, label: path[path.length - 1] || '未填写' });
  }
  const roots: any[] = [];
  for (const [key, row] of nodes) {
    const path = JSON.parse(key);
    if (path.length === 1) roots.push(row);
    else {
      const parent = nodes.get(JSON.stringify(path.slice(0, -1)));
      if (parent) (parent.children ||= []).push(row);
    }
  }
  return roots;
}

export function marketPromotionMetrics(periods: any[]) {
  const all = periods.find(row => row.period === 'all') || {};
  return [
    { key: 'tasks', label: '任务数', value: all.taskCount, unit: '个', detail: { moduleType: 'market_promotion', metricKey: 'market_promotion_products', title: '市场调研任务', filters: { period: 'all' } } },
    { key: 'managers', label: '客户经理数', value: all.managerCount, unit: '人', detail: { moduleType: 'market_promotion', metricKey: 'market_research_managers', title: '市场调研客户经理', filters: { period: 'all' } } },
    { key: 'institutions', label: '机构数', value: all.customerCount, unit: '个', detail: { moduleType: 'market_promotion', metricKey: 'market_promotion_customers', title: '市场调研机构', filters: { period: 'all' } } },
    { key: 'records', label: '调研记录数', value: all.recordCount, unit: '条', detail: { moduleType: 'market_promotion', metricKey: 'market_research_records', title: '市场调研记录', filters: { period: 'all' } } },
  ];
}

function MarketPromotionContent({ data }: { data: any }) {
  const [period, setPeriod] = useState('all');
  const source = data.analysisStats.filter((row: any) => row.period === period);
  const total = data.periodStats.find((row: any) => row.period === period) || {};
  const rows = [...marketPromotionRows(source), { ...total, key: 'total', label: '合计', isSummary: true }];
  const filters = (row: any) => ({ period, taskName: row.taskName,
    serviceManager: row.serviceManager, customerName: row.customerName });
  const columns = [
    { key: 'label', dataIndex: 'label', title: '任务名称 / 客户经理 / 机构名称', width: 350 },
    ...[{ key: 'taskCount', title: '任务数' }, { key: 'managerCount', title: '客户经理数' }, { key: 'customerCount', title: '机构数' }, { key: 'recordCount', title: '调研记录数' }].map(field => ({
      ...field, dataIndex: field.key, width: 130, align: 'right',
      render: (value: number, row: any) => <DashboardDrilldown value={value} moduleType="market_promotion"
        groupBy={field.key === 'customerCount' ? 'customer' : 'raw'}
        metricKey="market_promotion_followup" title={`市场调研推广 · ${row.label}明细`} filters={filters(row)} strong={row.isSummary} />,
    })),
  ];
  return <>
    <WorkspaceMetrics generatedAt={data.generatedAt} metrics={marketPromotionMetrics(data.periodStats)} />
    <DashboardSection title="市场调研推广任务统计" dimension="任务／客户经理／机构" caption="全部机构 / 调研记录"
      summary={`${data.keyMetrics.customerCount} 个 / ${data.keyMetrics.recordCount} 条`}>
      <SectionHeader title="市场调研推广任务统计" onExport={() => exportTableToCsv(`市场调研推广_${period}`, [
        { title: '任务名称', get: row => row.taskName }, { title: '客户经理', get: row => row.serviceManager },
        { title: '客户名称（机构名称）', get: row => row.customerName },
        ...columns.slice(1).map(column => ({ title: column.title, get: (row: any) => row[column.dataIndex] })),
      ], [...source, total])} />
      <Segmented aria-label="市场调研推广统计期间" value={period} onChange={value => setPeriod(String(value))} options={MARKET_PERIODS.map(item => ({ value: item.key, label: item.label }))} />
      <p>按任务名称展开客户经理与机构，各层独立去重。期间按每条记录下发或新增纳入任务的时间统计；追加名单使用当次下发时间。
        本周为最近周五之前7天，本月为当前自然月，本年按顶部所选年度。历史下发时间未知的记录仅计入“全部”。</p>
      <ContractDataTable key={`${period}:${data.generatedAt}`} tableKey={`crm_market_promotion_dashboard:${period}`} columns={columns} rows={rows} />
    </DashboardSection>
    <p>任务看板的期间沿用名单下发时间，展示这些名单当前的反馈情况；不表示本周或本月实际完成量。不同业务指标不跨任务相加。</p>
    {(data.taskAnalysis || []).filter((task: any) => task.period === period).map((task: any) => <DashboardSection key={task.taskId}
      title={task.name} caption={`${task.status} · 名单记录`} summary={`${task.recordCount} 条`} dimension="任务透视分析" compact>
      <MarketResearchPivot taskId={task.taskId} period={period} generatedAt={data.generatedAt} />
    </DashboardSection>)}
  </>;
}

export default function MarketPromotionPanel() {
  return <DashboardWorkspace moduleType="market_promotion" label="市场调研推广">
    {data => <MarketPromotionContent data={data} />}
  </DashboardWorkspace>;
}
