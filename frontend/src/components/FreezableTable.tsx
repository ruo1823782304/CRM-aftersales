import React, { useEffect, useMemo, useRef } from 'react';
import { Table } from 'antd';
import type { TableProps } from 'antd/es/table';
import type { ColumnsType } from 'antd/es/table';
import { applyFrozenColumns, isLeftPrefixFreeze } from './ColumnFreezeControl';
import type { ColumnOption } from './ColumnFreezeControl';
import SplitFrozenTable from './SplitFrozenTable';

type FreezableTableProps<T extends object> = Omit<TableProps<T>, 'columns' | 'scroll'> & {
  columns: ColumnsType<T>;
  freezeOptions: ColumnOption[];
  frozenColumnKeys: string[];
  scrollX: number;
  topOffset: number;
  stickyHeader?: boolean;
};

export default function FreezableTable<T extends object>({
  columns,
  freezeOptions,
  frozenColumnKeys,
  scrollX,
  topOffset,
  stickyHeader = false,
  rowSelection,
  ...tableProps
}: FreezableTableProps<T>) {
  const topScrollRef = useRef<HTMLDivElement>(null);
  const tableWrapRef = useRef<HTMLDivElement>(null);
  const isSplitFreeze = frozenColumnKeys.length > 0 && !isLeftPrefixFreeze(freezeOptions, frozenColumnKeys);
  const tableColumns = useMemo(
    () => (isSplitFreeze ? columns : applyFrozenColumns(columns, frozenColumnKeys)),
    [columns, frozenColumnKeys, isSplitFreeze]
  );

  useEffect(() => {
    if (isSplitFreeze) return;
    const topScroll = topScrollRef.current;
    if (!topScroll) return;
    let cleanup: (() => void) | null = null;
    const timer = window.setTimeout(() => {
      const tableWrap = tableWrapRef.current;
      if (!tableWrap) return;
      const tableBody = (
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

  if (isSplitFreeze) {
    return (
      <SplitFrozenTable<T>
        {...tableProps}
        rowSelection={rowSelection}
        columns={tableColumns}
        frozenColumnKeys={frozenColumnKeys}
        scrollX={scrollX}
        topScrollOffset={topOffset}
      />
    );
  }

  return (
    <>
      <div
        ref={topScrollRef}
        style={{
          position: 'sticky',
          top: topOffset,
          zIndex: stickyHeader ? 32 : 10,
          overflowX: 'scroll',
          overflowY: 'hidden',
          height: 6,
          marginLeft: -24,
          marginRight: -24,
          paddingLeft: 24,
          paddingRight: 24,
          background: stickyHeader ? '#fff' : 'transparent',
        }}
      >
        <div style={{ width: scrollX + 50, height: 1 }} />
      </div>

      <div ref={tableWrapRef} className={stickyHeader ? 'freezable-table-sticky' : undefined}>
        <Table<T>
          {...tableProps}
          rowSelection={rowSelection ? { ...rowSelection, fixed: frozenColumnKeys.length > 0 } : undefined}
          columns={tableColumns}
          scroll={{ x: scrollX }}
        />
      </div>
    </>
  );
}
