import React, { createContext, useContext } from 'react';
import { Popover, Segmented, type SegmentedProps } from 'antd';
import { dashboardTimeHint } from '../utils/timeHints';

const DashboardTimeContext = createContext({ moduleType: '', selectedYear: 0 });
export const DashboardTimeProvider = DashboardTimeContext.Provider;

export function dashboardLabelText(text: string): string {
  let label = text;
  let previous;
  do {
    previous = label;
    label = label.replace(/（[^（）]*）|\([^()]*\)/g, '');
  } while (label !== previous);
  return label === text ? text : label.trim();
}

/** 日期范围与括号说明统一悬停/键盘聚焦查看，原文仍供导出使用。 */
const DashboardLabel: React.FC<{ children: React.ReactNode; live?: boolean }> = ({ children, live }) => {
  const query = useContext(DashboardTimeContext);
  if (typeof children !== 'string') return <>{children}</>;
  const label = dashboardLabelText(children);
  const hint = dashboardTimeHint(children, query.moduleType, live ? undefined : query.selectedYear);
  if (label === children && !hint) return <>{children}</>;
  return <Popover trigger={['hover', 'focus']} content={<div className="dashboard-label-popover">{label !== children && <div>{children}</div>}{hint && <div>{hint}</div>}</div>}>
    <span tabIndex={0} className="dashboard-label-note" aria-label={`${label || '说明'}，${[label !== children ? children : '', hint].filter(Boolean).join('；')}`}>
      {label || '说明'}
    </span>
  </Popover>;
};

export default DashboardLabel;

/** 保留原切换行为，仅让每个选项复用首页时间提示。 */
export function DashboardSegmented<T extends string | number>({ live, ...props }: SegmentedProps<T> & { live?: boolean }) {
  return <Segmented<T> {...props} options={props.options.map(option => typeof option === 'object'
    ? { ...option, label: <DashboardLabel live={live}>{option.label}</DashboardLabel> }
    : { value: option, label: <DashboardLabel live={live}>{String(option)}</DashboardLabel> })} />;
}
