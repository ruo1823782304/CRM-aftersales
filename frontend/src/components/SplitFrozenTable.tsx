import React, { useCallback, useEffect, useMemo, useRef, useState } from 'react';
import { Checkbox, Empty, Pagination, Spin } from 'antd';
import type { ColumnsType, TableProps } from 'antd/es/table';
import { getColumnKey } from './ColumnFreezeControl';

type SplitFrozenTableProps<T extends object> = Omit<TableProps<T>, 'columns' | 'scroll'> & {
  columns: ColumnsType<T>;
  frozenColumnKeys: string[];
  scrollX: number;
  topScrollOffset: number;
};

type SortState = {
  key: string;
  order: 'ascend' | 'descend';
};

type TableOnChange<T extends object> = NonNullable<TableProps<T>['onChange']>;

const SELECT_COLUMN_WIDTH = 56;

const getColumnWidth = (column: any) => {
  const width = column?.width;
  if (typeof width === 'number') return width;
  if (typeof width === 'string') {
    const parsed = Number.parseInt(width, 10);
    return Number.isFinite(parsed) ? parsed : 120;
  }
  return 120;
};

const getPaneWidth = <T extends object>(columns: ColumnsType<T>) => {
  return columns.reduce((sum, column) => sum + getColumnWidth(column), 0);
};

const getValueByDataIndex = (record: any, dataIndex: any) => {
  if (Array.isArray(dataIndex)) return dataIndex.reduce((value, key) => value?.[key], record);
  if (dataIndex == null) return undefined;
  return record?.[dataIndex];
};

const getRowKeyValue = <T extends object>(rowKey: TableProps<T>['rowKey'], record: T, index: number): React.Key => {
  if (typeof rowKey === 'function') return rowKey(record, index);
  if (typeof rowKey === 'string') return (record as any)[rowKey];
  return (record as any).key ?? index;
};

const renderColumnTitle = (title: any) => {
  if (typeof title === 'function') return title({});
  return title;
};

const renderColumnCell = (column: any, record: any, rowIndex: number) => {
  const value = getValueByDataIndex(record, column.dataIndex);
  const rendered = column.render ? column.render(value, record, rowIndex) : value;
  if (rendered && typeof rendered === 'object' && 'children' in rendered) return rendered.children;
  return rendered ?? '-';
};

const sortData = <T extends object>(data: readonly T[] | undefined, columns: ColumnsType<T>, sortState: SortState | null) => {
  const rows = [...(data || [])];
  if (!sortState) return rows;
  const column = columns.find((item: any) => getColumnKey(item) === sortState.key) as any;
  const sorter = column?.sorter;
  const compare = typeof sorter === 'function' ? sorter : sorter?.compare;
  if (typeof compare !== 'function') return rows;
  return rows.sort((a, b) => {
    const result = compare(a, b, sortState.order);
    return sortState.order === 'ascend' ? result : -result;
  });
};

const syncTableHeights = (root: HTMLElement | null) => {
  if (!root) return;
  const syncRows = (selector: string) => {
    const rowsByPane = Array.from(root.querySelectorAll<HTMLElement>('.split-freeze-pane-table')).map((table) =>
      Array.from(table.querySelectorAll<HTMLElement>(selector))
    );
    rowsByPane.flat().forEach((row) => {
      row.style.height = '';
    });
    const rowCount = Math.max(0, ...rowsByPane.map((rows) => rows.length));
    for (let index = 0; index < rowCount; index += 1) {
      const rows = rowsByPane.map((rows) => rows[index]).filter(Boolean);
      if (!rows.length) continue;
      const height = Math.max(...rows.map((row) => row.getBoundingClientRect().height));
      rows.forEach((row) => {
        row.style.height = `${height}px`;
      });
    }
  };

  syncRows('thead tr');
  syncRows('tbody tr');
};

