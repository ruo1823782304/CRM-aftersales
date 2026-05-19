import { Select, Tooltip } from '@douyinfe/semi-ui';
import {
  BarChart, Bar, LineChart, Line, AreaChart, Area, PieChart, Pie, Cell,
  XAxis, YAxis, CartesianGrid, Tooltip as RTooltip, Legend, ResponsiveContainer,
} from 'recharts';
import type { PivotResult, ChartType } from './types';
import { CHART_TYPE_LABELS } from './types';

const COLORS = ['#1890FF', '#52C41A', '#FAAD14', '#FF4D4F', '#722ED1', '#13C2C2', '#EB2F96', '#FA8C16', '#2F54EB', '#A0D911'];
const MAX_CHART_ITEMS = 50;

interface PivotChartProps {
  result: PivotResult;
  chartType: ChartType;
  onChartTypeChange: (t: ChartType) => void;
  /** 当前行维度是否为单维（决定饼图是否可用） */
  isSingleRowDim: boolean;
  height?: number;
}

export default function PivotChart({ result, chartType, onChartTypeChange, isSingleRowDim, height = 300 }: PivotChartProps) {
  if (!result.chartData.length) {
    return (
      <div style={{ color: '#8c8c8c', padding: 24, textAlign: 'center' }}>无数据可绘制</div>
    );
  }

  const seriesKeys = Object.keys(result.chartData[0] || {}).filter(k => k !== 'name');

  // 数据截断提示
  let chartData = result.chartData;
  let truncatedFrom = 0;
  if (chartData.length > MAX_CHART_ITEMS) {
    truncatedFrom = chartData.length;
    // 按第一个系列值排序取 TopN
    if (seriesKeys.length > 0) {
      const key = seriesKeys[0];
      chartData = [...chartData].sort((a, b) => (b[key] || 0) - (a[key] || 0)).slice(0, MAX_CHART_ITEMS);
    } else {
      chartData = chartData.slice(0, MAX_CHART_ITEMS);
    }
  }

  const typeOptions = (Object.keys(CHART_TYPE_LABELS) as ChartType[]).map(t => ({
    value: t,
    label: CHART_TYPE_LABELS[t],
    disabled: t === 'pie' && (!isSingleRowDim || seriesKeys.length !== 1),
  }));

  return (
    <div>
      <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', marginBottom: 6 }}>
        <span style={{ fontSize: 12, color: '#8c8c8c' }}>
          {truncatedFrom > 0 ? `共 ${truncatedFrom} 项，展示 Top ${MAX_CHART_ITEMS}` : `共 ${chartData.length} 项`}
        </span>
        <Tooltip content={!isSingleRowDim ? '饼图仅在单一行维度时可用' : ''}>
          <Select
            size="small"
            style={{ width: 130 }}
            value={chartType}
            onChange={v => onChartTypeChange(v as ChartType)}
            optionList={typeOptions}
          />
        </Tooltip>
      </div>
      <ResponsiveContainer width="100%" height={height}>
        {renderChart(chartType, chartData, seriesKeys)}
      </ResponsiveContainer>
    </div>
  );
}

function renderChart(type: ChartType, data: any[], seriesKeys: string[]): any {
  const showLegend = seriesKeys.length > 1 && seriesKeys.length <= 10;

  if (type === 'pie') {
    const key = seriesKeys[0];
    if (!key) return <div />;
    const pieData = data.map(d => ({ name: d.name, value: d[key] || 0 }));
    return (
      <PieChart>
        <Pie data={pieData} dataKey="value" nameKey="name" outerRadius="80%" label={{ fontSize: 11 }}>
          {pieData.map((_, i) => <Cell key={i} fill={COLORS[i % COLORS.length]} />)}
        </Pie>
        <RTooltip />
        <Legend />
      </PieChart>
    );
  }

  if (type === 'line') {
    return (
      <LineChart data={data}>
        <CartesianGrid strokeDasharray="3 3" stroke="#f0f0f0" />
        <XAxis dataKey="name" fontSize={11} angle={-20} textAnchor="end" height={60} interval={0} />
        <YAxis fontSize={11} />
        <RTooltip />
        {showLegend && <Legend />}
        {seriesKeys.map((key, i) => (
          <Line key={key} type="monotone" dataKey={key} stroke={COLORS[i % COLORS.length]} strokeWidth={2} dot={{ r: 2 }} />
        ))}
      </LineChart>
    );
  }

  if (type === 'area') {
    return (
      <AreaChart data={data}>
        <CartesianGrid strokeDasharray="3 3" stroke="#f0f0f0" />
        <XAxis dataKey="name" fontSize={11} angle={-20} textAnchor="end" height={60} interval={0} />
        <YAxis fontSize={11} />
        <RTooltip />
        {showLegend && <Legend />}
        {seriesKeys.map((key, i) => (
          <Area key={key} type="monotone" dataKey={key} stroke={COLORS[i % COLORS.length]} fill={COLORS[i % COLORS.length]} fillOpacity={0.4} />
        ))}
      </AreaChart>
    );
  }

  // bar or stackedBar
  const stack = type === 'stackedBar' ? 'a' : undefined;
  return (
    <BarChart data={data}>
      <CartesianGrid strokeDasharray="3 3" stroke="#f0f0f0" />
      <XAxis dataKey="name" fontSize={11} angle={-20} textAnchor="end" height={60} interval={0} />
      <YAxis fontSize={11} />
      <RTooltip />
      {showLegend && <Legend />}
      {seriesKeys.map((key, i) => (
        <Bar key={key} dataKey={key} fill={COLORS[i % COLORS.length]} stackId={stack} />
      ))}
    </BarChart>
  );
}
