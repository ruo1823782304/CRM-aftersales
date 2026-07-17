import { useMemo, useState } from 'react';
import { Table } from '@douyinfe/semi-ui';
import type { PivotResult } from './types';

interface PivotGridProps {
  result: PivotResult;
}

const columnWidth = (column: any): number => {
  if (Array.isArray(column.children) && column.children.length > 0) {
    return column.children.reduce((sum: number, child: any) => sum + columnWidth(child), 0);
  }
  return Number(column.width) || 120;
};

export default function PivotGrid({ result }: PivotGridProps) {
  const [expandedRowKeys, setExpandedRowKeys] = useState<string[]>([]);

  const topLevelKeys = useMemo(
    () => result.dataSource.filter(r => !(r as any)._isGrandTotal).map(r => (r as any).key),
    [result.dataSource],
  );
  const allExpanded = expandedRowKeys.length > 0 && expandedRowKeys.length === topLevelKeys.length;

  if (result.columns.length === 0) {
    return (
      <div style={{ textAlign: 'center', padding: '24px 0', color: '#8c8c8c' }}>
        请将字段拖拽到行/列/值区域以生成透视表
      </div>
    );
  }

  const hasAnyChildren = result.dataSource.some(r => Array.isArray((r as any).children) && (r as any).children.length > 0);
  const scrollX = Math.max(760, result.columns.reduce((sum, column) => sum + columnWidth(column), 0));

  return (
    <div>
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
        columns={result.columns as any}
        dataSource={result.dataSource}
        rowKey="key"
        pagination={false}
        size="small"
        bordered
        scroll={{ x: scrollX }}
        expandedRowKeys={expandedRowKeys}
        onExpandedRowsChange={(rows) => setExpandedRowKeys((rows || []).map((r: any) => r.key))}
        onRow={(record: any) => {
          if (!record) return {};
          if (record._isGrandTotal) {
            return {
              style: { background: 'var(--semi-color-fill-1)', fontWeight: 600 },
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
