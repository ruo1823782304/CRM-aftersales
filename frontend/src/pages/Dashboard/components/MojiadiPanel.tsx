import Table from './DashboardTable';
import React, { useMemo, useState } from 'react';
import { DashboardSegmented as Segmented } from './DashboardLabel';
import SectionHeader from './SectionHeader';
import { exportTableToCsv } from '../utils/exportTable';
import { type DashboardMetric } from './DashboardMetricCards';
import DashboardWorkspace, { WorkspaceMetrics, DashboardSection } from './DashboardWorkspace';
import { visibleStatisticRows, statisticSummary } from '../utils/statistics';
import DashboardDrilldown from './DashboardDrilldown';
import { useDashboardDetail } from './DashboardDetailContext';
import MojiadiAdjustmentTable from './MojiadiAdjustmentTable';

export function mojiadiMetrics(stats: Record<string, unknown>[]): DashboardMetric[] {
  return [
    { key: 'week', label: '本周', field: 'thisWeek' },
    { key: 'month', label: '本月', field: 'thisMonth' },
    { key: 'year', label: '本年', field: 'thisYear' },
  ].map(item => {
    const counts = ['新增数据', '历史数据修正', '删除数据'].map(type => stats.filter(row => row.maintainType === type)
      .reduce((sum, row) => sum + (row[item.field] == null ? NaN : Number(row[item.field])), 0));
    return {
      key: item.key, label: `${item.label}修改`, value: counts.reduce((sum, count) => sum + count, 0), unit: '条',
      note: ['新增', '修改', '删除'].map((label, index) => `${item.label}修改-${label} ${Number.isFinite(counts[index]) ? counts[index] : '—'} 条`).join('\n'),
      detail: { moduleType: 'mojiadi', metricKey: 'mojiadi_period', title: `摸家底${item.label}修改明细`, filters: { period: item.key } },
    };
  });
}

