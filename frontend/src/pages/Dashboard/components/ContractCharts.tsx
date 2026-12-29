import React, { useState } from 'react';
import { Empty, Segmented } from 'antd';
import { ResponsiveContainer, PieChart, Pie, Cell, Tooltip } from 'recharts';

const COLORS = ['#1677ff', '#5298e8', '#85b4e6', '#b2cee9', '#4672a0', '#7195b9'];
const format = (value: unknown) => value == null || !Number.isFinite(Number(value)) ? '—' : Number(value).toLocaleString('zh-CN', { maximumFractionDigits: 2 });

/** 扇区和图例只筛选当前分类，蓝色数字继续穿透明细。 */
export default function ContractCharts({ rows, total = {}, amountKey, amountLabel, hasContracts, selectedValue, onSelect, hasAmount = true, recordLabel }: {
  rows: Record<string, any>[]; total?: Record<string, any>; amountKey: string; amountLabel: string; hasContracts: boolean;
  selectedValue: string | null; onSelect: (value: string | null) => void;
  hasAmount?: boolean; recordLabel?: string;
}) {
  const [measure, setMeasure] = useState('amount');
  const measures = [...(hasAmount ? [{ value: 'amount', label: amountLabel, field: amountKey, unit: '元' }] : []),
    { value: 'customers', label: '客户数', field: 'customerCount', unit: '个' },
    ...(hasContracts ? [{ value: 'contracts', label: '合同数', field: 'contractCount', unit: '份' }] : []),
    ...(recordLabel ? [{ value: 'records', label: recordLabel, field: 'recordCount', unit: recordLabel === '问题数' || recordLabel === '变更申请数' ? '条' : recordLabel === '笔次数' ? '笔' : '项' }] : [])];
  const current = measures.find(item => item.value === measure) || measures[0];
  const chartRows: Record<string, any>[] = rows.map((row, index) => ({ ...row, magnitude: Math.abs(Number(row[current.field] ?? 0)), color: COLORS[index % COLORS.length] }));
  const positive = chartRows.filter(row => Number(row[current.field]) > 0);
  const negative = chartRows.filter(row => Number(row[current.field]) < 0);
  const centerValue = total[current.field];
  const ring = (entries: typeof chartRows, isNegative: boolean) => entries.length > 0 && <Pie
    data={entries} dataKey="magnitude" nameKey="label" cx="50%" cy="50%"
    innerRadius={negative.length ? isNegative ? 88 : 54 : 72} outerRadius={negative.length ? isNegative ? 106 : 78 : 106}
    startAngle={90} endAngle={-270} paddingAngle={entries.length <= 12 ? 2 : 0} isAnimationActive={false}
    onClick={(sector: any) => onSelect(sector.payload.value)}>
    {entries.map(row => <Cell key={row.value} fill={row.color} stroke={row.value === selectedValue ? '#16478c' : '#fff'}
      strokeWidth={row.value === selectedValue ? 3 : 2} opacity={selectedValue === null || row.value === selectedValue ? 1 : .35} />)}
  </Pie>;
  return <aside className="contract-classification-chart" aria-label="当前分类环形图">
    <div className="contract-ring-toolbar"><Segmented aria-label="图表统计项" value={current.value}
      options={measures.map(({ value, label }) => ({ value, label: value === 'amount' ? '金额' : label }))}
      onChange={value => { setMeasure(String(value)); onSelect(null); }} />
      <span>单位：{current.unit}</span>
    </div>
    {rows.length ? <>
      <div className="contract-ring-figure">
        {positive.length || negative.length ? <ResponsiveContainer width="100%" height={236}><PieChart>
          <Tooltip formatter={(_value: unknown, _name: unknown, item: any) => [`${format(item.payload[current.field])} ${current.unit}`, item.payload.label]} />
          {ring(positive, false)}{ring(negative, true)}
        </PieChart></ResponsiveContainer> : <svg viewBox="0 0 260 236" height="236" width="100%" aria-label="当前统计值为零，分类记录仍保留">
          <circle cx="130" cy="118" r="89" fill="none" stroke="#edf2f8" strokeWidth="28" />
        </svg>}
        <div className="contract-ring-center"><span>{current.value === 'amount' ? negative.length ? '净金额' : '金额合计' : `整体去重${current.label}`}</span>
          <strong>{format(centerValue)}</strong><small>{current.unit}</small></div>
      </div>
      <div className="contract-ring-legend" aria-label="分类图例">
        {chartRows.map(row => <button key={row.value} type="button" className="contract-ring-legend-item"
          aria-pressed={row.value === selectedValue} onClick={() => onSelect(row.value)}
          aria-label={`${row.label}：${format(row[current.field])}${current.unit}，筛选分类`}>
          <i style={{ background: row.color }} /><span>{row.label}</span><strong>{format(row[current.field])} <small>{current.unit}</small></strong>
        </button>)}
      </div>
      <p className="contract-ring-caption">{negative.length ? '内环为正值，外环为负值绝对额；中心为净额。' : current.value === 'amount' ? '点击扇区或图例筛选分类，再点击蓝色数字查看明细。' : '中心为整体去重数；扇区按各分类数量绘制，分类可能重叠。'}</p>
    </> : <Empty description="当前范围暂无数据" />}
  </aside>;
}
