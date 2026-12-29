import React, { useEffect, useMemo, useRef, useState } from 'react';
import FreezableTable from '../../../components/FreezableTable';
import { SemiDataPage, SemiTableCard } from '../../../components/SemiDataPage';

/** 新签分类和明细复用业务列表表格；原有统计表保持原表头、导出和列宽配置。 */
export default function ContractDataTable({ tableKey, columns, rows, selectedKey }: {
  tableKey: string; columns: any[]; rows: Record<string, any>[]; selectedKey?: string;
}) {
  const [widths, setWidths] = useState<Record<string, number>>(() => {
    try {
      const saved = JSON.parse(localStorage.getItem(`${tableKey}:widths`) || '{}');
      return Object.fromEntries(Object.entries(saved || {}).filter((entry): entry is [string, number] => typeof entry[1] === 'number' && Number.isFinite(entry[1]) && entry[1] >= 60));
    } catch { return {}; }
  });
  const wrap = useRef<HTMLDivElement>(null);
  const [availableWidth, setAvailableWidth] = useState(0);
  const [pagination, setPagination] = useState({ current: 1, pageSize: 20 });
  const [sort, setSort] = useState<any>(null);
  const sortedRows = useMemo(() => {
    const column = columns.find(column => column.dataIndex === sort?.dataIndex);
    return sort?.sortOrder && typeof column?.sorter === 'function'
      ? [...rows].sort((left, right) => column.sorter(left, right) * (sort.sortOrder === 'descend' ? -1 : 1)) : rows;
  }, [rows, columns, sort]);
  useEffect(() => {
    const viewport = wrap.current?.querySelector<HTMLElement>('.semi-table-body');
    if (!viewport) return;
    const measure = () => {
      const width = viewport.clientWidth;
      if (width) setAvailableWidth(previous => Math.abs(previous - width) > 1 ? width : previous);
    };
    const observer = new ResizeObserver(measure);
    observer.observe(viewport);
    measure();
    return () => observer.disconnect();
  });
  useEffect(() => {
    setPagination(previous => ({ ...previous, current: Math.min(previous.current, Math.max(1, Math.ceil(rows.length / previous.pageSize))) }));
  }, [rows.length]);
  // 沿用 DashboardTable 的填宽方式：已拖动列保留像素宽度，其余列按比例分配可用空间。
  const columnSignature = JSON.stringify(columns.map(column => [column.key, column.width || 150]));
  const layout = useMemo(() => {
    const defaultWidth = (column: any) => column.width || 150;
    const baseWidth = columns.reduce((sum, column) => sum + (widths[column.key] ?? defaultWidth(column)), 0);
    const flexibleWidth = columns.reduce((sum, column) => sum + (widths[column.key] == null ? defaultWidth(column) : 0), 0);
    const extraWidth = Math.max(0, availableWidth - baseWidth);
    const fitted = Object.fromEntries(columns.map(column => [column.key,
      widths[column.key] ?? defaultWidth(column) * (1 + (flexibleWidth ? extraWidth / flexibleWidth : 0))]));
    if (!flexibleWidth && columns.length) fitted[columns[columns.length - 1].key] += extraWidth;
    return { fitted, saved: widths };
    // 仅容器/字段变化时重新分配；拖动中保留其它列当前宽度，防止原生拖拽句柄跳动。
  }, [availableWidth, columnSignature, tableKey]);
  const sized = columns.map(column => ({ ...column,
    width: widths[column.key] === layout.saved[column.key] ? layout.fitted[column.key] : widths[column.key],
    sortOrder: sort && sort.dataIndex === column.dataIndex ? sort.sortOrder : undefined,
    onHeaderCell: () => ({ onResize: (_: unknown, { size }: { size: { width: number } }) => {
      const next = { ...widths, [column.key]: Math.max(60, size.width) };
      setWidths(next);
      try { localStorage.setItem(`${tableKey}:widths`, JSON.stringify(next)); } catch { /* 本次会话仍可调整 */ }
    } }),
  }));
  return <div ref={wrap} className="contract-data-table"><SemiDataPage>
    {/* 只重置 Semi 缓存的列宽，保留外层测得的高度，避免滚动条改变宽度后反复重建。 */}
    <SemiTableCard><FreezableTable key={`${tableKey}:${columnSignature}`} columnLayoutKey={availableWidth} rowKey="key" tableLayout="fixed" columns={sized}
      dataSource={sortedRows.slice((pagination.current - 1) * pagination.pageSize, pagination.current * pagination.pageSize)}
      rowClassName={row => row.key === selectedKey ? 'contract-selected-category' : ''}
      freezeOptions={[]} frozenColumnKeys={[]}
      scrollX={sized.reduce((sum, column) => sum + column.width, 0)} topOffset={0} stickyHeader bodyHeight={rows.length > 8 ? 360 : undefined}
      onChange={({ pagination: next, sorter }: any) => {
        if (next) setPagination({ current: next.currentPage || 1, pageSize: next.pageSize || 20 });
        setSort(sorter || null);
      }}
      pagination={{ ...pagination, total: rows.length, showSizeChanger: true, pageSizeOptions: [20, 50, 100], showTotal: true }} />
    </SemiTableCard>
  </SemiDataPage></div>;
}
