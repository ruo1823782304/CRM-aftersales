import React, { useEffect, useMemo, useRef } from 'react';
import { Table } from '@douyinfe/semi-ui';
import { getColumnKey } from './ColumnFreezeControl';
import type { ColumnOption } from './ColumnFreezeControl';
import type { ColumnsType } from './SemiAntCompat';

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
  columns: ColumnsType<T>;
  freezeOptions: ColumnOption[];
  frozenColumnKeys: string[];
  scrollX: number;
  topOffset: number;
  stickyHeader?: boolean;
  fillViewport?: boolean;
  bodyHeight?: number | string;
  compactBottomArea?: boolean;
};

type ResizableColumn<T extends Record<string, any>> = T & {
  __crmOriginalResize?: (e: any, data: { size: { width: number } }) => void;
};

const SemiTable = Table as unknown as React.ComponentType<any>;

const LAYOUT_HEADER_HEIGHT = 64;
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
  const frozenColumns = cloned
    .filter((column) => frozenSet.has(getColumnKey(column)))
    .sort((a, b) => (frozenOrder.get(getColumnKey(a)) ?? 0) - (frozenOrder.get(getColumnKey(b)) ?? 0))
    .map((column) => ({ ...column, fixed: 'left' }));
  const rightFixedColumns = cloned.filter((column) => !frozenSet.has(getColumnKey(column)) && column.fixed === 'right');
  const normalColumns = cloned
    .filter((column) => !frozenSet.has(getColumnKey(column)) && column.fixed !== 'right')
    .map((column) => {
      if (column.fixed === 'left') {
        const { fixed, ...rest } = column;
        return rest;
      }
      return column;
    });

  return [...frozenColumns, ...normalColumns, ...rightFixedColumns] as ColumnsType<T>;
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
    onChange,
  };
};

export default function FreezableTable<T extends Record<string, any>>({
  columns,
  freezeOptions,
  frozenColumnKeys,
  scrollX,
  topOffset,
  stickyHeader = false,
  fillViewport,
  bodyHeight,
  compactBottomArea = false,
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
  const topScrollRef = useRef<HTMLDivElement>(null);
  const tableWrapRef = useRef<HTMLDivElement>(null);
  const tableColumns = useMemo(
    () => normalizeColumnsForSemi(arrangeFrozenColumns(columns, frozenColumnKeys, freezeOptions)),
    [columns, frozenColumnKeys, freezeOptions]
  );
  const shouldFillViewport = fillViewport ?? Boolean(sticky);
  const resolvedBodyHeight = bodyHeight ?? (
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
      fixed: frozenColumnKeys.length > 0,
      width: (rowSelection as any).width ?? 48,
    };
  }, [rowSelection, frozenColumnKeys.length]);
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
    if (!topScroll) return;
    let cleanup: (() => void) | null = null;
    const timer = window.setTimeout(() => {
      const tableWrap = tableWrapRef.current;
      if (!tableWrap) return;
      const tableBody = (
        tableWrap.querySelector('.semi-table-body') ||
        tableWrap.querySelector('.ant-table-body') ||
        tableWrap.querySelector('.ant-table-content')
      ) as HTMLElement | null;
      if (!tableBody) return;
      let syncing = false;
      const onTop = () => {
        if (syncing) return;
        syncing = true;
        tableBody.scrollLeft = topScroll.scrollLeft;
        syncing = false;
      };
      const onTable = () => {
        if (syncing) return;
        syncing = true;
        topScroll.scrollLeft = tableBody.scrollLeft;
        syncing = false;
      };
      topScroll.addEventListener('scroll', onTop);
      tableBody.addEventListener('scroll', onTable);
      cleanup = () => {
        topScroll.removeEventListener('scroll', onTop);
        tableBody.removeEventListener('scroll', onTable);
      };
    }, 100);
    return () => {
      window.clearTimeout(timer);
      cleanup?.();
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
      >
        <div style={{ width: scrollX, height: 1 }} />
      </div>

      <div
        ref={tableWrapRef}
        className={['semi-contract-table-wrap', stickyHeader ? 'freezable-table-sticky' : undefined].filter(Boolean).join(' ')}
        style={{
          '--crm-data-body-height': resolvedBodyHeight ?? 'none',
          '--semi-contract-body-height': resolvedBodyHeight ?? 'none',
        } as React.CSSProperties}
      >
        <SemiTable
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
