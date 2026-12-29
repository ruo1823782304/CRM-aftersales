import React, { useEffect, useMemo, useState } from 'react';
import { Alert, Empty, Spin } from 'antd';
import { Button, Tag } from '@douyinfe/semi-ui';
import FreezableTable from '../../../components/FreezableTable';
import ColumnFreezeControl, { useColumnFreeze } from '../../../components/ColumnFreezeControl';
import { SemiTableCard } from '../../../components/SemiDataPage';
import request from '../../../utils/request';
import { formatBusinessDate } from '../../../utils/businessDates';
import { useDashboardDetail } from './DashboardDetailContext';
import { useDashboardQuery } from './DashboardQuery';
import { exportTableToCsv } from '../utils/exportTable';
import { statisticSummary } from '../utils/statistics';

type View = 'products' | 'customers' | 'tasks';
type Row = Record<string, any>;
const text = (value: unknown) => String(value ?? '').trim();
const statusName = (value: unknown) => text(value) || '未填写';
const statusLabel = (value: string) => ['商务跟进', '客服跟进'].includes(value) ? `${value}中` : value;
const completed = (row: Row) => ['已签署合同', '已签署预售'].includes(row.followStatus);
const money = (value: unknown) => value == null || value === '' ? '—' : Number(value).toLocaleString('zh-CN', { maximumFractionDigits: 2 });
const VIEWS: { value: View; label: string }[] = [{ value: 'products', label: '产品情况' }, { value: 'customers', label: '客户情况' }, { value: 'tasks', label: '任务明细' }];

/** 客户视图逐条展示产品跟进；产品视图汇总价格并对客户去重。 */
export function promotionDetailRows(records: Row[], view: View): Row[] {
  if (view === 'tasks') return records.map((row, index) => ({ ...row, key: String(row.id ?? index) }));
  if (view === 'customers') return records.filter(row => text(row.customerName)).map((row, index) => ({
    ...row, key: String(row.id ?? index), value: text(row.customerName), rawFollowStatus: statusName(row.followStatus),
    followStatus: statusLabel(statusName(row.followStatus)),
  }));
  const field = 'productModule';
  const groups = new Map<string, Row[]>();
  for (const row of records) {
    const value = text(row[field]);
    if (!value) continue; // 与统计 COUNT(DISTINCT NULLIF(TRIM(...), '')) 一致；未填写记录仍在任务明细中。
    if (!groups.has(value)) groups.set(value, []);
    groups.get(value)!.push(row);
  }
  return [...groups].map(([value, items]) => {
    const unique = (key: string) => [...new Set(items.map(row => text(row[key])).filter(Boolean))];
    const sum = (key: string) => items.every(row => row[key] == null || row[key] === '') ? null
      : items.reduce((total, row) => total + Math.round(Number(row[key] || 0) * 100), 0) / 100;
    return { key: JSON.stringify([view, value]), value,
      productModule: unique('productModule').join('；'), customerName: unique('customerName').join('；'),
      serviceManager: unique('serviceManager').join('、'), customerCount: unique('customerName').length,
      recordCount: items.length, followStatus: [...new Set(items.map(row => statusName(row.followStatus)))].map(statusLabel).join('；'),
      quotation: sum('quotation'), dealPrice: sum('dealPrice') };
  });
}

