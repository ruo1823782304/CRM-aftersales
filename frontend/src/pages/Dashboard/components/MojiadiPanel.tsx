import React, { useEffect, useMemo, useState } from 'react';
import { Empty, Spin, Table } from 'antd';
import SectionHeader from './SectionHeader';
import { exportTableToCsv } from '../utils/exportTable';
import { getMojiadiStats } from '../../../api/dashboard';

const num = (value: any) => Number(value) || 0;

const DEFAULT_MOJIADI_STATS = {
  managerStats: [],
};

const MojiadiPanel: React.FC = () => {
  const [data, setData] = useState<any>(null);
  const [loading, setLoading] = useState(true);

  useEffect(() => {
    let cancelled = false;
    setLoading(true);
    getMojiadiStats()
      .then((res: any) => {
        if (!cancelled) setData(res.data || DEFAULT_MOJIADI_STATS);
      })
      .catch(() => {
        if (!cancelled) setData(DEFAULT_MOJIADI_STATS);
      })
      .finally(() => {
        if (!cancelled) setLoading(false);
      });

    return () => {
      cancelled = true;
    };
  }, []);

  const rows = useMemo(() => {
    const source = (data?.managerStats || []).map((row: any, index: number) => ({
      key: row.serviceManager || index,
      serviceManager: row.serviceManager || '未填写',
      thisWeek: num(row.thisWeek),
      thisMonth: num(row.thisMonth),
      thisYear: num(row.thisYear),
      isSummary: false,
    }));
    const total = source.reduce((acc: any, row: any) => ({
      thisWeek: acc.thisWeek + row.thisWeek,
      thisMonth: acc.thisMonth + row.thisMonth,
      thisYear: acc.thisYear + row.thisYear,
    }), { thisWeek: 0, thisMonth: 0, thisYear: 0 });
    return [
      ...source,
      { key: 'total', serviceManager: '总计', ...total, isSummary: true },
    ];
  }, [data]);

  if (loading) return <div style={{ textAlign: 'center', padding: 40 }}><Spin /></div>;
  if (!data) return <Empty />;

  return (
    <div className="chart-container" style={{ marginBottom: 16 }}>
      <SectionHeader
        title="摸家底新增统计"
        onExport={() => exportTableToCsv('摸家底新增统计', [
          { title: '客户经理', get: (r: any) => r.serviceManager },
          { title: '本周新增', get: (r: any) => r.thisWeek },
          { title: '本月新增', get: (r: any) => r.thisMonth },
          { title: '本年新增', get: (r: any) => r.thisYear },
        ], rows)}
      />
      <Table
        rowKey="key"
        dataSource={rows}
        columns={[
          {
            title: '客户经理',
            dataIndex: 'serviceManager',
            render: (value: string, row: any) => row.isSummary ? <span style={{ fontWeight: 700 }}>{value}</span> : value,
          },
          { title: '本周新增', dataIndex: 'thisWeek', align: 'right' as const, render: (value: number, row: any) => <span style={{ fontWeight: row.isSummary ? 700 : 400 }}>{value.toLocaleString()}</span> },
          { title: '本月新增', dataIndex: 'thisMonth', align: 'right' as const, render: (value: number, row: any) => <span style={{ fontWeight: row.isSummary ? 700 : 400 }}>{value.toLocaleString()}</span> },
          { title: '本年新增', dataIndex: 'thisYear', align: 'right' as const, render: (value: number, row: any) => <span style={{ fontWeight: row.isSummary ? 700 : 400 }}>{value.toLocaleString()}</span> },
        ]}
        pagination={false}
        size="small"
        bordered
        className="anomaly-detail-table"
        rowClassName={(row: any) => row.isSummary ? 'subtotal-row' : ''}
      />
    </div>
  );
};

export default MojiadiPanel;
