import Table from './DashboardTable';
import React from 'react';
import { Empty } from 'antd';
import type { ColumnsType } from 'antd/es/table';
import SectionHeader from './SectionHeader';
import { exportTableToCsv } from '../utils/exportTable';
import { getDashboardBiWeekRange, getMonthRange, getDashboardLastYearSamePeriodLabel } from '../../../utils/timeLabels';
import DashboardDrilldown from './DashboardDrilldown';
import DashboardLabel from './DashboardLabel';

interface SectionRow {
  category: string;
  thisWeek: number;
  biWeek?: number;
  thisMonth: number;
  thisYear: number;
  lastYearSamePeriod: number;
  yearOverYearDiff?: number;
}

interface SectionData {
  selectedYear?: number;
  rows?: SectionRow[];
  totalThisWeek?: number;
  totalBiWeek?: number;
  totalThisMonth?: number;
  totalThisYear?: number;
  totalLastYear?: number;
  totalYearOverYearDiff?: number;
  classificationRows?: Array<{ category: string; customerCount?: number; recordCount?: number }>;
  totalCustomerCount?: number;
  totalRecordCount?: number;
}

interface CompletedSectionTableProps {
  /** completedStats 中对应模块的区段（xinqian/kaipiao/huikuan） */
  section?: SectionData | null;
  /** 首列表头，如「已完成新签」 */
  title: string;
  /** 大类固定显示顺序 */
  order: string[];
  /** 本周列名，与已完成分析一致：本周签署/本周开票/本周回款 */
  thisWeekLabel: string;
  /** 新签已完成按分类补充本年客户数和合同数。 */
  moduleType?: 'contract';
  recordCountLabel?: string;
}

const fmt = (v?: number) =>
  v != null && Number(v) > 0
    ? Number(v).toLocaleString('zh-CN', { minimumFractionDigits: 0, maximumFractionDigits: 2 })
    : '-';

/** 各模块面板顶部「已完成」整表：按固定大类顺序展示 本周/本月/本年/去年同期，末行小计 */
export function completedSectionRows(section: SectionData, order: string[]) {
  const byCat: Record<string, SectionRow> = {};
  (section.rows || []).forEach((r) => { byCat[r.category] = r; });
  const countByCat: Record<string, any> = {};
  (section.classificationRows || []).forEach((r: any) => { countByCat[r.category] = r; });

  // 固定顺序大类（缺则补 0）+ 兜底追加 order 之外的额外大类
  const orderedCats = [
    ...order,
    ...(section.rows || []).map((r) => r.category).filter((c) => !order.includes(c)),
  ];

  const dataRows = orderedCats.map((cat, i) => {
    const r = byCat[cat];
    return {
      key: i,
      category: cat,
      thisWeek: Number(r?.thisWeek) || 0,
      biWeek: Number(r?.biWeek) || 0,
      thisMonth: Number(r?.thisMonth) || 0,
      thisYear: Number(r?.thisYear) || 0,
      lastYear: Number(r?.lastYearSamePeriod) || 0,
      yearOverYearDiff: r?.yearOverYearDiff,
      customerCount: Number(countByCat[cat]?.customerCount) || 0,
      recordCount: Number(countByCat[cat]?.recordCount) || 0,
      isSubtotal: false,
    };
  });

  dataRows.push({
    key: orderedCats.length,
    category: '小计(元)',
    thisWeek: Number(section.totalThisWeek) || 0,
    biWeek: Number(section.totalBiWeek) || 0,
    thisMonth: Number(section.totalThisMonth) || 0,
    thisYear: Number(section.totalThisYear) || 0,
    lastYear: Number(section.totalLastYear) || 0,
    yearOverYearDiff: section.totalYearOverYearDiff,
    customerCount: Number(section.totalCustomerCount) || 0,
    recordCount: Number(section.totalRecordCount) || 0,
    isSubtotal: true,
  });
  return dataRows;
}