export default function BusinessPromotionBrowser({ publications, total, period, promotionType }: {
  publications: Row[]; total: Row; period: string; promotionType: string;
}) {
  const { filters, scope } = useDashboardQuery();
  const openDetail = useDashboardDetail();
  const [publication, setPublication] = useState<string | null>(() => publications[0]?.publicationName ?? null);
  const [status, setStatus] = useState<string | null>(null);
  const [view, setView] = useState<View>('customers');
  const [activeMetric, setActiveMetric] = useState('customerCount');
  const [completedOnly, setCompletedOnly] = useState(false);
  const [selectedKey, setSelectedKey] = useState('');
  const [page, setPage] = useState(1);
  const [pageSize, setPageSize] = useState(20);
  const [retry, setRetry] = useState(0);
  const [result, setResult] = useState<{ key: string; rows: Row[]; failed: boolean }>({ key: '', rows: [], failed: false });
  const selected = publication === null ? null : publications.find(row => row.publicationName === publication) ?? publications[0] ?? null;
  const publicationName: string | undefined = selected?.publicationName;
  const statuses: Row[] = selected?.children || [];
  const selectedStatus: string | null = statuses.some(row => row.followStatus === status) ? status : null;
  const stats = statuses.find(row => row.followStatus === selectedStatus) || selected || total;
  const requestKey = JSON.stringify([filters, promotionType, period, publicationName, retry]);
  useEffect(() => {
    let active = true;
    request.get('/crm/dashboard/detail', { params: { ...filters, moduleType: 'business_promotion',
      metricKey: 'business_promotion_period', promotionType, period, publicationName, includeTotal: true } })
      .then((res: any) => {
        if (!Array.isArray(res.data?.rows) || Number(res.data.total) !== res.data.rows.length) throw new Error('明细未完整返回');
        if (active) setResult({ key: requestKey, rows: res.data.rows, failed: false });
      })
      .catch(() => { if (active) setResult({ key: requestKey, rows: [], failed: true }); });
    return () => { active = false; };
  }, [requestKey]);
  const loading = result.key !== requestKey;
  const records = useMemo(() => loading || result.failed ? [] : result.rows.filter(row =>
    (selectedStatus === null || statusName(row.followStatus) === selectedStatus) && (!completedOnly || completed(row))),
  [loading, result, selectedStatus, completedOnly]);
  const rows = useMemo(() => promotionDetailRows(records, view), [records, view]);
  const path = [scope, promotionType, period === 'week' ? '本周' : period === 'month' ? '本月' : '本年',
    publicationName || '全部发文', selectedStatus ? statusLabel(selectedStatus) : '全部跟进情况', ...(completedOnly ? ['仅已完成'] : [])].join(' / ');
  const reset = () => { setSelectedKey(''); setPage(1); };
  const changeView = (next: View, onlyCompleted = false, metricKey = next === 'products' ? 'productCount' : next === 'customers' ? 'customerCount' : 'recordCount') => {
    setView(next); setActiveMetric(metricKey); setCompletedOnly(onlyCompleted); reset();
  };
  const open = (row: Row) => {
    setSelectedKey(row.key);
    openDetail?.({ moduleType: 'business_promotion', metricKey: 'business_promotion_period',
      title: `${path} / ${row.value} · ${view === 'products' ? '产品' : '客户'}任务明细`,
      filters: { promotionType, period, publicationName, followStatus: selectedStatus ?? undefined,
        completed: String(completedOnly), ...(view === 'products' ? { productName: row.value } : {
          customerName: row.value, productName: text(row.productModule) || '未填写', followStatus: row.rawFollowStatus,
        }) } });
  };
  const definitions = view === 'products' ? [
    ['value', '产品名称', 260], ['customerName', '客户名称', 260], ['followStatus', '跟进情况', 230], ['customerCount', '客户数', 90],
    ['quotation', '报价合计（元）', 145], ['dealPrice', '成交价合计（元）', 150],
  ] : view === 'customers' ? [
    ['value', '客户名称', 230], ['productModule', '产品名称', 280], ['followStatus', '跟进情况', 230], ['serviceManager', '客户经理', 130],
    ['quotation', '报价（元）', 145], ['dealPrice', '成交价（元）', 150],
  ] : [
    ['customerName', '客户名称', 220], ['productModule', '产品名称', 250], ['followStatus', '跟进状态', 130], ['publicationName', '发文名称', 220], ['serviceManager', '客户经理', 110],
    ['quotation', '报价（元）', 130], ['dealPrice', '成交价（元）', 130], ['progress', '跟进进展', 260],
    ['lastActionDate', '最近跟进日期', 135], ['nextContactDate', '下次联络日期', 135], ['nextContactPlan', '后续联络计划', 240],
  ];
  const storageKey = `crm_promotion_browser:${view}`;
  const [widths, setWidths] = useState<Record<string, number>>(() => {
    try {
      return Object.fromEntries(Object.entries(JSON.parse(localStorage.getItem('crm_promotion_browser:widths') || '{}') || {})
        .filter((entry): entry is [string, number] => typeof entry[1] === 'number' && Number.isFinite(entry[1]) && entry[1] >= 60));
    } catch { return {}; }
  });
  const valueOf = (row: Row, key: string) => key.endsWith('Date') ? formatBusinessDate(row[key]) : row[key];
  const columns: any[] = definitions.map(([field, title, width]) => {
    const key = String(field), numeric = ['quotation', 'dealPrice', 'customerCount', 'recordCount'].includes(key);
    return { key, dataIndex: key, title, width: widths[`${view}:${key}`] || width, ...(numeric ? { align: 'right' } : {}),
      sorter: (left: Row, right: Row) => numeric ? Number(left[key]) - Number(right[key]) : String(left[key] ?? '').localeCompare(String(right[key] ?? ''), 'zh-CN'),
      render: (value: any, row: Row) => key === 'value' ? <button type="button" className="dashboard-drilldown" onClick={() => open(row)}>{value}</button>
        : ['quotation', 'dealPrice'].includes(key) ? money(value) : valueOf(row, key) || (value === 0 ? 0 : '—'),
      onHeaderCell: () => ({ onResize: (_: unknown, { size }: { size: { width: number } }) => {
        const next = { ...widths, [`${view}:${key}`]: Math.max(60, size.width) }; setWidths(next);
        try { localStorage.setItem('crm_promotion_browser:widths', JSON.stringify(next)); } catch { /* 当前会话仍可调整。 */ }
      } }),
    };
  });
  if (view !== 'tasks') columns.push({ key: 'action', title: '操作', width: 105, fixed: 'right',
    render: (_: unknown, row: Row) => <Button theme="borderless" size="small" onClick={() => open(row)}>查看明细</Button> });
  const freeze = useColumnFreeze(storageKey, columns);
  const activeRow = rows.find(row => row.key === selectedKey);
  const currentPath = `${path}${activeRow ? ` / ${activeRow.value || [activeRow.customerName, activeRow.productModule, statusLabel(statusName(activeRow.followStatus))].filter(Boolean).join(' / ')}` : ''}`;
  const metric = (key: string, label: string, nextView: View, onlyCompleted = false) => <button type="button" key={key}
    className="promotion-browser-metric" aria-label={`查看${label}`} aria-pressed={activeMetric === key}
    onClick={() => changeView(nextView, onlyCompleted, key)}><span>{label}</span><strong>{statisticSummary(stats[key], '').trim()}</strong></button>;

  return <section className="promotion-browser" aria-label={`${promotionType}发文分栏浏览`}>
    <div className="promotion-browser-path" aria-live="polite"><span>当前查看：</span><strong title={currentPath}>{currentPath}</strong></div>
    <div className="promotion-browser-layout">
      <nav className="promotion-browser-nav" aria-label="发文目录"><div className="promotion-browser-nav-heading">发文目录 <span>{publications.length} 项</span></div>
        <div className="promotion-browser-publications" role="region" aria-label="发文列表" tabIndex={0}>
          {[{ ...total, publicationName: null, label: '全部发文' }, ...publications].map(row => <button type="button"
            key={row.publicationName ?? '__all__'} className="promotion-publication"
            aria-label={`选择发文：${row.label || row.publicationName}`} aria-pressed={publicationName === (row.publicationName ?? undefined)}
            onClick={() => { setPublication(row.publicationName); setStatus(null); changeView(view); }}>
            <span>{row.label || row.publicationName}</span>
            <small>{statisticSummary(row.customerCount, '个客户')} / {statisticSummary(row.productCount, '个产品')}</small>
          </button>)}
        </div>
      </nav>
      <div className="promotion-browser-content">
        <div className="promotion-browser-heading"><strong title={publicationName || '全部发文'}>{publicationName || '全部发文'}</strong><Tag color="blue">{selectedStatus ? statusLabel(selectedStatus) : '全部跟进情况'}</Tag></div>
        <div className="promotion-browser-metrics">
          {metric('customerCount', '客户数', 'customers')}{metric('productCount', '产品数', 'products')}
          {metric('dealPrice', '成交价（元）', 'tasks')}{metric('completedCustomerCount', '已完成客户数', 'customers', true)}{metric('completedDealPrice', '已完成成交价（元）', 'tasks', true)}
        </div>
        <div className="promotion-browser-toolbar">
        <div className="promotion-browser-status" aria-label="跟进情况筛选">
          {[{ followStatus: null, label: '全部', customerCount: selected?.customerCount ?? total.customerCount }, ...statuses].map(row => <Button
            key={row.followStatus ?? '__all__'} theme={selectedStatus === row.followStatus ? 'solid' : 'light'} aria-pressed={selectedStatus === row.followStatus}
            onClick={() => { setStatus(row.followStatus); changeView(view); }}>
            {row.label || statusLabel(row.followStatus)} · {statisticSummary(row.customerCount, '个客户')}
          </Button>)}
        </div>
        <div className="promotion-browser-tools">
          {completedOnly && <Button onClick={() => changeView(view)}>仅已完成 ×</Button>}
          <ColumnFreezeControl options={freeze.freezeOptions} value={freeze.draftFrozenColumnKeys}
            appliedCount={freeze.frozenColumnKeys.length} onChange={freeze.setDraftFrozenColumnKeys} onConfirm={freeze.confirmFrozenColumns} />
          <Button disabled={loading || result.failed} onClick={() => exportTableToCsv(`${promotionType}_${publicationName || '全部发文'}_${period}_${VIEWS.find(item => item.value === view)?.label}`,
            definitions.map(([key, title]) => ({ title: String(title), type: ['notificationDate', 'lastActionDate', 'nextContactDate'].includes(String(key)) ? 'date' : 'auto', get: row => row[String(key)] })), rows)}>导出当前列表</Button>
        </div>
        </div>
          <p className="promotion-browser-note">{view === 'products' ? '每行一个产品，列出涉及客户及跟进情况；报价与成交价按记录汇总。' : '按客户逐条展示产品、跟进情况、报价与成交价，同一客户的不同产品或跟进记录分别列出。'}
            {' 客户数、产品数分别去重；未填写金额显示“—”。'}</p>
        <div className="promotion-browser-table"><SemiTableCard>
          <Spin spinning={loading}>{!loading && result.failed ? <Alert type="error" message="明细读取失败，无法展示完整数据" action={<Button onClick={() => setRetry(value => value + 1)}>重试</Button>} />
            : <FreezableTable key={`${storageKey}:${requestKey}:${selectedStatus}:${completedOnly}`} columns={columns} rowKey="key" dataSource={rows} tableLayout="fixed"
              {...{ freezeOptions: freeze.freezeOptions, frozenColumnKeys: freeze.frozenColumnKeys }}
              scrollX={columns.reduce((sum, column) => sum + column.width, 0)} topOffset={0} stickyHeader size="small" compactBottomArea
              bodyHeight="100%"
              rowClassName={row => row.key === selectedKey ? 'promotion-selected-row' : ''} onRow={row => ({ 'aria-selected': row.key === selectedKey, onClick: () => setSelectedKey(row.key) })}
              pagination={{ current: Math.min(page, Math.max(1, Math.ceil(rows.length / pageSize))), pageSize, showSizeChanger: true, pageSizeOptions: [20, 50, 100], showTotal: true,
                onChange: (current: number, size: number) => { setPage(current); setPageSize(size); } }} empty={<Empty description="当前范围暂无数据" />} />}
          </Spin>
        </SemiTableCard></div>
      </div>
    </div>
  </section>;
}
