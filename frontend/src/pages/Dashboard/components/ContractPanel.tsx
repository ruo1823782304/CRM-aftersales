import Table from './DashboardTable';
import React, { useEffect, useRef, useState } from 'react';
import { Collapse, Empty } from 'antd';
import DashboardLabel, { DashboardSegmented as Segmented } from './DashboardLabel';
import { CheckCircleOutlined, CalendarOutlined, LineChartOutlined, ExclamationCircleOutlined } from '@ant-design/icons';
import { Button, Select } from '@douyinfe/semi-ui';
import { useDashboardQuery } from './DashboardQuery';
import apiRequest from '../../../utils/request';
import ContractClassification from './ContractClassification';
import { DashboardDetailProvider, useDashboardDetail, type DashboardDetailRequest } from './DashboardDetailContext';
import { exportContractCsv as exportTableToCsv } from '../utils/contractWorkspace';
import CompletedSectionTable from './CompletedSectionTable';
import AnomalyStatsTable, { anomalyDisplayRows } from './AnomalyStatsTable';
import SectionHeader from './SectionHeader';
import DashboardMetricCards from './DashboardMetricCards';
import DashboardDrilldown from './DashboardDrilldown';
import DashboardSkeleton from './DashboardSkeleton';
import { visibleStatisticRows } from '../utils/statistics';

// ② 完成进度统计行顺序（后端已返回「应完成」+各状态）；缩进表达父子
const FORECAST_ORDER: { status: string; indent: number; bold?: boolean }[] = [
  { status: '应完成', indent: 0, bold: true },
  { status: '已完成', indent: 1 },
  { status: '待完成', indent: 1 },
  { status: '超期待完成', indent: 2 },
  { status: '正常待完成', indent: 2 },
  { status: '不能完成', indent: 2 },
];
// ③ 已完成-实际与预测比对维度顺序（= 合同字段「签署金额变更方向」）
const GROWTH_ORDER = ['增加', '减少', '相等', '未填写'];
export const CONTRACT_FOCUS_OPTIONS = ['2周', '4周', '6周', '已超期', '60天内', '90天内'];
export const DEFAULT_CONTRACT_FOCUS = ['2周', '4周', '6周', '已超期'];

const num = (value: any) => Number(value) || 0;
const summaryAmount = (value: unknown) => value == null ? '—' : `${num(value).toLocaleString('zh-CN', { maximumFractionDigits: 2 })} 元`;

const sectionHeading = (title: string, icon: React.ReactNode, caption: string, value: React.ReactNode, danger = false, dimension?: string) => (
  <span className="contract-section-heading">
    <span className="contract-section-icon" aria-hidden="true">{icon}</span>
    <span className="contract-section-title"><DashboardLabel>{title}</DashboardLabel>{dimension && <small className="contract-section-dimension">按{dimension}</small>}</span>
    <span className={`contract-section-summary${danger ? ' contract-section-summary-danger' : ''}`}>
      <span><DashboardLabel>{caption}</DashboardLabel></span><strong>{value}</strong>
    </span>
  </span>
);

export function contractForecastRows(forecast: { focus: string; estimatedAmount?: number; customerCount?: number; productCount?: number }[], focusRanges = CONTRACT_FOCUS_OPTIONS) {
  const forecastMap: Record<string, any> = {};
  forecast.forEach((row: any) => { forecastMap[row.focus] = row; });
  const focusRows = (focusRanges.length ? focusRanges : CONTRACT_FOCUS_OPTIONS).map((focus) => ({
    key: focus,
    focus,
    isSummary: false,
    estimatedAmount: num(forecastMap[focus]?.estimatedAmount),
    customerCount: num(forecastMap[focus]?.customerCount),
    productCount: num(forecastMap[focus]?.productCount),
  }));
  const forecastTotal = forecastMap['合计'] || {};
  focusRows.push({
    key: 'total', focus: '合计', isSummary: true,
    estimatedAmount: num(forecastTotal.estimatedAmount),
    customerCount: num(forecastTotal.customerCount),
    productCount: num(forecastTotal.productCount),
  });
  return visibleStatisticRows(focusRows, ['estimatedAmount', 'customerCount', 'productCount']);
}