const CompletedSectionTable: React.FC<CompletedSectionTableProps> = ({ section, title, order, thisWeekLabel, moduleType, recordCountLabel }) => {
  if (!section || !section.rows) {
    return <Empty description="暂无已完成数据，请先上传已完成汇总" style={{ margin: '24px 0' }} />;
  }
  const dataRows = completedSectionRows(section, order);

  const weekLabel = thisWeekLabel;
  const biWeekLabel = `双周（${getDashboardBiWeekRange()}）`;
  const monthLabel = `本月（${getMonthRange()}）`;
  const selectedYear = section.selectedYear || new Date().getFullYear();
  const comparisonDate = new Date();
  comparisonDate.setFullYear(selectedYear, comparisonDate.getMonth(), Math.min(comparisonDate.getDate(), new Date(selectedYear, comparisonDate.getMonth() + 1, 0).getDate()));
  const yearLabel = `年度（${selectedYear}年）`;
  const lastYearLabel = getDashboardLastYearSamePeriodLabel(comparisonDate);
  const yearDiffLabel = '年度同期变化';

  const renderAmount = (period: string, periodLabel: string) => (value: number, row: typeof dataRows[0]) => {
    const displayValue = fmt(value);
    if (!moduleType) return displayValue;
    return (
      <DashboardDrilldown
        value={displayValue}
        moduleType={moduleType}
        metricKey={`${moduleType}_completed`}
        title={`${title}${periodLabel}明细`}
        filters={{
          ...(row.isSubtotal ? {} : { category: row.category }),
          period,
        }}
        strong={row.isSubtotal}
      />
    );
  };

  const columns: ColumnsType<typeof dataRows[0]> = [
    {
      title,
      dataIndex: 'category',
      width: 180,
      render: (v, r) => (r.isSubtotal ? <span style={{ fontWeight: 700 }}><DashboardLabel>{v}</DashboardLabel></span> : v),
    },
    { title: weekLabel, dataIndex: 'thisWeek', align: 'right', render: renderAmount('thisWeek', '本周签署') },
    { title: biWeekLabel, dataIndex: 'biWeek', align: 'right', render: renderAmount('biWeek', '双周签署') },
    { title: monthLabel, dataIndex: 'thisMonth', align: 'right', render: renderAmount('thisMonth', '本月签署') },
    { title: yearLabel, dataIndex: 'thisYear', align: 'right', render: renderAmount('thisYear', '本年签署') },
    {
      title: lastYearLabel,
      dataIndex: 'lastYear',
      align: 'right',
      render: renderAmount('lastYearSamePeriod', '去年同期签署'),
    },
  ];
  if (moduleType) {
    columns.push(
      {
        title: yearDiffLabel, dataIndex: 'yearOverYearDiff', align: 'right',
        render: (value?: number) => {
          if (value == null) return '-';
          const diff = Number(value.toFixed(2));
          if (diff === 0) return '0.00';
          const isUp = diff > 0;
          const amount = diff.toLocaleString('zh-CN', { minimumFractionDigits: 2, maximumFractionDigits: 2 });
          return (
            <span title="年初至统计日及去年同月日" style={{ color: isUp ? '#237804' : '#a8071a', whiteSpace: 'nowrap' }}>
              {isUp ? '↑' : '↓'} {amount}
            </span>
          );
        },
      },
      {
        title: '本年客户数', dataIndex: 'customerCount', align: 'right', width: 110,
        render: (value: number, row: any) => (
          <DashboardDrilldown value={value} moduleType={moduleType} groupBy="customer" metricKey={`${moduleType}_completed`} title="已完成新签客户明细" filters={row.isSubtotal ? {} : { category: row.category }} strong={row.isSubtotal} />
        ),
      },
      {
        title: recordCountLabel || '本年记录数', dataIndex: 'recordCount', align: 'right', width: 110,
        render: (value: number, row: any) => (
          <DashboardDrilldown value={value} moduleType={moduleType} metricKey={`${moduleType}_completed`} title="已完成新签合同明细" filters={row.isSubtotal ? {} : { category: row.category }} strong={row.isSubtotal} />
        ),
      },
    );
  }

  const handleExport = () => {
    exportTableToCsv(title, [
      { title, get: (r: any) => r.category },
      { title: weekLabel, get: (r: any) => r.thisWeek },
      { title: biWeekLabel, get: (r: any) => r.biWeek },
      { title: monthLabel, get: (r: any) => r.thisMonth },
      { title: yearLabel, get: (r: any) => r.thisYear },
      { title: lastYearLabel, get: (r: any) => r.lastYear },
      ...(moduleType ? [
        { title: yearDiffLabel, get: (r: typeof dataRows[0]) => r.yearOverYearDiff },
        { title: '本年客户数', get: (r: any) => r.customerCount },
        { title: recordCountLabel || '本年记录数', get: (r: any) => r.recordCount },
      ] : []),
    ], dataRows);
  };

  return (
    <div className="chart-container" style={{ marginBottom: 16 }}>
      <SectionHeader title={title} onExport={handleExport} />
      <Table tableKey={`completed/${moduleType || title}`}
        columns={columns}
        dataSource={dataRows}
        pagination={false}
        size="small"
        rowKey="key"
        className="anomaly-detail-table"
        rowClassName={(r) => (r.isSubtotal ? 'subtotal-row' : '')}
      />
    </div>
  );
};

export default CompletedSectionTable;
