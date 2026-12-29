import Table from './DashboardTable';
import React, { useEffect, useMemo, useState } from 'react';
import { Spin, Empty, Button } from 'antd';
import { useNavigate } from 'react-router-dom';
import GlassCard from './GlassCard';
import ModuleSelector, { type ModuleKey } from './ModuleSelector';
import { getAnomalyStats } from '../../../api/dashboard';
import {
  ANOMALY_ROUTE, ANOMALY_MODULE_LABEL, UNCLASSIFIED,
  CONTRACT_TAXONOMY, INVOICE_TAXONOMY, PAYMENT_TAXONOMY, PATCH_TAXONOMY,
  ISSUE_SITUATIONS, SERVICE_TYPES, SERVICE_LEVELS, HANDOVER_SITUATIONS, moveNoProblemLast,
} from '../anomalyTaxonomy';

type Group = { group: string; subs: string[] };

interface ModuleCfg {
  /** 分组(等级/服务类型) → 子项(具体分类/等级) 固定结构；issue 为 flat */
  groups: Group[];
  flat?: boolean;
  groupLabel?: string;      // 第一列表头（问题等级/服务类型）
  subLabel: string;         // 具体分类列表头
  countLabel: string;       // 计数列表头
  amount?: boolean;         // 是否有金额列
  amountLabel?: string;
  /** 后端行 → group 取值字段 */
  rowGroup?: (r: any) => string;
  rowSub: (r: any) => string;
  countKey: string;
  amountKey?: string;
  /** 点击数字跳转参数 */
  nav: (group: string, sub: string) => Record<string, string>;
}

const toGroups = (tax: { category: string; details: string[] }[]): Group[] =>
  tax.map((g) => ({ group: g.category, subs: g.details }));

const MODULE_CFG: Record<string, ModuleCfg> = {
  contract: {
    groups: toGroups(CONTRACT_TAXONOMY), groupLabel: '问题等级', subLabel: '具体分类',
    countLabel: '产品数量', amount: true, amountLabel: '维护金额（元）',
    rowGroup: (r) => r.category, rowSub: (r) => r.detail, countKey: 'productCount', amountKey: 'amount',
    nav: (g, s) => ({ ...(g !== UNCLASSIFIED ? { anomalyCategory: g } : {}), anomalyDetail: s }),
  },
  invoice: {
    groups: toGroups(INVOICE_TAXONOMY), groupLabel: '问题等级', subLabel: '具体分类',
    countLabel: '开票笔次数量', amount: true, amountLabel: '开票金额（元）',
    rowGroup: (r) => r.category, rowSub: (r) => r.detail, countKey: 'count', amountKey: 'amount',
    nav: (g, s) => ({ ...(g !== UNCLASSIFIED ? { anomalyCategory: g } : {}), anomalyDetail: s }),
  },
  payment: {
    groups: toGroups(PAYMENT_TAXONOMY), groupLabel: '问题等级', subLabel: '具体分类',
    countLabel: '回款笔次数量', amount: true, amountLabel: '回款金额（元）',
    rowGroup: (r) => r.category, rowSub: (r) => r.detail, countKey: 'count', amountKey: 'amount',
    nav: (g, s) => ({ ...(g !== UNCLASSIFIED ? { anomalyCategory: g } : {}), anomalyDetail: s }),
  },
  patch: {
    groups: toGroups(PATCH_TAXONOMY), groupLabel: '问题等级', subLabel: '具体分类',
    countLabel: '异常补丁数量',
    rowGroup: (r) => r.category, rowSub: (r) => r.detail, countKey: 'count',
    nav: (g, s) => ({ ...(g !== UNCLASSIFIED ? { anomalyCategory: g } : {}), anomalyDetail: s }),
  },
  service: {
    groups: SERVICE_TYPES.map((st) => ({ group: st, subs: SERVICE_LEVELS })),
    groupLabel: '服务类型', subLabel: '问题等级', countLabel: '数量',
    rowGroup: (r) => r.serviceType, rowSub: (r) => r.category, countKey: 'count',
    nav: (g, s) => ({ ...(g !== UNCLASSIFIED ? { serviceType: g } : {}), ...(s !== UNCLASSIFIED ? { anomalyCategory: s } : {}) }),
  },
  issue: {
    groups: [{ group: '', subs: ISSUE_SITUATIONS }], flat: true,
    subLabel: '具体分类', countLabel: '异常问题数量',
    rowSub: (r) => r.situation, countKey: 'count',
    nav: (_g, s): Record<string, string> => (s === UNCLASSIFIED ? {} : { anomalySituation: s }),
  },
  handover: {
    groups: [{ group: '', subs: HANDOVER_SITUATIONS }], flat: true,
    subLabel: '异常情况', countLabel: '数量',
    rowSub: (r) => r.situation, countKey: 'count',
    nav: (_g, s): Record<string, string> => (s === UNCLASSIFIED ? {} : { anomalySituation: s }),
  },
};

interface DisplayRow {
  key: string;
  group: string;
  sub: string;
  count: number;
  amount: number;
  isSummary?: boolean;
  groupRowSpan?: number; // 第一行=组内行数，其余=0
}

const num = (v: any) => Number(v) || 0;

