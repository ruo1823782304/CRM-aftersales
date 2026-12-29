import { useState } from 'react';
import { Select, Tooltip } from '@douyinfe/semi-ui';
import {
  BarChart, Bar, LineChart, Line, AreaChart, Area, PieChart, Pie, Cell, LabelList,
  XAxis, YAxis, CartesianGrid, Tooltip as RTooltip, ResponsiveContainer,
} from 'recharts';
import type { PivotResult, PivotConfig, ChartType, ValueField } from './types';
import { AGG_LABELS, CHART_TYPE_LABELS } from './types';
import { SHOW_AS_LABELS } from './formatValue';

const COLORS = ['#1677ff', '#36a697', '#e9a23b', '#8b6bd6', '#e56b6f', '#38a9cf', '#bd66a8', '#cf7842', '#546fc6', '#8ca747'];
const MAX_CHART_ITEMS = 50;

interface PivotChartProps {
  result: PivotResult;
  config: PivotConfig;
  chartType: ChartType;
  onChartTypeChange: (t: ChartType) => void;
  isSingleRowDim: boolean;
  height?: number;
}

export default function PivotChart({ result, config, chartType, onChartTypeChange, isSingleRowDim, height = 340 }: PivotChartProps) {
  const [selectedMetric, setSelectedMetric] = useState('');
  const metrics: ValueField[] = config.values.length ? config.values : [{ field: '_count', title: '记录数', agg: 'count' }];
  const metric = metrics.find(value => value.field === selectedMetric) || metrics[0];
  const metricLabel = `${metric.alias || metric.title}（${AGG_LABELS[metric.agg]}）`;
  const columns = result.columns.flatMap(column => column.children || [column]).filter(column => column.metric?.field === metric.field);
  const series = columns.map(column => ({
    key: column.pivotColumnKey !== undefined ? `${column.pivotColumnKey}-${column.metric.alias || column.metric.title}` : column.metric.alias || column.metric.title,
    label: column.pivotColumnKey ?? metricLabel,
  }));
  const seriesKeys = series.map(item => item.key);
  const rowTitle = config.rows.map(field => field.title).join(' / ') || '全部记录';
  const columnTitle = config.cols.map(field => field.title).join(' / ');

  if (!result.chartData.length || !series.length) {
    return <div className="pivot-chart-empty">无数据可绘制，请调整分组或筛选条件</div>;
  }

  // 复用引擎的单元格格式，图表数值、计数、货币和百分比与表格保持一致。
  const format = (value: number): string => String(columns[0].render(null, { [columns[0].dataIndex]: value }));
  const pieAvailable = isSingleRowDim && series.length === 1 && result.chartData.length <= 10
    && result.chartData.every(row => Number.isFinite(row[seriesKeys[0]]) && row[seriesKeys[0]] >= 0)
    && result.chartData.some(row => row[seriesKeys[0]] > 0);
  const visibleType = chartType === 'pie' && !pieAvailable ? 'bar' : chartType;
  const truncated = result.chartData.length > MAX_CHART_ITEMS;
  // ponytail: 最多展示50个分类；更多分类回到数据视图查看，避免图形和标签失去可读性。
  const data = truncated ? [...result.chartData].sort((a, b) => (b[seriesKeys[0]] || 0) - (a[seriesKeys[0]] || 0)).slice(0, MAX_CHART_ITEMS) : result.chartData;
  const pieTotal = data.reduce((sum, row) => sum + row[seriesKeys[0]], 0);
  const horizontal = visibleType === 'bar' || visibleType === 'stackedBar';
  const showValues = data.length * series.length <= 40;
  const chartWidth = visibleType === 'pie' ? undefined : horizontal ? 520 : Math.max(600, data.length * 140);
  const chartHeight = horizontal ? Math.max(height, data.length * Math.max(48, series.length * (visibleType === 'stackedBar' ? 0 : 26)) + 64) : height;
  const tooltip = ({ active, payload, label }: any) => active && payload?.length ? <div className="pivot-chart-tooltip">
    <strong>{rowTitle}：{visibleType === 'pie' ? payload[0].name : label}</strong>
    {payload.map((item: any, index: number) => <div key={index}>
      <span>{visibleType === 'pie' ? metricLabel : series.find(series => series.key === item.dataKey)?.label || item.name}</span>
      <b>{format(Number(item.value))}{visibleType === 'pie' ? ` · ${(Number(item.value) / pieTotal * 100).toFixed(1)}%` : ''}</b>
    </div>)}
  </div> : null;
  const categoryTick = ({ x, y, payload }: any) => <text x={horizontal ? x - 8 : x} y={y} dy={horizontal ? 4 : 16}
    textAnchor={horizontal ? 'end' : 'middle'} fill="var(--semi-color-text-1)" fontSize={12}>
    <title>{payload.value}</title>{String(payload.value).length > 10 ? `${String(payload.value).slice(0, 10)}…` : payload.value}
  </text>;
  const axes = <>
    <CartesianGrid strokeDasharray="3 3" stroke="var(--semi-color-border)" horizontal={!horizontal} vertical={horizontal} />
    <XAxis type={horizontal ? 'number' : 'category'} dataKey={horizontal ? undefined : 'name'}
      tick={horizontal ? { fontSize: 12, fill: 'var(--semi-color-text-2)' } : categoryTick} tickLine={false} axisLine={false}
      tickFormatter={horizontal ? format : undefined} allowDecimals={!(metric.agg === 'count' && (!metric.showAs || metric.showAs === 'raw'))}
      interval={0} height={40} />
    <YAxis type={horizontal ? 'category' : 'number'} dataKey={horizontal ? 'name' : undefined}
      width={horizontal ? 160 : 90} tickLine={false} axisLine={false}
      tick={horizontal ? categoryTick : { fontSize: 12, fill: 'var(--semi-color-text-2)' }}
      tickFormatter={horizontal ? undefined : format} interval={0} />
    <RTooltip content={tooltip} cursor={{ fill: 'var(--semi-color-fill-0)' }} />
  </>;

  let chart;
  if (visibleType === 'pie') {
    chart = <PieChart>
      <Pie data={data.map(row => ({ name: row.name, value: row[seriesKeys[0]] }))} dataKey="value" nameKey="name"
        innerRadius="42%" outerRadius="72%" paddingAngle={2} isAnimationActive={false}
        label={({ percent }: any) => percent >= 0.04 ? `${(percent * 100).toFixed(1)}%` : ''}>
        {data.map((_, index) => <Cell key={index} fill={COLORS[index % COLORS.length]} />)}
      </Pie>
      <RTooltip content={tooltip} />
    </PieChart>;
  } else if (visibleType === 'line') {
    chart = <LineChart data={data} margin={{ top: 24, right: 48, bottom: 8, left: 8 }}>
      {axes}
      {series.map((item, index) => <Line key={item.key} name={item.label} dataKey={item.key} type="linear"
        stroke={COLORS[index % COLORS.length]} strokeWidth={2} dot={{ r: 4 }} isAnimationActive={false}>
        {showValues && <LabelList dataKey={item.key} position="top" formatter={format} fontSize={12} />}
      </Line>)}
    </LineChart>;
  } else if (visibleType === 'area') {
    chart = <AreaChart data={data} margin={{ top: 24, right: 48, bottom: 8, left: 8 }}>
      {axes}
      {series.map((item, index) => <Area key={item.key} name={item.label} dataKey={item.key} type="linear"
        stroke={COLORS[index % COLORS.length]} fill={COLORS[index % COLORS.length]} fillOpacity={0.12} isAnimationActive={false}>
        {showValues && <LabelList dataKey={item.key} position="top" formatter={format} fontSize={12} />}
      </Area>)}
    </AreaChart>;
  } else {
    chart = <BarChart data={data} layout="vertical" margin={{ top: 16, right: 90, bottom: 8, left: 8 }} barGap={4}>
      {axes}
      {series.map((item, index) => <Bar key={item.key} name={item.label} dataKey={item.key} fill={COLORS[index % COLORS.length]}
        stackId={visibleType === 'stackedBar' ? 'a' : undefined} maxBarSize={56} isAnimationActive={false}>
        {showValues && <LabelList dataKey={item.key} position={visibleType === 'stackedBar' ? 'center' : 'right'} formatter={format} fontSize={12} />}
      </Bar>)}
    </BarChart>;
  }

  return <div className="pivot-chart">
    <div className="pivot-chart-toolbar">
      <div className="pivot-chart-heading"><strong>{metricLabel} · 按{rowTitle}{visibleType === 'pie' ? '分布' : '对比'}</strong>
        <p>分类：{rowTitle}{columnTitle ? `；颜色区分：${columnTitle}` : ''}；数值：{metric.showAs && metric.showAs !== 'raw' ? SHOW_AS_LABELS[metric.showAs] : metricLabel}
          {metric.agg === 'count' && (!metric.showAs || metric.showAs === 'raw') ? '，按记录条数统计' : ''}</p>
      </div>
      <div className="pivot-chart-controls">
        {metrics.length > 1 && <Select size="small" aria-label="图表统计指标" value={metric.field}
          onChange={value => setSelectedMetric(String(value))} optionList={metrics.map(value => ({ value: value.field, label: `${value.alias || value.title}（${AGG_LABELS[value.agg]}）` }))} />}
        <Tooltip content={!pieAvailable ? '饼图适用于不超过10个分类、单一行维度、单系列且数值非负并有正值的结果；其他情况显示柱状图' : '图表类型'}>
          <Select size="small" aria-label="图表类型" value={visibleType} onChange={value => onChartTypeChange(value as ChartType)}
            optionList={(Object.keys(CHART_TYPE_LABELS) as ChartType[]).map(type => ({ value: type, label: CHART_TYPE_LABELS[type], disabled: type === 'pie' && !pieAvailable }))} />
        </Tooltip>
      </div>
    </div>
    <p className="pivot-chart-note">{truncated ? `共 ${result.chartData.length} 个分类，按首个系列数值降序展示前 ${MAX_CHART_ITEMS} 个；完整结果见数据视图。` : `共 ${data.length} 个分类，${series.length} 个系列。`}
      {chartType === 'pie' && !pieAvailable ? ' 当前结果不适合饼图，已显示柱状图。' : ''}</p>
    <div className={`pivot-chart-content${visibleType === 'pie' ? ' pivot-chart-content-pie' : ''}`}>
      <div className="pivot-chart-scroll" role="region" aria-label={`${metricLabel}图表，可滚动查看`} tabIndex={0}>
        <div style={{ minWidth: chartWidth, height: chartHeight }}>
          <ResponsiveContainer width="100%" height="100%">{chart}</ResponsiveContainer>
        </div>
      </div>
      <ul className="pivot-chart-legend" aria-label={visibleType === 'pie' ? '分类数值与占比' : '图表系列'}>
        {visibleType === 'pie' && <li className="pivot-chart-legend-head"><span /><span>分类</span><b>数值</b><em>占比</em></li>}
        {(visibleType === 'pie' ? data.map(row => ({ key: row.name, label: row.name, value: row[seriesKeys[0]] })) : series).map((item, index) => <li key={item.key}>
          <i style={{ background: COLORS[index % COLORS.length] }} aria-hidden="true" />
          <span>{item.label}</span>
          {'value' in item && <><b>{format(Number(item.value))}</b><em>{(Number(item.value) / pieTotal * 100).toFixed(1)}%</em></>}
        </li>)}
      </ul>
    </div>
  </div>;
}
