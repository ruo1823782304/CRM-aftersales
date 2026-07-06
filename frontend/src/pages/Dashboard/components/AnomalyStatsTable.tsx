import React, { useEffect, useMemo, useState } from 'react';
import { Button, Empty, Spin, Table } from 'antd';
import { useNavigate } from 'react-router-dom';
import type { ModuleKey } from './ModuleSelector';
import { getAnomalyStats } from '../../../api/dashboard';
import { exportTableToCsv } from '../utils/exportTable';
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
  moveNoProblemLast,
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
  amount: number;
  isSummary?: boolean;
  groupRowSpan?: number;
}

interface AnomalyStatsTableProps {
  module: Exclude<ModuleKey, 'mojiadi'>;
}

const toGroups = (tax: { category: string; details: string[] }[]): Group[] =>
  tax.map((g) => ({ group: g.category, subs: g.details }));

type AnomalyModuleKey = Exclude<ModuleKey, 'mojiadi'>;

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
    nav: (g, s) => ({ ...(g !== UNCLASSIFIED ? { anomalyCategory: g } : {}), anomalyDetail: s }),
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
    nav: (g, s) => ({ ...(g !== UNCLASSIFIED ? { anomalyCategory: g } : {}), anomalyDetail: s }),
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
    nav: (g, s) => ({ ...(g !== UNCLASSIFIED ? { anomalyCategory: g } : {}), anomalyDetail: s }),
  },
  issue: {
    groups: [{ group: '', subs: ISSUE_SITUATIONS }],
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
    countLabel: '数量',
    rowSub: (r) => r.situation,
    countKey: 'count',
    nav: (_g, s): Record<string, string> => (s === UNCLASSIFIED ? {} : { anomalySituation: s }),
  },
};

const num = (v: any) => Number(v) || 0;

const AnomalyStatsTable: React.FC<AnomalyStatsTableProps> = ({ module }) => {
  const navigate = useNavigate();
  const [rows, setRows] = useState<any[]>([]);
  const [loading, setLoading] = useState(true);
  const cfg = MODULE_CFG[module];

  useEffect(() => {
    setLoading(true);
    getAnomalyStats(module)
      .then((res: any) => setRows(res.data?.rows || []))
      .catch(() => setRows([]))
      .finally(() => setLoading(false));
  }, [module]);

  const displayRows = useMemo<DisplayRow[]>(() => {
    const byKey: Record<string, any> = {};
    rows.forEach((r) => {
      const group = cfg.flat ? '' : (cfg.rowGroup ? cfg.rowGroup(r) : '');
      byKey[`${group}|${cfg.rowSub(r)}`] = r;
    });

    const groupOrder = cfg.groups.map((g) => g.group);
    const subsByGroup: Record<string, string[]> = {};
    cfg.groups.forEach((g) => { subsByGroup[g.group] = [...g.subs]; });

    rows.forEach((r) => {
      const group = cfg.flat ? '' : (cfg.rowGroup ? cfg.rowGroup(r) : '');
      const sub = cfg.rowSub(r);
      if (!groupOrder.includes(group)) {
        groupOrder.push(group);
        subsByGroup[group] = [];
      }
      if (!subsByGroup[group].includes(sub)) subsByGroup[group].push(sub);
    });
    if (module === 'issue') subsByGroup[''] = moveNoProblemLast(subsByGroup[''] || []);

    const out: DisplayRow[] = [];
    let totalCount = 0;
    let totalAmount = 0;
    groupOrder.forEach((group) => {
      const subs = subsByGroup[group] || [];
      subs.forEach((sub, index) => {
        const raw = byKey[`${group}|${sub}`];
        const count = raw ? num(raw[cfg.countKey]) : 0;
        const amount = raw && cfg.amountKey ? num(raw[cfg.amountKey]) : 0;
        totalCount += count;
        totalAmount += amount;
        out.push({
          key: `${group}|${sub}`,
          group,
          sub,
          count,
          amount,
          groupRowSpan: index === 0 ? subs.length : 0,
        });
      });
    });
    out.push({ key: '__summary__', group: '汇总', sub: '汇总', count: totalCount, amount: totalAmount, isSummary: true, groupRowSpan: 1 });
    return out;
  }, [rows, cfg]);

  const handleClick = (row: DisplayRow) => {
    if (row.isSummary) {
      navigate(ANOMALY_ROUTE[module]);
      return;
    }
    const qs = new URLSearchParams(cfg.nav(row.group, row.sub)).toString();
    navigate(`${ANOMALY_ROUTE[module]}${qs ? `?${qs}` : ''}`);
  };

  const clickable = (value: number, row: DisplayRow) => (
    <span
      style={{ cursor: 'pointer', color: '#0071e3', fontWeight: row.isSummary ? 700 : 400 }}
      onClick={() => handleClick(row)}
      title="点击查看对应异常明细"
    >
      {value.toLocaleString()}
    </span>
  );

  const columns = useMemo(() => {
    const cols: any[] = [];
    if (!cfg.flat) {
      cols.push({
        title: cfg.groupLabel,
        dataIndex: 'group',
        width: 130,
        onCell: (row: DisplayRow) => (row.isSummary ? { colSpan: 2 } : { rowSpan: row.groupRowSpan }),
        render: (value: string, row: DisplayRow) => (row.isSummary ? <span style={{ fontWeight: 700 }}>汇总</span> : value),
      });
    }
    cols.push({
      title: cfg.subLabel,
      dataIndex: 'sub',
      onCell: (row: DisplayRow) => (!cfg.flat && row.isSummary ? { colSpan: 0 } : {}),
      render: (value: string, row: DisplayRow) => (row.isSummary ? (cfg.flat ? <span style={{ fontWeight: 700 }}>汇总</span> : '') : value),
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
          <Button type="link" onClick={() => navigate(ANOMALY_ROUTE[module])}>
            跳转到{ANOMALY_MODULE_LABEL[module]}异常 →
          </Button>
        </span>
      </div>
      {displayRows.length > 1 ? (
        <Table
          rowKey="key"
          dataSource={displayRows}
          columns={columns}
          pagination={false}
          size="small"
          bordered
          className="anomaly-detail-table"
          rowClassName={(row: DisplayRow) => (row.isSummary ? 'subtotal-row' : '')}
        />
      ) : <Empty description="暂无异常统计" />}
    </div>
  );
};

export default AnomalyStatsTable;
