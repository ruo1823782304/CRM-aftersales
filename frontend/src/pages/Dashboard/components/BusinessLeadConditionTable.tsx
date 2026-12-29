import { BUSINESS_LEAD_STAKES } from '../../../api/businessLead';
import Table from './DashboardTable';
import type { LeadConditionStats } from '../../../api/dashboard';
import DashboardDrilldown from './DashboardDrilldown';
import { visibleStatisticRows } from '../utils/statistics';

const CONDITIONS = [
  { conditionKey: 'customerHasBudget', label: '客户是否有预算' },
  { conditionKey: 'ourCompanyIsIntendedVendor', label: '我司是否是意向厂商' },
  { conditionKey: 'projectHasHandshake', label: '工程是否握手' },
];

export function businessLeadConditionData(stats: LeadConditionStats[] = []) {
  // 保留旧数据的非法选项列，不能将其静默算作“未填写”。
  const values = [...new Set(['是', '否', '未填写', ...stats.filter(row => CONDITIONS.some(c => c.conditionKey === row.conditionKey)).map(row => row.conditionValue)])];
  const rows = CONDITIONS.map(condition => ({
    ...condition,
    counts: Object.fromEntries(values.map(value => [value, stats
      .filter(row => row.conditionKey === condition.conditionKey && row.conditionValue === value)
      .reduce((sum, row) => sum + (row.count == null ? NaN : Number(row.count)), 0)])),
  }));
  return { values, rows };
}

export function businessLeadStakeData(stats: LeadConditionStats[] = []) {
  return BUSINESS_LEAD_STAKES.map(stake => ({
    conditionKey: stake.key, label: stake.label,
    counts: Object.fromEntries(['已打桩', '未填写'].map(value => [value, stats
      .filter(row => row.conditionKey === stake.key && row.conditionValue === value)
      .reduce((sum, row) => sum + (row.count == null ? NaN : Number(row.count)), 0)])),
  }));
}

export default function BusinessLeadConditionTable({ stats, dimension }: { stats?: LeadConditionStats[]; dimension: 'conditions' | 'stakes' }) {
  const { values, rows } = businessLeadConditionData(stats);
  const stakes = businessLeadStakeData(stats);
  return dimension === 'conditions' ?
    <Table tableKey="lead/conditions" rowKey="conditionKey" dataSource={visibleStatisticRows(rows.map(row => ({ ...row, ...row.counts })), values)} pagination={false} size="small" bordered
      className="anomaly-detail-table" scroll={{ x: 600 }} columns={[
        { title: '条件', dataIndex: 'label', width: 200 },
        ...values.map(value => ({ title: value, key: value, align: 'right' as const,
          render: (_: unknown, row: typeof rows[number]) => <DashboardDrilldown value={row.counts[value]}
            moduleType="business_lead" metricKey="business_lead_condition" title={`${row.label}：${value}线索明细`}
            filters={{ conditionKey: row.conditionKey, conditionValue: value }} /> })),
      ]} /> :
      <Table tableKey="lead/stakes" rowKey="conditionKey" dataSource={visibleStatisticRows(stakes.map(row => ({ ...row, ...row.counts })), ['已打桩', '未填写'])} pagination={false} size="small" bordered
        className="anomaly-detail-table" scroll={{ x: 600 }} columns={[
          { title: '桩子', dataIndex: 'label', width: 300 },
          ...['已打桩', '未填写'].map(value => ({ title: value, key: value, align: 'right' as const,
            render: (_: unknown, row: typeof stakes[number]) => <DashboardDrilldown value={row.counts[value]}
              moduleType="business_lead" metricKey="business_lead_condition" title={`${row.label}：${value}线索明细`}
              filters={{ conditionKey: row.conditionKey, conditionValue: value }} /> })),
        ]} />;
}