const MojiadiContent: React.FC<{ data: any }> = ({ data }) => {
  const openDetail = useDashboardDetail();
  const [period, setPeriod] = useState('week');
  const [maintainType, setMaintainType] = useState('');
  const [view, setView] = useState('按客户经理统计');
  const periodLabel = ({ week: '本周', month: '本月', year: '本年' } as Record<string, string>)[period];
  const periodField = ({ week: 'thisWeek', month: 'thisMonth', year: 'thisYear' } as Record<string, string>)[period];
  const adjustmentTotal = data.adjustmentStats.filter((row: any) => !maintainType || (maintainType === 'changed' ? row.maintainType !== '新增数据' : row.maintainType === maintainType))
    .reduce((sum: number, row: any) => sum + (row[periodField] == null ? NaN : Number(row[periodField])), 0);
  const rows = useMemo(() => {
    const source = (data?.managerStats || []).map((row: any, index: number) => ({
      key: row.serviceManager || index,
      serviceManager: row.serviceManager || '未填写',
      thisWeek: row.thisWeek,
      thisMonth: row.thisMonth,
      thisYear: row.thisYear,
      totalCount: row.totalCount,
      isSummary: false,
    }));
    const total = data.keyMetrics;
    return [
      ...visibleStatisticRows(source, ['thisWeek', 'thisMonth', 'thisYear', 'totalCount']),
      { key: 'total', serviceManager: '总计', ...total, isSummary: true },
    ];
  }, [data]);

  const viewSelector = <Segmented options={['按客户经理统计', '按调整类型统计']} value={view} onChange={setView} />;

  return (
    <div>
      <WorkspaceMetrics generatedAt={data.generatedAt} metrics={mojiadiMetrics(data.adjustmentStats || [])} />
      <DashboardSection title={view === '按客户经理统计' ? '摸家底统计' : '摸家底按周／月／年调整统计'} dimension={view === '按客户经理统计' ? '客户经理' : '调整类型'} caption={view === '按客户经理统计' ? '当前数据总量' : `${periodLabel}${maintainType === 'changed' ? '修改/删除' : maintainType || '全部调整'}`} summary={statisticSummary(view === '按客户经理统计' ? data.keyMetrics.totalCount : adjustmentTotal, '条')}>
      {viewSelector}
      {view === '按调整类型统计' && <div className="contract-classification-controls">
      <Segmented aria-label="摸家底调整期间" value={period} onChange={value => { setPeriod(value); setView('按调整类型统计'); }} options={[{ label: '本周', value: 'week' }, { label: '本月', value: 'month' }, { label: '本年', value: 'year' }]} />
      <Segmented aria-label="摸家底调整性质" value={maintainType} onChange={value => { setMaintainType(value); setView('按调整类型统计'); }} options={[{ label: '全部调整', value: '' }, { label: '新增数据', value: '新增数据' }, { label: '修改/删除', value: 'changed' }]} />
      </div>}
      {view === '按调整类型统计' ? (
        <MojiadiAdjustmentTable activePeriod={period} maintainType={maintainType} heading="摸家底按周／月／年调整统计" stats={data.adjustmentStats || []} onDetail={(title, filters) =>
          openDetail?.({ moduleType: 'mojiadi', metricKey: 'mojiadi_adjustments', title, filters })} />
      ) : <>
      <SectionHeader
        title="按客户经理统计"
        onExport={() => exportTableToCsv('摸家底客户经理统计', [
          { title: '客户经理', get: (r: any) => r.serviceManager },
          { title: '本周新增', get: (r: any) => r.thisWeek },
          { title: '本月修改', get: (r: any) => r.thisMonth },
          { title: '本年修改', get: (r: any) => r.thisYear },
          { title: '合计', get: (r: any) => r.totalCount },
        ], rows)}
      />
      <Table tableKey="mojiadi/managers"
        rowKey="key"
        dataSource={rows}
        columns={[
          {
            title: '客户经理',
            dataIndex: 'serviceManager',
            render: (value: string, row: any) => row.isSummary ? <span style={{ fontWeight: 700 }}>{value}</span> : value,
          },
          { title: '本周新增', dataIndex: 'thisWeek', align: 'right' as const, render: (value: number, row: any) => <DashboardDrilldown value={value} moduleType="mojiadi" metricKey="mojiadi_week_new" title={`${row.serviceManager}本周新增明细`} filters={row.isSummary ? {} : { manager: row.serviceManager }} strong={row.isSummary} /> },
          { title: '本月修改', dataIndex: 'thisMonth', align: 'right' as const, render: (value: number, row: any) => <DashboardDrilldown value={value} moduleType="mojiadi" metricKey="mojiadi_month_changed" title={`${row.serviceManager}本月修改明细`} filters={row.isSummary ? {} : { manager: row.serviceManager }} strong={row.isSummary} /> },
          { title: '本年修改', dataIndex: 'thisYear', align: 'right' as const, render: (value: number, row: any) => <DashboardDrilldown value={value} moduleType="mojiadi" metricKey="mojiadi_year_changed" title={`${row.serviceManager}本年修改明细`} filters={row.isSummary ? {} : { manager: row.serviceManager }} strong={row.isSummary} /> },
          { title: '合计', dataIndex: 'totalCount', align: 'right' as const, render: (value: number, row: any) => <DashboardDrilldown value={value} moduleType="mojiadi" metricKey="mojiadi_total" title={`${row.serviceManager}摸家底明细`} filters={row.isSummary ? {} : { manager: row.serviceManager }} strong={row.isSummary} /> },
        ]}
        pagination={false}
        size="small"
        bordered
        className="anomaly-detail-table"
        rowClassName={(row: any) => row.isSummary ? 'subtotal-row' : ''}
      />
      </>}
      </DashboardSection>
    </div>
  );
};

export default function MojiadiPanel() {
  return <DashboardWorkspace moduleType="mojiadi" label="摸家底">{data => <MojiadiContent data={data} />}</DashboardWorkspace>;
}
