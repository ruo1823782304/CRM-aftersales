import React from 'react';
import { Table, Empty } from 'antd';
import type { ColumnsType } from 'antd/es/table';

interface CompletedRow {
  category: string;
  thisWeek: number;
  thisMonth: number;
  thisYear: number;
  lastYearSamePeriod: number;
}

interface SectionData {
  rows: CompletedRow[];
  totalThisWeek: number;
  totalThisMonth: number;
  totalThisYear: number;
  totalLastYear: number;
}

interface CompletedTableProps {
  data: {
    hasData: boolean;
    xinqian?: SectionData;
    kaipiao?: SectionData;
    huikuan?: SectionData;
  } | null;
  loading: boolean;
}

const fmt = (v: number) =>
  v != null ? v.toLocaleString('zh-CN', { minimumFractionDigits: 0, maximumFractionDigits: 2 }) : '-';

const CompletedTable: React.FC<CompletedTableProps> = ({ data, loading }) => {
  if (!data || !data.hasData) {
    return <Empty description="暂无已完成数据，请先上传已完成汇总" />;
  }

  const buildRows = (section: SectionData | undefined, groupName: string) => {
    if (!section) return [];
    const rows = (section.rows || []).map((r, i) => ({
      key: `${groupName}-${i}`,
      category: r.category,
      thisWeek: r.thisWeek,
      thisMonth: r.thisMonth,
      thisYear: r.thisYear,
      lastYear: r.lastYearSamePeriod,
      isSubtotal: false,
      isGroupHeader: false,
    }));
    // 小计行
    rows.push({
      key: `${groupName}-subtotal`,
      category: `${groupName}小计`,
      thisWeek: section.totalThisWeek,
      thisMonth: section.totalThisMonth,
      thisYear: section.totalThisYear,
      lastYear: section.totalLastYear,
      isSubtotal: true,
      isGroupHeader: false,
    });
    return rows;
  };

  const allRows = [
    { key: 'h-xinqian', category: '已完成新签', thisWeek: 0, thisMonth: 0, thisYear: 0, lastYear: 0, isSubtotal: false, isGroupHeader: true },
    ...buildRows(data.xinqian, '新签'),
    { key: 'h-kaipiao', category: '已完成开票', thisWeek: 0, thisMonth: 0, thisYear: 0, lastYear: 0, isSubtotal: false, isGroupHeader: true },
    ...buildRows(data.kaipiao, '开票'),
    { key: 'h-huikuan', category: '已完成回款', thisWeek: 0, thisMonth: 0, thisYear: 0, lastYear: 0, isSubtotal: false, isGroupHeader: true },
    ...buildRows(data.huikuan, '回款'),
  ];

  const columns: ColumnsType<typeof allRows[0]> = [
    {
      title: '类别',
      dataIndex: 'category',
      width: 180,
      render: (v, r) => r.isGroupHeader
        ? <span style={{ fontWeight: 700, color: '#0071e3' }}>{v}</span>
        : r.isSubtotal
          ? <span style={{ fontWeight: 700 }}>{v}</span>
          : v,
    },
    {
      title: '本周',
      dataIndex: 'thisWeek',
      width: 110,
      align: 'right',
      render: (v, r) => r.isGroupHeader ? '' : fmt(v),
    },
    {
      title: '本月',
      dataIndex: 'thisMonth',
      width: 110,
      align: 'right',
      render: (v, r) => r.isGroupHeader ? '' : fmt(v),
    },
    {
      title: '本年',
      dataIndex: 'thisYear',
      width: 110,
      align: 'right',
      render: (v, r) => r.isGroupHeader ? '' : fmt(v),
    },
    {
      title: `${new Date().getFullYear() - 1}年同期`,
      dataIndex: 'lastYear',
      width: 120,
      align: 'right',
      render: (v, r) => r.isGroupHeader ? '' : (v > 0 ? fmt(v) : '-'),
    },
  ];

  return (
    <Table
      columns={columns}
      dataSource={allRows}
      loading={loading}
      pagination={false}
      size="small"
      rowKey="key"
      rowClassName={(r) => r.isSubtotal ? 'subtotal-row' : ''}
    />
  );
};

export default CompletedTable;
