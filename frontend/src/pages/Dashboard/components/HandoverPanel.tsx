import React, { useEffect, useState } from 'react';
import { Table, Spin, Empty } from 'antd';
import { useNavigate } from 'react-router-dom';
import AnomalyStatsTable from './AnomalyStatsTable';
import SectionHeader from './SectionHeader';
import { exportTableToCsv } from '../utils/exportTable';
import { getHandoverStats } from '../../../api/dashboard';

const num = (v: any) => Number(v) || 0;

const ADJUST_TYPES = ['本周新增', '历史完成'];
const FLOW_STATUSES = ['待处理', '已办结', '已打回'];

const DEFAULT_HANDOVER_STATS = {
  statusStats: [],
  monthlyStats: [],
  anomalyStats: [],
  anomalyByManager: [],
};

const HandoverPanel: React.FC = () => {
  const navigate = useNavigate();
  const [data, setData] = useState<any>(null);
  const [loading, setLoading] = useState(true);

  useEffect(() => {
    let cancelled = false;
    setLoading(true);
    getHandoverStats()
      .then((res: any) => {
        if (!cancelled) setData(res.data || DEFAULT_HANDOVER_STATS);
      })
      .catch(() => {
        if (!cancelled) setData(DEFAULT_HANDOVER_STATS);
      })
      .finally(() => {
        if (!cancelled) setLoading(false);
      });

    return () => {
      cancelled = true;
    };
  }, []);

  if (loading) return <div style={{ textAlign: 'center', padding: 40 }}><Spin /></div>;
  if (!data) return <Empty />;

  const { statusStats = [], anomalyByManager = [] } = data;

  // ① 按人异常明细：谁 / 客户 / 项目 / 异常原因
  const anomalyRows = (anomalyByManager || []).map((r: any, i: number) => ({ ...r, key: i }));

  // ② 结项转售后情况（按关注标识 + 流程状态）
  const countByAdjustAndStatus: Record<string, number> = {};
  statusStats.forEach((r: any) => {
    const adjustType = r.adjustType === '本周新增' ? '本周新增' : '历史完成';
    countByAdjustAndStatus[`${adjustType}||${r.status}`] = num(r.count);
  });
  const tableRows = ADJUST_TYPES.map(adjustType => {
    const children = FLOW_STATUSES.map(status => ({
      key: `${adjustType}_${status}`,
      label: status,
      adjustType,
      flowStatus: status,
      count: countByAdjustAndStatus[`${adjustType}||${status}`] || 0,
    }));
    return {
      key: adjustType,
      label: adjustType,
      adjustType,
      count: children.reduce((sum, row) => sum + row.count, 0),
      children,
      isGroup: true,
    };
  });

  const handleNumClick = (row: any) => {
    const params = new URLSearchParams();
    if (row.adjustType) params.set('adjustType', row.adjustType);
    if (row.flowStatus) params.set('flowStatus', row.flowStatus);
    navigate(`/handover/list?${params.toString()}`);
  };

  return (
    <div>
      {/* ① 按人异常明细（异常放上面：谁/客户/项目/异常原因） */}
      <div className="chart-container" style={{ marginBottom: 16 }}>
        <SectionHeader
          title="结项异常明细（按人）"
          onExport={() => exportTableToCsv('结项异常明细(按人)', [
            { title: '责任人', get: (r: any) => r.responsible },
            { title: '客户名称', get: (r: any) => r.customerName },
            { title: '项目名称', get: (r: any) => r.projectName },
            { title: '异常原因', get: (r: any) => r.situation },
          ], anomalyRows)}
        />
        {anomalyRows.length > 0 ? (
          <Table
            rowKey="key"
            dataSource={anomalyRows}
            columns={[
              { title: '责任人', dataIndex: 'responsible', width: 110 },
              { title: '客户名称', dataIndex: 'customerName', width: 220 },
              { title: '项目名称', dataIndex: 'projectName', width: 240 },
              {
                title: '异常原因', dataIndex: 'situation', width: 140,
                render: (v: string, r: any) => (
                  <span
                    style={{ cursor: 'pointer', color: '#0071e3' }}
                    onClick={() => navigate('/handover/list')}
                    title="点击查看结项明细"
                  >
                    {v}
                  </span>
                ),
              },
            ]}
            pagination={false}
            size="small"
            bordered
            className="anomaly-detail-table"
            scroll={{ x: 710 }}
          />
        ) : <Empty description="暂无结项异常" />}
      </div>

      {/* ② 异常统计（按情况汇总，可下钻） */}
      <AnomalyStatsTable module="handover" />

      {/* ③ 结项转售后情况（数据统计放下面） */}
      <div className="chart-container" style={{ marginBottom: 16 }}>
        <SectionHeader
          title="结项转售后情况"
          onExport={() => exportTableToCsv('结项转售后情况', [
            { title: '分类', get: (r: any) => r.adjustType || r.label },
            { title: '流程状态', get: (r: any) => r.flowStatus || '' },
            { title: '项目数量', get: (r: any) => r.count },
          ], tableRows.flatMap((row: any) => [row, ...(row.children || [])]))}
        />
        <Table
          rowKey="key"
          dataSource={tableRows}
          columns={[
            { title: '行标签', dataIndex: 'label', width: 220,
              render: (v: string, r: any) => (r.isGroup ? <span style={{ fontWeight: 700 }}>{v}</span> : v) },
            { title: '项目数量', dataIndex: 'count', align: 'right' as const,
              render: (v: number, r: any) => (
                <span
                  style={{ cursor: 'pointer', color: '#0071e3', fontWeight: r.isGroup ? 700 : 400 }}
                  onClick={() => handleNumClick(r)}
                  title="点击查看对应明细数据"
                >
                  {v.toLocaleString()}
                </span>
              ) },
          ]}
          pagination={false}
          size="small"
          bordered
          className="anomaly-detail-table"
          defaultExpandAllRows
          rowClassName={(r: any) => (r.isGroup ? 'subtotal-row' : '')}
        />
      </div>
    </div>
  );
};

export default HandoverPanel;
