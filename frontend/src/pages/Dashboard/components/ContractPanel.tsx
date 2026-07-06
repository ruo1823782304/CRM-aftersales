import React, { useEffect, useState } from 'react';
import { Table, Spin, Empty } from 'antd';
import { useNavigate } from 'react-router-dom';
import CompletedSectionTable from './CompletedSectionTable';
import AnomalyStatsTable from './AnomalyStatsTable';
import SectionHeader from './SectionHeader';
import { exportTableToCsv } from '../utils/exportTable';
import { getContractStats, getCompletedStats } from '../../../api/dashboard';

// ② 预测维度行顺序（后端已返回「应完成」+各状态）；缩进表达父子
const FORECAST_ORDER: { status: string; indent: number; bold?: boolean }[] = [
  { status: '应完成', indent: 0, bold: true },
  { status: '已完成', indent: 1 },
  { status: '待完成', indent: 1 },
  { status: '超期待完成', indent: 2 },
  { status: '正常待完成', indent: 2 },
  { status: '不能完成', indent: 2 },
];
// ③ 已完成与预测分析维度顺序（= 合同字段「签署金额变更方向」）
const GROWTH_ORDER = ['增加', '减少', '相等', '未填写'];

const num = (value: any) => Number(value) || 0;
const money = (v: number) => v.toLocaleString();

