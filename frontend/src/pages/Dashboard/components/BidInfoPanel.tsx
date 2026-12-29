import Table from './DashboardTable';
import React, { useMemo, useState } from 'react';
import { DashboardSegmented as Segmented } from './DashboardLabel';
import DashboardDrilldown from './DashboardDrilldown';
import DashboardWorkspace, { WorkspaceMetrics, DashboardSection } from './DashboardWorkspace';
import { visibleStatisticRows, statisticSummary } from '../utils/statistics';
import SectionHeader from './SectionHeader';
import { exportTableToCsv } from '../utils/exportTable';

const BidInfoContent: React.FC<{ data: any }> = ({ data }) => {
  const [forecastPeriod, setForecastPeriod] = useState('year');
  const [dimension, setDimension] = useState('customer');
  const dimensionLabel = dimension === 'customer' ? '客户名称' : dimension === 'product' ? '产品名称' : '前后期状态';

  const rows = useMemo(() => {
    const groups = (data?.dimensionStats?.[dimension] || []).map((row: any, index: number) => ({
      ...row,
      key: `${dimension}-${index}`,
      dimensionValue: row.dimensionValue || '未填写',
      weekCount: row.weekCount, weekAmount: row.weekAmount,
      monthCount: row.monthCount, monthAmount: row.monthAmount,
      yearCount: row.yearCount, yearAmount: row.yearAmount,
    }));
    return [...visibleStatisticRows(groups, ['weekCount', 'weekAmount', 'monthCount', 'monthAmount', 'yearCount', 'yearAmount']), {
      key: 'summary', dimensionValue: '合计', isSummary: true,
      weekCount: data?.weekCount, weekAmount: data?.weekAmount,
      monthCount: data?.monthCount, monthAmount: data?.monthAmount,
      yearCount: data?.yearCount, yearAmount: data?.yearAmount,
    }];
  }, [data, dimension]);

  const forecastRows = (data.forecastRows || []).filter((row: any) => forecastPeriod === 'year' || row.expectedDate?.slice(0, 7) === data.generatedAt?.slice(0, 7));
  const link = (value: number, row: any, metricKey: string, title: string) => (
    <DashboardDrilldown
      value={value}
      moduleType="bid_info"
      metricKey={metricKey}
      title={`${row.isSummary ? '' : `${row.dimensionValue}`}${title}`}
      filters={{ dimension, dimensionValue: row.isSummary ? undefined : row.dimensionValue }}
      strong={row.isSummary}
    />
  );

  return (
    <div>
      <WorkspaceMetrics
        generatedAt={data.generatedAt}
        metrics={[
          { key: 'week', label: '本周中标金额', value: data.weekAmount, unit: '元', note: statisticSummary(data.weekCount, '个中标项目'), detail: { moduleType: 'bid_info', metricKey: 'bid_week_amount', title: '本周中标明细' } },
          { key: 'month', label: '本月中标金额', value: data.monthAmount, unit: '元', note: statisticSummary(data.monthCount, '个中标项目'), detail: { moduleType: 'bid_info', metricKey: 'bid_month_amount', title: '本月中标明细' } },
          { key: 'year', label: '本年中标金额', value: data.yearAmount, unit: '元', note: statisticSummary(data.yearCount, '个中标项目'), detail: { moduleType: 'bid_info', metricKey: 'bid_year_amount', title: '本年中标明细' } },
          { key: 'forecast', label: '本年待中标预测金额', value: data.forecastTotal?.amount, unit: '元', note: `${statisticSummary(data.forecastTotal?.productCount, '条线索')}（预计投果时间）`, detail: { moduleType: 'bid_info', metricKey: 'bid_forecast', title: '本年待中标预测', filters: { period: 'year' } } },
          { key: 'outlook', label: '本年总体预期金额', value: (data.liveYearAmount ?? data.yearAmount) == null || data.forecastTotal?.amount == null ? undefined : Number(data.liveYearAmount ?? data.yearAmount) + Number(data.forecastTotal.amount), unit: '元', note: '已中标实际金额＋待中标预计金额，分别列示核对', detail: { moduleType: 'bid_info', metricKey: 'bid_outlook', title: '本年实际 / 待中标预测构成' } },
          { key: 'comparison', label: `${data.comparisonYear}年同期中标金额`, value: data.comparisonAmount, unit: '元', note: statisticSummary(data.comparisonCount, '个中标项目'), detail: { moduleType: 'bid_info', metricKey: 'bid_comparison_amount', title: `${data.comparisonYear}年同期中标明细` } },
        ]}
      />

      <DashboardSection live title="待中标按月／年预测（与已中标结果分开）" caption={`${forecastPeriod === 'month' ? '本月' : '本年'}预计金额`} summary={statisticSummary(forecastRows.reduce((sum: number, row: any) => sum + (row.amount == null ? NaN : Number(row.amount)), 0), '元')}>
        <SectionHeader title="待中标按月／年预测（与已中标结果分开）" onExport={() => exportTableToCsv('待中标预测_' + forecastPeriod, [
          { title: '客户', get: row => row.customerName }, { title: '线索编号', get: row => row.leadNumber }, { title: '推广产品分类', get: row => row.promotionProduct },
          { title: '预计投果日期', type: 'date', get: row => row.expectedDate }, { title: '预计金额（元）', get: row => row.amount },
        ], forecastRows)} />
        <Segmented live aria-label="待中标预测期间" value={forecastPeriod} onChange={setForecastPeriod} options={[{ label: '本月', value: 'month' }, { label: '本年', value: 'year' }]} />
        <p>仅未中标且处于投标节点的线索，按预计投果时间；产出（万元）×10000为元。已存在中标记录的线索按线索编号排除；推广分类不冒充已完成记录的产品编码或前后期状态。</p>
        <Table<any> tableKey={`bid/forecast/${forecastPeriod}`} rowKey="sourceKey" size="small" bordered pagination={false}
          dataSource={forecastRows}
          columns={[{ title: '客户名称', dataIndex: 'customerName' }, { title: '线索编号', dataIndex: 'leadNumber' }, { title: '推广产品分类', dataIndex: 'promotionProduct' },
            { title: '预计投果日期', dataIndex: 'expectedDate' }, { title: '预计金额（元）', dataIndex: 'amount', align: 'right', render: (value, row) => <DashboardDrilldown value={value} moduleType="bid_info" metricKey="bid_forecast" title="待中标预测明细" filters={{ period: forecastPeriod, customerName: row.customerName, productName: row.productName }} /> }]} />
      </DashboardSection>
      <DashboardSection title="中标情况" dimension={dimensionLabel} caption={`${dimensionLabel} · 本年已中标`} summary={statisticSummary(data.yearCount, '个项目')}>
        <p>本周按“中标时间=本周中标”统计；本月、本年仍按中标日期归属。</p>
        <SectionHeader
          title="中标情况"
          onExport={() => exportTableToCsv(`中标情况-${dimensionLabel}`, [
            { title: dimensionLabel, get: (row: any) => row.dimensionValue },
            { title: '本周中标数量', get: (row: any) => row.weekCount }, { title: '本周中标金额', get: (row: any) => row.weekAmount },
            { title: '本月中标数量', get: (row: any) => row.monthCount }, { title: '本月中标金额', get: (row: any) => row.monthAmount },
            { title: '本年中标数量', get: (row: any) => row.yearCount }, { title: '本年中标金额', get: (row: any) => row.yearAmount },
          ], rows)}
        />
        <Segmented aria-label="中标情况维度切换" value={dimension} onChange={setDimension}
          options={[{ label: '客户维度', value: 'customer' }, { label: '产品维度', value: 'product' }, { label: '前后期状态维度', value: 'phase' }]} />
        <p>数量按中标记录去重；产品及前后期状态金额按已完成售卖金额比例分摊。未签署或无可用售卖金额时归入“未填写”。</p>
        <Table tableKey={`bid/${dimension}`}
          rowKey="key"
          dataSource={rows}
          pagination={false}
          size="small"
          bordered
          scroll={{ x: 1050 }}
          className="anomaly-detail-table"
          rowClassName={(row: any) => row.isSummary ? 'subtotal-row' : ''}
          columns={[
            { title: dimensionLabel, dataIndex: 'dimensionValue', width: 140, fixed: 'left' as const },
            { title: '本周中标数量', dataIndex: 'weekCount', align: 'right' as const, render: (v: number, r: any) => link(v, r, 'bid_week_count', '本周中标明细') },
            { title: '本周中标金额', dataIndex: 'weekAmount', align: 'right' as const, render: (v: number, r: any) => link(v, r, 'bid_week_amount', '本周中标明细') },
            { title: '本月中标数量', dataIndex: 'monthCount', align: 'right' as const, render: (v: number, r: any) => link(v, r, 'bid_month_count', '本月中标明细') },
            { title: '本月中标金额', dataIndex: 'monthAmount', align: 'right' as const, render: (v: number, r: any) => link(v, r, 'bid_month_amount', '本月中标明细') },
            { title: '本年中标数量', dataIndex: 'yearCount', align: 'right' as const, render: (v: number, r: any) => link(v, r, 'bid_year_count', '本年中标明细') },
            { title: '本年中标金额', dataIndex: 'yearAmount', align: 'right' as const, render: (v: number, r: any) => link(v, r, 'bid_year_amount', '本年中标明细') },
          ]}
        />
      </DashboardSection>
    </div>
  );
};

export default function BidInfoPanel() {
  return <DashboardWorkspace moduleType="bid_info" label="中标信息">{data => <BidInfoContent data={data} />}</DashboardWorkspace>;
}
