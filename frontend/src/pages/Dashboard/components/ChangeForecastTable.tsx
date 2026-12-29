import Table from './DashboardTable';
import React, { useState } from 'react';
import DashboardLabel, { DashboardSegmented as Segmented } from './DashboardLabel';
import SectionHeader from './SectionHeader';
import { exportTableToCsv } from '../utils/exportTable';
import { useDashboardDetail } from './DashboardDetailContext';
import { visibleStatisticRows } from '../utils/statistics';

/** 预测表关注档位固定顺序（仅近期 4 档） */
const FOCUS_ORDER = ['2周', '4周', '6周', '已超期'];

interface ForecastRow {
  needChange?: string;
  category?: string;
  focus?: string;
  amount?: number;
  actualAmount?: number;
  remainingAmount?: number;
  roundCount?: number;
  customerCount?: number;
}

interface ChangeForecastTableProps {
  forecast: ForecastRow[];
  periodForecast?: ForecastRow[];
  /** 金额列标题，如「开票金额」「回款金额」 */
  amountLabel: string;
  /** 笔次列标题，如「开票笔次」「回款笔次」 */
  countLabel: string;
  moduleType: 'invoice' | 'payment';
  view?: string;
  onViewChange?: (value: string) => void;
}

type ChangeForecastDisplayRow = Required<Pick<ForecastRow, 'amount' | 'roundCount' | 'customerCount'>>
  & Pick<ForecastRow, 'needChange' | 'focus'> & {
    key: string;
    label: string;
    isGroup?: boolean;
    isSummary?: boolean;
    children?: ChangeForecastDisplayRow[];
  };

export function changeForecastRows(forecast: ForecastRow[], focusOrder = FOCUS_ORDER, byCategory = false) {
  const map: Record<string, ForecastRow> = {};
  (forecast || []).forEach((r) => {
    map[`${byCategory ? r.category : r.needChange}|${r.focus}`] = r;
  });

  const groupNames = byCategory ? [...new Set(['标准维护', '制度升级', '商务款', '项目尾款', ...forecast.map(row => row.category).filter((v): v is string => !!v && v !== '合计')])] : ['无需变更', '需要变更'];
  const groups = groupNames.map((needChange) => {
    const children = focusOrder.map((focus) => {
      const r = map[`${needChange}|${focus}`] || {};
      return {
        key: `${needChange}-${focus}`,
        label: focus,
        ...(byCategory ? { category: needChange } : { needChange }),
        focus,
        amount: map[`${needChange}|${focus}`] ? r.amount == null ? NaN : Number(r.amount) : 0,
        roundCount: map[`${needChange}|${focus}`] ? r.roundCount == null ? NaN : Number(r.roundCount) : 0,
        customerCount: map[`${needChange}|${focus}`] ? r.customerCount == null ? NaN : Number(r.customerCount) : 0,
      };
    });
    const subtotal = map[`${needChange}|小计`] || {};
    return {
      key: needChange,
      label: needChange,
      ...(byCategory ? { category: needChange } : { needChange }),
      amount: map[`${needChange}|小计`] ? subtotal.amount == null ? NaN : Number(subtotal.amount) : 0,
      roundCount: map[`${needChange}|小计`] ? subtotal.roundCount == null ? NaN : Number(subtotal.roundCount) : 0,
      customerCount: map[`${needChange}|小计`] ? subtotal.customerCount == null ? NaN : Number(subtotal.customerCount) : 0,
      ...(children.length ? { children } : {}),
      isGroup: true,
    };
  });
  const total = map['合计|合计'] || {};
  const rows: ChangeForecastDisplayRow[] = [
    ...groups,
    {
      key: 'total', label: '合计', isGroup: true, isSummary: true,
      amount: Number(total.amount) || 0,
      roundCount: Number(total.roundCount) || 0,
      customerCount: Number(total.customerCount) || 0,
    },
  ];
  return visibleStatisticRows(rows, ['amount', 'roundCount', 'customerCount']);
}

