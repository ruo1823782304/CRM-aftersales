import { Table } from 'antd';
import type { PivotResult } from './types';

interface PivotGridProps {
  result: PivotResult;
}

export default function PivotGrid({ result }: PivotGridProps) {
  if (result.columns.length === 0) {
    return (
      <div style={{ textAlign: 'center', padding: '24px 0', color: '#8c8c8c' }}>
        请将字段拖拽到行/列/值区域以生成透视表
      </div>
    );
  }

  return (
    <Table
      columns={result.columns}
      dataSource={result.dataSource}
      pagination={result.dataSource.length > 50 ? { pageSize: 50, showSizeChanger: true } : false}
      size="small"
      bordered
      scroll={{ x: 'max-content' }}
      style={{ marginTop: 8 }}
    />
  );
}
