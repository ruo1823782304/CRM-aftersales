import Table from './DashboardTable';
import React, { useState } from 'react';
import { useNavigate } from 'react-router-dom';
import CompletedCategoryTable from './CompletedCategoryTable';
import ChangeForecastTable from './ChangeForecastTable';
import AnomalyStatsTable from './AnomalyStatsTable';
import SectionHeader from './SectionHeader';
import { exportTableToCsv } from '../utils/exportTable';
import DashboardWorkspace, { WorkspaceMetrics as DashboardMetricCards, DashboardSection } from './DashboardWorkspace';
import { statisticSummary } from '../utils/statistics';

const num = (value: any) => Number(value) || 0;

const InvoicePanel: React.FC = () => <DashboardWorkspace moduleType="invoice" label="开票">{data => <InvoiceContent data={data} />}</DashboardWorkspace>;

const InvoiceContent: React.FC<{ data: any }> = ({ data }) => {
  const navigate = useNavigate();
  const completed = data.completed;
  const [forecastView, setForecastView] = useState('246');
  const forecastTotal = forecastView === '246' ? data.forecast?.find((row: any) => row.needChange === '合计' && row.focus === '合计')
    : data.categoryPeriodForecast?.find((row: any) => row.focus === (forecastView === 'nextWeek' ? '下周' : '本月') && row.category === '合计');
  const forecastAmount = forecastTotal ? forecastTotal.amount : 0;
  const { forecast = [], pendingChanges = [], keyMetrics = {} } = data;

  const nextWeekForecast = data.categoryPeriodForecast?.find((row: any) => row.focus === '下周' && row.category === '合计') || {};
  const monthForecast = data.categoryPeriodForecast?.find((row: any) => row.focus === '本月' && row.category === '合计') || {};

  return (
    <div>
      <DashboardMetricCards
        generatedAt={data.generatedAt || completed?.generatedAt}
        metrics={[
          { key: 'completed', label: '本年已完成开票金额', value: completed?.kaipiao?.totalThisYear, unit: '元', note: `${num(completed?.kaipiao?.totalCustomerCount)} 个客户 / ${num(completed?.kaipiao?.totalRecordCount)} 笔`, source: '首页已完成数据', generatedAt: completed?.generatedAt, detail: { moduleType: 'invoice', metricKey: 'invoice_completed', title: '本年已完成开票明细' } },
          { key: 'forecast', label: '2、4、6周预测金额', value: num(keyMetrics.forecastAmount), unit: '元', note: `${num(keyMetrics.forecastCustomerCount)} 个客户 / ${num(keyMetrics.forecastRoundCount)} 笔`, detail: { moduleType: 'invoice', metricKey: 'invoice_forecast_246', title: '2、4、6周开票预测明细' } },
          { key: 'nextWeek', label: '下周预计开票金额', value: num(nextWeekForecast.amount), unit: '元', note: `${num(nextWeekForecast.customerCount)} 个客户 / ${num(nextWeekForecast.roundCount)} 笔`, detail: { moduleType: 'invoice', metricKey: 'invoice_period_forecast', title: '下周预计开票明细', filters: { period: 'nextWeek' } } },
          { key: 'month', label: '本月预计开票金额', value: num(monthForecast.amount), unit: '元', note: `${num(monthForecast.customerCount)} 个客户 / ${num(monthForecast.roundCount)} 笔；预测填报当月存量＋新签`, detail: { moduleType: 'invoice', metricKey: 'invoice_period_forecast', title: '本月预计开票明细', filters: { period: 'month' } } },
          { key: 'change', label: '需要变更笔数', value: num(keyMetrics.needChangeCount), unit: '笔', note: `${num(keyMetrics.needChangeCustomerCount)} 个客户 / ${num(keyMetrics.needChangeRoundCount)} 笔`, tone: 'warning', detail: { moduleType: 'invoice', metricKey: 'invoice_need_change', title: '需要变更开票明细' } },
          { key: 'approval', label: '待审批变更数量', value: num(keyMetrics.pendingApprovalCount), unit: '条', note: `${num(keyMetrics.pendingApprovalCustomerCount)} 个客户 / ${num(keyMetrics.pendingApprovalRoundCount)} 笔`, tone: 'warning', detail: { moduleType: 'invoice', metricKey: 'invoice_pending_approval', title: '开票变更待审批明细' } },
        ]}
      />

      {/* ① 已完成开票 */}
      <DashboardSection title="已完成开票" dimension="款项分类" caption="本周已完成金额" summary={statisticSummary(completed?.kaipiao?.totalThisWeek, '元')}>
      <CompletedCategoryTable
        section={completed?.kaipiao}
        moduleType="invoice"
        title="已完成开票"
        countLabel="开票笔次"
      />

      {/* ② 预测开票 */}
      </DashboardSection>
      <DashboardSection title="预测开票" dimension={forecastView === '246' ? '关注档位' : '款项分类'} caption={forecastView === '246' ? '维护关注档位预测金额' : forecastView === 'nextWeek' ? '下周预测金额' : '本月预测金额'} summary={statisticSummary(forecastAmount, '元')}>
      <ChangeForecastTable forecast={forecast} periodForecast={data.categoryPeriodForecast || []} amountLabel="开票金额" countLabel="开票笔次" moduleType="invoice" view={forecastView} onViewChange={setForecastView} />
      </DashboardSection>

      {/* ③ 变更待审批 */}
      <DashboardSection title="变更待审批" caption="待审批申请" summary={statisticSummary(keyMetrics.pendingApprovalCount, '条')}>
      <div className="chart-container" style={{ marginBottom: 16 }}>
        <SectionHeader
          title="变更待审批"
          onExport={() => exportTableToCsv('开票变更待审批', [
            { title: '客服专员', get: (r: any) => r.responsible },
            { title: '申请时间', type: 'date', get: (r: any) => r.applyTime },
            { title: '客户名称', get: (r: any) => r.customerName },
            { title: '开票笔次', get: (r: any) => r.changeRound },
            { title: '变更次数', get: (r: any) => r.changeCount },
            { title: '累计变更时间', get: (r: any) => r.cumulativeChangeTime },
            { title: '变更前时间', type: 'date', get: (r: any) => r.beforeTime },
            { title: '变更后时间', type: 'date', get: (r: any) => r.afterTime },
          ], pendingChanges)}
        />
        <Table tableKey="invoice/pending-changes"
          rowKey="id"
          dataSource={pendingChanges}
          columns={[
            { title: '客服专员', dataIndex: 'responsible', width: 100 },
            { title: '申请时间', dataIndex: 'applyTime', width: 110 },
            { title: '客户名称', dataIndex: 'customerName', width: 220 },
            {
              title: '开票笔次',
              dataIndex: 'changeRound',
              width: 160,
              render: (value: string, row: any) => (
                <span
                  style={{ cursor: 'pointer', color: '#0071e3' }}
                  onClick={() => navigate('/invoice/change')}
                  title="点击跳转到开票变更页"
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
      </DashboardSection>
      <DashboardSection title="异常统计" dimension="异常分类" caption="异常开票笔次数量" summary={statisticSummary(data.anomalies?.totalCount, '笔')} danger={Number(data.anomalies?.totalCount) > 0}>
      <AnomalyStatsTable module="invoice" suppliedRows={data.anomalies?.rows} suppliedTotal={data.anomalies?.totalCount} suppliedCustomerTotal={data.anomalies?.totalCustomerCount} suppliedAmountTotal={data.anomalies?.totalAmount} />
      </DashboardSection>
    </div>
  );
};

export default InvoicePanel;
