import React, { useContext, useEffect, useMemo, useRef, useState } from 'react';
import { FieldRuleContext } from '../contexts/FieldRuleContext';
import { Table } from '@douyinfe/semi-ui';
import { formatBusinessDate, isBusinessDateField } from '../utils/businessDates';
import { getColumnKey } from './ColumnFreezeControl';
import type { ColumnOption } from './ColumnFreezeControl';
import type { ColumnsType } from './SemiAntCompat';
import type { RecordSort } from '../hooks/useRecordSort';

type TableProps<T extends Record<string, any>> = {
  columns?: ColumnsType<T>;
  dataSource?: T[];
  rowKey?: string | ((record: T) => React.Key);
  loading?: boolean;
  size?: string;
  bordered?: boolean;
  className?: string;
  components?: any;
  sticky?: any;
  rowClassName?: string | ((record: T, index: number, indent: number) => string);
  onRow?: (record: T, index: number) => Record<string, any>;
  pagination?: false | {
    current?: number;
    pageSize?: number;
    total?: number;
    showSizeChanger?: boolean;
    pageSizeOptions?: string[] | number[];
    showTotal?: boolean | ((total: number) => React.ReactNode);
    onChange?: (page: number, pageSize: number) => void;
    [key: string]: any;
  };
  rowSelection?: {
    selectedRowKeys?: React.Key[];
    onChange?: (selectedRowKeys: React.Key[], selectedRows?: T[]) => void;
    getCheckboxProps?: (record: T) => Record<string, any>;
    [key: string]: any;
  };
  [key: string]: any;
};

type FreezableTableProps<T extends Record<string, any>> = TableProps<T> & {
  recordSort?: RecordSort;
  columns: ColumnsType<T>;
  freezeOptions: ColumnOption[];
  frozenColumnKeys: string[];
  scrollX: number;
  topOffset: number;
  stickyHeader?: boolean;
  fillViewport?: boolean;
  bodyHeight?: number | string;
  compactBottomArea?: boolean;
  columnLayoutKey?: React.Key;
};

type ResizableColumn<T extends Record<string, any>> = T & {
  __crmOriginalResize?: (e: any, data: { size: { width: number } }) => void;
};

const SemiTable = Table as unknown as React.ComponentType<any>;

const LAYOUT_HEADER_HEIGHT = 48;
const LAYOUT_CONTENT_VERTICAL_PADDING = 40;
const DATA_TABLE_TOP_SCROLL_HEIGHT = 12;
const DATA_TABLE_HEADER_HEIGHT = 44;
const DATA_TABLE_PAGINATION_HEIGHT = 64;
const DATA_TABLE_BOTTOM_GAP = 24;
const COMPACT_DATA_TABLE_PAGINATION_HEIGHT = 40;
const COMPACT_DATA_TABLE_BOTTOM_GAP = 0;
const DATA_TABLE_MIN_BODY_HEIGHT = 320;

const getViewportBodyHeight = (topOffset: number, compactBottomArea = false) =>
  `max(${DATA_TABLE_MIN_BODY_HEIGHT}px, calc(100vh - ${topOffset +
    LAYOUT_HEADER_HEIGHT +
    LAYOUT_CONTENT_VERTICAL_PADDING +
    DATA_TABLE_TOP_SCROLL_HEIGHT +
    DATA_TABLE_HEADER_HEIGHT +
    (compactBottomArea ? COMPACT_DATA_TABLE_PAGINATION_HEIGHT : DATA_TABLE_PAGINATION_HEIGHT) +
    (compactBottomArea ? COMPACT_DATA_TABLE_BOTTOM_GAP : DATA_TABLE_BOTTOM_GAP)}px))`;

const arrangeFrozenColumns = <T extends Record<string, any>>(
  columns: ColumnsType<T>,
  frozenColumnKeys: string[],
  freezeOptions: ColumnOption[]
): ColumnsType<T> => {
  if (!frozenColumnKeys.length) return columns;

  const frozenSet = new Set(frozenColumnKeys);
  const frozenOrder = new Map(freezeOptions.map((option, index) => [option.value, index]));
  const cloned = columns.map((column: any) => ({ ...column }));
  const leadingColumns = cloned.filter(column => column.lockPosition);
  const frozenColumns = cloned
    .filter((column) => !column.lockPosition && frozenSet.has(getColumnKey(column)))
    .sort((a, b) => (frozenOrder.get(getColumnKey(a)) ?? 0) - (frozenOrder.get(getColumnKey(b)) ?? 0))
    .map((column) => ({ ...column, fixed: 'left' }));
  const rightFixedColumns = cloned.filter((column) => !frozenSet.has(getColumnKey(column)) && column.fixed === 'right');
  const normalColumns = cloned
    .filter((column) => !column.lockPosition && !frozenSet.has(getColumnKey(column)) && column.fixed !== 'right')
    .map((column) => {
      if (column.fixed === 'left') {
        const { fixed, ...rest } = column;
        return rest;
      }
      return column;
    });

  return [...leadingColumns, ...frozenColumns, ...normalColumns, ...rightFixedColumns] as ColumnsType<T>;
};

