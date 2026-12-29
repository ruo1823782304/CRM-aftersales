import React, { useCallback, useContext, useEffect, useMemo, useRef, useState } from 'react';
import { Button, Checkbox, Popover } from '@douyinfe/semi-ui';
import { IconCaretup, IconCaretdown, IconFilter } from '@douyinfe/semi-icons';
import { FieldRuleContext } from '../contexts/FieldRuleContext';
import { usePermission } from '../contexts/PermissionContext';
import { defaultManagerFilter } from '../utils/listFilters';

export type SortQuery = { orderByColumn?: string; isAsc?: 'asc' | 'desc'; columnFilters?: string; 'params[dataScope]'?: string };
export type RecordSort = ReturnType<typeof useRecordSort>;

export const nextSort = (current: SortQuery, field: string): SortQuery => ({
  ...current,
  orderByColumn: field,
  isAsc: current.orderByColumn === field && current.isAsc === 'asc' ? 'desc' : 'asc',
});

function HeaderFilter({ label, options, value, onChange }: {
  label: React.ReactNode; options: string[]; value: string[]; onChange: (values: string[]) => void;
}) {
  const [open, setOpen] = useState(false);
  const [draft, setDraft] = useState(value);
  const apply = (values: string[]) => { onChange(values); setOpen(false); };
  return <Popover trigger="click" position="bottomRight" visible={open} onVisibleChange={visible => {
    if (visible) setDraft(value);
    setOpen(visible);
  }} content={<div className="crm-column-filter-panel" role="dialog" aria-label={`筛选${label}`} onClick={event => event.stopPropagation()}>
    <div className="crm-column-filter-options" role="group" aria-label={`${label}筛选选项`}>
      <Checkbox checked={!draft.length} onChange={() => setDraft([])}>全部</Checkbox>
      <Checkbox.Group direction="vertical" options={options} value={draft} onChange={values => setDraft(values as string[])} />
    </div>
    <div className="crm-column-filter-actions">
      <Button size="small" theme="borderless" onClick={() => apply([])}>重置</Button>
      <Button size="small" theme="solid" onClick={() => apply(draft)}>确定</Button>
    </div>
  </div>}>
    <button type="button" className={`crm-column-filter${value.length ? ' crm-column-filter-active' : ''}`}
      aria-label={`筛选${label}`} aria-haspopup="dialog" aria-expanded={open} title={`筛选${label}`}
      onClick={event => event.stopPropagation()}><IconFilter size="small" /></button>
  </Popover>;
}

const columnField = (column: any): string | undefined => {
  if (column.sorter === false || column.sortable === false || column.children) return undefined;
  const key = column.sortField ?? column.dataIndex ?? column.key;
  return typeof key === 'string' && !['action', 'actions', 'operate', 'operation', 'index', 'selection'].includes(key) ? key : undefined;
};

export function compareRecordValues(a: unknown, b: unknown, direction: 'asc' | 'desc') {
  const emptyA = a == null || a === '';
  const emptyB = b == null || b === '';
  if (emptyA || emptyB) return Number(emptyA) - Number(emptyB);
  const result = typeof a === 'number' && typeof b === 'number'
    ? a - b
    : a instanceof Date && b instanceof Date
      ? a.getTime() - b.getTime()
      : String(a).localeCompare(String(b), 'zh-CN');
  return direction === 'asc' ? result : -result;
}

