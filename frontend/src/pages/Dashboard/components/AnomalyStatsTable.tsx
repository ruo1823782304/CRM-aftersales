import Table from './DashboardTable';
import DashboardLabel from './DashboardLabel';
import React, { useEffect, useMemo, useState } from 'react';
import { Button, Empty, Spin } from 'antd';
import type { ModuleKey } from './ModuleSelector';
import { useDashboardDetail } from './DashboardDetailContext';
import { getAnomalyStats } from '../../../api/dashboard';
import { exportTableToCsv } from '../utils/exportTable';
import { visibleStatisticRows } from '../utils/statistics';
import {
  ANOMALY_MODULE_LABEL,
  ANOMALY_ROUTE,
  CONTRACT_TAXONOMY,
  HANDOVER_SITUATIONS,
  INVOICE_TAXONOMY,
  ISSUE_SITUATIONS,
  PATCH_TAXONOMY,
  PAYMENT_TAXONOMY,
  SERVICE_LEVELS,
  SERVICE_TYPES,
  UNCLASSIFIED,
} from '../anomalyTaxonomy';

type Group = { group: string; subs: string[] };

interface ModuleCfg {
  groups: Group[];
  flat?: boolean;
  groupLabel?: string;
  subLabel: string;
  countLabel: string;
  amount?: boolean;
  amountLabel?: string;
  rowGroup?: (r: any) => string;
  rowSub: (r: any) => string;
  countKey: string;
  amountKey?: string;
  nav: (group: string, sub: string) => Record<string, string>;
}

interface DisplayRow {
  key: string;
  group: string;
  sub: string;
  count: number;
  customerCount?: number;
  amount: number;
  isSummary?: boolean;
  groupRowSpan?: number;
}

interface AnomalyStatsTableProps {
  module: Exclude<ModuleKey, 'mojiadi' | 'businessLead' | 'bidInfo' | 'businessPromotion' | 'marketPromotion'>;
  suppliedRows?: any[];
  suppliedTotal?: number;
  suppliedCustomerTotal?: number;
  suppliedAmountTotal?: number;
}

const toGroups = (tax: { category: string; details: string[] }[]): Group[] =>
  tax.map((g) => ({ group: g.category, subs: g.details }));

type AnomalyModuleKey = Exclude<ModuleKey, 'mojiadi' | 'businessLead' | 'bidInfo' | 'businessPromotion' | 'marketPromotion'>;