export default function SplitFrozenTable<T extends object>({
  columns,
  frozenColumnKeys,
  scrollX,
  topScrollOffset,
  dataSource,
  pagination,
  rowSelection,
  rowKey,
  rowClassName,
  components,
  loading,
  onChange,
}: SplitFrozenTableProps<T>) {
  const rootRef = useRef<HTMLDivElement>(null);
  const leftScrollRef = useRef<HTMLDivElement>(null);
  const leftBodyRef = useRef<HTMLDivElement>(null);
  const [sortState, setSortState] = useState<SortState | null>(null);

  const { leftColumns, frozenColumns, rightColumns } = useMemo(() => {
    const frozenSet = new Set(frozenColumnKeys);
    const entries = columns.map((column: any, index) => ({
      column,
      index,
      key: getColumnKey(column),
    }));
    const frozenIndexes = entries
      .filter((entry) => entry.key && frozenSet.has(entry.key))
      .map((entry) => entry.index);
    const firstFrozenIndex = Math.min(...frozenIndexes);

    return {
      leftColumns: entries
        .filter((entry) => entry.index < firstFrozenIndex && !frozenSet.has(entry.key))
        .map((entry) => entry.column) as ColumnsType<T>,
      frozenColumns: entries
        .filter((entry) => entry.key && frozenSet.has(entry.key))
        .map((entry) => entry.column) as ColumnsType<T>,
      rightColumns: entries
        .filter((entry) => entry.index >= firstFrozenIndex && !frozenSet.has(entry.key))
        .map((entry) => entry.column) as ColumnsType<T>,
    };
  }, [columns, frozenColumnKeys]);

  const sortedData = useMemo(() => sortData(dataSource, columns, sortState), [columns, dataSource, sortState]);
  const selectedRowKeys = (rowSelection?.selectedRowKeys || []) as React.Key[];
  const selectedKeySet = useMemo(() => new Set(selectedRowKeys), [selectedRowKeys]);
  const leftWidth = getPaneWidth(leftColumns) + (rowSelection ? SELECT_COLUMN_WIDTH : 0);
  const frozenWidth = Math.max(getPaneWidth(frozenColumns), 120);
  const rightWidth = Math.max(getPaneWidth(rightColumns), scrollX - leftWidth - frozenWidth, 240);
  const HeaderCell = (components?.header?.cell || 'th') as React.ElementType;

  const handleTableChange = useCallback<TableOnChange<T>>((nextPagination, filters, sorter, extra) => {
    onChange?.(nextPagination, filters, sorter, extra);
  }, [onChange]);

  const handleSort = (column: any) => {
    if (!column.sorter) return;
    const key = getColumnKey(column);
    if (!key) return;
    const nextOrder = sortState?.key !== key
      ? 'ascend'
      : sortState.order === 'ascend'
        ? 'descend'
        : sortState.order === 'descend'
          ? null
          : 'ascend';
    const nextState: SortState | null = nextOrder ? { key, order: nextOrder } : null;
    setSortState(nextState);
    const sorter = nextState ? { column, columnKey: key, field: column.dataIndex, order: nextState.order } : {};
    handleTableChange({} as any, {}, sorter as any, { currentDataSource: sortedData, action: 'sort' } as any);
  };

  const handleSelectRow = (record: T, index: number, checked: boolean) => {
    if (!rowSelection?.onChange) return;
    const key = getRowKeyValue(rowKey, record, index);
    const nextKeys = checked
      ? [...selectedRowKeys, key]
      : selectedRowKeys.filter((item) => item !== key);
    const nextSet = new Set(nextKeys);
    rowSelection.onChange(nextKeys, sortedData.filter((row, rowIndex) => nextSet.has(getRowKeyValue(rowKey, row, rowIndex))), {
      type: 'single',
    } as any);
  };

  const handleSelectAll = (checked: boolean) => {
    if (!rowSelection?.onChange) return;
    const pageKeys = sortedData.map((record, index) => getRowKeyValue(rowKey, record, index));
    const current = new Set<React.Key>(selectedRowKeys);
    pageKeys.forEach((key) => {
      if (checked) current.add(key);
      else current.delete(key);
    });
    const nextKeys = Array.from(current);
    const nextSet = new Set(nextKeys);
    rowSelection.onChange(nextKeys, sortedData.filter((row, rowIndex) => nextSet.has(getRowKeyValue(rowKey, row, rowIndex))), {
      type: 'all',
    } as any);
  };

  useEffect(() => {
    const topScroll = leftScrollRef.current;
    const bodyScroll = leftBodyRef.current;
    if (!topScroll || !bodyScroll) return;
    let syncing = false;
    const onTopScroll = () => {
      if (syncing) return;
      syncing = true;
      bodyScroll.scrollLeft = topScroll.scrollLeft;
      syncing = false;
    };
    const onBodyScroll = () => {
      if (syncing) return;
      syncing = true;
      topScroll.scrollLeft = bodyScroll.scrollLeft;
      syncing = false;
    };
    topScroll.addEventListener('scroll', onTopScroll);
    bodyScroll.addEventListener('scroll', onBodyScroll);
    return () => {
      topScroll.removeEventListener('scroll', onTopScroll);
      bodyScroll.removeEventListener('scroll', onBodyScroll);
    };
  }, [leftWidth, sortedData]);

  useEffect(() => {
    const root = rootRef.current;
    let raf = requestAnimationFrame(() => syncTableHeights(root));
    const ro = new ResizeObserver(() => {
      cancelAnimationFrame(raf);
      raf = requestAnimationFrame(() => syncTableHeights(root));
    });
    if (root) {
      ro.observe(root);
      root.querySelectorAll('.split-freeze-pane-table').forEach((table) => ro.observe(table));
    }
    return () => {
      cancelAnimationFrame(raf);
      ro.disconnect();
    };
  }, [leftColumns, frozenColumns, rightColumns, sortedData, loading]);

  const renderHeaderCell = (column: any, columnIndex: number) => {
    const key = getColumnKey(column);
    const width = getColumnWidth(column);
    const headerProps = column.onHeaderCell?.(column) || {};
    const sortOrder = sortState?.key === key ? sortState.order : null;

    return (
      <HeaderCell
        key={key || columnIndex}
        {...headerProps}
        width={headerProps.width ?? width}
        className={`split-freeze-th ${column.sorter ? 'split-freeze-sortable' : ''} ${headerProps.className || ''}`}
        style={{ width, minWidth: width, maxWidth: width, textAlign: column.align, ...headerProps.style }}
      >
        <span onClick={() => handleSort(column)}>
          {renderColumnTitle(column.title)}
          {column.sorter && <span className="split-freeze-sorter">{sortOrder === 'ascend' ? '▲' : sortOrder === 'descend' ? '▼' : '◆'}</span>}
        </span>
      </HeaderCell>
    );
  };

  const renderCell = (column: any, record: T, rowIndex: number, columnIndex: number) => {
    const key = getColumnKey(column);
    const width = getColumnWidth(column);
    const cellProps = column.onCell?.(record, rowIndex) || {};

    return (
      <td
        key={key || columnIndex}
        className={`split-freeze-td ${column.ellipsis ? 'split-freeze-ellipsis' : ''} ${cellProps.className || ''}`}
        style={{ width, minWidth: width, maxWidth: width, textAlign: column.align, ...cellProps.style }}
      >
        {renderColumnCell(column, record, rowIndex)}
      </td>
    );
  };

  const renderPaneTable = (paneColumns: ColumnsType<T>, pane: 'left' | 'frozen' | 'right') => (
    <table className={`split-freeze-pane-table split-freeze-${pane}-pane-table`}>
      <colgroup>
        {pane === 'left' && rowSelection && <col style={{ width: SELECT_COLUMN_WIDTH }} />}
        {paneColumns.map((column: any, columnIndex) => (
          <col key={getColumnKey(column) || columnIndex} style={{ width: getColumnWidth(column) }} />
        ))}
      </colgroup>
      <thead>
        <tr>
          {pane === 'left' && rowSelection && (
            <th className="split-freeze-th split-freeze-selection-cell" style={{ width: SELECT_COLUMN_WIDTH }}>
              <Checkbox
                indeterminate={selectedRowKeys.length > 0 && sortedData.some((record, index) => selectedKeySet.has(getRowKeyValue(rowKey, record, index))) && !sortedData.every((record, index) => selectedKeySet.has(getRowKeyValue(rowKey, record, index)))}
                checked={sortedData.length > 0 && sortedData.every((record, index) => selectedKeySet.has(getRowKeyValue(rowKey, record, index)))}
                onChange={(event) => handleSelectAll(event.target.checked)}
              />
            </th>
          )}
          {paneColumns.map(renderHeaderCell)}
        </tr>
      </thead>
      <tbody>
        {sortedData.map((record, rowIndex) => {
          const key = getRowKeyValue(rowKey, record, rowIndex);
          const checkboxProps = rowSelection?.getCheckboxProps?.(record) || {};
          const className = typeof rowClassName === 'function' ? rowClassName(record, rowIndex, 0) : rowClassName;
          return (
            <tr key={key} className={`split-freeze-data-row ${className || ''}`}>
              {pane === 'left' && rowSelection && (
                <td className="split-freeze-td split-freeze-selection-cell" style={{ width: SELECT_COLUMN_WIDTH }}>
                  <Checkbox
                    {...checkboxProps}
                    checked={selectedKeySet.has(key)}
                    onChange={(event) => handleSelectRow(record, rowIndex, event.target.checked)}
                  />
                </td>
              )}
              {paneColumns.map((column, columnIndex) => renderCell(column, record, rowIndex, columnIndex))}
            </tr>
          );
        })}
      </tbody>
    </table>
  );

  const paginationConfig = typeof pagination === 'object' ? pagination : undefined;

  return (
    <div
      ref={rootRef}
      className="split-freeze-table"
      style={{ '--split-freeze-top': `${topScrollOffset}px` } as React.CSSProperties}
    >
      <Spin spinning={Boolean(loading)}>
        <div className="split-freeze-layout">
          <div className="split-freeze-pane split-freeze-left" style={{ flexBasis: leftWidth }}>
            <div ref={leftScrollRef} className="split-freeze-left-scroll">
              <div style={{ width: leftWidth + 50, height: 1 }} />
            </div>
            <div ref={leftBodyRef} className="split-freeze-body-scroll split-freeze-left-body-scroll">
              <div style={{ width: leftWidth }}>
                {renderPaneTable(leftColumns, 'left')}
              </div>
            </div>
          </div>

          <div className="split-freeze-pane split-freeze-frozen" style={{ flexBasis: frozenWidth }}>
            <div className="split-freeze-scroll-placeholder" />
            {renderPaneTable(frozenColumns, 'frozen')}
          </div>

          <div className="split-freeze-pane split-freeze-right">
            <div className="split-freeze-scroll-placeholder" />
            <div className="split-freeze-body-scroll split-freeze-right-body-scroll">
              <div style={{ width: rightWidth }}>
                {renderPaneTable(rightColumns, 'right')}
              </div>
            </div>
          </div>
        </div>

        {!sortedData.length && (
          <div className="split-freeze-empty">
            <Empty image={Empty.PRESENTED_IMAGE_SIMPLE} />
          </div>
        )}

        {paginationConfig && (
          <div className="split-freeze-pagination">
            <Pagination
              {...paginationConfig}
              onChange={(page, pageSize) => paginationConfig.onChange?.(page, pageSize)}
              onShowSizeChange={(current, size) => paginationConfig.onShowSizeChange?.(current, size)}
            />
          </div>
        )}
      </Spin>
    </div>
  );
}
