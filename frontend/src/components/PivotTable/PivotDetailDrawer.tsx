import { Drawer } from 'antd';
import { Tooltip } from '@douyinfe/semi-ui';
import ContractDataTable from '../../pages/Dashboard/components/ContractDataTable';
import { formatBusinessDate, isBusinessDateField } from '../../utils/businessDates';
import type { FieldDef } from './types';

export interface PivotDetail {
  title: string;
  rows: Record<string, any>[];
  metric: string;
  value: string;
}

export default function PivotDetailDrawer({ detail, fields, onClose }: {
  detail: PivotDetail; fields: FieldDef[]; onClose: () => void;
}) {
  const columns = fields.map(field => ({
    key: field.field, dataIndex: field.field, title: field.title, width: 180,
    sorter: (left: any, right: any) => {
      const a = left.source[field.field], b = right.source[field.field];
      return typeof a === 'number' && typeof b === 'number' ? a - b
        : String(a ?? '').localeCompare(String(b ?? ''), 'zh-CN', { numeric: true });
    },
    render: (_: any, record: any) => {
      const value = record.source[field.field];
      const text = value == null || value === '' ? '—'
        : field.type === 'date' || isBusinessDateField(field.field) || isBusinessDateField(field.title)
          ? formatBusinessDate(value) : String(value);
      return <Tooltip content={text}><span className="pivot-detail-value" tabIndex={0}>{text}</span></Tooltip>;
    },
  }));
  return <Drawer title="透视原始明细" open onClose={onClose} width="80%" placement="right"
    rootClassName="crm-drilldown-drawer" destroyOnHidden>
    <div className="contract-detail-range">
      <p>{detail.title}</p>
      <p>统计指标：{detail.metric}；单元格值：{detail.value}；原始记录：{detail.rows.length} 条</p>
    </div>
    <ContractDataTable tableKey={`crm_pivot_detail:${JSON.stringify(fields.map(field => field.field))}`}
      columns={columns} rows={detail.rows.map((source, key) => ({ source, key }))} />
  </Drawer>;
}
