import React, { useEffect, useState } from 'react';
import { Alert, Spin } from 'antd';
import { Button, Select } from '@douyinfe/semi-ui';
import request from '../../../utils/request';
import type { DashboardDetailRequest } from './DashboardDetailContext';
import ContractDataTable from './ContractDataTable';
import ContractCharts from './ContractCharts';
import { visibleStatisticRows } from '../utils/statistics';
import DashboardLabel from './DashboardLabel';
import { detailGroupForField } from '../utils/detailGroups';

export const DASHBOARD_CLASSIFICATION_DIMENSIONS: Record<string, [string, string][]> = {
  invoice: [['category', '款项分类'], ['focus', '关注档位'], ['responsible', '责任人'], ['customerName', '客户']],
  payment: [['category', '款项分类'], ['focus', '关注档位'], ['responsible', '责任人'], ['customerName', '客户']],
  issue: [['status', '问题状态'], ['retainNature', '问题留存性质'], ['primaryResponsible', '首要责任人'], ['customerName', '客户'], ['productName', '产品']],
  patch: [['productModule', '产品模块'], ['patchVersion', '补丁版本'], ['serviceManager', '客服经理'], ['customerName', '客户'], ['pushStatusLabel', '推送状态']],
  service: [['serviceType', '服务类型'], ['responsible', '责任人'], ['customerName', '客户'], ['status', '任务状态']],
  handover: [['status', '流程状态'], ['adjustType', '业务分类'], ['serviceManager', '客服经理'], ['customerName', '客户'], ['projectName', '项目']],
  mojiadi: [['maintainType', '维护类型'], ['adjustContent', '调整内容'], ['serviceManager', '客服经理'], ['customerName', '客户'], ['productName', '产品']],
  business_lead: [['statusCategory', '状态分类'], ['followUpStatus', '跟进状态'], ['customerRelationOwner', '客户关系责任人'], ['customerName', '客户'], ['promotionProduct', '推广产品']],
  bid_info: [['customerName', '客户'], ['productName', '产品'], ['customerRelationOwner', '客户关系责任人']],
  business_promotion: [['publicationName', '发文'], ['followStatus', '跟进情况'], ['productModule', '产品'], ['serviceManager', '客服经理'], ['customerName', '客户']],
  market_promotion: [['taskName', '任务名称'], ['serviceManager', '客户经理'], ['customerName', '机构名称']],
};

export function dashboardClassificationFields(selection: Pick<DashboardDetailRequest, 'moduleType' | 'metricKey'>) {
  const financial = ['invoice', 'payment', 'bid_info', 'business_promotion'].includes(selection.moduleType);
  const recordLabel = ['invoice', 'payment'].includes(selection.moduleType) ? selection.metricKey?.endsWith('_pending_approval') ? '变更申请数' : '笔次数'
    : ({ issue: '问题数', handover: '项目数', mojiadi: '调整记录数', business_lead: '线索数', market_promotion: '调研记录数', bid_info: selection.metricKey === 'bid_forecast' ? '预测线索数' : selection.metricKey === 'bid_outlook' ? '中标项目 / 预测线索数' : '中标项目数' } as Record<string, string>)[selection.moduleType] || '任务数';
  const amountLabel = selection.moduleType === 'business_promotion' ? '成交价' : selection.metricKey === 'bid_forecast' ? '预计金额' : selection.metricKey === 'bid_outlook' ? '实际 / 预计金额' : '金额';
  const fields = [...(financial ? [{ key: 'amount', title: `${amountLabel}（元）` }] : []),
    ...(selection.moduleType === 'business_promotion' ? [{ key: 'publicationCount', title: '发文数' }, { key: 'productCount', title: '产品数' }] : []),
    ...(selection.moduleType === 'market_promotion' ? [{ key: 'taskCount', title: '任务数' }, { key: 'managerCount', title: '客户经理数' }] : []),
    { key: 'customerCount', title: '客户数' }, { key: 'recordCount', title: recordLabel }];
  return fields;
}

