import React from 'react';
import { Table, Empty } from 'antd';
import type { ColumnsType } from 'antd/es/table';
import SectionHeader from './SectionHeader';
import { exportTableToCsv } from '../utils/exportTable';

interface SectionRow {
  category: string;
  thisWeek: number;
  thisMonth: number;
  thisYear: number;
  lastYearSamePeriod: number;
}

interface SectionData {
  rows?: SectionRow[];
  totalThisWeek?: number;
  totalThisMonth?: number;
  totalThisYear?: number;
  totalLastYear?: number;
}

interface CompletedSectionTableProps {
  /** completedStats 中对应模块的区段（xinqian/kaipiao/huikuan） */
  section?: SectionData | null;
  /** 首列表头，如「已完成新签」 */
  title: string;
  /** 大类固定显示顺序 */
  order: string[];
}

const fmt = (v?: number) =>
  v != null && Number(v) > 0
    ? Number(v).toLocaleString('zh-CN', { minimumFractionDigits: 0, maximumFractionDigits: 2 })
    : '-';

/** 各模块面板顶部「已完成」整表：按固定大类顺序展示 本周/本月/本年/去年同期，末行小计 */
const CompletedSectionTable: React.FC<CompletedSectionTableProps> = ({ section, title, order }) => {
  if (!section || !section.rows) {
    return <Empty description="暂无已完成数据，请先上传已完成汇总" style={{ margin: '24px 0' }} />;
  }

  const byCat: Record<string, SectionRow> = {};
  (section.rows || []).forEach((r) => { byCat[r.category] = r; });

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
      thisMonth: Number(r?.thisMonth) || 0,
      thisYear: Number(r?.thisYear) || 0,
      lastYear: Number(r?.lastYearSamePeriod) || 0,
      isSubtotal: false,
    };
  });

  dataRows.push({
    key: orderedCats.length,
    category: '小计(元)',
    thisWeek: Number(section.totalThisWeek) || 0,
    thisMonth: Number(section.totalThisMonth) || 0,
    thisYear: Number(section.totalThisYear) || 0,
    lastYear: Number(section.totalLastYear) || 0,
    isSubtotal: true,
  });

  const columns: ColumnsType<typeof dataRows[0]> = [
    {
      title,
      dataIndex: 'category',
      width: 180,
      render: (v, r) => (r.isSubtotal ? <span style={{ fontWeight: 700 }}>{v}</span> : v),
    },
    { title: '本周', dataIndex: 'thisWeek', align: 'right', render: fmt },
    { title: '本月', dataIndex: 'thisMonth', align: 'right', render: fmt },
    { title: '本年', dataIndex: 'thisYear', align: 'right', render: fmt },
    {
      title: `${new Date().getFullYear() - 1}年同期`,
      dataIndex: 'lastYear',
      align: 'right',
      render: fmt,
    },
  ];

  const handleExport = () => {
    exportTableToCsv(title, [
      { title, get: (r: any) => r.category },
      { title: '本周', get: (r: any) => r.thisWeek },
      { title: '本月', get: (r: any) => r.thisMonth },
      { title: '本年', get: (r: any) => r.thisYear },
      { title: `${new Date().getFullYear() - 1}年同期`, get: (r: any) => r.lastYear },
    ], dataRows);
  };

  return (
    <div className="chart-container" style={{ marginBottom: 16 }}>
      <SectionHeader title={title} onExport={handleExport} />
      <Table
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
