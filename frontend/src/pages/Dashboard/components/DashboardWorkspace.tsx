import React, { useEffect, useRef, useState } from 'react';
import { Alert, Collapse, Spin } from 'antd';
import { Button } from '@douyinfe/semi-ui';
import { BarChartOutlined } from '@ant-design/icons';
import request from '../../../utils/request';
import { DashboardDetailProvider, useDashboardDetail, type DashboardDetailRequest } from './DashboardDetailContext';
import DashboardMetricCards, { type DashboardMetric } from './DashboardMetricCards';
import DashboardClassification from './DashboardClassification';
import BusinessLeadChanges from './BusinessLeadChanges';
import DashboardSkeleton from './DashboardSkeleton';
import { useDashboardQuery } from './DashboardQuery';
import DashboardLabel from './DashboardLabel';

type Module = 'invoice' | 'payment' | 'issue' | 'patch' | 'service' | 'handover' | 'mojiadi' | 'business_lead' | 'bid_info' | 'business_promotion' | 'market_promotion';

export default function DashboardWorkspace({ moduleType, label, promotionType, children }: {
  moduleType: Module; label: string; promotionType?: string; children: (data: any) => React.ReactNode;
}) {
  const { filters, scope, ready } = useDashboardQuery();
  const openDetail = useDashboardDetail();
  const [data, setData] = useState<any>(null);
  const [loading, setLoading] = useState(true);
  const [retry, setRetry] = useState(0);
  useEffect(() => {
    if (!ready) return;
    let active = true;
    setLoading(true);
    request.get('/crm/dashboard/overview', { params: { moduleType, ...(promotionType ? { promotionType } : {}), ...(moduleType === 'market_promotion' ? { taskAnalysis: 'true' } : {}), ...filters } })
      .then((res: any) => {
        if (!active) return;
        const arrays = { invoice: ['forecast', 'pendingChanges', 'categoryPeriodForecast'], payment: ['forecast', 'pendingChanges', 'categoryPeriodForecast'],
          issue: ['statusSummary', 'byManager'], patch: ['patchModuleStats', 'versionStats', 'customerStats'], service: ['moduleStats', 'progressByManager'],
          handover: ['statusStats', 'anomalyByManager'], mojiadi: ['managerStats', 'adjustmentStats'],
          business_lead: ['analysisStats', 'statusCategoryStats', 'stakeWeekStats', 'conditionStats', 'dimensionStats'],
          bid_info: ['forecastRows'], business_promotion: ['periodAnalysis'], market_promotion: ['periodStats', 'analysisStats', 'taskAnalysis'] }[moduleType];
        const valid = res.data && arrays.every(key => Array.isArray(res.data[key]))
          && (moduleType === 'patch' ? res.data.periodTotals : moduleType === 'business_lead' ? res.data.overview : moduleType === 'bid_info' ? res.data.dimensionStats : res.data.keyMetrics)
          && (!['invoice', 'payment', 'issue', 'patch', 'handover'].includes(moduleType) || Array.isArray(res.data.anomalies?.rows))
          && (!['invoice', 'payment'].includes(moduleType) || res.data.completed)
          && (moduleType !== 'handover' || ['week', 'month', 'year'].every(key => Array.isArray(res.data.periodStats?.[key])))
          && (moduleType !== 'service' || ['week', 'month', 'quarter', 'year'].every(key => Array.isArray(res.data.periodStats?.[key])));
        setData(valid ? res.data : null);
      })
      .catch(() => { if (active) setData(null); })
      .finally(() => { if (active) setLoading(false); });
    return () => { active = false; };
  }, [moduleType, promotionType, filters, ready, retry]);
  return <div className="contract-workspace dashboard-unified-workspace">
    <DashboardDetailProvider value={detail => openDetail?.({ ...detail,
      filters: { ...filters, ...(promotionType ? { promotionType } : {}), ...detail.filters, dashboardScopeLabel: scope } })}>
      {!data ? loading || !ready ? <DashboardSkeleton moduleType={moduleType} />
        : <Alert type="error" showIcon message={`${label}统计加载失败`} action={<Button onClick={() => setRetry(value => value + 1)}>重试</Button>} />
        : <Spin spinning={loading || !ready}><div className="dashboard-content-enter" inert={loading || !ready}>{children(data)}</div></Spin>}
    </DashboardDetailProvider>
  </div>;
}