const normalizeColumnsForSemi = <T extends Record<string, any>>(columns: ColumnsType<T>): ColumnsType<T> =>
  columns.map((column: any) => {
    const headerCellProps = typeof column.onHeaderCell === 'function'
      ? column.onHeaderCell(column)
      : undefined;
    const normalized: any = {
      ...column,
      resize: column.resize ?? (column.width !== undefined && column.fixed !== 'right'),
    };

    if (typeof headerCellProps?.onResize === 'function') {
      normalized.__crmOriginalResize = headerCellProps.onResize;
    }

    if (Array.isArray(column.children)) {
      normalized.children = normalizeColumnsForSemi(column.children as ColumnsType<T>);
    }

    return normalized;
  }) as ColumnsType<T>;

const mapPaginationForSemi = (pagination: any, options?: { compactBottomArea?: boolean }) => {
  if (pagination === false) return false;
  if (!pagination) return pagination;

  const {
    current,
    defaultCurrent,
    pageSize,
    defaultPageSize,
    pageSizeOptions,
    showTotal,
    onChange,
    ...rest
  } = pagination;

  const pageSizeOpts = Array.isArray(pageSizeOptions)
    ? pageSizeOptions.map((option) => Number(option)).filter((option) => !Number.isNaN(option))
    : undefined;
  const popoverPosition = rest.popoverPosition
    ?? (options?.compactBottomArea && rest.showSizeChanger ? 'topRight' : undefined);

  return {
    ...rest,
    ...(popoverPosition ? { popoverPosition } : {}),
    currentPage: current ?? defaultCurrent,
    pageSize: pageSize ?? defaultPageSize,
    pageSizeOpts,
    showTotal: Boolean(showTotal),
    ...(typeof onChange === 'function' ? { onChange } : {}),
  };
};

