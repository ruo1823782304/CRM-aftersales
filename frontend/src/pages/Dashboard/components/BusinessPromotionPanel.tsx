import React, { useState } from 'react';
import { DashboardSegmented as Segmented } from './DashboardLabel';
import BusinessPromotionBrowser from './BusinessPromotionBrowser';
import { type DashboardMetric } from './DashboardMetricCards';
import DashboardWorkspace, { WorkspaceMetrics, DashboardSection } from './DashboardWorkspace';
import { visibleStatisticRows, statisticSummary } from '../utils/statistics';
import SectionHeader from './SectionHeader';
import { exportTableToCsv } from '../utils/exportTable';

const num = (value: any) => Number(value) || 0;

const FOLLOW_STATUSES = ['已签署合同', '已签署预售', '客服跟进', '商务跟进', '停止跟进'];
const statusLabel = (status?: string) => status === '客服跟进' || status === '商务跟进' ? `${status}中` : status || '总计';

export function promotionSummaryRows(summary: any[]) {
  const publications = new Map<string, any>();
  summary.forEach(row => {
    const key = JSON.stringify([row.promotionType, row.publicationName]);
    if (!publications.has(key)) publications.set(key, {
      key, promotionType: row.promotionType, publicationName: row.publicationName,
      customerCount: num(row.publicationCustomerCount), dealPrice: num(row.publicationDealPrice),
      isGroup: true, children: [],
    });
    publications.get(key).children.push({ ...row, key: JSON.stringify([row.promotionType, row.publicationName, row.followStatus]) });
  });
  return [...publications.values()].map(row => ({
    ...row,
    children: [...new Set([...FOLLOW_STATUSES, ...row.children.map((child: any) => child.followStatus)])]
      .map(followStatus => row.children.find((child: any) => child.followStatus === followStatus) || {
        key: JSON.stringify([row.promotionType, row.publicationName, followStatus]),
        promotionType: row.promotionType, publicationName: row.publicationName, followStatus,
        customerCount: 0, dealPrice: 0,
      }),
  }));
}

export const PROMOTION_PERIODS = [{ key: 'week', label: '本周' }, { key: 'month', label: '本月' }, { key: 'year', label: '本年' }];

export function promotionPeriodRows(summary: any[], periodStats: any[]) {
  const statsByPeriod = new Map(periodStats.map(row => [JSON.stringify([row.publicationName, row.period]), row]));
  return [...new Set([...summary, ...periodStats].map(row => row.publicationName))].map(publicationName => {
    const row: Record<string, any> = { key: publicationName, publicationName };
    for (const { key } of PROMOTION_PERIODS) {
      const stats = statsByPeriod.get(JSON.stringify([publicationName, key]));
      for (const field of ['customerCount', 'dealPrice', 'completedCustomerCount', 'completedDealPrice']) row[`${key}_${field}`] = num(stats?.[field]);
    }
    return row;
  });
}

export function promotionMetrics(metrics: Record<string, unknown>, promotionType?: string): DashboardMetric[] {
  const note = (prefix: string) => `涉及 ${num(metrics[`${prefix}PublicationCount`])} 个发文 / ${num(metrics[`${prefix}ProductCount`])} 个产品`;
  const label = promotionType || '商务推广';
  const metricsList: DashboardMetric[] = [
    { key: 'total', label: '推广总数', value: num(metrics.totalCount), unit: '项', note: note('total'), detail: { moduleType: 'business_promotion', metricKey: 'business_promotion_total', title: `${label}全部明细` } },
    { key: 'completed', label: '已完成', value: num(metrics.completedCount), unit: '项', note: note('completed'), detail: { moduleType: 'business_promotion', metricKey: 'business_promotion_completed', title: '已完成商务推广明细' } },
    { key: 'unfinished', label: '未完成', value: num(metrics.unfinishedCount), unit: '项', tone: 'warning', note: note('unfinished'), detail: { moduleType: 'business_promotion', metricKey: 'business_promotion_unfinished', title: '未完成商务推广明细' } },
    { key: 'cannotComplete', label: '不可完成', value: num(metrics.cannotCompleteCount), unit: '项', tone: 'danger', detail: { moduleType: 'business_promotion', metricKey: 'business_promotion_cannot_complete', title: '不可完成商务推广明细' } },
    { key: 'weekNew', label: '本周新增', value: num(metrics.weekNewCount), unit: '项', note: note('weekNew'), detail: { moduleType: 'business_promotion', metricKey: 'business_promotion_week_new', title: '本周新增商务推广明细' } },
  ];
  return metricsList.map(metric => ({ ...metric, detail: metric.detail && { ...metric.detail, filters: { promotionType } } }));
}