export function WorkspaceMetrics({ metrics, generatedAt }: { metrics: DashboardMetric<number | null | undefined>[]; generatedAt?: string }) {
  const { filters, scope } = useDashboardQuery();
  const openDetail = useDashboardDetail();
  const [selection, setSelection] = useState<DashboardDetailRequest | null>(null);
  const metricsRef = useRef<HTMLDivElement>(null);
  const closeAnalysis = () => {
    metricsRef.current?.querySelector<HTMLButtonElement>('.dashboard-metric-action[aria-pressed="true"]')?.focus({ preventScroll: true });
    setSelection(null);
  };
  const selected = metrics.find(metric => metric.detail?.metricKey === selection?.metricKey
    && JSON.stringify(metric.detail?.filters || {}) === JSON.stringify(selection?.filters || {}));
  return <>
    <div className="contract-metric-row" ref={metricsRef}><DashboardDetailProvider value={request => setSelection(current => JSON.stringify(current) === JSON.stringify(request) ? null : request)}>
      <DashboardMetricCards revealMetaOnSelect selectedMetricKey={selected?.key} generatedAt={generatedAt}
        metrics={metrics.map(metric => ({ ...metric, label: filters.dashboardYear && !['bid_forecast', 'bid_outlook'].includes(metric.detail?.metricKey || '') ? metric.label.replace(/本年/g, `${filters.dashboardYear}年`) : metric.label, tone: metric.value === 0 ? 'normal' : metric.tone }))} />
    </DashboardDetailProvider></div>
    <Collapse className="dashboard-inline-analysis" ghost activeKey={selection ? ['analysis'] : []}
      items={[{ key: 'analysis', label: null, showArrow: false, children: selection && <div className="contract-metric-analysis">{selection.moduleType === 'business_lead' && selection.metricKey === 'business_lead_week_changed'
      ? <BusinessLeadChanges key={JSON.stringify([selection, filters])} filters={{ ...filters, ...selection.filters, changeScope: 'week_changed' }} scope={scope} onClose={closeAnalysis} />
      : <DashboardClassification key={JSON.stringify([selection, filters])}
      selection={{ ...selection, filters: { ...filters, ...selection.filters } }} scope={scope}
      onOpenDetail={detail => openDetail?.(detail)} onClose={closeAnalysis} />}</div> }]} />
  </>;
}

export function DashboardSection({ title, caption, summary, danger = false, dimension, live, compact = false, children }: {
  title: string; caption: string; summary: React.ReactNode; danger?: boolean; dimension?: string; live?: boolean; compact?: boolean; children: React.ReactNode;
}) {
  return <Collapse className={`contract-analysis-sections${compact ? ' contract-analysis-compact' : ''}`} bordered={false} expandIconPosition="end" defaultActiveKey={[]}
    items={[{ key: title, label: <span className="contract-section-heading">
      {!compact && <span className="contract-section-icon" aria-hidden="true"><BarChartOutlined /></span>}<span className="contract-section-title"><DashboardLabel live={live}>{title}</DashboardLabel>{dimension && <small className="contract-section-dimension">{compact ? '' : '按'}{dimension}</small>}</span>
      <span className={`contract-section-summary${danger ? ' contract-section-summary-danger' : ''}`}><span><DashboardLabel live={live}>{caption}</DashboardLabel></span><strong>{summary}</strong></span>
    </span>, children }]} />;
}
