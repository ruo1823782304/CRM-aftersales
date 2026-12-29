import React, { useContext } from 'react';
import { FieldRuleContext, RuleFilter } from '../contexts/FieldRuleContext';
import TableSettings from './TableSettings';
import { Card } from '@douyinfe/semi-ui';
import ManagerFilter from './ManagerFilter';
import ColumnFreezeControl from './ColumnFreezeControl';
import ColumnVisibilityControl from './ColumnVisibilityControl';
import TableGuide from './TableGuide';

const toolbarChildren = (children: React.ReactNode): React.ReactNode[] => React.Children.toArray(children).flatMap(child =>
  React.isValidElement<{ children?: React.ReactNode }>(child) && child.type === React.Fragment ? toolbarChildren(child.props.children) : [child]);
const toolbarText = (node: React.ReactNode): string => typeof node === 'string' ? node
  : React.isValidElement<{ children?: React.ReactNode }>(node) ? toolbarChildren(node.props.children).map(toolbarText).join('') : '';
export const toolbarActionOrder = (label: string) => {
  if (/^查询$/.test(label)) return 0;
  if (/^新增|^新建/.test(label)) return 1;
  if (/^(数据)?导入/.test(label)) return 2;
  if (/模[板版]/.test(label)) return 4;
  if (/^导出/.test(label)) return 3;
  if (/提交本周数据/.test(label)) return 5;
  return /^删除|^批量删除/.test(label) ? 7 : 6;
};
const settingOrder = (node: React.ReactNode) => !React.isValidElement(node) ? 0
  : node.type === ColumnFreezeControl ? 3 : node.type === ColumnVisibilityControl ? 2 : node.type === TableSettings || toolbarText(node) === '表头及下拉设置' ? 1 : 0;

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

export function SemiFilterGrid({ children, style }: ChildrenProps & { style?: React.CSSProperties }) {
  return <div className="semi-contract-filter-grid" style={style}>{children}</div>;
}

export function SemiFilterItem({ label, name, api, children }: ChildrenProps & { label: string; name?: string; api?: string }) {
  const { fields } = useContext(FieldRuleContext);
  const field = Object.values(fields).find(f => f.label === label || f.excelLabels?.includes(label));
  return (
    <label className="semi-contract-filter-item">
      <span>{field?.label ?? label}</span>
      {(name || field) && React.isValidElement(children) && children.type !== ManagerFilter ? <RuleFilter name={name || field!.key} api={api}>{children as React.ReactElement<any>}</RuleFilter> : children}
    </label>
  );
}

export function SemiToolbar({ actions, freeze, guideLabels, showGuide = true }: {
  actions: React.ReactNode; freeze?: React.ReactNode; guideLabels?: Record<string, string>; showGuide?: boolean;
}) {
  const items = toolbarChildren(actions);
  const settings = items.filter(node => settingOrder(node) > 0);
  return (
    <div className="semi-contract-toolbar">
      <div className="semi-contract-action-group">{items.filter(node => settingOrder(node) === 0).sort((a, b) => toolbarActionOrder(toolbarText(a).trim()) - toolbarActionOrder(toolbarText(b).trim()))}{showGuide && <TableGuide labels={guideLabels} />}</div>
      <div className="semi-contract-freeze-control">{[<TableSettings key="table-settings" />, ...settings, ...toolbarChildren(freeze)].sort((a, b) => settingOrder(a) - settingOrder(b))}</div>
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
