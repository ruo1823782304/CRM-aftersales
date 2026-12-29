import React, { useEffect, useRef, useState } from 'react';
import { Table as AntTable, type TableProps } from 'antd';
import { Resizable } from 'react-resizable';
import type { ColumnsType } from 'antd/es/table';
import DashboardLabel from './DashboardLabel';

const minWidth = 60;
const validWidth = (width: unknown): width is number => typeof width === 'number' && Number.isFinite(width) && width >= minWidth;
const columnKey = (column: any) => column.key != null ? String(column.key) : column.dataIndex != null
  ? (Array.isArray(column.dataIndex) ? JSON.stringify(column.dataIndex) : String(column.dataIndex)) : '';

function HeaderCell({ width, onResize, children, ...props }: any) {
  if (!onResize) return <th {...props}>{children}</th>;
  return <Resizable width={width} height={0} axis="x" minConstraints={[minWidth, 0]}
    draggableOpts={{ enableUserSelectHack: true }} onResize={onResize}
    handle={<span className="dashboard-column-resize" role="separator" aria-orientation="vertical"
      aria-label="调整列宽" aria-valuemin={minWidth} aria-valuenow={width} aria-valuetext={`${Math.round(width)}像素`} tabIndex={0}
      onClick={event => event.stopPropagation()} onKeyDown={event => {
        if (!['ArrowLeft', 'ArrowRight'].includes(event.key)) return;
        event.preventDefault();
        event.stopPropagation();
        onResize(event, { size: { width: Math.max(minWidth, width + (event.key === 'ArrowRight' ? 10 : -10)) } });
      }} />}>
    <th {...props}>{children}</th>
  </Resizable>;
}

function SizedTable<T extends object>({ tableKey, columns = [], scroll, components, sticky = !/^(lead|bid|promotion)\//.test(tableKey), ...props }: TableProps<T> & { tableKey: string }) {
  const storageKey = `crm_dashboard_widths:${tableKey}`;
  const [widths, setWidths] = useState<Record<string, number>>(() => {
    try {
      const saved = JSON.parse(localStorage.getItem(storageKey) || '{}');
      return Object.fromEntries(Object.entries(saved || {}).filter((entry): entry is [string, number] => validWidth(entry[1])));
    } catch { return {}; }
  });
  const wrap = useRef<HTMLDivElement>(null);
  const topScroll = useRef<HTMLDivElement>(null);
  const topTrack = useRef<HTMLDivElement>(null);
  const [availableWidth, setAvailableWidth] = useState(0);
  const leaves = (items: ColumnsType<T>): any[] => items.flatMap(column => 'children' in column ? leaves(column.children) : [column]);
  const dataColumns = leaves(columns);
  const defaultWidth = (column: any) => validWidth(column.width) ? column.width : 160;
  const baseWidth = dataColumns.reduce((sum, column) => sum + (widths[columnKey(column)] ?? defaultWidth(column)), 0);
  const unsizedWidth = dataColumns.reduce((sum, column) => sum + (widths[columnKey(column)] == null ? defaultWidth(column) : 0), 0);
  let totalWidth = 0;
  const resizeColumns = (items: ColumnsType<T>): ColumnsType<T> => items.map(column => {
    const originalTitle = column.title;
    const title = typeof originalTitle === 'function'
      ? (props: any) => <DashboardLabel>{originalTitle(props)}</DashboardLabel>
      : <DashboardLabel>{originalTitle}</DashboardLabel>;
    if ('children' in column) return { ...column, title, children: resizeColumns(column.children) };
    // 字段 key 不依赖标题、列序号或当前日期；无字段身份的装饰列不保存宽度。
    const key = columnKey(column);
    // 只向未调整的列分配剩余空间，已保存宽度按像素生效，避免拖动时跳宽。
    const width = widths[key] ?? defaultWidth(column) * (1 + (unsizedWidth ? Math.max(0, availableWidth - baseWidth) / unsizedWidth : 0));
    totalWidth += width;
    return {
      ...column, title, width,
      onHeaderCell: col => ({
        ...column.onHeaderCell?.(col), width,
        ...(key ? { onResize: (_event: unknown, data: { size: { width: number } }) => {
          const next = { ...widths, [key]: Math.max(minWidth, data.size.width) };
          setWidths(next);
          try { localStorage.setItem(storageKey, JSON.stringify(next)); } catch { /* 受限存储时仍可在本页调整。 */ }
        } } : {}),
      }),
    };
  });
  const resized = resizeColumns(columns);

  useEffect(() => {
    const container = wrap.current;
    const top = topScroll.current;
    const body = container?.querySelector<HTMLElement>('.ant-table-body, .ant-table-content');
    if (!container || !top || !body) return;
    const syncWidth = () => {
      setAvailableWidth(body.clientWidth);
      top.hidden = body.scrollWidth <= body.clientWidth + 1;
      if (topTrack.current) topTrack.current.style.width = `${body.scrollWidth}px`;
      top.scrollLeft = body.scrollLeft;
    };
    const fromTop = () => { body.scrollLeft = top.scrollLeft; };
    const fromBody = () => { top.scrollLeft = body.scrollLeft; };
    top.addEventListener('scroll', fromTop);
    body.addEventListener('scroll', fromBody);
    const observer = new ResizeObserver(syncWidth);
    observer.observe(container);
    observer.observe(body);
    container.querySelectorAll('table').forEach(table => observer.observe(table));
    syncWidth();
    return () => {
      observer.disconnect();
      top.removeEventListener('scroll', fromTop);
      body.removeEventListener('scroll', fromBody);
    };
  });

  return <div ref={wrap} className="dashboard-resizable-table" data-table-key={tableKey}>
    <div ref={topScroll} className="dashboard-table-top-scroll" aria-label="表格顶部横向滚动" tabIndex={0} hidden>
      <div ref={topTrack} style={{ width: totalWidth, height: 1 }} />
    </div>
    <AntTable<T> {...props} columns={resized} sticky={sticky} tableLayout="fixed"
      scroll={{ ...scroll, x: availableWidth > 0 && totalWidth <= availableWidth + 1 ? undefined : totalWidth }}
      components={{ ...components, header: { ...components?.header, cell: HeaderCell } }} />
  </div>;
}

function DashboardTable<T extends object>(props: TableProps<T> & { tableKey: string }) {
  return <SizedTable<T> key={props.tableKey} {...props} />;
}

export default Object.assign(DashboardTable, { Summary: AntTable.Summary });
