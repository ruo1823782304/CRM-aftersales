import { useState } from 'react';
import { Radio } from 'antd';
import {
  BarChart, Bar, LineChart, Line, XAxis, YAxis, CartesianGrid,
  Tooltip, Legend, ResponsiveContainer,
} from 'recharts';
import type { PivotResult } from './types';

const COLORS = ['#1890FF', '#52C41A', '#FAAD14', '#FF4D4F', '#722ED1', '#13C2C2', '#EB2F96', '#FA8C16', '#2F54EB', '#A0D911'];

interface PivotChartProps {
  result: PivotResult;
}

export default function PivotChart({ result }: PivotChartProps) {
  const [chartType, setChartType] = useState<'bar' | 'line'>('bar');

  if (result.chartData.length === 0) return null;

  // 提取数据系列的key（排除 name）
  const seriesKeys = Object.keys(result.chartData[0] || {}).filter(k => k !== 'name');

  const Chart = chartType === 'bar' ? BarChart : LineChart;

  return (
    <div style={{ marginTop: 8 }}>
      <div style={{ textAlign: 'right', marginBottom: 4 }}>
        <Radio.Group size="small" value={chartType} onChange={e => setChartType(e.target.value)}>
          <Radio.Button value="bar">柱状图</Radio.Button>
          <Radio.Button value="line">折线图</Radio.Button>
        </Radio.Group>
      </div>
      <ResponsiveContainer width="100%" height={260}>
        <Chart data={result.chartData}>
          <CartesianGrid strokeDasharray="3 3" stroke="#f0f0f0" />
          <XAxis dataKey="name" fontSize={11} angle={-20} textAnchor="end" height={50} />
          <YAxis fontSize={11} />
          <Tooltip />
          {seriesKeys.length <= 10 && <Legend />}
          {seriesKeys.map((key, i) =>
            chartType === 'bar' ? (
              <Bar key={key} dataKey={key} fill={COLORS[i % COLORS.length]} />
            ) : (
              <Line key={key} type="monotone" dataKey={key} stroke={COLORS[i % COLORS.length]} strokeWidth={2} dot={{ r: 2 }} />
            )
          )}
        </Chart>
      </ResponsiveContainer>
    </div>
  );
}