export default function useRecordSort(resetPage: () => void, listFilterOptions?: Record<string, string[]>) {
  const manager = defaultManagerFilter(usePermission());
  const { filterOptions: configuredFilterOptions } = useContext(FieldRuleContext);
  const filterOptions = listFilterOptions ?? configuredFilterOptions;
  const [query, setQuery] = useState<SortQuery>({});
  const queryRef = useRef(query);
  const resetPageRef = useRef(resetPage);
  resetPageRef.current = resetPage;
  const sequence = useRef(0);

  const change = useCallback((next: SortQuery) => {
    sequence.current++;
    queryRef.current = next;
    setQuery(next);
    resetPageRef.current();
  }, []);
  const reset = useCallback(() => change({}), [change]);
  const toggle = useCallback((field: string) => change(nextSort(queryRef.current, field)), [change]);
  const beginRequest = useCallback(() => {
    const id = ++sequence.current;
    return () => id === sequence.current;
  }, []);
  useEffect(() => () => { sequence.current++; }, []);
  const filter = useCallback((field: string, values: string[]) => {
    const filters = JSON.parse(queryRef.current.columnFilters || '{}');
    if (values.length) filters[field] = values;
    else delete filters[field];
    change({ ...queryRef.current, columnFilters: Object.keys(filters).length ? JSON.stringify(filters) : undefined });
  }, [change]);
  useEffect(() => {
    if (!filterOptions || !queryRef.current.columnFilters) return;
    const current = JSON.parse(queryRef.current.columnFilters) as Record<string, string[]>;
    const next = Object.fromEntries(Object.entries(current).map(([field, values]) =>
      [field, values.filter(value => filterOptions[field]?.includes(value))]).filter(([, values]) => values.length));
    if (JSON.stringify(current) !== JSON.stringify(next)) change({ ...queryRef.current,
      columnFilters: Object.keys(next).length ? JSON.stringify(next) : undefined });
  }, [filterOptions, change]);

  const columns = useCallback(<T extends any[]>(source: T): T => source.map((column: any) => {
    if (column.children) return { ...column, children: columns(column.children) };
    const field = columnField(column);
    if (!field) return column;
    const active = query.orderByColumn === field;
    const direction = active ? query.isAsc : undefined;
    return {
      ...column,
      sorter: undefined,
      sortOrder: undefined,
      title: <span className="crm-column-header"><button type="button" className="crm-column-sort" onClick={event => {
        event.stopPropagation(); toggle(field);
      }} title={`点击按此列${direction === 'asc' ? '降序' : '升序'}排列`}>
        {column.title}<span aria-hidden="true" className="crm-column-sort-icons">
          <IconCaretup size="extra-small" className={direction === 'asc' ? 'crm-column-sort-active' : ''} />
          <IconCaretdown size="extra-small" className={direction === 'desc' ? 'crm-column-sort-active' : ''} />
        </span>
      </button>{Boolean(filterOptions?.[field]?.length) && <HeaderFilter label={column.title} options={filterOptions![field]}
        value={JSON.parse(query.columnFilters || '{}')[field] || []} onChange={values => filter(field, values)} />}</span>,
      onHeaderCell: (value: any) => ({
        ...column.onHeaderCell?.(value),
        'aria-sort': active ? direction === 'asc' ? 'ascending' : 'descending' : 'none',
      }),
    };
  }) as T, [query, toggle, filterOptions, filter]);

  const ensureVisible = useCallback((source: any[]) => {
    const fields = source.flatMap(column => column.children ? column.children.map(columnField) : [columnField(column)]);
    const current = queryRef.current;
    const filters = JSON.parse(current.columnFilters || '{}');
    const visibleFilters = Object.fromEntries(Object.entries(filters).filter(([field]) => fields.includes(field)));
    const hiddenSort = current.orderByColumn && !fields.includes(current.orderByColumn);
    if (hiddenSort || Object.keys(filters).length !== Object.keys(visibleFilters).length) change({
      ...current, ...(hiddenSort ? { orderByColumn: undefined, isAsc: undefined } : {}),
      columnFilters: Object.keys(visibleFilters).length ? JSON.stringify(visibleFilters) : undefined,
    });
  }, [change]);

  const sortRows = useCallback(<T,>(rows: T[], getValue: (row: T, field: string) => unknown = (row, field) => (row as any)[field]) => {
    const filters = Object.entries(JSON.parse(query.columnFilters || '{}')) as [string, string[]][];
    const filtered = filters.length ? rows.filter(row => filters.every(([field, values]) => values.includes(String(getValue(row, field) ?? '')))) : rows;
    return query.orderByColumn ? [...filtered].sort((a, b) => compareRecordValues(getValue(a, query.orderByColumn!), getValue(b, query.orderByColumn!), query.isAsc!)) : filtered;
  }, [query]);

  const requestQuery = useMemo(() => ({ 'params[dataScope]': manager === 'all' ? 'all' : `user:${manager}`, ...query }), [query, manager]);
  return useMemo(() => ({ query: requestQuery, reset, beginRequest, columns, ensureVisible, sortRows }), [requestQuery, reset, beginRequest, columns, ensureVisible, sortRows]);
}
