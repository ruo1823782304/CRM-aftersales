import React, { useEffect, useState } from 'react';
import { Alert, Button, Drawer, Spin } from 'antd';
import request from '../../../utils/request';
import Table from './DashboardTable';
import SectionHeader from './SectionHeader';
import { exportContractCsv } from '../utils/contractWorkspace';
import DashboardLabel from './DashboardLabel';

type Change = { id: string; leadId: number; actionId: number | null; leadNumber: string; leadName: string; customerName: string; updateTime?: string;
  changeField: string; fieldLabel: string; beforeValue: string | null; afterValue: string | null; actor: string; actionTime: string };
const valueLabel = (value: string | null) => value == null || value === '' ? '（空）' : value;

export function summarizeLeadChanges(rows: Change[]) {
  const leads = new Map<number, { leadId: number; leadName: string; leadNumber: string; actors: string[]; actionTime: string; rows: Change[] }>();
  for (const row of rows) {
    if (!leads.has(row.leadId)) leads.set(row.leadId, { leadId: row.leadId, leadName: row.leadName, leadNumber: row.leadNumber,
      actors: [], actionTime: row.updateTime || row.actionTime, rows: [] });
    const lead = leads.get(row.leadId)!;
    if (row.actionId == null || !row.changeField) continue;
    if (!lead.actors.includes(row.actor)) lead.actors.push(row.actor);
    if ((row.updateTime || row.actionTime) > lead.actionTime) lead.actionTime = row.updateTime || row.actionTime;
    lead.rows.push(row);
  }
  return { leadCount: leads.size, actionCount: new Set(rows.filter(row => row.actionId != null && row.changeField).map(row => row.actionId)).size,
    fieldCount: [...leads.values()].reduce((sum, lead) => sum + lead.rows.length, 0),
    leads: [...leads.values()].sort((a, b) => b.actionTime.localeCompare(a.actionTime)) };
}

export default function BusinessLeadChanges({ filters, scope, onClose }: {
  filters: Record<string, string | number | undefined>; scope: string; onClose: () => void;
}) {
  const [rows, setRows] = useState<Change[]>([]);
  const [loading, setLoading] = useState(true);
  const [failed, setFailed] = useState(false);
  const [retry, setRetry] = useState(0);
  const [selected, setSelected] = useState<{ leadId: number; actor: string } | null>(null);
  useEffect(() => {
    let active = true;
    setLoading(true); setFailed(false); setRows([]); setSelected(null);
    request.get('/crm/dashboard/detail', { params: { ...filters, moduleType: 'business_lead', metricKey: 'business_lead_changes' } })
      .then((res: any) => { if (active) { if (!Array.isArray(res.data?.rows)) throw new Error('变化明细格式有误'); setRows(res.data.rows); } })
      .catch(() => { if (active) setFailed(true); })
      .finally(() => { if (active) setLoading(false); });
    return () => { active = false; };
  }, [JSON.stringify(filters), retry]);
  const summary = summarizeLeadChanges(rows);
  const selectedLead = summary.leads.find(lead => lead.leadId === selected?.leadId);
  const actions = new Map<number, Change[]>();
  for (const row of selectedLead?.rows || []) {
    if (row.actor !== selected?.actor || row.actionId == null) continue;
    if (!actions.has(row.actionId)) actions.set(row.actionId, []);
    actions.get(row.actionId)!.push(row);
  }
  const detailColumns = [{ title: '线索名称', dataIndex: 'leadName', width: 280 },
    { title: '线索编号', dataIndex: 'leadNumber', width: 180 },
    { title: '修改人', dataIndex: 'actors', width: 300, align: 'center' as const, render: (actors: string[], lead: typeof summary.leads[number]) =>
      !actors.length ? '未采集修改人' : <div style={{ display: 'flex', flexWrap: 'wrap', justifyContent: 'center', alignItems: 'center', gap: '4px 12px' }}>{actors.map(actor =>
        <button key={actor} type="button" className="dashboard-drilldown" onClick={() => setSelected({ leadId: lead.leadId, actor })}>{actor}</button>)}</div> },
    { title: '修改时间', dataIndex: 'actionTime', width: 180 }];
  const title = filters.changeScope === 'week_changed' ? '本周有动作线索明细' : '本周线索变化';
  return <section className="contract-classification" aria-label={title}>
    <div className="contract-classification-header"><strong><DashboardLabel>{title}</DashboardLabel></strong><Button onClick={onClose}>收起</Button></div>
    <p>{scope}；{!loading && !failed && <>本周 {summary.leadCount} 条线索、{summary.actionCount} 次修改、{summary.fieldCount} 项字段变化。</>}每条线索一行，{filters.changeScope === 'week_changed' ? '范围与卡片一致，修改时间为线索最新修改时间' : '修改时间为本周记录中的最近修改时间'}；点击修改人查看此人在统计期间的全部修改（含改后恢复）。仅展示已采集的变化记录。</p>
    <Spin spinning={loading}>{failed ? <Alert type="error" message="线索变化读取失败" action={<Button onClick={() => setRetry(value => value + 1)}>重试</Button>} /> : <>
      <SectionHeader title="变化明细" onExport={() => exportContractCsv(title, detailColumns.map(column => ({ title: column.title,
        type: column.dataIndex === 'actionTime' ? 'datetime' : 'auto',
        get: row => column.dataIndex === 'actors' ? row.actors.join('、') || '未采集修改人' : row[column.dataIndex] })), summary.leads)} />
      <Table tableKey="lead/change-leads" rowKey="leadId" dataSource={summary.leads} columns={detailColumns} size="small" bordered
        pagination={{ defaultPageSize: 20, showSizeChanger: true, pageSizeOptions: [20, 50, 100] }} />
    </>}</Spin>
    {selected && selectedLead && <Drawer title={`${selectedLead.leadName}（${selectedLead.leadNumber}） · ${selected.actor} · 修改情况`}
      width="80%" rootClassName="crm-drilldown-drawer" open onClose={() => setSelected(null)}>
      <div style={{ overflowY: 'auto', minHeight: 0 }}>
        {[...actions.entries()].sort((a, b) => b[1][0].actionTime.localeCompare(a[1][0].actionTime) || b[0] - a[0]).map(([actionId, changes]) =>
          <section key={actionId} aria-label={`修改时间：${changes[0].actionTime}`}>
            <p>修改时间：{changes[0].actionTime}</p>
            <Table tableKey={`lead/change-action/${actionId}`} rowKey="key" showHeader={false} size="small" bordered pagination={false}
              dataSource={[{ key: 'fieldLabel', label: '修改字段' }, { key: 'beforeValue', label: '修改前' }, { key: 'afterValue', label: '修改后' }]}
              columns={[{ title: '修改情况', dataIndex: 'label', width: 120 }, ...changes.map(change => ({ key: change.id, title: change.fieldLabel, width: 240,
                render: (_: unknown, row: { key: string }) => <span style={{ whiteSpace: 'pre-wrap', overflowWrap: 'anywhere' }}>{valueLabel(change[row.key as 'fieldLabel' | 'beforeValue' | 'afterValue'])}</span> }))]} />
          </section>)}
      </div>
    </Drawer>}
  </section>;
}
