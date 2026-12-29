import React from 'react';

// 占位数量跟随现有面板，避免首次加载与数据到达后发生整行跳动。
const shapes: Record<string, [number, number]> = {
  contract: [5, 4], invoice: [6, 4], payment: [6, 4], issue: [7, 3], patch: [3, 3],
  service: [3, 3], handover: [3, 4], mojiadi: [6, 1], business_lead: [4, 4],
  bid_info: [5, 2], business_promotion: [3, 1], market_promotion: [4, 1],
};

export default function DashboardSkeleton({ moduleType }: { moduleType: string }) {
  const [metrics, sections] = shapes[moduleType] || shapes.contract;
  return <div className="dashboard-loading-skeleton" role="status" aria-label="正在加载看板统计">
    <div aria-hidden="true">
      <div className="contract-metric-row"><div className="dashboard-metric-grid">
        {Array.from({ length: metrics }, (_, index) => <div className="dashboard-metric-card dashboard-skeleton-metric" key={index}>
          <span className="dashboard-skeleton-line" /><span className="dashboard-skeleton-line value" /><span className="dashboard-skeleton-line note" />
        </div>)}
      </div></div>
      <div className="dashboard-skeleton-sections">
        {Array.from({ length: sections }, (_, index) => <div className="dashboard-skeleton-section" key={index}>
          <span className="dashboard-skeleton-line" /><span className="dashboard-skeleton-line note" />
        </div>)}
      </div>
    </div>
  </div>;
}
