import Table from './DashboardTable';
import React, { useMemo } from 'react';
import SectionHeader from './SectionHeader';
import { formatBusinessDate } from '../../../utils/businessDates';
import { visibleStatisticRows } from '../utils/statistics';

const STATUS_ORDER = ['意向沟通', '方案交流', '关系建联', '需求确认', '采购竞争', '价格磋商', '预售沟通', '合同签署'];

export interface BusinessLeadAnalysisRow {
  key?: string;
  statusCategory: string;
  outputAmount: number;
  count: number;
  isSummary?: boolean;
}

interface BusinessLeadAnalysisTableProps {
  embedded?: boolean;
  rows?: any[];
  generatedAt?: string;
  onOpenDetail?: (row: BusinessLeadAnalysisRow) => void;
}

const num = (value: unknown) => value == null || value === '' ? NaN : Number(value);
const amountText = (value: number) => Number.isFinite(value) ? value.toLocaleString('zh-CN', { maximumFractionDigits: 2 }) : '—';

export const normalizeBusinessLeadAnalysisRows = (source: any[] = []): BusinessLeadAnalysisRow[] => {
  const grouped = new Map<string, { outputAmount: number; count: number }>();
  source.forEach((row) => {
    const statusCategory = String(row?.statusCategory || '未分类').trim() || '未分类';
    const current = grouped.get(statusCategory) || { outputAmount: 0, count: 0 };
    current.outputAmount += num(row?.outputAmount);
    current.count += num(row?.count);
    grouped.set(statusCategory, current);
  });

  const statuses = [
    ...STATUS_ORDER,
    ...Array.from(grouped.keys()).filter(status => !STATUS_ORDER.includes(status)).sort((a, b) => a.localeCompare(b, 'zh-CN')),
  ];
  const result: BusinessLeadAnalysisRow[] = statuses.map(statusCategory => ({
    key: statusCategory,
    statusCategory,
    ...(grouped.get(statusCategory) || { outputAmount: 0, count: 0 }),
  }));
  result.push({
    key: '__summary__',
    statusCategory: '合计',
    outputAmount: result.reduce((sum, row) => sum + row.outputAmount, 0),
    count: result.reduce((sum, row) => sum + row.count, 0),
    isSummary: true,
  });
  return result;
};

const BusinessLeadAnalysisTable: React.FC<BusinessLeadAnalysisTableProps> = ({ rows, generatedAt, onOpenDetail, embedded }) => {
  const displayRows = useMemo(() => visibleStatisticRows(normalizeBusinessLeadAnalysisRows(rows), ['outputAmount', 'count']), [rows]);
  const metric = (value: string, row: BusinessLeadAnalysisRow) => onOpenDetail ? (
    <button type="button" className="dashboard-drilldown" onClick={() => onOpenDetail(row)}>
      {value}
    </button>
  ) : value;

  return (
    <div className={embedded ? undefined : 'chart-container weekly-section'}>
      {!embedded && <SectionHeader title="线索跟进统计" />}
      {generatedAt && (
        <div className="dashboard-metric-meta" style={{ marginBottom: 12 }}>
          <span>数据源：线索跟进</span><span>统计生成日期：{formatBusinessDate(generatedAt)}</span>
        </div>
      )}
      <Table tableKey="lead/status-analysis"
        rowKey="key"
        dataSource={displayRows}
        pagination={false}
        size="small"
        bordered
        className="anomaly-detail-table weekly-data-table"
        columns={[
          {
            title: '状态分类',
            dataIndex: 'statusCategory',
            width: 180,
            render: (value: string, row: BusinessLeadAnalysisRow) => row.isSummary ? <strong>{value}</strong> : value,
          },
          {
            title: '产出（万元）',
            dataIndex: 'outputAmount',
            width: 180,
            align: 'right',
            render: (value: number, row: BusinessLeadAnalysisRow) => metric(amountText(num(value)), row),
          },
          {
            title: '数量',
            dataIndex: 'count',
            width: 120,
            align: 'right',
            render: (value: number, row: BusinessLeadAnalysisRow) => metric(amountText(value), row),
          },
        ]}
        rowClassName={(row) => row.isSummary ? 'subtotal-row' : ''}
      />
    </div>
  );
};

export default BusinessLeadAnalysisTable;
