export interface FieldDef {
  field: string;
  title: string;
  type: 'string' | 'number' | 'date';
}

export type AggType = 'sum' | 'count' | 'avg' | 'min' | 'max';

export interface ValueField {
  field: string;
  title: string;
  agg: AggType;
}

export interface FilterItem {
  field: string;
  values: string[];
}

export interface PivotConfig {
  rows: FieldDef[];
  cols: FieldDef[];
  values: ValueField[];
  filters: FilterItem[];
}

export interface PivotResult {
  /** 动态列定义 */
  columns: { title: string; dataIndex: string; key: string; children?: any[] }[];
  /** 数据行 */
  dataSource: Record<string, any>[];
  /** 图表数据 */
  chartData: { name: string; [key: string]: any }[];
}

export const AGG_LABELS: Record<AggType, string> = {
  sum: '求和',
  count: '计数',
  avg: '平均',
  min: '最小',
  max: '最大',
};

export const EMPTY_CONFIG: PivotConfig = {
  rows: [],
  cols: [],
  values: [],
  filters: [],
};

/** 拖拽区域类型 */
export type DropZoneType = 'available' | 'rows' | 'cols' | 'values' | 'filters';