const MODULE_CFG: Record<AnomalyModuleKey, ModuleCfg> = {
  contract: {
    groups: toGroups(CONTRACT_TAXONOMY),
    groupLabel: '问题等级',
    subLabel: '具体分类',
    countLabel: '产品数量',
    amount: true,
    amountLabel: '维护金额（元）',
    rowGroup: (r) => r.category,
    rowSub: (r) => r.detail,
    countKey: 'productCount',
    amountKey: 'amount',
    nav: (g, s) => ({ anomalyCategory: g, anomalyDetail: s }),
  },
  invoice: {
    groups: toGroups(INVOICE_TAXONOMY),
    groupLabel: '问题等级',
    subLabel: '具体分类',
    countLabel: '开票笔次数量',
    amount: true,
    amountLabel: '开票金额（元）',
    rowGroup: (r) => r.category,
    rowSub: (r) => r.detail,
    countKey: 'count',
    amountKey: 'amount',
    nav: (g, s) => ({ anomalyCategory: g, anomalyDetail: s }),
  },
  payment: {
    groups: toGroups(PAYMENT_TAXONOMY),
    groupLabel: '问题等级',
    subLabel: '具体分类',
    countLabel: '回款笔次数量',
    amount: true,
    amountLabel: '回款金额（元）',
    rowGroup: (r) => r.category,
    rowSub: (r) => r.detail,
    countKey: 'count',
    amountKey: 'amount',
    nav: (g, s) => ({ anomalyCategory: g, anomalyDetail: s }),
  },
  issue: {
    groups: [{ group: '', subs: ISSUE_SITUATIONS.filter(situation => situation !== '无问题') }],
    flat: true,
    subLabel: '具体分类',
    countLabel: '异常问题数量',
    rowSub: (r) => r.situation,
    countKey: 'count',
    nav: (_g, s): Record<string, string> => (s === UNCLASSIFIED ? {} : { anomalySituation: s }),
  },
  patch: {
    groups: toGroups(PATCH_TAXONOMY),
    groupLabel: '问题等级',
    subLabel: '具体分类',
    countLabel: '异常补丁数量',
    rowGroup: (r) => r.category,
    rowSub: (r) => r.detail,
    countKey: 'count',
    nav: (g, s) => ({ ...(g !== UNCLASSIFIED ? { anomalyCategory: g } : {}), anomalyDetail: s }),
  },
  service: {
    groups: SERVICE_TYPES.map((st) => ({ group: st, subs: SERVICE_LEVELS })),
    groupLabel: '服务类型',
    subLabel: '问题等级',
    countLabel: '数量',
    rowGroup: (r) => r.serviceType,
    rowSub: (r) => r.category,
    countKey: 'count',
    nav: (g, s) => ({
      ...(g !== UNCLASSIFIED ? { serviceType: g } : {}),
      ...(s !== UNCLASSIFIED ? { anomalyCategory: s } : {}),
    }),
  },
  handover: {
    groups: [{ group: '', subs: HANDOVER_SITUATIONS }],
    flat: true,
    subLabel: '异常情况',
    countLabel: '异常项目数',
    rowSub: (r) => r.situation,
    countKey: 'count',
    nav: (_g, s): Record<string, string> => (s === UNCLASSIFIED ? {} : { anomalySituation: s }),
  },
};

const num = (v: any) => Number(v) || 0;

export function anomalyDisplayRows(module: AnomalyModuleKey, rows: any[]): DisplayRow[] {
  const cfg = MODULE_CFG[module];
  const byKey: Record<string, any> = {};
  rows.forEach((r) => {
    const group = cfg.flat ? '' : (cfg.rowGroup ? cfg.rowGroup(r) : '');
    const sub = cfg.rowSub(r);
    if (module === 'patch' && (group === UNCLASSIFIED || sub === UNCLASSIFIED)) return;
    byKey[`${group}|${sub}`] = r;
  });

  const groupOrder = cfg.groups.map((g) => g.group);
  const subsByGroup: Record<string, string[]> = {};
  cfg.groups.forEach((g) => {
    if (module === 'patch' && g.group === UNCLASSIFIED) return;
    subsByGroup[g.group] = module === 'patch' ? g.subs.filter((sub) => sub !== UNCLASSIFIED) : [...g.subs];
  });
  if (module === 'patch') groupOrder.splice(0, groupOrder.length, ...groupOrder.filter((group) => group !== UNCLASSIFIED));

  rows.forEach((r) => {
    const group = cfg.flat ? '' : (cfg.rowGroup ? cfg.rowGroup(r) : '');
    const sub = cfg.rowSub(r);
    if (module === 'patch' && (group === UNCLASSIFIED || sub === UNCLASSIFIED)) return;
    if (!groupOrder.includes(group)) {
      groupOrder.push(group);
      subsByGroup[group] = [];
    }
    if (!subsByGroup[group].includes(sub)) subsByGroup[group].push(sub);
  });

  const out: DisplayRow[] = [];
  let totalCount = 0;
  let totalAmount = 0;
  groupOrder.forEach((group) => {
    const subs = subsByGroup[group] || [];
    subs.forEach((sub, index) => {
      const raw = byKey[`${group}|${sub}`];
      const count = raw ? raw[cfg.countKey] == null ? NaN : Number(raw[cfg.countKey]) : 0;
      const amount = raw && cfg.amountKey ? raw[cfg.amountKey] == null ? NaN : Number(raw[cfg.amountKey]) : 0;
      totalCount += count;
      totalAmount += amount;
      out.push({
        key: `${group}|${sub}`,
        group,
        sub,
        count,
        customerCount: raw && ['contract', 'invoice', 'payment'].includes(module) ? raw.customerCount == null ? NaN : Number(raw.customerCount) : 0,
        amount,
        groupRowSpan: index === 0 ? subs.length : 0,
      });
    });
  });
  if (module === 'issue') {
    out.sort((left, right) => {
      return right.count - left.count || left.sub.localeCompare(right.sub, 'zh-CN');
    });
  }
  out.push({ key: '__summary__', group: '汇总', sub: '汇总', count: totalCount, customerCount: num(rows[0]?.totalCustomerCount), amount: totalAmount, isSummary: true, groupRowSpan: 1 });
  const visible = visibleStatisticRows(out, ['count', 'customerCount', 'amount']);
  for (const group of groupOrder) {
    const members = visible.filter(row => !row.isSummary && row.group === group);
    members.forEach((row, index) => { row.groupRowSpan = index === 0 ? members.length : 0; });
  }
  return visible;
}

