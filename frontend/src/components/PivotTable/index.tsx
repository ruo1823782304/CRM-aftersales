import { useState, useMemo, useCallback, useEffect, useId } from 'react';
import { Button, Tooltip } from '@douyinfe/semi-ui';
import { IconChevronUp, IconChevronDown } from '@douyinfe/semi-icons';
import type { FieldDef, PivotConfig, PivotResult, ValueField, AggType, DropZoneType, ViewMode, ChartType } from './types';
import { normalizeConfig, DEFAULT_NUMBER_FORMAT, AGG_LABELS } from './types';
import { SHOW_AS_LABELS } from './formatValue';
import { computePivot, getPivotDetails } from './pivotEngine';
import PivotDetailDrawer, { type PivotDetail } from './PivotDetailDrawer';
import FieldPanel from './FieldPanel';
import DropZone from './DropZone';
import PivotGrid from './PivotGrid';
import PivotChart from './PivotChart';
import ViewSwitcher from './ViewSwitcher';
import SlicerBar from './SlicerBar';

interface PivotTableProps {
  data: Record<string, any>[];
  fields: FieldDef[];
  initialConfig?: PivotConfig;
  onConfigChange?: (config: PivotConfig) => void;
  showChart?: boolean;
}

const normalizeConfigForFields = (config: PivotConfig | undefined, fields: FieldDef[]): PivotConfig => {
  const normalized = normalizeConfig(config, fields);
  if (!fields.length) return normalized;
  const available = new Set(fields.map(field => field.field));
  return {
    ...normalized,
    rows: normalized.rows.filter(field => available.has(field.field)),
    cols: normalized.cols.filter(field => available.has(field.field)),
    values: normalized.values.filter(field => available.has(field.field)),
    slicers: (normalized.slicers || []).filter(field => available.has(field.field)),
  };
};