const AnomalyStatsCard: React.FC = () => {
  const navigate = useNavigate();
  const [activeModule, setActiveModule] = useState<ModuleKey>('contract');
  const [rows, setRows] = useState<any[]>([]);
  const [loading, setLoading] = useState(true);

  useEffect(() => {
    setLoading(true);
    getAnomalyStats(activeModule)
      .then((res: any) => setRows(res.data?.rows || []))
      .catch(() => setRows([]))
      .finally(() => setLoading(false));
  }, [activeModule]);

  const cfg = MODULE_CFG[activeModule];

  const displayRows = useMemo<DisplayRow[]>(() => {
    // 后端行索引：key = group|sub
    const byKey: Record<string, any> = {};
    const seen = new Set<string>();
    rows.forEach((r) => {
      const g = cfg.flat ? '' : (cfg.rowGroup ? cfg.rowGroup(r) : '');
      const s = cfg.rowSub(r);
      byKey[`${g}|${s}`] = r;
    });

    // 按固定 group 顺序构建；额外的(不在 taxonomy 内的)追加到对应 group 或新 group
    const groupOrder: string[] = cfg.groups.map((g) => g.group);
    const subsByGroup: Record<string, string[]> = {};
    cfg.groups.forEach((g) => { subsByGroup[g.group] = [...g.subs]; });

    // 收集额外 group/sub
    rows.forEach((r) => {
      const g = cfg.flat ? '' : (cfg.rowGroup ? cfg.rowGroup(r) : '');
      const s = cfg.rowSub(r);
      if (!groupOrder.includes(g)) { groupOrder.push(g); subsByGroup[g] = []; }
      if (!subsByGroup[g].includes(s)) subsByGroup[g].push(s);
    });
    if (activeModule === 'issue') subsByGroup[''] = moveNoProblemLast(subsByGroup[''] || []);

    const out: DisplayRow[] = [];
    let totalCount = 0;
    let totalAmount = 0;
    groupOrder.forEach((g) => {
      const subs = subsByGroup[g] || [];
      subs.forEach((s, i) => {
        const r = byKey[`${g}|${s}`];
        const c = r ? num(r[cfg.countKey]) : 0;
        const a = r && cfg.amountKey ? num(r[cfg.amountKey]) : 0;
        if (!seen.has(`${g}|${s}`)) { totalCount += c; totalAmount += a; seen.add(`${g}|${s}`); }
        out.push({
          key: `${g}|${s}`, group: g, sub: s, count: c, amount: a,
          groupRowSpan: i === 0 ? subs.length : 0,
        });
      });
    });
    // 汇总行
    out.push({ key: '__summary__', group: '汇总', sub: '汇总', count: totalCount, amount: totalAmount, isSummary: true, groupRowSpan: 1 });
    return out;
  }, [rows, cfg, activeModule]);

  const handleNumClick = (row: DisplayRow) => {
    if (row.isSummary) { navigate(ANOMALY_ROUTE[activeModule]); return; }
    const params = cfg.nav(row.group, row.sub);
    const qs = new URLSearchParams(params).toString();
    navigate(`${ANOMALY_ROUTE[activeModule]}${qs ? `?${qs}` : ''}`);
  };

  const clickableNum = (v: number, row: DisplayRow) => (
    <span
      style={{ cursor: 'pointer', color: '#0071e3', fontWeight: row.isSummary ? 700 : 400 }}
      onClick={() => handleNumClick(row)}
      title="点击查看对应异常数据"
    >
      {v.toLocaleString()}
    </span>
  );

  const columns = useMemo(() => {
    const cols: any[] = [];
    if (!cfg.flat) {
      cols.push({
        title: cfg.groupLabel, dataIndex: 'group', width: 130,
        // 汇总行：group+sub 合并为一个「汇总」单元格
        onCell: (r: DisplayRow) => (r.isSummary ? { colSpan: 2 } : { rowSpan: r.groupRowSpan }),
        render: (v: string, r: DisplayRow) =>
          r.isSummary ? <span style={{ fontWeight: 700 }}>汇总</span> : v,
      });
    }
    cols.push({
      title: cfg.subLabel, dataIndex: 'sub',
      onCell: (r: DisplayRow) => (!cfg.flat && r.isSummary ? { colSpan: 0 } : {}),
      render: (v: string, r: DisplayRow) =>
        r.isSummary ? (cfg.flat ? <span style={{ fontWeight: 700 }}>汇总</span> : '') : v,
    });
    cols.push({
      title: cfg.countLabel, dataIndex: 'count', width: 150, align: 'right' as const,
      render: (v: number, r: DisplayRow) => clickableNum(v, r),
    });
    if (cfg.amount) {
      cols.push({
        title: cfg.amountLabel, dataIndex: 'amount', width: 160, align: 'right' as const,
        render: (v: number, r: DisplayRow) =>
          r.isSummary ? <span style={{ fontWeight: 700 }}>{v.toLocaleString()}</span> : v.toLocaleString(),
      });
    }
    return cols;
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [cfg, activeModule]);

  const selector = <ModuleSelector value={activeModule} onChange={setActiveModule} />;

  return (
    <GlassCard title="异常统计" extra={selector}>
      {loading ? (
        <div style={{ textAlign: 'center', padding: 60 }}><Spin size="large" /></div>
      ) : (
        <>
          <div className="chart-container" style={{ marginBottom: 12 }}>
            {displayRows.length > 1 ? (
              <Table tableKey={`anomaly/card/${activeModule}`}
                rowKey="key"
                dataSource={displayRows}
                columns={columns}
                pagination={false}
                size="small"
                bordered
                className="anomaly-detail-table"
                rowClassName={(r: DisplayRow) => (r.isSummary ? 'subtotal-row' : '')}
              />
            ) : <Empty description="暂无异常数据" />}
          </div>
          <div style={{ textAlign: 'right' }}>
            <Button type="link" onClick={() => navigate(ANOMALY_ROUTE[activeModule])}>
              跳转到{ANOMALY_MODULE_LABEL[activeModule]}异常 →
            </Button>
          </div>
        </>
      )}
    </GlassCard>
  );
};

export default AnomalyStatsCard;
