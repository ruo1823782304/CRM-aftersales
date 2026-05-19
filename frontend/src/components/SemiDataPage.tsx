import React from 'react';
import { Card } from '@douyinfe/semi-ui';

type ChildrenProps = {
  children: React.ReactNode;
};

export const normalizeSemiValue = (value: unknown) => {
  if (Array.isArray(value)) return value[0] == null ? undefined : String(value[0]);
  if (value == null || value === '') return undefined;
  return String(value);
};

export function SemiDataPage({ children }: ChildrenProps) {
  return <div className="semi-contract-page">{children}</div>;
}

export const SemiStickyFilter = React.forwardRef<HTMLDivElement, ChildrenProps>(
  ({ children }, ref) => (
    <div ref={ref} className="semi-contract-sticky-search">
      <Card className="semi-contract-filter-card" shadows="hover">
        {children}
      </Card>
    </div>
  )
);

SemiStickyFilter.displayName = 'SemiStickyFilter';

export function SemiFilterGrid({ children }: ChildrenProps) {
  return <div className="semi-contract-filter-grid">{children}</div>;
}

export function SemiFilterItem({ label, children }: ChildrenProps & { label: string }) {
  return (
    <label className="semi-contract-filter-item">
      <span>{label}</span>
      {children}
    </label>
  );
}

export function SemiToolbar({ actions, freeze }: { actions: React.ReactNode; freeze?: React.ReactNode }) {
  return (
    <div className="semi-contract-toolbar">
      <div className="semi-contract-action-group">{actions}</div>
      {freeze && <div className="semi-contract-freeze-control">{freeze}</div>}
    </div>
  );
}

export function SemiTableCard({ children }: ChildrenProps) {
  return (
    <Card className="semi-contract-table-card" shadows="hover">
      {children}
    </Card>
  );
}