export default function FreezableTable<T extends Record<string, any>>({
  recordSort,
  columns,
  freezeOptions,
  frozenColumnKeys,
  scrollX,
  topOffset,
  stickyHeader = false,
  fillViewport,
  bodyHeight,
  compactBottomArea = false,
  columnLayoutKey,
  rowSelection,
  className,
  components: _components,
  sticky,
  pagination,
  rowClassName,
  onRow,
  bordered,
  ...tableProps
}: FreezableTableProps<T>) {
  const { fields } = useContext(FieldRuleContext);
  const labeledColumns = useMemo(() => {
    const labelColumns = (items: ColumnsType<T>, groupTitle?: React.ReactNode): ColumnsType<T> => items.map((column: any) => {
      const field = fields[String(column.dataIndex ?? column.key)];
      const label = field?.label ?? column.title;
      const date = field?.storage === 'DATE' || field?.type === 'DATE' || column.type === 'date'
        || isBusinessDateField(column.dataIndex ?? column.key);
      return {
        ...column,
        title: typeof label === 'string' && typeof groupTitle === 'string' && label.startsWith(`${groupTitle}_`)
          ? label.slice(groupTitle.length + 1) : label,
        ...(date ? { render: (value: any, ...args: any[]) => {
          const rendered = column.render ? column.render(formatBusinessDate(value), ...args) : value;
          return formatBusinessDate(rendered);
        } } : {}),
        ...(Array.isArray(column.children) ? { children: labelColumns(column.children,
          React.isValidElement(label) ? (label.props as { children?: React.ReactNode }).children : label) } : {}),
      };
    });
    return labelColumns(columns);
  }, [columns, fields]);
  const topScrollRef = useRef<HTMLDivElement>(null);
  const tableWrapRef = useRef<HTMLDivElement>(null);
  const [measuredBodyHeight, setMeasuredBodyHeight] = useState<number>();
  const tableColumns = useMemo(
    () => normalizeColumnsForSemi(arrangeFrozenColumns(recordSort ? recordSort.columns(labeledColumns) : labeledColumns, frozenColumnKeys, freezeOptions)),
    [labeledColumns, frozenColumnKeys, freezeOptions, recordSort]
  );
  useEffect(() => { recordSort?.ensureVisible(columns); }, [columns, recordSort?.ensureVisible]);
  const shouldFillViewport = fillViewport ?? Boolean(sticky);
  const resolvedBodyHeight = measuredBodyHeight ?? bodyHeight ?? (
    shouldFillViewport
      ? getViewportBodyHeight(topOffset, compactBottomArea)
      : undefined
  );
  const semiPagination = useMemo(
    () => mapPaginationForSemi(pagination, { compactBottomArea }),
    [pagination, compactBottomArea]
  );
  const semiResizable = useMemo(() => ({
    onResize: (column: ResizableColumn<any>) => {
      if (typeof column.__crmOriginalResize === 'function' && typeof column.width === 'number') {
        column.__crmOriginalResize(null, { size: { width: column.width } });
      }
      return { width: column.width };
    },
  }), []);
  const semiRowSelection = useMemo(() => {
    if (!rowSelection) return rowSelection;
    return {
      ...(rowSelection as object),
      fixed: frozenColumnKeys.length > 0 || columns.some(column => column.lockPosition),
      width: (rowSelection as any).width ?? 48,
    };
  }, [rowSelection, frozenColumnKeys.length, columns]);
  const semiOnRow = useMemo(() => {
    if (!rowClassName && !onRow) return undefined;
    return (record: T, index: number) => {
      const rowProps = typeof onRow === 'function' ? onRow(record, index) : {};
      const extraClassName = typeof rowClassName === 'function'
        ? rowClassName(record, index, 0)
        : rowClassName;
      return {
        ...rowProps,
        className: [rowProps?.className, extraClassName].filter(Boolean).join(' ') || undefined,
      };
    };
  }, [onRow, rowClassName]);

  useEffect(() => {
    const topScroll = topScrollRef.current;
    const tableWrap = tableWrapRef.current;
    if (!topScroll || !tableWrap) return;
    const tableViewport = tableWrap.parentElement ?? tableWrap;
    const tableBody = tableWrap.querySelector<HTMLElement>('.semi-table-body');
    const header = tableWrap.querySelector<HTMLElement>('.semi-table-header');
    const paginationElement = tableWrap.querySelector<HTMLElement>('.semi-table-pagination-outer');
    const track = topScroll.firstElementChild as HTMLElement | null;
    if (!tableBody || !track) return;
    const fitContainer = Boolean(tableWrap.closest('.crm-record-workspace, .crm-drilldown-drawer'));
    const measure = () => {
      // Hidden tabs have no viewport; keep their previous size until they become visible.
      if (!tableBody.clientWidth) return;
      topScroll.hidden = tableBody.scrollWidth <= tableBody.clientWidth + 1;
      topScroll.style.width = `${tableBody.clientWidth}px`;
      track.style.width = `${tableBody.scrollWidth}px`;
      topScroll.scrollLeft = tableBody.scrollLeft;
      // Measure the allocated outer viewport, so a stale inner body height cannot feed back into its next size.
      const availableHeight = tableViewport.clientHeight - (tableViewport === tableWrap || topScroll.hidden ? 0 : topScroll.offsetHeight);
      if (fitContainer && availableHeight > 0) {
        setMeasuredBodyHeight(Math.max(1, availableHeight - (header?.offsetHeight ?? 0) - (paginationElement?.offsetHeight ?? 0)));
      } else if (!fitContainer) {
        setMeasuredBodyHeight(undefined);
      }
    };
    const onTop = () => {
      if (Math.abs(tableBody.scrollLeft - topScroll.scrollLeft) > 1) tableBody.scrollLeft = topScroll.scrollLeft;
    };
    const onTable = () => {
      if (Math.abs(topScroll.scrollLeft - tableBody.scrollLeft) > 1) topScroll.scrollLeft = tableBody.scrollLeft;
    };
    const observer = new ResizeObserver(measure);
    [tableViewport, tableWrap, tableBody, header, paginationElement].forEach(element => { if (element) observer.observe(element); });
    measure();
    topScroll.addEventListener('scroll', onTop);
    tableBody.addEventListener('scroll', onTable);
    return () => {
      observer.disconnect();
      topScroll.removeEventListener('scroll', onTop);
      tableBody.removeEventListener('scroll', onTable);
    };
  });

  return (
    <div
      className={['crm-freezable-table', compactBottomArea ? 'crm-freezable-table--compact' : undefined].filter(Boolean).join(' ')}
      style={{
        '--crm-data-body-height': resolvedBodyHeight ?? 'none',
      } as React.CSSProperties}
    >
      <div
        ref={topScrollRef}
        className="crm-freezable-top-scroll"
        hidden
      >
        <div style={{ width: scrollX, height: 1 }} />
      </div>

      <div
        ref={tableWrapRef}
        className={['semi-contract-table-wrap', stickyHeader ? 'freezable-table-sticky' : undefined].filter(Boolean).join(' ')}
        style={{
          '--crm-data-body-height': resolvedBodyHeight ?? 'none',
          '--semi-contract-body-height': typeof resolvedBodyHeight === 'number' ? `${resolvedBodyHeight}px` : resolvedBodyHeight ?? 'none',
        } as React.CSSProperties}
      >
        <SemiTable
          key={columnLayoutKey}
          {...tableProps}
          bordered={bordered ?? true}
          rowSelection={semiRowSelection}
          columns={tableColumns}
          className={['semi-contract-table', 'crm-freezable-semi-table', compactBottomArea ? 'crm-pagination-compact' : undefined, className].filter(Boolean).join(' ')}
          scroll={resolvedBodyHeight ? { x: scrollX, y: resolvedBodyHeight } : { x: scrollX }}
          pagination={semiPagination}
          resizable={semiResizable}
          onRow={semiOnRow}
        />
      </div>
    </div>
  );
}
