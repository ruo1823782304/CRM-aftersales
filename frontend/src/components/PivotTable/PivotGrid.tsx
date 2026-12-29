import { useMemo, useState } from 'react';
import { Table } from '@douyinfe/semi-ui';
import type { PivotResult } from './types';

interface PivotGridProps {
  result: PivotResult;
  onDrilldown?: (record: Record<string, any>, column: PivotResult['columns'][number]) => void;
}

const columnWidth = (column: any): number => {
  if (Array.isArray(column.children) && column.children.length > 0) {
    return column.children.reduce((sum: number, child: any) => sum + columnWidth(child), 0);
  }
  return Number(column.width) || 120;
};

export default function PivotGrid({ result, onDrilldown }: PivotGridProps) {
  const [expandedRowKeys, setExpandedRowKeys] = useState<string[]>([]);

  const topLevelKeys = useMemo(
    () => result.dataSource.filter(r => !(r as any)._isGrandTotal).map(r => (r as any).key),
    [result.dataSource],
  );
  const allExpanded = expandedRowKeys.length > 0 && expandedRowKeys.length === topLevelKeys.length;
  const columns = useMemo(() => {
    if (!onDrilldown) return result.columns;
    const withDrilldown = (items: PivotResult['columns']): any[] => items.map(column => {
      if (column.children) return { ...column, children: withDrilldown(column.children) };
      if (!column.metric) return column;
      return { ...column, render: (value: any, record: Record<string, any>, index: number) => {
        const text = column.render ? column.render(value, record, index) : value;
        return text == null || text === '' ? text : <button type="button" className="pivot-cell-drilldown"
          title={`${text} · 查看原始明细`} aria-label={`${(record._rowPath || []).join(' / ') || '总计'} · ${column.title}：${text}，查看原始明细`}
          onClick={event => { event.stopPropagation(); onDrilldown(record, column); }}>{text}</button>;
      } };
    });
    return withDrilldown(result.columns);
  }, [result.columns, onDrilldown]);

  if (result.columns.length === 0) {
    return (
      <div style={{ textAlign: 'center', padding: '24px 0', color: '#8c8c8c' }}>
        请将字段拖入行分组、列分组或统计指标区域以生成透视表
      </div>
    );
  }

  const hasAnyChildren = result.dataSource.some(r => Array.isArray((r as any).children) && (r as any).children.length > 0);
  const scrollX = result.columns.reduce((sum, column) => sum + columnWidth(column), 0);

  return (
    <div className="pivot-grid">
      {hasAnyChildren && (
        <div style={{ textAlign: 'right', marginBottom: 4 }}>
          <a
            style={{ fontSize: 12, marginRight: 12 }}
            onClick={() => setExpandedRowKeys(allExpanded ? [] : topLevelKeys)}
          >
            {allExpanded ? '全部折叠' : '全部展开'}
          </a>
        </div>
      )}
      <Table
        columns={columns as any}
        dataSource={result.dataSource}
        rowKey="key"
        pagination={false}
        bordered
        size="small"
        scroll={{ x: scrollX }}
        expandedRowKeys={expandedRowKeys}
        onExpandedRowsChange={(rows) => setExpandedRowKeys((rows || []).map((r: any) => r.key))}
        onRow={(record: any) => {
          if (!record) return {};
          if (record._isGrandTotal) {
            return {
              style: { background: 'var(--semi-color-fill-0)', fontWeight: 600 },
            };
          }
          if (record._isSubtotal) {
            return {
              style: { background: 'var(--semi-color-fill-0)', fontWeight: 500 },
            };
          }
          return {};
        }}
      />
    </div>
  );
}
