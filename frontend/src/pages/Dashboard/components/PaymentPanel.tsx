import React, { useEffect, useState } from 'react';
import { Empty, Spin, Table } from 'antd';
import { useNavigate } from 'react-router-dom';
import CompletedSectionTable from './CompletedSectionTable';
import ChangeForecastTable from './ChangeForecastTable';
import AnomalyStatsTable from './AnomalyStatsTable';
import SectionHeader from './SectionHeader';
import { exportTableToCsv } from '../utils/exportTable';
import { getPaymentStats, getCompletedStats } from '../../../api/dashboard';

const PaymentPanel: React.FC = () => {
  const navigate = useNavigate();
  const [data, setData] = useState<any>(null);
  const [completed, setCompleted] = useState<any>(null);
  const [loading, setLoading] = useState(true);

  useEffect(() => {
    let cancelled = false;
    setLoading(true);

    const statsReq = getPaymentStats()
      .then((statsRes: any) => {
        if (!cancelled) setData(statsRes.data || { forecast: [], pendingChanges: [] });
      })
      .catch(() => {
        if (!cancelled) setData({ forecast: [], pendingChanges: [] });
      });

    const completedReq = getCompletedStats()
      .then((completedRes: any) => {
        if (!cancelled) setCompleted(completedRes.data || null);
      })
      .catch(() => {
        if (!cancelled) setCompleted(null);
      });

    Promise.all([statsReq, completedReq]).finally(() => {
      if (!cancelled) setLoading(false);
    });

    return () => {
      cancelled = true;
    };
  }, []);

  if (loading) return <div style={{ textAlign: 'center', padding: 40 }}><Spin /></div>;
  if (!data) return <Empty />;

  const { forecast = [], pendingChanges = [] } = data;

  return (
    <div>
      {/* ① 已完成回款 */}
      <CompletedSectionTable
        section={completed?.huikuan}
        title="已完成回款"
        order={['标准维护', '制度升级', '非专职商务', '项目尾款']}
        thisWeekLabel="本周回款"
      />

      {/* ② 预测回款 */}
      <div className="chart-container" style={{ marginBottom: 16 }}>
        <SectionHeader
          title="预测"
          onExport={() => exportTableToCsv('预测回款', [
            { title: '关注标识', get: (r: any) => r.focus },
            { title: '回款金额', get: (r: any) => r.amount },
            { title: '回款笔次', get: (r: any) => r.roundCount },
          ], forecast)}
        />
        <ChangeForecastTable forecast={forecast} amountLabel="回款金额" countLabel="回款笔次" listPath="/payment/list" />
      </div>

      {/* ③ 变更待审批 */}
      <div className="chart-container" style={{ marginBottom: 16 }}>
        <SectionHeader
          title="变更待审批"
          onExport={() => exportTableToCsv('回款变更待审批', [
            { title: '客服专员', get: (r: any) => r.responsible },
            { title: '申请时间', get: (r: any) => r.applyTime },
            { title: '客户名称', get: (r: any) => r.customerName },
            { title: '回款笔次', get: (r: any) => r.changeRound },
            { title: '变更次数', get: (r: any) => r.changeCount },
            { title: '累计变更时间', get: (r: any) => r.cumulativeChangeTime },
            { title: '变更前时间', get: (r: any) => r.beforeTime },
            { title: '变更后时间', get: (r: any) => r.afterTime },
          ], pendingChanges)}
        />
        <Table
          rowKey="id"
          dataSource={pendingChanges}
          columns={[
            { title: '客服专员', dataIndex: 'responsible', width: 100 },
            { title: '申请时间', dataIndex: 'applyTime', width: 110 },
            { title: '客户名称', dataIndex: 'customerName', width: 220 },
            {
              title: '回款笔次',
              dataIndex: 'changeRound',
              width: 160,
              render: (value: string, row: any) => (
                <span
                  style={{ cursor: 'pointer', color: '#0071e3' }}
                  onClick={() => navigate('/payment/change')}
                  title="点击跳转到回款变更页"
                >
                  {value || '-'}
                </span>
              ),
            },
            { title: '变更次数', dataIndex: 'changeCount', width: 90, align: 'right' as const },
            { title: '累计变更时间', dataIndex: 'cumulativeChangeTime', width: 120 },
            { title: '变更前时间', dataIndex: 'beforeTime', width: 110 },
            { title: '变更后时间', dataIndex: 'afterTime', width: 110 },
          ]}
          pagination={false}
          size="small"
          className="anomaly-detail-table"
          scroll={{ x: 1040 }}
        />
      </div>

      {/* ④ 异常统计 */}
      <AnomalyStatsTable module="payment" />
    </div>
  );
};

export default PaymentPanel;