export default function DashboardClassification({ selection, scope, onOpenDetail, onClose }: {
  selection: DashboardDetailRequest; scope: string; onOpenDetail: (detail: DashboardDetailRequest) => void; onClose: () => void;
}) {
  const dimensions = selection.metricKey === 'bid_outlook' ? [['outlookSource', '实际 / 预测来源']]
    : selection.metricKey === 'bid_forecast' ? [['promotionProduct', '推广产品'], ['customerName', '客户'], ['productName', '产品']]
    : DASHBOARD_CLASSIFICATION_DIMENSIONS[selection.moduleType];
  const [groupBy, setGroupBy] = useState(dimensions[0][0]);
  const [selectedValue, setSelectedValue] = useState<string | null>(null);
  const [data, setData] = useState<any>(null);
  const [loading, setLoading] = useState(true);
  const [failed, setFailed] = useState(false);
  const [retry, setRetry] = useState(0);
  const financial = ['invoice', 'payment', 'bid_info', 'business_promotion'].includes(selection.moduleType);
  const fields = dashboardClassificationFields(selection);
  const recordLabel = fields[fields.length - 1].title;
  useEffect(() => {
    let active = true;
    setLoading(true); setFailed(false); setData(null);
    request.get('/crm/dashboard/classification', { params: { moduleType: selection.moduleType, metricKey: selection.metricKey, ...selection.filters, groupBy } })
      .then((res: any) => { if (active) setData(res.data); })
      .catch(() => { if (active) setFailed(true); })
      .finally(() => { if (active) setLoading(false); });
    return () => { active = false; };
  }, [selection.moduleType, selection.metricKey, JSON.stringify(selection.filters), groupBy, retry]);
  const open = (row: any, field: string) => onOpenDetail({ ...selection, groupBy: detailGroupForField(field, selection), title: `${selection.title} · ${row.label}`, filters: {
    ...selection.filters, ...(row.summary ? {} : { drillField: groupBy, drillValue: row.value }),
  } });
  const amountLabel = selection.moduleType === 'business_promotion' ? '成交价' : selection.metricKey === 'bid_forecast' ? '预计金额' : selection.metricKey === 'bid_outlook' ? '实际 / 预计金额' : '金额';
  const rows = visibleStatisticRows(data?.rows || [], fields.map(field => field.key));
  const displayed = selectedValue === null ? [...rows, ...(data ? [{ ...data.total, key: '__total__', label: '合计', summary: true }] : [])]
    : rows.filter(row => row.value === selectedValue);
  const columns = [{ key: 'label', dataIndex: 'label', title: '分类', width: 160,
    sorter: (a: any, b: any) => a.label.localeCompare(b.label, 'zh-CN') }, ...fields.map(field => {
    const numberWidth = displayed.reduce((width, row) => Math.max(width, Number(row[field.key]).toLocaleString('zh-CN', { maximumFractionDigits: 2 }).length), 1);
    return {
      ...field, dataIndex: field.key, width: field.key === 'amount' ? 160 : 100,
      sorter: (a: any, b: any) => Number(a[field.key]) - Number(b[field.key]),
      render: (value: unknown, row: any) => value == null ? '—' : <button type="button" className="dashboard-drilldown dashboard-aligned-number" style={{ width: `${numberWidth}ch` }} onClick={() => open(row, field.key)}>{Number(value).toLocaleString('zh-CN', { maximumFractionDigits: 2 })}</button>,
    };
  })];
  return <section className="contract-classification" aria-label={`${selection.title}分类统计`} aria-live="polite">
    <div className="contract-classification-header"><strong><DashboardLabel live={['bid_forecast', 'bid_outlook'].includes(selection.metricKey || '')}>{selection.title}</DashboardLabel> · 分类统计</strong><Button onClick={onClose}>收起</Button></div>
    <p>{scope}；与选中指标同一期间和业务范围；客户按整体范围去重，分组客户可能重叠。</p>
    <div className="contract-classification-controls"><Select aria-label="分类维度" value={groupBy} onChange={value => { setGroupBy(String(value)); setSelectedValue(null); }}
      optionList={dimensions.map(([value, label]) => ({ value, label }))} />
      {selectedValue !== null && <><span>已选分类：{selectedValue || '未填写'}</span><Button onClick={() => setSelectedValue(null)}>返回全部分类</Button></>}
    </div>
    <Spin spinning={loading}>{failed ? <Alert type="error" message="分类统计读取失败" action={<Button onClick={() => setRetry(value => value + 1)}>重试</Button>} />
      : data && <div className="contract-classification-content"><ContractDataTable key={groupBy} tableKey={`crm_dashboard_classification:${selection.moduleType}:${selection.metricKey}:${selection.filters?.period || 'all'}:${groupBy}`}
        columns={columns} rows={displayed.map(row => ({ ...row, key: row.key || JSON.stringify([groupBy, row.value]) }))}
        selectedKey={selectedValue === null ? undefined : JSON.stringify([groupBy, selectedValue])} />
        <ContractCharts rows={rows} total={data.total} amountKey="amount" amountLabel={amountLabel} hasContracts={false}
          hasAmount={financial} recordLabel={recordLabel} selectedValue={selectedValue} onSelect={setSelectedValue} />
      </div>}</Spin>
  </section>;
}
