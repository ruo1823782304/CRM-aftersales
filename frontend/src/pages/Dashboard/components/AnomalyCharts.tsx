import React from 'react';
import { Row, Col, Empty } from 'antd';
import {
  LineChart, Line, BarChart, Bar,
  XAxis, YAxis, CartesianGrid, Tooltip, Legend, ResponsiveContainer,
} from 'recharts';

interface TrendItem {
  period: string;
  total: number;
  resolved: number;
}

interface AnomalyChartsProps {
  trendData: TrendItem[];
  loading?: boolean;
}

const AnomalyCharts: React.FC<AnomalyChartsProps> = ({ trendData }) => {
  if (!trendData || trendData.length === 0) {
    return <Empty description="暂无趋势数据" />;
  }

  // 构造环比数据
  const momData = trendData.map((item, i) => ({
    period: item.period,
    total: Number(item.total) || 0,
    resolved: Number(item.resolved) || 0,
    unresolved: (Number(item.total) || 0) - (Number(item.resolved) || 0),
  }));

  // 构造同比数据：今年 vs 去年同月
  const currentYear = new Date().getFullYear();
  const yoyData: { month: string; thisYear: number; lastYear: number }[] = [];
  const byMonth: Record<string, number> = {};
  trendData.forEach((item) => { byMonth[item.period] = Number(item.total) || 0; });

  for (let m = 1; m <= 12; m++) {
    const mm = String(m).padStart(2, '0');
    const thisYearKey = `${currentYear}-${mm}`;
    const lastYearKey = `${currentYear - 1}-${mm}`;
    if (byMonth[thisYearKey] !== undefined || byMonth[lastYearKey] !== undefined) {
      yoyData.push({
        month: `${mm}月`,
        thisYear: byMonth[thisYearKey] || 0,
        lastYear: byMonth[lastYearKey] || 0,
      });
    }
  }

  return (
    <Row gutter={16}>
      <Col span={12}>
        <div className="chart-container">
          <div className="chart-title">异常趋势（环比）</div>
          <ResponsiveContainer width="100%" height={240}>
            <LineChart data={momData}>
              <CartesianGrid strokeDasharray="3 3" stroke="#f0f0f0" />
              <XAxis dataKey="period" fontSize={11} />
              <YAxis fontSize={11} />
              <Tooltip />
              <Legend />
              <Line type="monotone" dataKey="total" name="异常总数" stroke="#FF4D4F" strokeWidth={2} dot={{ r: 3 }} />
              <Line type="monotone" dataKey="resolved" name="已解决" stroke="#52C41A" strokeWidth={2} dot={{ r: 3 }} />
            </LineChart>
          </ResponsiveContainer>
        </div>
      </Col>
      <Col span={12}>
        <div className="chart-container">
          <div className="chart-title">异常对比（同比）</div>
          <ResponsiveContainer width="100%" height={240}>
            <BarChart data={yoyData}>
              <CartesianGrid strokeDasharray="3 3" stroke="#f0f0f0" />
              <XAxis dataKey="month" fontSize={11} />
              <YAxis fontSize={11} />
              <Tooltip />
              <Legend />
              <Bar dataKey="thisYear" name={`${currentYear}年`} fill="#0071e3" radius={[4, 4, 0, 0]} />
              <Bar dataKey="lastYear" name={`${currentYear - 1}年`} fill="#86868b" radius={[4, 4, 0, 0]} />
            </BarChart>
          </ResponsiveContainer>
        </div>
      </Col>
    </Row>
  );
};

export default AnomalyCharts;