export function cashForecastViewRows(forecast: ForecastRow[], periodForecast: ForecastRow[], view: string): any[] {
  if (view === '246') return changeForecastRows(forecast);
  const focus = view === 'nextWeek' ? '下周' : '本月';
  const rows = periodForecast.filter(row => row.focus === focus).map(row => ({ ...row,
    key: `${view}/${row.category}`, label: row.category, isSummary: row.category === '合计',
  }));
  if (!rows.some(row => row.isSummary)) rows.push({ key: `${view}/合计`, label: '合计', category: '合计', focus, isSummary: true, amount: 0, actualAmount: 0, remainingAmount: 0, roundCount: 0, customerCount: 0 });
  return visibleStatisticRows(rows, ['amount', 'roundCount', 'customerCount', ...(view === 'month' ? ['actualAmount', 'remainingAmount'] : [])]);
}

/**
 * 开票/回款预测表：按是否需要变更、关注标识两级展示，并提供统一合计。
 */
const ChangeForecastTable: React.FC<ChangeForecastTableProps> = ({ forecast, periodForecast = [], amountLabel, countLabel, moduleType, view: controlledView, onViewChange }) => {
  const openDetail = useDashboardDetail();
  const [localView, setView] = useState('246');
  const view = controlledView || localView;
  const displayAmountLabel = view === 'month' ? moduleType === 'invoice' ? '预计开票总额' : '预计回款金额' : amountLabel;
  const cashLabel = moduleType === 'invoice' ? '开票' : '回款';
  const isPeriod = view !== '246';
  const rows = cashForecastViewRows(forecast, periodForecast, view);
  const viewLabel = view === 'nextWeek' ? '下周预测' : view === 'month' ? '本月预测' : '维护关注档位预测';

  const handleClick = (row: any, label: string, completionGroup?: string) => {
    openDetail?.({
      moduleType,
      metricKey: `${moduleType}_${isPeriod ? 'period_forecast' : 'forecast'}`,
      title: `${row.label}${label}明细`,
      groupBy: label === '客户' ? 'customer' : 'round',
      filters: { ...(isPeriod ? { period: view } : {}), ...(row.isSummary ? {} : isPeriod ? { category: row.category } : { needChange: row.needChange }), ...(!isPeriod && !row.isGroup ? { focus: row.focus } : {}),
        ...(label === '存量预测开票金额' ? { forecastSource: 'stock' } : label === '新签预测开票金额' ? { forecastSource: 'newSign' } : {}),
        ...(completionGroup ? { completionGroup } : {}) },
    });
  };

  return (
    <div className="chart-container" style={{ marginBottom: 16 }}>
      <SectionHeader
        title={<Segmented aria-label={`${amountLabel}预测切换`} value={view} onChange={value => { setView(String(value)); onViewChange?.(String(value)); }}
          options={[{ label: '维护关注档位预测', value: '246' }, { label: '下周预测', value: 'nextWeek' }, { label: '本月预测', value: 'month' }]} />}
        onExport={() => exportTableToCsv(`${displayAmountLabel}-${viewLabel}`, [
          { title: view === 'month' ? '预测分类' : isPeriod ? '款项分类' : '是否需要变更', get: (row: any) => row.isSummary ? '合计' : isPeriod ? row.category : row.needChange },
          ...(view === 'month' ? [] : [{ title: '预测分类', get: (row: ForecastRow) => row.focus }]),
          ...(moduleType === 'invoice' && view === 'month' ? [
            { title: '存量预测开票金额', type: 'number' as const, get: (row: any) => row.stockAmount },
            { title: '新签预测开票金额', type: 'number' as const, get: (row: any) => row.newSignAmount },
          ] : []),
          { title: displayAmountLabel, type: 'number', get: (row: ForecastRow) => row.amount },
          ...(view === 'month' ? [
            { title: `实际${cashLabel}金额`, type: 'number' as const, get: (row: ForecastRow) => row.actualAmount },
            { title: `剩余${cashLabel}金额`, type: 'number' as const, get: (row: ForecastRow) => row.remainingAmount },
          ] : []),
          { title: '客户数', get: (row: ForecastRow) => row.customerCount },
          { title: countLabel, get: (row: ForecastRow) => row.roundCount },
        ], rows.flatMap(row => [row, ...(row.children || [])]))}
      />
      {isPeriod && <p>{view === 'month'
        ? moduleType === 'invoice' ? '按预测填报月份取当月数据：存量预测开票取应付金额，新签预测开票取预计开票金额；按款项类型及合同类型对应四类汇总，合计为两项之和，金额单位为元。'
          : '按预测填报月份取当月预测存量回款的应付金额；按款项类型分类，金额单位为元。'
        : `按预计${amountLabel.replace('金额', '')}时间统计；下周为最近周五至下周四；合计仅包含当前期间。`}
        {view === 'month' && (moduleType === 'invoice'
          ? '实际开票金额＝预测存量开票中已完成的应付金额＋与预测新签合同编号一致的已完成填报开票应付金额（按开票类型分类，空缺或无法识别时沿用开票大类；同一开票记录不因多条产品预测重复计入）；剩余开票金额＝预计开票总额－实际开票金额。'
          : '实际回款金额取完成情况为“已完成”的上述预测金额，剩余回款金额取其余全部状态（含空白）的上述预测金额；预计金额＝实际金额＋剩余金额。')}</p>}
      <Table tableKey={`${moduleType}/forecast/${view}`}
        dataSource={rows}
        columns={[
          { title: '预测分类', dataIndex: 'label', width: 180, render: (value: string) => <DashboardLabel>{value}</DashboardLabel> },
          ...(moduleType === 'invoice' && view === 'month' ? [
            { title: '存量预测开票金额', dataIndex: 'stockAmount', align: 'right' as const,
              render: (value: number, row: any) => <button type="button" className="dashboard-drilldown" onClick={() => handleClick(row, '存量预测开票金额')}>{Number.isFinite(value) ? value.toLocaleString() : '—'}</button> },
            { title: '新签预测开票金额', dataIndex: 'newSignAmount', align: 'right' as const,
              render: (value: number, row: any) => <button type="button" className="dashboard-drilldown" onClick={() => handleClick(row, '新签预测开票金额')}>{Number.isFinite(value) ? value.toLocaleString() : '—'}</button> },
          ] : []),
          {
            title: displayAmountLabel, dataIndex: 'amount', align: 'right' as const,
            render: (value: number, row: any) => (
              <button type="button" className="dashboard-drilldown" style={{ fontWeight: row.isGroup ? 700 : 400 }} onClick={() => handleClick(row, displayAmountLabel)}>
                {Number.isFinite(value) ? value.toLocaleString() : '—'}
              </button>
            ),
          },
          ...(view === 'month' ? [
            { title: `实际${cashLabel}金额`, dataIndex: 'actualAmount', align: 'right' as const,
              render: (value: number, row: any) => <button type="button" className="dashboard-drilldown" onClick={() => handleClick(row, `实际${cashLabel}金额`, 'done')}>{Number.isFinite(value) ? value.toLocaleString() : '—'}</button> },
            { title: `剩余${cashLabel}金额`, dataIndex: 'remainingAmount', align: 'right' as const,
              render: (value: number, row: any) => <button type="button" className="dashboard-drilldown" onClick={() => handleClick(row, `剩余${cashLabel}金额`, 'remaining')}>{Number.isFinite(value) ? value.toLocaleString() : '—'}</button> },
          ] : []),
          {
            title: '客户数',
            dataIndex: 'customerCount',
            width: 110,
            align: 'right' as const,
            render: (value: number, row: any) => (
              <button type="button" className="dashboard-drilldown"
                style={{ fontWeight: row.isGroup ? 700 : 400 }}
                onClick={() => handleClick(row, '客户')}
                title="点击查看对应客户明细"
              >
                {Number.isFinite(value) ? value.toLocaleString() : '—'}
              </button>
            ),
          },
          {
            title: countLabel,
            dataIndex: 'roundCount',
            width: 120,
            align: 'right' as const,
            render: (value: number, row: any) => (
              <button type="button" className="dashboard-drilldown"
                onClick={() => handleClick(row, countLabel)}
                title="点击查看对应明细"
              >
                {Number.isFinite(value) ? value.toLocaleString() : '—'}
              </button>
            ),
          },
        ]}
        pagination={false}
        defaultExpandAllRows
        size="small"
        bordered
        className="anomaly-detail-table"
        rowClassName={(row: any) => (row.isGroup ? 'subtotal-row' : '')}
      />
    </div>
  );
};

export default ChangeForecastTable;
