import React from 'react';
import { Table } from 'antd';
import { useNavigate } from 'react-router-dom';

/** 预测表关注档位固定顺序（仅近期 4 档） */
const FOCUS_ORDER = ['2周', '4周', '6周', '已超期'];

interface ForecastRow {
  focus?: string;
  amount?: number;
  roundCount?: number;
}

interface ChangeForecastTableProps {
  forecast: ForecastRow[];
  /** 金额列标题，如「开票金额」「回款金额」 */
  amountLabel: string;
  /** 笔次列标题，如「开票笔次」「回款笔次」 */
  countLabel: string;
  /** 点击笔次跳转的业务列表路径 */
  listPath: '/invoice/list' | '/payment/list';
}

/**
 * 开票/回款预测表：按关注标识汇总，不再区分是否需要变更。
 * 字段来源：crm_invoice/crm_payment 的 focus、amount、COUNT(*)。
 */
const ChangeForecastTable: React.FC<ChangeForecastTableProps> = ({ forecast, amountLabel, countLabel, listPath }) => {
  const navigate = useNavigate();
  const map: Record<string, ForecastRow> = {};
  (forecast || []).forEach((r) => {
    map[String(r.focus)] = r;
  });

  const rows = FOCUS_ORDER.map((focus) => {
    const r = map[focus] || {};
    return {
      key: focus,
      focus,
      amount: Number(r.amount) || 0,
      roundCount: Number(r.roundCount) || 0,
    };
  });

  const handleCountClick = (focus: string) => {
    navigate(`${listPath}?focus=${encodeURIComponent(focus)}`);
  };

  return (
    <Table
      dataSource={rows}
      columns={[
        { title: '关注标识', dataIndex: 'focus', width: 100 },
        {
          title: amountLabel, dataIndex: 'amount', align: 'right' as const,
          render: (v: number) => v.toLocaleString(),
        },
        {
          title: countLabel,
          dataIndex: 'roundCount',
          width: 120,
          align: 'right' as const,
          render: (value: number, row: any) => (
            <span
              style={{ cursor: 'pointer', color: '#0071e3' }}
              onClick={() => handleCountClick(row.focus)}
              title="点击查看对应明细"
            >
              {Number(value || 0).toLocaleString()}
            </span>
          ),
        },
      ]}
      pagination={false}
      size="small"
      bordered
      className="anomaly-detail-table"
    />
  );
};

export default ChangeForecastTable;
