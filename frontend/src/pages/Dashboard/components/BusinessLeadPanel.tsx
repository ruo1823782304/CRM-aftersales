import Table from './DashboardTable';
import { BUSINESS_LEAD_STAKES } from '../../../api/businessLead';
import DashboardDrilldown from './DashboardDrilldown';
import React, { useState } from 'react';
import { Button } from 'antd';
import { DashboardSegmented as Segmented } from './DashboardLabel';
import { getBusinessLeadStats } from '../../../api/dashboard';
import BusinessLeadAnalysisTable, { type BusinessLeadAnalysisRow } from './BusinessLeadAnalysisTable';
import { useDashboardDetail } from './DashboardDetailContext';
import DashboardWorkspace, { WorkspaceMetrics, DashboardSection } from './DashboardWorkspace';
import { visibleStatisticRows, statisticSummary } from '../utils/statistics';
import SectionHeader from './SectionHeader';
import BusinessLeadConditionTable from './BusinessLeadConditionTable';

const LEAD_DIMENSIONS = [
  { value: 'person', label: '人员' }, { value: 'customer', label: '客户' }, { value: 'product', label: '推广产品' },
];

export function businessLeadMetrics(overview: Record<string, any> = {}) {
  return [
    { key: 'totalCount', label: '线索总量', metric: 'business_lead_total' },
    { key: 'weekNewCount', label: '本周新增线索', metric: 'business_lead_week_new' },
    { key: 'weekActivityCount', label: '本周有动作线索', metric: 'business_lead_week_changed' },
    { key: 'historicalActiveCount', label: '历史进行中线索', metric: 'business_lead_historical_active' },
  ].map(item => ({ key: item.key, label: item.label, value: overview?.[item.key], unit: '条',
    detail: { moduleType: 'business_lead', metricKey: item.metric, title: item.label + '明细' } }));
}

const BusinessLeadContent: React.FC<{ data: Awaited<ReturnType<typeof getBusinessLeadStats>>['data'] }> = ({ data }) => {
  const [dimension, setDimension] = useState('person');
  const [statDimension, setStatDimension] = useState('status');
  const openDetail = useDashboardDetail();

  const showDetail = (row: BusinessLeadAnalysisRow) => openDetail?.({
    moduleType: 'business_lead',
    metricKey: row.isSummary ? 'business_lead_total' : 'business_lead_analysis',
    title: row.isSummary ? '线索跟进合计明细' : `${row.statusCategory}线索明细`,
    filters: row.isSummary ? {} : { statusCategory: row.statusCategory },
  });

  return (
    <>
      <WorkspaceMetrics generatedAt={data.generatedAt} metrics={businessLeadMetrics(data.overview)} />
      <DashboardSection title="五个桩子本周新打情况" caption="有新打记录的桩子" summary={statisticSummary(data.stakeWeekStats?.filter(row => Number(row.count) !== 0).length, '类')}>
      <p>本周新增按确认线索日期、本周有动作按记录最新修改时间，范围为最近周五之前7天（周五至周四）。历史进行中仍按自然周周初前创建且当前仍跟进中或中标未签署判断。下方具体变化及五个桩子保持自然周的动作记录口径。</p>
      <DashboardDrilldown value="查看本周具体变化（含同一线索多次动作）" moduleType="business_lead" metricKey="business_lead_activity" title="本周线索具体变化" />
        <SectionHeader title="五个桩子本周新打情况（本周采集，打桩日期在本周）" />
        <Table tableKey="lead/stakes-week" rowKey="key" pagination={false} size="small" bordered
          dataSource={visibleStatisticRows(BUSINESS_LEAD_STAKES.map(stake => ({ ...stake, count: data.stakeWeekStats?.find(row => row.conditionKey === stake.key)?.count ?? 0 })), ['count'])}
          columns={[{ title: '桩子', dataIndex: 'label' }, { title: '本周新打的线索数', dataIndex: 'count', align: 'right', render: (value, row) =>
            <DashboardDrilldown value={value} moduleType="business_lead" metricKey="business_lead_activity" title={`${row.label}本周新打明细`} filters={{ conditionKey: row.key }} /> }]} />
      </DashboardSection>
      <DashboardSection title="线索统计" dimension={statDimension === 'status' ? '跟进状态' : statDimension === 'stakes' ? '五桩' : '线索条件'} caption={statDimension === 'status' ? '产出' : statDimension === 'stakes' ? '累计五桩涉及线索（去重）' : '条件统计涉及线索（去重）'} summary={statisticSummary(statDimension === 'status' ? data.analysisStats?.reduce((sum, row) => sum + (row.outputAmount == null ? NaN : Number(row.outputAmount)), 0) : data.overview?.totalCount, statDimension === 'status' ? '万元' : '条')}>
        <SectionHeader title="线索统计" />
        <div style={{ marginBottom: 12, overflowX: 'auto' }}>
          <Segmented aria-label="线索统计维度" value={statDimension} onChange={setStatDimension}
            options={[{ label: '按跟进状态统计', value: 'status' }, { label: '当前累计五桩', value: 'stakes' }, { label: '按线索条件统计', value: 'conditions' }]} />
        </div>
        {statDimension === 'status'
          ? <BusinessLeadAnalysisTable embedded rows={data.analysisStats || []} generatedAt={data.generatedAt} onOpenDetail={showDetail} />
          : <BusinessLeadConditionTable stats={data.conditionStats} dimension={statDimension as 'conditions' | 'stakes'} />}
      </DashboardSection>
      <DashboardSection title="线索维度分析" dimension={LEAD_DIMENSIONS.find(item => item.value === dimension)?.label} caption={`${LEAD_DIMENSIONS.find(item => item.value === dimension)?.label}分类`} summary={statisticSummary(visibleStatisticRows((data.dimensionStats || []).filter(row => row.dimension === dimension), ['count', 'outputAmount']).length, '类')}>
        <SectionHeader title="线索维度分析" />
        <Segmented aria-label="线索分析维度" options={LEAD_DIMENSIONS} value={dimension} onChange={setDimension} />
        {dimension === 'person' && <p>人员按客户关系责任人统计，共同负责的线索分别计入每位责任人。</p>}
        <Table tableKey={`lead/dimension/${dimension}`} size="small" bordered rowKey="dimensionValue"
          dataSource={visibleStatisticRows((data.dimensionStats || []).filter(row => row.dimension === dimension), ['count', 'outputAmount'])}
          columns={[
            { title: LEAD_DIMENSIONS.find(item => item.value === dimension)?.label, dataIndex: 'dimensionValue' },
            { title: '线索数', dataIndex: 'count', align: 'right', render: (count, row) => (
              <Button type="link" size="small" onClick={() => openDetail?.({
                moduleType: 'business_lead', metricKey: 'business_lead_dimension', title: `${row.dimensionValue} · 线索明细`,
                filters: { leadDimension: dimension, dimensionValue: row.dimensionValue },
              })}>{count}</Button>
            ) },
            { title: '产出（万元）', dataIndex: 'outputAmount', align: 'right' },
          ]} pagination={{ pageSize: 10 }} />
      </DashboardSection>
    </>
  );
};

export default function BusinessLeadPanel() {
  return <DashboardWorkspace moduleType="business_lead" label="线索跟进">{data => <BusinessLeadContent data={data} />}</DashboardWorkspace>;
}
