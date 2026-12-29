import Table from './DashboardTable';
import React, { useMemo } from 'react';
import { Alert, Empty } from 'antd';
import SectionHeader from './SectionHeader';
import DashboardDrilldown from './DashboardDrilldown';
import { exportTableToCsv } from '../utils/exportTable';
import { visibleStatisticRows } from '../utils/statistics';

interface CompletedCategoryTableProps {
  section?: any;
  moduleType: 'invoice' | 'payment';
  title: string;
  countLabel: string;
}

export const COMPLETED_DISPLAY_ORDER = ['标准维护', '制度升级', '商务款', '项目尾款'];
const num = (value: any) => Number(value) || 0;

export function completedCategoryRows(section: any) {
    const source = section?.classificationRows || [];
    const categories = [...COMPLETED_DISPLAY_ORDER, ...source.map((row: any) => row.category)
      .filter((category: string) => !COMPLETED_DISPLAY_ORDER.includes(category))];
    const result: any[] = categories.map(category => {
      const row = source.find((item: any) => item.category === category);
      return { key: category, label: category, category, amount: row ? row.amount : 0,
        customerCount: row ? row.customerCount : 0, recordCount: row ? row.recordCount : 0 };
    });
    result.push({
      key: 'total', label: '合计', amount: num(section?.totalThisYear),
      customerCount: num(section?.totalCustomerCount), recordCount: num(section?.totalRecordCount),
      isSummary: true,
    });
    return visibleStatisticRows(result, ['amount', 'customerCount', 'recordCount']);
}

const CompletedCategoryTable: React.FC<CompletedCategoryTableProps> = ({ section, moduleType, title, countLabel }) => {
  const rows = useMemo(() => completedCategoryRows(section), [section]);

  if (!section) return <Empty description="暂无已完成数据" />;

  const detail = (row: any) => ({
    category: row.isSummary ? undefined : row.category,
  });

  return (
    <div className="chart-container" style={{ marginBottom: 16 }}>
      <SectionHeader
        title={title}
        onExport={() => exportTableToCsv(title, [
          { title: '分类', get: (row: any) => row.label },
          { title: '已完成金额', get: (row: any) => row.amount },
          { title: '客户数', get: (row: any) => row.customerCount },
          { title: countLabel, get: (row: any) => row.recordCount },
        ], rows)}
      />
      {rows.some(row => row.category && !COMPLETED_DISPLAY_ORDER.includes(row.category)) && (
        <Alert type="warning" showIcon message="存在异常分类数据，已计入合计；请通过异常分类行查看原始数据。" />
      )}
      <Table tableKey={`${moduleType}/completed-category`}
        rowKey="key"
        dataSource={rows}
        pagination={false}
        size="small"
        bordered
        className="anomaly-detail-table"
        rowClassName={(row: any) => (row.isSummary ? 'subtotal-row' : '')}
        columns={[
          { title: '分类', dataIndex: 'label', width: 220 },
          {
            title: '已完成金额', dataIndex: 'amount', align: 'right' as const,
            render: (value: number, row: any) => (
              <DashboardDrilldown value={value} moduleType={moduleType} metricKey={`${moduleType}_completed`} title={`${title}明细`} filters={detail(row)} strong={row.isSummary} />
            ),
          },
          {
            title: '客户数', dataIndex: 'customerCount', width: 120, align: 'right' as const,
            render: (value: number, row: any) => (
              <DashboardDrilldown value={value} moduleType={moduleType} groupBy="customer" metricKey={`${moduleType}_completed`} title={`${title}客户明细`} filters={detail(row)} strong={row.isSummary} />
            ),
          },
          {
            title: countLabel, dataIndex: 'recordCount', width: 120, align: 'right' as const,
            render: (value: number, row: any) => (
              <DashboardDrilldown value={value} moduleType={moduleType} metricKey={`${moduleType}_completed`} title={`${title}${countLabel}明细`} filters={detail(row)} strong={row.isSummary} />
            ),
          },
        ]}
      />
    </div>
  );
};

export default CompletedCategoryTable;