const ContractPanel: React.FC = () => {
  const navigate = useNavigate();
  const [data, setData] = useState<any>(null);
  const [completed, setCompleted] = useState<any>(null);
  const [loading, setLoading] = useState(true);

  useEffect(() => {
    let cancelled = false;
    setLoading(true);

    const statsReq = getContractStats()
      .then((statsRes: any) => {
        if (!cancelled) {
          setData(statsRes.data || { forecastProgress: [], growthStats: [], completedActualAmount: 0 });
        }
      })
      .catch(() => {
        if (!cancelled) setData({ forecastProgress: [], growthStats: [], completedActualAmount: 0 });
      });

    const completedReq = getCompletedStats()
      .then((completedRes: any) => {
        if (!cancelled) setCompleted(completedRes.data || null);
      })
      .catch(() => {
        if (!cancelled) setCompleted(null);
      });

    Promise.all([statsReq, completedReq]).finally(() => {
      if (!cancelled) setLoading(false);
    });

    return () => {
      cancelled = true;
    };
  }, []);

  if (loading) return <div style={{ textAlign: 'center', padding: 40 }}><Spin /></div>;
  if (!data) return <Empty />;

  const { forecastProgress = [], growthStats = [] } = data;
  const completedActual = num(data.completedActualAmount);

  // 点击客户数 → 跳合同列表并按条件筛选
  const gotoList = (params: Record<string, string>) => {
    const qs = new URLSearchParams(params).toString();
    navigate(`/contract/list?${qs}`);
  };
  const customerLink = (count: number, params: Record<string, string>) => (
    <span style={{ cursor: 'pointer', color: '#0071e3' }} onClick={() => gotoList(params)} title="点击查看这些客户">
      {count.toLocaleString()}
    </span>
  );

  // ===== ② 预测维度 =====
  const fp: Record<string, any> = {};
  forecastProgress.forEach((r: any) => { fp[r.status] = r; });
  const rate = (done: number, base: number) => (base > 0 ? `${(done / base * 100).toFixed(1)}%` : '-');
  const forecastRows = FORECAST_ORDER.map((cfg, i) => {
    const r = fp[cfg.status] || {};
    const est = num(r.estimatedAmount);
    const isDone = cfg.status === '应完成' || cfg.status === '已完成';
    return {
      key: i,
      status: cfg.status,
      indent: cfg.indent,
      bold: !!cfg.bold,
      customerCount: num(r.customerCount),
      estimatedAmount: est,
      completedAmount: isDone ? completedActual : null,
      rate: isDone ? rate(completedActual, est) : '—',
    };
  });

  // ===== ③ 已完成与预测分析（按签署金额变更方向）=====
  const growthMap: Record<string, any> = {};
  growthStats.forEach((r: any) => { growthMap[r.growthType] = r; });
  const totalActual = GROWTH_ORDER.reduce((s, t) => s + num(growthMap[t]?.actualAmount), 0);
  const growthRows = GROWTH_ORDER.map((growthType, i) => {
    const r = growthMap[growthType] || {};
    const actualAmount = num(r.actualAmount);
    return {
      key: String(i),
      growthType,
      customerCount: num(r.customerCount),
      estimatedAmount: num(r.estimatedAmount),
      actualAmount,
      diffAmount: num(r.diffAmount),
      share: totalActual > 0 ? `${(actualAmount / totalActual * 100).toFixed(1)}%` : '-',
    };
  });
  // 合计客户数 = 已完成范围去重客户数（= 预测维度「已完成」客户数，避免按方向相加重复计客户）
  const growthTotal = {
    key: 'total', growthType: '合计', isSummary: true,
    customerCount: num(fp['已完成']?.customerCount),
    estimatedAmount: growthRows.reduce((s, r) => s + r.estimatedAmount, 0),
    actualAmount: totalActual,
    diffAmount: growthRows.reduce((s, r) => s + r.diffAmount, 0),
    share: totalActual > 0 ? '100.0%' : '-',
  };

  return (
    <div>
      {/* ① 已完成新签 */}
      <CompletedSectionTable
        section={completed?.xinqian}
        title="已完成新签"
        order={['标准维护', '制度升级', '非专职商务']}
        thisWeekLabel="本周签署"
      />

      {/* ② 预测维度 */}
      <div className="chart-container" style={{ marginBottom: 16 }}>
        <SectionHeader
          title="预测维度（本年度应完成 = 已完成 + 待完成；客户数）"
          onExport={() => exportTableToCsv('预测维度', [
            { title: '完成状态', get: (r: any) => r.status },
            { title: '客户数', get: (r: any) => r.customerCount },
            { title: '预计金额', get: (r: any) => r.estimatedAmount },
            { title: '已完成金额', get: (r: any) => (r.completedAmount == null ? '' : r.completedAmount) },
            { title: '完成率', get: (r: any) => r.rate },
          ], forecastRows)}
        />
        <Table
          rowKey="key"
          dataSource={forecastRows}
          columns={[
            {
              title: '完成状态', dataIndex: 'status', width: 200,
              render: (v: string, r: any) => (
                <span style={{ paddingLeft: r.indent * 18, fontWeight: r.bold ? 700 : 400 }}>{v}</span>
              ),
            },
            {
              title: '客户数', dataIndex: 'customerCount', width: 110, align: 'right' as const,
              render: (v: number, r: any) => customerLink(v, { forecastStatus: r.status }),
            },
            { title: '预计金额', dataIndex: 'estimatedAmount', width: 140, align: 'right' as const, render: money },
            {
              title: '已完成金额', dataIndex: 'completedAmount', width: 140, align: 'right' as const,
              render: (v: number | null) => (v == null ? '—' : money(v)),
            },
            { title: '完成率', dataIndex: 'rate', width: 90, align: 'right' as const },
          ]}
          pagination={false}
          size="small"
          bordered
          className="anomaly-detail-table"
          rowClassName={(r: any) => (r.bold ? 'subtotal-row' : '')}
        />
      </div>

      {/* ③ 已完成与预测分析（维度=签署金额变更方向；点客户数下钻已完成+该方向） */}
      <div className="chart-container" style={{ marginBottom: 16 }}>
        <SectionHeader
          title="已完成与预测分析（按签署金额变更方向）"
          onExport={() => exportTableToCsv('已完成与预测分析', [
            { title: '分析维度', get: (r: any) => r.growthType },
            { title: '客户数', get: (r: any) => r.customerCount },
            { title: '预测金额', get: (r: any) => r.estimatedAmount },
            { title: '实际金额', get: (r: any) => r.actualAmount },
            { title: '差异', get: (r: any) => r.diffAmount },
            { title: '占比', get: (r: any) => r.share },
          ], [...growthRows, growthTotal])}
        />
        <Table
          rowKey="key"
          dataSource={[...growthRows, growthTotal]}
          columns={[
            { title: '分析维度', dataIndex: 'growthType', width: 150,
              render: (v: string, r: any) => <span style={{ fontWeight: r.isSummary ? 700 : 400 }}>{v}</span> },
            {
              title: '客户数', dataIndex: 'customerCount', width: 100, align: 'right' as const,
              render: (v: number, r: any) => {
                const params: Record<string, string> = r.isSummary
                  ? { forecastStatus: '已完成' }
                  : (r.growthType === '未填写'
                    ? { forecastStatus: '已完成' }
                    : { forecastStatus: '已完成', amountChangeDirection: r.growthType });
                return customerLink(v, params);
              },
            },
            { title: '预测金额', dataIndex: 'estimatedAmount', align: 'right' as const, render: money },
            { title: '实际金额', dataIndex: 'actualAmount', align: 'right' as const, render: money },
            { title: '差异', dataIndex: 'diffAmount', align: 'right' as const, render: money },
            { title: '占比', dataIndex: 'share', width: 90, align: 'right' as const },
          ]}
          pagination={false}
          size="small"
          bordered
          className="anomaly-detail-table"
          rowClassName={(r: any) => (r.isSummary ? 'subtotal-row' : '')}
        />
      </div>

      {/* ④ 异常统计 */}
      <AnomalyStatsTable module="contract" />
    </div>
  );
};

export default ContractPanel;
