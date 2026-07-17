export interface FieldDef {
  field: string;
  title: string;
  type: 'string' | 'number' | 'date';
}

export type AggType = 'sum' | 'count' | 'avg' | 'min' | 'max' | 'countDistinct';

export type NumberFormat =
  | { kind: 'raw' }
  | { kind: 'number'; decimals: number; thousand: boolean }
  | { kind: 'percent'; decimals: number }
  | { kind: 'currency'; symbol: string; decimals: number };

export type ShowAs = 'raw' | 'pctOfRow' | 'pctOfCol' | 'pctOfTotal';

export interface ValueField {
  field: string;
  title: string;
  alias?: string;
  agg: AggType;
  format?: NumberFormat;
  showAs?: ShowAs;
}

export interface FilterItem {
  field: string;
  values: string[];
}

export interface Slicer {
  field: string;
  title: string;
  multiple: boolean;
  selected: string[];
}

export type ViewMode = 'table' | 'chart' | 'split';
export type ChartType = 'bar' | 'line' | 'pie' | 'stackedBar' | 'area';

export interface PivotConfig {
  rows: FieldDef[];
  cols: FieldDef[];
  values: ValueField[];
  filters: FilterItem[];
  slicers?: Slicer[];
  viewMode?: ViewMode;
  chartType?: ChartType;
  expandedRowKeys?: string[];
  expandedColKeys?: string[];
  showRowSubtotal?: boolean;
  showGrandTotal?: boolean;
}

export interface PivotResult {
  columns: {
    title: string;
    dataIndex?: string;
    key: string;
    children?: any[];
    width?: number;
    align?: string;
    render?: (v: any) => any;
  }[];
  dataSource: Record<string, any>[];
  chartData: { name: string; [key: string]: any }[];
}

export const AGG_LABELS: Record<AggType, string> = {
  sum: '求和',
  count: '计数',
  avg: '平均',
  min: '最小',
  max: '最大',
  countDistinct: '不重复计数',
};

export const CHART_TYPE_LABELS: Record<ChartType, string> = {
  bar: '柱状图',
  line: '折线图',
  pie: '饼图',
  stackedBar: '堆叠柱状图',
  area: '面积图',
};

export const VIEW_MODE_LABELS: Record<ViewMode, string> = {
  table: '数据',
  chart: '图表',
  split: '数据+图表',
};

export const DEFAULT_NUMBER_FORMAT: NumberFormat = { kind: 'number', decimals: 2, thousand: false };

export const EMPTY_CONFIG: PivotConfig = {
  rows: [],
  cols: [],
  values: [],
  filters: [],
  slicers: [],
  viewMode: 'split',
  chartType: 'bar',
  expandedRowKeys: [],
  expandedColKeys: [],
  showRowSubtotal: true,
  showGrandTotal: true,
};

/** 把可能缺字段的旧 config 补齐为完整结构 */
export function normalizeConfig(config: Partial<PivotConfig> | null | undefined): PivotConfig {
  if (!config) return { ...EMPTY_CONFIG };
  return {
    rows: config.rows || [],
    cols: config.cols || [],
    values: (config.values || []).map(v => ({
      ...v,
      format: v.format || DEFAULT_NUMBER_FORMAT,
      showAs: v.showAs || 'raw',
    })),
    filters: config.filters || [],
    slicers: config.slicers || [],
    viewMode: config.viewMode || 'split',
    chartType: config.chartType || 'bar',
    expandedRowKeys: config.expandedRowKeys || [],
    expandedColKeys: config.expandedColKeys || [],
    showRowSubtotal: config.showRowSubtotal !== false,
    showGrandTotal: config.showGrandTotal !== false,
  };
}

/** 拖拽区域类型 */
export type DropZoneType = 'available' | 'rows' | 'cols' | 'values' | 'filters' | 'slicers';
