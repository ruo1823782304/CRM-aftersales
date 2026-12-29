import Table from './DashboardTable';
import type { ReactNode } from 'react';
import { ADJUST_CONTENT_OPTIONS, MAINTAIN_TYPE_OPTIONS } from '../../Mojiadi/options';
import { exportTableToCsv } from '../utils/exportTable';
import SectionHeader from './SectionHeader';
import { visibleStatisticRows } from '../utils/statistics';

const periods = [
  { title: '本周', key: 'thisWeek', range: 'week' },
  { title: '双周', key: 'biWeek', range: 'biweek' },
  { title: '本月', key: 'thisMonth', range: 'month' },
  { title: '本年', key: 'thisYear', range: 'year' },
] as const;

type Counts = Record<typeof periods[number]['key'], number>;
type AdjustmentStat = Partial<Counts> & { maintainType: string; adjustContent: string };
type AdjustmentRow = Counts & { key: string; maintainType: string; adjustContent: string; total?: boolean; rowSpan?: number };
type AdjustmentFilter = { period: string; maintainType?: string; adjustContent?: string; changeOnly?: string };

const emptyCounts = { thisWeek: 0, biWeek: 0, thisMonth: 0, thisYear: 0 };
const adjustmentKey = (type: string, content: string) => `${type}/${content}`;

export function mojiadiAdjustmentRows(stats: AdjustmentStat[], activePeriod?: string, selectedType?: string) {
  const counts = new Map(stats.map(row => [adjustmentKey(row.maintainType, row.adjustContent), row]));
  const rows: AdjustmentRow[] = MAINTAIN_TYPE_OPTIONS.flatMap(maintainType => {
    const options = ADJUST_CONTENT_OPTIONS.filter(content => (maintainType === '删除数据') === (content === '整条删除'));
    return options.map((adjustContent, index) => {
      const key = adjustmentKey(maintainType, adjustContent);
      return { ...emptyCounts, ...counts.get(key), key, maintainType, adjustContent, rowSpan: index === 0 ? options.length : 0 };
    });
  });
  const visiblePeriods = activePeriod ? periods.filter(item => item.range === activePeriod) : periods;
  const visibleRows = visibleStatisticRows(rows.filter(row => !selectedType || (selectedType === 'changed' ? row.maintainType !== '新增数据' : row.maintainType === selectedType)), visiblePeriods.map(item => item.key));
  for (const row of visibleRows) {
    const siblings = visibleRows.filter(item => item.maintainType === row.maintainType);
    row.rowSpan = siblings[0] === row ? siblings.length : 0;
  }
  const total = { key: 'total', maintainType: '合计', adjustContent: '', total: true, ...emptyCounts };
  for (const row of visibleRows) {
    for (const { key } of periods) total[key] += row[key] == null ? NaN : Number(row[key]);
  }
  visibleRows.push(total);

  return visibleRows;
}

export default function MojiadiAdjustmentTable({ stats, onDetail, heading = '按调整类型统计', activePeriod, maintainType: selectedType }: {
  stats: AdjustmentStat[];
  activePeriod?: string;
  maintainType?: string;
  onDetail: (title: string, filters: AdjustmentFilter) => void;
  heading?: ReactNode;
}) {
  const visiblePeriods = activePeriod ? periods.filter(item => item.range === activePeriod) : periods;
  const visibleRows = mojiadiAdjustmentRows(stats, activePeriod, selectedType);

  return (
    <>
      <SectionHeader title={heading} onExport={() => exportTableToCsv(`摸家底调整类型统计_${visiblePeriods.map(item => item.title).join('_')}_${selectedType === 'changed' ? '修改删除' : selectedType || '全部调整'}`, [
        { title: '维护类型', get: row => row.maintainType },
        { title: '调整内容', get: row => row.adjustContent },
        ...visiblePeriods.map(({ title, key }) => ({ title, get: (row: AdjustmentRow) => row[key] })),
      ], visibleRows)} />
      <Table<AdjustmentRow> tableKey={`mojiadi/adjustments/${activePeriod || 'all'}/${selectedType || 'all'}`}
        rowKey="key" dataSource={visibleRows} pagination={false} size="small" bordered
        className="anomaly-detail-table" rowClassName={row => row.total ? 'subtotal-row' : ''}
        scroll={{ x: 650 }}
        columns={[
          { title: '维护类型', dataIndex: 'maintainType', width: 140, onCell: row => ({ rowSpan: row.rowSpan }) },
          { title: '调整内容', dataIndex: 'adjustContent', width: 180 },
          ...visiblePeriods.map(({ title, key, range }) => ({
            title, dataIndex: key, align: 'right' as const,
            render: (value: number, row: AdjustmentRow) => value != null && Number.isFinite(value) && value !== 0
              ? <button type="button" className="dashboard-drilldown" onClick={() => onDetail(
                `${title}${row.total ? '摸家底调整' : `${row.maintainType} · ${row.adjustContent}`}明细`,
                row.total ? { period: range, ...(selectedType === 'changed' ? { changeOnly: 'true' } : selectedType ? { maintainType: selectedType } : {}) } : { period: range, maintainType: row.maintainType, adjustContent: row.adjustContent },
              )}>{value.toLocaleString('zh-CN')}</button>
              : value == null || !Number.isFinite(value) ? '—' : 0,
          })),
        ]}
      />
    </>
  );
}