export function contractPeriodForecastRows(forecast: any[], period: string) {
  return visibleStatisticRows(forecast.filter(row => row.period === period).map(row => ({
    ...row, key: `${row.period}/${row.category}`, focus: row.category,
    estimatedAmount: num(row.amount), isSummary: row.category === '合计',
  })), ['estimatedAmount', 'productCount', 'customerCount']);
}

const ContractPanel: React.FC = () => {
  const openDetail = useDashboardDetail();
  const { filters, scope: scopeLabel, ready } = useDashboardQuery();
  const [data, setData] = useState<any>(null);
  const [loading, setLoading] = useState(true);
  const [focusRanges, setFocusRanges] = useState<string[]>(DEFAULT_CONTRACT_FOCUS);
  const [forecastView, setForecastView] = useState('246');
  const [retry, setRetry] = useState(0);
  const [selection, setSelection] = useState<{ area: string; request: DashboardDetailRequest } | null>(null);
  const [analysisView, setAnalysisView] = useState('progress');
  const metricsRef = useRef<HTMLDivElement>(null);
  const closeAnalysis = () => {
    metricsRef.current?.querySelector<HTMLButtonElement>('.dashboard-metric-action[aria-pressed="true"]')?.focus({ preventScroll: true });
    setSelection(null);
  };
  useEffect(() => {
    if (!ready) return;
    let cancelled = false;
    setLoading(true); setSelection(null);
    apiRequest.get('/crm/dashboard/contractOverview', { params: { ...filters, focusRanges: focusRanges.join(',') } })
      .then((res: any) => { if (!cancelled) setData(res.data || null); })
      .catch(() => { if (!cancelled) setData(null); })
      .finally(() => { if (!cancelled) setLoading(false); });
    return () => { cancelled = true; };
  }, [filters, focusRanges, ready, retry]);
  const completed = data?.completed;
  const choose = (area: string, request: DashboardDetailRequest) => {
    const next = { area, request: { ...request, filters: { ...filters, ...request.filters } } };
    setSelection(current => JSON.stringify(current) === JSON.stringify(next) ? null : next);
  };
  const explorer = (area: string) => selection?.area === area && <ContractClassification key={JSON.stringify(selection)}
    selection={selection.request} scope={scopeLabel} onClose={closeAnalysis}
    onOpenDetail={request => openDetail?.({ ...request, filters: { ...request.filters, dashboardScopeLabel: scopeLabel } })} />;
  const statistics = (content: React.ReactNode) => <DashboardDetailProvider value={request => openDetail?.({ ...request,
    filters: { ...filters, ...request.filters, dashboardScopeLabel: scopeLabel } })}>{content}</DashboardDetailProvider>;

  const { forecast = [], forecastProgress = [], growthStats = [], keyMetrics = {} } = data || {};
  const isPeriod = forecastView !== '246';
  const forecastPeriodLabel = forecastView === 'nextWeek' ? '下周' : '本月';
  const forecastViewLabel = isPeriod ? `${forecastPeriodLabel}预测` : '新签维护 2、4、6 预测';
  const categoryForecast = data?.categoryPeriodForecast || [];
  const monthForecast = categoryForecast.find((row: any) => row.period === 'month' && row.category === '合计') || {};
  const nextWeekForecast = categoryForecast.find((row: any) => row.period === 'nextWeek' && row.category === '合计') || {};
  const completedActual = num(data?.completedActualAmount);
  const completedYear = num(completed?.xinqian?.totalThisYear);

  // ===== ② 完成进度统计 =====
  const fp: Record<string, any> = {};
  forecastProgress.forEach((r: any) => { fp[r.status] = r; });
  const rate = (done: number, base: number) => (base > 0 ? `${(done / base * 100).toFixed(1)}%` : '-');
  const forecastRows = FORECAST_ORDER.map((cfg, i) => {
    const r = fp[cfg.status] || {};
    const est = num(r.estimatedAmount);
    const isDone = cfg.status === '应完成' || cfg.status === '已完成';
    return {
      key: i,
      status: cfg.status,
      indent: cfg.indent,
      bold: !!cfg.bold,
      customerCount: num(r.customerCount),
      productCount: num(r.productCount),
      estimatedAmount: est,
      completedAmount: isDone ? completedActual : null,
      rate: isDone ? rate(completedActual, est) : '—',
    };
  }).filter(row => visibleStatisticRows([row], ['estimatedAmount', 'customerCount', 'productCount', ...(row.completedAmount == null ? [] : ['completedAmount'])]).length);

  // ===== ③ 已完成-实际与预测比对（按签署金额变更方向）=====
  const growthMap: Record<string, any> = {};
  growthStats.forEach((r: any) => { growthMap[r.growthType] = r; });
  const totalActual = GROWTH_ORDER.reduce((s, t) => s + num(growthMap[t]?.actualAmount), 0);
  const growthRows = GROWTH_ORDER.map((growthType, i) => {
    const r = growthMap[growthType] || {};
    const actualAmount = num(r.actualAmount);
    return {
      key: String(i),
      growthType,
      productCount: num(r.productCount),
      customerCount: num(r.customerCount),
      estimatedAmount: num(r.estimatedAmount),
      actualAmount,
      diffAmount: num(r.diffAmount),
      share: totalActual > 0 ? `${(actualAmount / totalActual * 100).toFixed(1)}%` : '-',
    };
  }).filter(row => visibleStatisticRows([row], ['estimatedAmount', 'actualAmount', 'diffAmount', 'customerCount', 'productCount']).length);
  // 合计客户数 = 已完成范围去重客户数（= 完成进度统计「已完成」客户数，避免按方向相加重复计客户）
  const growthTotal = {
    key: 'total', growthType: '合计', isSummary: true,
    customerCount: num(fp['已完成']?.customerCount),
    productCount: growthRows.reduce((sum, row) => sum + row.productCount, 0),
    estimatedAmount: growthRows.reduce((s, r) => s + r.estimatedAmount, 0),
    actualAmount: totalActual,
    diffAmount: growthRows.reduce((s, r) => s + r.diffAmount, 0),
    share: totalActual > 0 ? '100.0%' : '-',
  };

  const focusRows = isPeriod ? contractPeriodForecastRows(categoryForecast, forecastView)
    : contractForecastRows(forecast, focusRanges);
  const forecastMetric = isPeriod ? 'contract_category_period_forecast' : 'contract_forecast';
  const forecastAmountLabel = forecastView === 'nextWeek' ? '预计/实际签署金额' : '预测维护金额';
  const forecastSummary = isPeriod
    ? categoryForecast.find((row: any) => row.period === forecastView && row.category === '合计')?.amount
    : forecast.find((row: any) => row.focus === '合计')?.estimatedAmount;
  const anomalySummary = data?.anomalies?.rows
    ? anomalyDisplayRows('contract', data.anomalies.rows).find(row => row.isSummary) : undefined;
  const forecastFilters = (row: any) => isPeriod
    ? { period: row.period, ...(row.category === '合计' ? {} : { category: row.category }) }
    : ({ focusRanges: focusRanges.join(','), ...(row.isSummary ? {} : { focus: row.focus }) });

  return (
    <div className="contract-workspace">
      {loading || !ready ? <DashboardSkeleton moduleType="contract" /> : !data ? <Empty description={<><span>新签统计加载失败</span><Button onClick={() => setRetry(value => value + 1)}>重试</Button></>} /> :
      <DashboardDetailProvider value={request => choose('overview', request)}>
      <div className="dashboard-content-enter">
      <div className="contract-metric-row" ref={metricsRef}>
      <DashboardMetricCards
        revealMetaOnSelect
        selectedMetricKey={selection?.area === 'overview' ? ({ contract_completed: 'completed', contract_within90: 'within90', contract_overdue: 'overdue' } as Record<string, string>)[selection.request.metricKey || ''] || (selection.request.filters?.period === 'nextWeek' ? 'nextWeek' : 'month') : undefined}
        generatedAt={data.generatedAt || completed?.generatedAt}
        metrics={[
          { key: 'completed', label: `${data.selectedYear}年已完成金额`, value: completedYear, unit: '元', note: `${num(completed?.xinqian?.totalCustomerCount)} 个客户 / ${num(completed?.xinqian?.totalRecordCount)} 份合同`, source: '首页已完成数据', generatedAt: completed?.generatedAt, detail: { moduleType: 'contract', metricKey: 'contract_completed', title: '本年已完成新签明细' } },
          { key: 'within90', label: '90天内到期应签金额', value: num(keyMetrics.within90Amount), unit: '元', note: `${num(keyMetrics.within90CustomerCount)} 个客户；维护开始时间参考 ${data.within90Range || '-'}`, detail: { moduleType: 'contract', metricKey: 'contract_within90', title: '90天内到期应签明细' } },
          { key: 'overdue', label: '已超期未签金额', value: num(keyMetrics.overdueAmount), unit: '元', note: `${num(keyMetrics.overdueCustomerCount)} 个客户；维护开始时间参考 ${data?.focusDateLabels?.['已超期'] || '-'}`, tone: 'danger', detail: { moduleType: 'contract', metricKey: 'contract_overdue', title: '已超期未签明细' } },
          { key: 'nextWeek', label: '下周预计签署金额', value: num(nextWeekForecast.amount), unit: '元', note: `${num(nextWeekForecast.customerCount)} 个客户；预计签署时间 ${data?.periodDateLabels?.nextWeek || '-'}`, detail: { moduleType: 'contract', metricKey: 'contract_category_period_forecast', title: '下周预计签署明细', filters: { period: 'nextWeek' } } },
          { key: 'month', label: '本月预计签署金额', value: num(monthForecast.amount), unit: '元', note: `${num(monthForecast.customerCount)} 个客户；来源：预测填报当月预测新签`, detail: { moduleType: 'contract', metricKey: 'contract_category_period_forecast', title: '本月预计签署明细', filters: { period: 'month' } } },
        ]}
      />

      </div>
      <Collapse className="dashboard-inline-analysis" ghost activeKey={selection ? ['analysis'] : []}
        items={[{ key: 'analysis', label: null, showArrow: false,
          children: selection && <div className="contract-metric-analysis">{explorer('overview')}</div> }]} />
      <Collapse className="contract-analysis-sections" bordered={false} expandIconPosition="end" defaultActiveKey={[]} items={[
        { key: 'completed', label: sectionHeading('已完成新签', <CheckCircleOutlined />, '本周签署', summaryAmount(completed?.xinqian?.totalThisWeek), false, '业务分类'), children: statistics(<>      {/* ① 已完成新签 */}
      <CompletedSectionTable
        section={completed?.xinqian}
        title="已完成新签"
        order={['标准维护', '制度升级', '非专职商务']}
        thisWeekLabel="本周签署"
        moduleType="contract"
        recordCountLabel={`${data.selectedYear}年合同数`}
      />

</>) },
        { key: 'forecast', label: sectionHeading('新签预测', <CalendarOutlined />, isPeriod ? `${forecastPeriodLabel}预计签署` : '所选档位预测维护', summaryAmount(forecastSummary), false, isPeriod ? '业务分类' : '关注档位'), children: statistics(<>      <div className="chart-container" style={{ marginBottom: 16 }}>
        {!isPeriod && <p>关注档位仅含维护，沿用台账关注标识；日期为统计日按维护开始时间计算的参考范围，不重新归档。</p>}
        <SectionHeader
          title={<Segmented aria-label="新签预测切换" value={forecastView} onChange={setForecastView}
            options={[{ label: '新签维护 2、4、6 预测', value: '246' }, { label: '下周预测', value: 'nextWeek' }, { label: '本月预测', value: 'month' }]} />}
          onExport={() => exportTableToCsv(forecastViewLabel, [
            { title: isPeriod ? '预测分类' : '关注区间', get: (row: any) => row.focus },
            { title: forecastAmountLabel, get: (row: any) => row.estimatedAmount },
            { title: '客户数', get: (row: any) => row.customerCount },
            { title: '产品数', get: (row: any) => row.productCount },
          ], focusRows)}
        />
        {isPeriod && <p>{forecastView === 'month'
          ? '按预测填报月份取当月预测新签的预测维护金额（元），不再按预计签署日期筛选。维护对应维护合同，制度包对应制度合同，商务对应商务合同。'
          : `下周：${data?.periodDateLabels?.nextWeek || '-'}。按预计签署时间统计维护、制度包及商务；下周为最近周五至下周四。维护取新签预计/实际签署金额（元）；制度包取商务推广中制度升级且客服跟进的预计签署时间，金额优先成交价、未填取报价（元）；商务取非制度升级线索产出（未填按0计）×10000换算为元。`}</p>}
        <Table tableKey={`contract/focus-forecast${isPeriod ? `/${forecastView}` : ''}`}
          rowKey="key"
          dataSource={focusRows}
          pagination={false}
          size="small"
          bordered
          className="anomaly-detail-table dashboard-focus-forecast"
          rowClassName={(row: any) => (row.isSummary ? 'subtotal-row' : '')}
          locale={{ filterReset: '重置', filterConfirm: '确定', filterTitle: '筛选关注区间' }}
          onChange={(_pagination, filters, _sorter, extra) => {
            if (extra.action === 'filter') setFocusRanges((filters.focus as string[] | null) || []);
          }}
          columns={[
            { title: isPeriod ? '预测分类' : '关注区间', dataIndex: 'focus', width: 240,
              render: (value: string) => isPeriod ? value : <DashboardLabel>{`${value}${data?.focusDateLabels?.[value] ? `（${data?.focusDateLabels[value]}）` : ''}`}</DashboardLabel>,
              ...(!isPeriod ? {
                filters: CONTRACT_FOCUS_OPTIONS.map(value => ({ text: <DashboardLabel>{value}</DashboardLabel>, value })),
                filteredValue: focusRanges.length ? focusRanges : null,
                filterOnClose: false,
              } : {}),
            },
            {
              title: forecastAmountLabel, dataIndex: 'estimatedAmount', align: 'right' as const,
              render: (value: number, row: any) => <DashboardDrilldown value={value} moduleType="contract" metricKey={forecastMetric} title={`${row.focus}新签预测明细`} filters={forecastFilters(row)} strong={row.isSummary} />,
            },
            {
              title: '客户数', dataIndex: 'customerCount', width: 110, align: 'right' as const,
              render: (value: number, row: any) => <DashboardDrilldown value={value} moduleType="contract" groupBy="customer" metricKey={forecastMetric} title={`${row.focus}新签客户明细`} filters={forecastFilters(row)} strong={row.isSummary} />,
            },
            {
              title: '产品数', dataIndex: 'productCount', width: 120, align: 'right' as const,
              render: (value: number, row: any) => <DashboardDrilldown value={value} moduleType="contract" groupBy="product" metricKey={forecastMetric} title={`${row.focus}新签产品明细`} filters={forecastFilters(row)} strong={row.isSummary} />,
            },
          ]}
        />
      </div>

</>) },
        { key: 'growth', label: sectionHeading('已完成-实际与预测比对', <LineChartOutlined />, '签署金额差异', summaryAmount(data?.growthStats ? growthTotal.diffAmount : undefined), false, '金额变动'), children: statistics(<>
      <Segmented aria-label="完成进度与实际预测比对切换" value={analysisView} onChange={setAnalysisView}
        options={[{ label: '完成进度统计', value: 'progress' }, { label: '已完成-实际与预测比对', value: 'growth' }]} />
      {/* ② 完成进度统计 */}
      {analysisView === 'progress' && <div className="chart-container" style={{ marginBottom: 16 }}>
        <SectionHeader
          title="完成进度统计（应完成 = 已完成 + 待完成；客户数）"
          onExport={() => exportTableToCsv('完成进度统计', [
            { title: '完成状态', get: (r: any) => r.status },
            { title: '客户数', get: (r: any) => r.customerCount },
            { title: '预测维护金额', get: (r: any) => r.estimatedAmount },
            { title: '已完成金额', get: (r: any) => (r.completedAmount == null ? '' : r.completedAmount) },
            { title: '完成率', type: 'percent', get: (r: any) => r.rate },
          ], forecastRows)}
        />
        <Table tableKey="contract/forecast-progress"
          rowKey="key"
          dataSource={forecastRows}
          columns={[
            {
              title: '完成状态', dataIndex: 'status', width: 200,
              render: (v: string, r: any) => (
                <span style={{ paddingLeft: r.indent * 18 }}><DashboardDrilldown value={v} moduleType="contract" metricKey="contract_forecast_dimension" title={`完成进度统计 · ${r.status}`} filters={{ forecastStatus: r.status }} strong={r.bold} /></span>
              ),
            },
            {
              title: '客户数', dataIndex: 'customerCount', width: 110, align: 'right' as const,
              render: (v: number, r: any) => <DashboardDrilldown value={v} moduleType="contract" groupBy="customer" metricKey="contract_forecast_dimension" title={`完成进度统计 · ${r.status}`} filters={{ forecastStatus: r.status }} />,
            },
            { title: '预测维护金额', dataIndex: 'estimatedAmount', width: 140, align: 'right' as const,
              render: (v: number, r: any) => <DashboardDrilldown value={v} moduleType="contract" groupBy="product" metricKey="contract_forecast_dimension" title={`完成进度统计 · ${r.status}`} filters={{ forecastStatus: r.status }} /> },
            {
              title: '已完成金额', dataIndex: 'completedAmount', width: 140, align: 'right' as const,
              render: (v: number | null) => (v == null ? '—' : <DashboardDrilldown value={v} moduleType="contract" metricKey="contract_forecast_dimension" title="完成进度统计 · 已完成" filters={{ forecastStatus: '已完成' }} />),
            },
            { title: '完成率', dataIndex: 'rate', width: 90, align: 'right' as const },
          ]}
          pagination={false}
          size="small"
          bordered
          className="anomaly-detail-table"
          rowClassName={(r: any) => (r.bold ? 'subtotal-row' : '')}
        />
      </div>}

      {/* ③ 已完成-实际与预测比对（维度=签署金额变更方向；点客户数下钻已完成+该方向） */}
      {analysisView === 'growth' && <div className="chart-container" style={{ marginBottom: 16 }}>
        <SectionHeader
          title="已完成-实际与预测比对（按签署金额变更方向）"
          onExport={() => exportTableToCsv('已完成-实际与预测比对', [
            { title: '分析维度', get: (r: any) => r.growthType },
            { title: '客户数', get: (r: any) => r.customerCount },
            { title: '预测维护金额', get: (r: any) => r.estimatedAmount },
            { title: '预计/实际签署金额', get: (r: any) => r.actualAmount },
            { title: '差异', get: (r: any) => r.diffAmount },
            { title: '占比', type: 'percent', get: (r: any) => r.share },
          ], [...growthRows, growthTotal])}
        />
        <Table tableKey="contract/growth"
          rowKey="key"
          dataSource={[...growthRows, growthTotal]}
          columns={[
            { title: '分析维度', dataIndex: 'growthType', width: 150,
              render: (v: string, r: any) => <DashboardDrilldown value={v} moduleType="contract" metricKey="contract_growth" title={`已完成-实际与预测比对 · ${r.growthType}`} filters={r.isSummary ? {} : { amountChangeDirection: r.growthType }} strong={r.isSummary} /> },
            {
              title: '客户数', dataIndex: 'customerCount', width: 100, align: 'right' as const,
              render: (v: number, r: any) => (
                <DashboardDrilldown value={v} moduleType="contract" groupBy="customer" metricKey="contract_growth"
                  title={`已完成-实际与预测比对 · ${r.growthType}`}
                  filters={r.isSummary ? {} : { amountChangeDirection: r.growthType }} />
              ),
            },
            ...[{ title: '预测维护金额', dataIndex: 'estimatedAmount' }, { title: '预计/实际签署金额', dataIndex: 'actualAmount' }, { title: '差异', dataIndex: 'diffAmount' }].map(column => ({
              ...column, align: 'right' as const,
              render: (v: number, r: any) => <DashboardDrilldown value={v} moduleType="contract" metricKey="contract_growth" title={`已完成-实际与预测比对 · ${r.growthType}`} filters={r.isSummary ? {} : { amountChangeDirection: r.growthType }} strong={r.isSummary} />,
            })),
            { title: '占比', dataIndex: 'share', width: 90, align: 'right' as const },
          ]}
          pagination={false}
          size="small"
          bordered
          className="anomaly-detail-table"
          rowClassName={(r: any) => (r.isSummary ? 'subtotal-row' : '')}
        />
      </div>}

</>) },
        { key: 'anomaly', label: sectionHeading('异常统计', <ExclamationCircleOutlined />, '异常产品数量', anomalySummary ? `${anomalySummary.count.toLocaleString('zh-CN')} 个` : '—', !!anomalySummary?.count, '异常分类'), children: statistics(<AnomalyStatsTable module="contract" suppliedRows={data?.anomalies?.rows} />) },
      ]} />
      </div></DashboardDetailProvider>}
    </div>
  );
};

export default ContractPanel;