const AnomalyStatsTable: React.FC<AnomalyStatsTableProps> = ({ module, suppliedRows, suppliedTotal, suppliedCustomerTotal, suppliedAmountTotal }) => {
  const openDetail = useDashboardDetail();
  const [rows, setRows] = useState<any[]>([]);
  const [loading, setLoading] = useState(true);
  const cfg = MODULE_CFG[module];

  useEffect(() => {
    if (suppliedRows) { setRows(suppliedRows); setLoading(false); return; }
    setLoading(true);
    getAnomalyStats(module)
      .then((res: any) => setRows(res.data?.rows || []))
      .catch(() => setRows([]))
      .finally(() => setLoading(false));
  }, [module, suppliedRows]);

  const displayRows = useMemo(() => anomalyDisplayRows(module, rows).map(row => row.isSummary ? { ...row,
    ...(suppliedTotal == null ? {} : { count: suppliedTotal }), ...(suppliedCustomerTotal == null ? {} : { customerCount: suppliedCustomerTotal }),
    ...(suppliedAmountTotal == null ? {} : { amount: suppliedAmountTotal }) } : row), [module, rows, suppliedTotal, suppliedCustomerTotal, suppliedAmountTotal]);
  const unclassifiedPatchCount = module === 'patch' && suppliedTotal != null
    ? suppliedTotal - displayRows.filter(row => !row.isSummary).reduce((total, row) => total + row.count, 0) : 0;

  const handleClick = (row: DisplayRow, customer = false) => {
    const filters = row.isSummary ? {} : cfg.nav(row.group, row.sub);
    openDetail?.({
      moduleType: module,
      metricKey: module === 'issue' ? 'issue_classified' : `${module}_anomaly`,
      title: row.isSummary ? `${ANOMALY_MODULE_LABEL[module]}异常明细` : `${ANOMALY_MODULE_LABEL[module]}异常明细-${row.sub}`,
      filters,
      ...(customer ? { groupBy: 'customer' as const } : {}),
    });
  };

  const clickable = (value: number, row: DisplayRow, customer = false) => (
    <button type="button" className="dashboard-drilldown"
      style={{ fontWeight: row.isSummary ? 700 : 400 }}
      onClick={() => handleClick(row, customer)}
      title="点击查看对应异常明细"
    >
      {Number.isFinite(value) ? value.toLocaleString() : '—'}
    </button>
  );

  const columns = useMemo(() => {
    const cols: any[] = [];
    if (!cfg.flat) {
      cols.push({
        title: cfg.groupLabel,
        dataIndex: 'group',
        width: 130,
        onCell: (row: DisplayRow) => (row.isSummary ? { colSpan: 2 } : { rowSpan: row.groupRowSpan }),
        render: (value: string, row: DisplayRow) => (row.isSummary ? <span style={{ fontWeight: 700 }}>汇总</span> : <DashboardLabel>{value}</DashboardLabel>),
      });
    }
    cols.push({
      title: cfg.subLabel,
      dataIndex: 'sub',
      onCell: (row: DisplayRow) => (!cfg.flat && row.isSummary ? { colSpan: 0 } : {}),
      render: (value: string, row: DisplayRow) => (row.isSummary ? (cfg.flat ? <span style={{ fontWeight: 700 }}>汇总</span> : '') : <DashboardLabel>{value}</DashboardLabel>),
    });
    if (['contract', 'invoice', 'payment'].includes(module)) cols.push({
      title: '客户数量', dataIndex: 'customerCount', width: 120, align: 'right' as const,
      render: (value: number, row: DisplayRow) => clickable(value, row, true),
    });
    cols.push({
      title: cfg.countLabel,
      dataIndex: 'count',
      width: 150,
      align: 'right' as const,
      render: (value: number, row: DisplayRow) => clickable(value, row),
    });
    if (cfg.amount) {
      cols.push({
        title: cfg.amountLabel,
        dataIndex: 'amount',
        width: 160,
        align: 'right' as const,
        render: (value: number, row: DisplayRow) => (row.isSummary ? <span style={{ fontWeight: 700 }}>{value.toLocaleString()}</span> : value.toLocaleString()),
      });
    }
    return cols;
  }, [cfg, module]);

  const handleExport = () => {
    const cols: { title: string; get: (r: DisplayRow) => any }[] = [];
    if (!cfg.flat) cols.push({ title: cfg.groupLabel || '分组', get: (r) => (r.isSummary ? '汇总' : r.group) });
    cols.push({ title: cfg.subLabel, get: (r) => (r.isSummary && !cfg.flat ? '' : r.sub) });
    if (['contract', 'invoice', 'payment'].includes(module)) cols.push({ title: '客户数量', get: (r) => r.customerCount });
    cols.push({ title: cfg.countLabel, get: (r) => r.count });
    if (cfg.amount) cols.push({ title: cfg.amountLabel || '金额', get: (r) => r.amount });
    exportTableToCsv(`${ANOMALY_MODULE_LABEL[module]}异常统计`, cols, displayRows);
  };

  if (loading) return <div style={{ textAlign: 'center', padding: 32 }}><Spin /></div>;

  return (
    <div className="chart-container" style={{ marginBottom: 16 }}>
      <div className="chart-title-row">
        <div className="chart-title" style={{ marginBottom: 0 }}>异常统计</div>
        <span>
          <Button type="link" size="small" onClick={handleExport} style={{ padding: 0, marginRight: 12 }}>导出</Button>
          <Button type="link" onClick={() => handleClick({ key: '__summary__', group: '汇总', sub: '汇总', count: 0, amount: 0, isSummary: true })}>
            查看{ANOMALY_MODULE_LABEL[module]}异常明细 →
          </Button>
        </span>
      </div>
      {unclassifiedPatchCount > 0 && <p>有 {unclassifiedPatchCount} 条异常尚未填写完整分类，已计入合计，可点击合计查看明细。</p>}
      {displayRows.length > 1 || displayRows.some(row => row.isSummary && row.count > 0) ? (
        <Table tableKey={`anomaly/stats/${module}`}
          rowKey="key"
          dataSource={displayRows}
          columns={columns}
          pagination={false}
          size="small"
          bordered
          className="anomaly-detail-table"
          rowClassName={(row: DisplayRow, index) => row.isSummary ? 'subtotal-row' : (module === 'issue' && index % 2 === 1 ? 'dashboard-zebra-row' : '')}
        />
      ) : <Empty description="暂无异常统计" />}
    </div>
  );
};

export default AnomalyStatsTable;