export function promotionAnalysisRows(all: any[], period: string) {
  const source = all.filter(row => row.period === period);
  const total = source.find(row => row.publicationName == null) || (source.length ? {} : {
    publicationCount: 0, productCount: 0, customerCount: 0, recordCount: 0, dealPrice: 0, completedCustomerCount: 0, completedDealPrice: 0,
  });
  // ponytail: 按发文筛选少量汇总行；单期间超过千条汇总行时改为一次 Map 分组。
  const grouped: any[] = source.filter(row => row.publicationName != null && row.followStatus == null).map(row => ({
    ...row, key: JSON.stringify([row.publicationName]), label: row.publicationName,
    children: source.filter(child => child.publicationName === row.publicationName && child.followStatus != null && child.productName == null).map(child => ({
      ...child, key: JSON.stringify([row.publicationName, child.followStatus]), label: statusLabel(child.followStatus),
      children: source.filter(product => product.publicationName === row.publicationName && product.followStatus === child.followStatus && product.productName != null).map(product => ({
        ...product, key: JSON.stringify([row.publicationName, child.followStatus, product.productName]), label: product.productName || '未填写产品',
      })),
    })),
  }));
  const rows = visibleStatisticRows(grouped, ['productCount', 'customerCount', 'recordCount', 'dealPrice', 'completedCustomerCount', 'completedDealPrice']);
  rows.push({ ...total, key: 'total', label: '合计', isSummary: true });
  return rows;
}

export function promotionPeriodMetrics(all: any[], promotionType: string) {
  return PROMOTION_PERIODS.map(item => {
    const stats = all.find(row => row.period === item.key && row.publicationName == null) || (all.some(row => row.period === item.key) ? {} : {
      publicationCount: 0, productCount: 0, customerCount: 0, recordCount: 0,
    });
    return { key: item.key, label: `${item.label}${promotionType}发文`, value: stats.publicationCount, unit: '个',
      note: `${statisticSummary(stats.customerCount, '个客户')} / ${statisticSummary(stats.productCount, '个产品')}`,
      detail: { moduleType: 'business_promotion', metricKey: 'business_promotion_period', title: `${item.label}${promotionType}`, filters: { promotionType, period: item.key } } };
  });
}

const BusinessPromotionContent: React.FC<{ data: any; promotionType: string }> = ({ data, promotionType }) => {
  const [period, setPeriod] = useState('week');
  const all: any[] = data.periodAnalysis || [];
  const rows = promotionAnalysisRows(all, period);
  const total = rows[rows.length - 1];
  const columns = [
    { title: '客户数', dataIndex: 'customerCount' }, { title: '产品数', dataIndex: 'productCount' },
    { title: '成交价（元）', dataIndex: 'dealPrice' },
    { title: '已完成客户数', dataIndex: 'completedCustomerCount' }, { title: '已完成成交价（元）', dataIndex: 'completedDealPrice' },
  ];
  return <div>
    <WorkspaceMetrics generatedAt={data.generatedAt} metrics={promotionPeriodMetrics(all, promotionType)} />
    <DashboardSection title={`${promotionType}按周／月／年跟进统计`} dimension="发文" caption={`${PROMOTION_PERIODS.find(item => item.key === period)?.label}已完成客户 / 成交价`} summary={`${statisticSummary(total.completedCustomerCount, '个')} / ${statisticSummary(total.completedDealPrice, '元')}`}>
      <SectionHeader title={`${promotionType}按周／月／年跟进统计`} onExport={() => exportTableToCsv(`${promotionType}_${period}`, [
        { title: '发文名称', get: row => row.publicationName }, { title: '跟进情况', get: row => row.followStatus }, { title: '产品名称', get: row => row.productName },
        ...columns.map(column => ({ title: column.title, get: (row: any) => row[column.dataIndex] })),
      ], rows.flatMap(row => [row, ...(row.children || []).flatMap((child: any) => [child, ...(child.children || [])])]))} />
      <Segmented aria-label={`${promotionType}统计期间`} value={period} onChange={setPeriod} options={PROMOTION_PERIODS.map(item => ({ label: item.label, value: item.key }))} />
      <p>按通知时间归属；本周为最近周五之前7天，月、年为自然期间。发文、客户、产品分别去重；左侧选择发文，默认先看客户及其产品跟进，点击客户数、产品数切换查看。已完成为已签署合同或预售。</p>
      <BusinessPromotionBrowser key={`${promotionType}/${period}/${data.generatedAt}`} promotionType={promotionType} period={period}
        publications={rows.filter(row => !row.isSummary)} total={total} />
    </DashboardSection>
  </div>;
};
export default function BusinessPromotionPanel({ promotionType = '制度升级' }: { promotionType?: string }) {
  return <DashboardWorkspace key={promotionType} moduleType="business_promotion" label={promotionType} promotionType={promotionType}>
    {data => <BusinessPromotionContent key={promotionType} data={data} promotionType={promotionType} />}
  </DashboardWorkspace>;
}