export default function PivotTable({ data, fields, initialConfig, onConfigChange, showChart = true }: PivotTableProps) {
  const [config, setConfig] = useState<PivotConfig>(() => normalizeConfigForFields(initialConfig, fields));
  const [configCollapsed, setConfigCollapsed] = useState(false);
  const configPanelId = useId();
  const [detail, setDetail] = useState<{ data: typeof data; config: PivotConfig; fields: FieldDef[]; detail: PivotDetail } | null>(null);

  useEffect(() => {
    setConfig(normalizeConfigForFields(initialConfig, fields));
  }, [fields, initialConfig]);

  const updateConfig = useCallback((newConfig: PivotConfig) => {
    setConfig(newConfig);
    onConfigChange?.(newConfig);
  }, [onConfigChange]);

  const usedFields = useMemo(() => {
    const set = new Set<string>();
    config.rows.forEach(f => set.add(f.field));
    config.cols.forEach(f => set.add(f.field));
    config.values.forEach(f => set.add(f.field));
    (config.slicers || []).forEach(s => set.add(s.field));
    return set;
  }, [config]);

  const result = useMemo(() => computePivot(data, config), [data, config]);
  const handleDrilldown = useCallback((record: Record<string, any>, column: PivotResult['columns'][number]) => {
    if (!column.metric) return;
    const rowPath: string[] = record._isGrandTotal ? [] : record._rowPath || [];
    const scope = rowPath.map((value, index) => `${config.rows[index].title}：${value}`);
    if (column.pivotColumnKey !== undefined) scope.push(`${config.cols.map(field => field.title).join(' / ')}：${column.pivotColumnKey}`);
    setDetail({ data, config, fields, detail: {
      title: scope.join(' · ') || '当前筛选范围内的全部记录',
      rows: getPivotDetails(data, config, rowPath, column.pivotColumnKey),
      metric: `${column.metric.alias || column.metric.title}（${AGG_LABELS[column.metric.agg]}）`,
      value: String(column.render ? column.render(record[column.dataIndex || ''], record) : record[column.dataIndex || '']),
    } });
  }, [data, config, fields]);

  const handleDrop = useCallback((zone: DropZoneType, field: FieldDef, from: DropZoneType) => {
    const newConfig: PivotConfig = { ...config };

    if (zone === 'rows' && !config.rows.find(f => f.field === field.field)) {
      newConfig.rows = [...(newConfig.rows || config.rows), field];
    } else if (zone === 'cols' && !config.cols.find(f => f.field === field.field)) {
      newConfig.cols = [...(newConfig.cols || config.cols), field];
    } else if (zone === 'values' && !config.values.find(f => f.field === field.field)) {
      const vf: ValueField = {
        field: field.field,
        title: field.title,
        agg: field.type === 'number' ? 'sum' : 'count',
        format: DEFAULT_NUMBER_FORMAT,
        showAs: 'raw',
      };
      newConfig.values = [...(newConfig.values || config.values), vf];
    } else if (zone === 'slicers' && !(config.slicers || []).find(s => s.field === field.field)) {
      newConfig.slicers = [...(newConfig.slicers || []), {
        field: field.field, title: field.title, multiple: true, selected: [],
      }];
    }

    updateConfig(newConfig);
  }, [config, updateConfig]);

  const handleRemove = useCallback((zone: DropZoneType, field: string) => {
    const newConfig: PivotConfig = { ...config };
    if (zone === 'rows') newConfig.rows = config.rows.filter(f => f.field !== field);
    if (zone === 'cols') newConfig.cols = config.cols.filter(f => f.field !== field);
    if (zone === 'values') newConfig.values = config.values.filter(f => f.field !== field);
    if (zone === 'slicers') newConfig.slicers = (config.slicers || []).filter(s => s.field !== field);
    updateConfig(newConfig);
  }, [config, updateConfig]);

  const handleAggChange = useCallback((field: string, agg: AggType) => {
    const newConfig = {
      ...config,
      values: config.values.map(v => v.field === field ? { ...v, agg } : v),
    };
    updateConfig(newConfig);
  }, [config, updateConfig]);

  const handleViewModeChange = useCallback((viewMode: ViewMode) => {
    updateConfig({ ...config, viewMode, ...(viewMode === 'chart' ? { chartType: 'pie' } : {}) });
  }, [config, updateConfig]);

  const handleChartTypeChange = useCallback((chartType: ChartType) => {
    updateConfig({ ...config, chartType });
  }, [config, updateConfig]);

  const viewMode = config.viewMode || 'table';
  const chartType = config.chartType || 'pie';
  const isSingleRowDim = config.rows.length === 1;
  const hasPivot = result.columns.length > 0;
  const singleMetric: ValueField | undefined = config.values.length === 1 ? config.values[0]
    : config.values.length === 0 ? { field: '_count', title: '记录数', agg: 'count' } : undefined;
  const metricName = singleMetric?.alias || (singleMetric?.agg === 'count' ? '记录数' : singleMetric?.title);
  const metricMode = singleMetric && (singleMetric.showAs && singleMetric.showAs !== 'raw' ? SHOW_AS_LABELS[singleMetric.showAs]
    : singleMetric.agg === 'count' && !singleMetric.alias ? '' : AGG_LABELS[singleMetric.agg]);
  const metricUnit = singleMetric && (singleMetric.showAs && singleMetric.showAs !== 'raw' || singleMetric.format?.kind === 'percent') ? '（%）'
    : singleMetric?.format?.kind === 'currency' ? `（${singleMetric.format.symbol}）` : singleMetric?.agg === 'count' ? '（条）' : '';

  return (
    <div className="pivot-semi-scope pivot-workspace">
      <div className="pivot-layout">
        <aside id={configPanelId} className="pivot-config-panel" aria-label="透视配置" hidden={configCollapsed}>
          <FieldPanel fields={fields} usedFields={usedFields} />
          <SlicerBar
            slicers={config.slicers || []}
            data={data}
            onChange={(slicers) => updateConfig({ ...config, slicers })}
            onDropField={(field, from) => handleDrop('slicers', field, from)}
          />

          <div className="pivot-drop-zones">
            <DropZone
              title="行分组"
              zone="rows"
              items={config.rows}
              onDrop={(f, from) => handleDrop('rows', f, from)}
              onRemove={f => handleRemove('rows', f)}
            />
            <DropZone
              title="列分组"
              zone="cols"
              items={config.cols}
              onDrop={(f, from) => handleDrop('cols', f, from)}
              onRemove={f => handleRemove('cols', f)}
            />
            <DropZone
              title="统计指标"
              zone="values"
              items={config.values}
              onDrop={(f, from) => handleDrop('values', f, from)}
              onRemove={f => handleRemove('values', f)}
              onAggChange={handleAggChange}
              showAgg
              onValueSettingChange={(updated) => {
                updateConfig({
                  ...config,
                  values: config.values.map(v => v.field === updated.field ? updated : v),
                });
              }}
            />
          </div>
        </aside>

        <section className="pivot-result-panel" aria-label="透视结果">
          <div className="pivot-result-toolbar">
            <div className="pivot-result-heading">
              <Button size="small" theme="borderless" aria-controls={configPanelId} aria-expanded={!configCollapsed}
                icon={configCollapsed ? <IconChevronDown /> : <IconChevronUp />}
                onClick={() => setConfigCollapsed(collapsed => !collapsed)}>
                {configCollapsed ? '展开配置' : '收起配置'}
              </Button>
              <strong>透视结果</strong>
              {hasPivot && singleMetric && <Tooltip content={`统计字段：${singleMetric.field === '_count' ? '全部记录' : singleMetric.title}；聚合方式：${AGG_LABELS[singleMetric.agg]}；显示方式：${SHOW_AS_LABELS[singleMetric.showAs || 'raw']}`}>
                <span className="pivot-metric-caption" tabIndex={0}>
                  {[metricName, metricMode].filter(Boolean).join(' · ')}{metricUnit}
                </span>
              </Tooltip>}
            </div>
            {showChart && hasPivot && <ViewSwitcher value={viewMode} onChange={handleViewModeChange} />}
          </div>

          <div className="pivot-result-body">
            {!hasPivot || !showChart || viewMode === 'table' ? <PivotGrid result={result} onDrilldown={handleDrilldown} /> : <PivotChart
              result={result} config={config} chartType={chartType} onChartTypeChange={handleChartTypeChange} isSingleRowDim={isSingleRowDim}
            />}
          </div>
        </section>
      </div>
      {detail && detail.data === data && detail.config === config && detail.fields === fields
        && <PivotDetailDrawer detail={detail.detail} fields={fields} onClose={() => setDetail(null)} />}
    </div>
  );
}
