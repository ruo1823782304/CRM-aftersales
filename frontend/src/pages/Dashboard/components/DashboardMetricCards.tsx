import React from 'react';
import { formatBusinessDate } from '../../../utils/businessDates';
import { useDashboardDetail } from './DashboardDetailContext';
import DashboardLabel from './DashboardLabel';

export type MetricTone = 'normal' | 'warning' | 'danger';

export interface DashboardMetric<T extends number | null | undefined = number> {
  key: string;
  label: string;
  value: T;
  unit?: string;
  prefix?: string;
  tone?: MetricTone;
  source?: '首页实时业务数据' | '首页已完成数据';
  detail?: {
    moduleType: string;
    metricKey: string;
    title: string;
    filters?: Record<string, string | number | undefined>;
  };
  note?: string;
  generatedAt?: string;
}

interface DashboardMetricCardsProps {
  metrics: DashboardMetric<number | null | undefined>[];
  generatedAt?: string;
  /** 指标较多时仍保持同一行；窄屏允许横向滚动。 */
  singleRow?: boolean;
  selectedMetricKey?: string;
  revealMetaOnSelect?: boolean;
}

const formatValue = (value: number | null | undefined) => value == null || !Number.isFinite(Number(value)) ? '—' : Number(value).toLocaleString('zh-CN', {
  minimumFractionDigits: 0,
  maximumFractionDigits: 2,
});

const DashboardMetricCards: React.FC<DashboardMetricCardsProps> = ({ metrics, generatedAt, singleRow = false, selectedMetricKey, revealMetaOnSelect = false }) => {
  const openDetail = useDashboardDetail();

  return (
    <div
      className={`dashboard-metric-grid${singleRow ? ' dashboard-metric-grid-single-row' : ''}`}
      style={singleRow ? { gridTemplateColumns: `repeat(${metrics.length}, minmax(150px, 1fr))` } : undefined}
    >
      {metrics.map((metric, index) => {
        const detail = metric.detail && openDetail ? metric.detail : undefined;
        const selected = selectedMetricKey === metric.key;
        const content = (
          <>
            <div className="dashboard-metric-label"><DashboardLabel live={['bid_forecast', 'bid_outlook'].includes(metric.detail?.metricKey || '')}>{metric.label}</DashboardLabel></div>
            <div className="dashboard-metric-value">
              {detail ? <button type="button" className="dashboard-metric-action" aria-pressed={selected} aria-label={`查看${metric.label}${revealMetaOnSelect ? '分类统计' : '明细'}`}
                onClick={event => { event.stopPropagation(); openDetail?.(detail); }}>
                {metric.prefix}<span>{formatValue(metric.value)}</span>{metric.unit && <small>{metric.unit}</small>}
              </button> : <>{metric.prefix}<span>{formatValue(metric.value)}</span>{metric.unit && <small>{metric.unit}</small>}</>}
            </div>
            {metric.note && <div className="dashboard-metric-note"><DashboardLabel>{metric.note}</DashboardLabel></div>}
            {(!revealMetaOnSelect || selected) && <div className="dashboard-metric-meta">
              <span>{metric.source || '首页实时业务数据'}</span>
              <span>统计生成日期：{formatBusinessDate(metric.generatedAt || generatedAt) || '-'}</span>
            </div>}
          </>
        );
        const className = `dashboard-metric-card ${metric.tone || 'normal'}${selected ? ' contract-metric-selected' : ''}`;
        return detail ? (
          <div
            key={metric.key}
            className={`${className} clickable`}
            style={{ animationDelay: `${Math.min(index, 5) * 25}ms` }}
            onClick={() => openDetail?.(detail)}
          >
            {content}
          </div>
        ) : <div key={metric.key} className={className} style={{ animationDelay: `${Math.min(index, 5) * 25}ms` }}>{content}</div>;
      })}
    </div>
  );
};

export default DashboardMetricCards;
