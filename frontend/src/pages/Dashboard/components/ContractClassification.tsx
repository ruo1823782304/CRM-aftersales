import React, { useEffect, useState } from 'react';
import { Button, Select } from '@douyinfe/semi-ui';
import { Alert, Spin } from 'antd';
import request from '../../../utils/request';
import type { DashboardDetailRequest } from './DashboardDetailContext';
import ContractDataTable from './ContractDataTable';
import ContractCharts from './ContractCharts';
import { contractRangeLabel } from '../utils/contractWorkspace';
import DashboardLabel from './DashboardLabel';
import { detailGroupForField } from '../utils/detailGroups';

export default function ContractClassification({ selection, scope, onOpenDetail, onClose }: {
  selection: DashboardDetailRequest; scope: string; onOpenDetail: (request: DashboardDetailRequest) => void; onClose: () => void;
}) {
  const category = ['contract_completed', 'contract_category_period_forecast'].includes(selection.metricKey || '');
  const [groupBy, setGroupBy] = useState(category ? 'category' : 'focus');
  const [data, setData] = useState<any>(null);
  const [loading, setLoading] = useState(false);
  const [failed, setFailed] = useState(false);
  const [retry, setRetry] = useState(0);
  const [selectedValue, setSelectedValue] = useState<string | null>(null);
  useEffect(() => {
    let active = true;
    setLoading(true); setFailed(false); setData(null);
    request.get('/crm/dashboard/contractClassification', { params: { ...selection.filters, metricKey: selection.metricKey, groupBy } })
      .then((res: any) => { if (active) setData(res.data); })
      .catch(() => { if (active) setFailed(true); })
      .finally(() => { if (active) setLoading(false); });
    return () => { active = false; };
  }, [selection, groupBy, retry]);
  const open = (row: any, field: string) => onOpenDetail({ ...selection, groupBy: detailGroupForField(field, selection), title: `${selection.title} · ${row.label}`, filters: {
    ...selection.filters, ...(row.summary ? {} : { drillField: groupBy, drillValue: row.value }),
  } });
  const amountFields = category ? [{ key: 'amount', title: selection.metricKey === 'contract_completed' ? '实际签署金额（元）' : '预计/实际签署金额（元）' }] : [
    { key: 'estimatedAmount', title: '预测维护金额（元）' },
    ...(selection.metricKey === 'contract_growth' || selection.filters?.forecastStatus === '已完成'
      ? [{ key: 'actualAmount', title: '预计/实际签署金额（元）' }] : []),
    ...(selection.metricKey === 'contract_growth' ? [{ key: 'diffAmount', title: '差异（元）' }] : []),
  ];
  const rows = [...(data?.rows || []).map((row: any) => ({ ...row, key: JSON.stringify([groupBy, row.value]) })),
    ...(data ? [{ ...data.total, key: '__total__', label: '合计', summary: true }] : [])];
  const columns = [{ key: 'label', dataIndex: 'label', title: '分类', width: 150,
    sorter: (a: any, b: any) => a.label.localeCompare(b.label, 'zh-CN') },
  ...[...amountFields, { key: 'customerCount', title: '客户数' }, ...(selection.metricKey === 'contract_completed' ? [{ key: 'contractCount', title: '合同数' }] : [])].map(column => {
    const numberWidth = rows.reduce((width, row) => Math.max(width, Number(row[column.key]).toLocaleString('zh-CN', { maximumFractionDigits: 2 }).length), 1);
    return {
      ...column, dataIndex: column.key, width: column.key === 'customerCount' || column.key === 'contractCount' ? 90 : 160,
      sorter: (a: any, b: any) => Number(a[column.key]) - Number(b[column.key]),
      render: (value: number, row: any) => <button type="button" className="dashboard-drilldown dashboard-aligned-number" style={{ width: `${numberWidth}ch` }} onClick={() => open(row, column.key)}>{Number(value).toLocaleString('zh-CN', { maximumFractionDigits: 2 })}</button>,
    };
  })];
  return <section className="contract-classification" aria-label={`${selection.title}分类统计`} aria-live="polite">
    <div className="contract-classification-header"><strong><DashboardLabel>{selection.title}</DashboardLabel> · 分类统计</strong><Button onClick={onClose}>收起</Button></div>
    <p>{scope}；{contractRangeLabel(selection.filters)}。来源：与选中指标同一业务数据；金额单位：元；客户、合同按范围去重，分组之间可能重叠。</p>
    <div className="contract-classification-controls"><Select aria-label="分类维度" value={groupBy} style={{ width: 220 }} onChange={value => { setGroupBy(String(value)); setSelectedValue(null); }}
      optionList={[{ value: category ? 'category' : 'focus', label: category ? '业务分类' : '关注档位' },
        { value: 'responsible', label: '责任人' }, { value: 'customerName', label: '客户' },
        { value: category ? 'productName' : 'productModule', label: '产品 / 模块' }]} />
      {selectedValue !== null && <><span>已选分类：{selectedValue || '未填写'}</span><Button onClick={() => setSelectedValue(null)}>返回全部分类</Button></>}
    </div>
    <Spin spinning={loading}>
      {failed ? <Alert type="error" message="分类统计读取失败" action={<Button onClick={() => setRetry(value => value + 1)}>重试</Button>} />
        : data && <div className="contract-classification-content"><ContractDataTable key={JSON.stringify([groupBy, selectedValue])} tableKey={`crm_contract_classification:${selection.metricKey}:${groupBy}`}
          columns={columns} rows={selectedValue === null ? rows : rows.filter(row => !row.summary && row.value === selectedValue)}
          selectedKey={selectedValue === null ? undefined : JSON.stringify([groupBy, selectedValue])} />
          <ContractCharts rows={data.rows || []} total={data.total || {}} amountKey={amountFields[0].key} amountLabel={amountFields[0].title.replace('（元）', '')}
            hasContracts={selection.metricKey === 'contract_completed'} selectedValue={selectedValue} onSelect={setSelectedValue} />
        </div>}
    </Spin>
  </section>;
}
