import { useState, useMemo, useCallback, useEffect } from 'react';
import { Select, Button } from '@douyinfe/semi-ui';
import { IconClose } from '@douyinfe/semi-icons';
import type { FieldDef, PivotConfig, ValueField, AggType, DropZoneType, ViewMode, ChartType, FilterItem } from './types';
import { normalizeConfig, DEFAULT_NUMBER_FORMAT } from './types';
import { computePivot, getUniqueValues } from './pivotEngine';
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

export default function PivotTable({ data, fields, initialConfig, onConfigChange, showChart = true }: PivotTableProps) {
  const [config, setConfig] = useState<PivotConfig>(() => normalizeConfig(initialConfig));

  useEffect(() => {
    setConfig(normalizeConfig(initialConfig));
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [initialConfig]);

  const updateConfig = useCallback((newConfig: PivotConfig) => {
    setConfig(newConfig);
    onConfigChange?.(newConfig);
  }, [onConfigChange]);

  const usedFields = useMemo(() => {
    const set = new Set<string>();
    config.rows.forEach(f => set.add(f.field));
    config.cols.forEach(f => set.add(f.field));
    config.values.forEach(f => set.add(f.field));
    config.filters.forEach(f => set.add(f.field));
    (config.slicers || []).forEach(s => set.add(s.field));
    return set;
  }, [config]);

  const result = useMemo(() => computePivot(data, config), [data, config]);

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
    } else if (zone === 'filters' && !config.filters.find(f => f.field === field.field)) {
      newConfig.filters = [...(newConfig.filters || config.filters), { field: field.field, values: [] }];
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
    if (zone === 'filters') newConfig.filters = config.filters.filter(f => f.field !== field);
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
    updateConfig({ ...config, viewMode });
  }, [config, updateConfig]);

  const handleChartTypeChange = useCallback((chartType: ChartType) => {
    updateConfig({ ...config, chartType });
  }, [config, updateConfig]);

  const viewMode = config.viewMode || 'split';
  const chartType = config.chartType || 'bar';
  const isSingleRowDim = config.rows.length === 1;
  const hasPivot = result.columns.length > 0;

  return (
    <div className="pivot-semi-scope">
      <SlicerBar
        slicers={config.slicers || []}
        data={data}
        onChange={(slicers) => updateConfig({ ...config, slicers })}
        onDropField={(field, from) => handleDrop('slicers', field, from)}
      />

      <FieldPanel fields={fields} usedFields={usedFields} />

      <div style={{ display: 'flex', gap: 8, marginTop: 8 }}>
        <DropZone
          title="行"
          zone="rows"
          items={config.rows}
          onDrop={(f, from) => handleDrop('rows', f, from)}
          onRemove={f => handleRemove('rows', f)}
        />
        <DropZone
          title="列"
          zone="cols"
          items={config.cols}
          onDrop={(f, from) => handleDrop('cols', f, from)}
          onRemove={f => handleRemove('cols', f)}
        />
        <DropZone
          title="值"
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
        <DropZone
          title="筛选"
          zone="filters"
          items={config.filters.map(f => {
            const def = fields.find(fd => fd.field === f.field);
            return { field: f.field, title: def?.title || f.field, type: def?.type || 'string' } as FieldDef;
          })}
          onDrop={(f, from) => handleDrop('filters', f, from)}
          onRemove={f => handleRemove('filters', f)}
        />
      </div>

      <FilterControls
        filters={config.filters}
        fields={fields}
        data={data}
        onChange={(filters) => updateConfig({ ...config, filters })}
      />

      {showChart && hasPivot && (
        <div style={{ display: 'flex', justifyContent: 'flex-end', marginTop: 12 }}>
          <ViewSwitcher value={viewMode} onChange={handleViewModeChange} />
        </div>
      )}

      <div style={{ marginTop: 8 }}>
        {renderContent(viewMode, showChart, hasPivot, result, chartType, isSingleRowDim, handleChartTypeChange)}
      </div>
    </div>
  );
}

function FilterControls({
  filters,
  fields,
  data,
  onChange,
}: {
  filters: FilterItem[];
  fields: FieldDef[];
  data: Record<string, any>[];
  onChange: (filters: FilterItem[]) => void;
}) {
  if (!filters.length) return null;

  const handleValuesChange = (field: string, values: string[]) => {
    onChange(filters.map(f => f.field === field ? { ...f, values } : f));
  };

  const handleRemove = (field: string) => {
    onChange(filters.filter(f => f.field !== field));
  };

  const clearAll = () => {
    onChange(filters.map(f => ({ ...f, values: [] })));
  };

  return (
    <div style={{
      display: 'flex',
      flexWrap: 'wrap',
      alignItems: 'center',
      gap: 8,
      padding: '8px 12px',
      marginTop: 8,
      border: '1px solid var(--semi-color-border)',
      borderRadius: 4,
      background: 'var(--semi-color-fill-0)',
    }}>
      <span style={{ fontSize: 12, color: 'var(--semi-color-text-2)', fontWeight: 500 }}>筛选条件</span>
      {filters.map(filter => {
        const def = fields.find(f => f.field === filter.field);
        const options = getUniqueValues(data, filter.field).map(v => ({ value: v, label: v }));
        return (
          <div key={filter.field} style={{ display: 'inline-flex', alignItems: 'center', gap: 4 }}>
            <span style={{ fontSize: 12, color: 'var(--semi-color-text-1)' }}>
              {def?.title || filter.field}：
            </span>
            <Select
              size="small"
              multiple
              filter
              maxTagCount={2}
              placeholder="全部"
              value={filter.values}
              style={{ minWidth: 180 }}
              optionList={options}
              onChange={value => handleValuesChange(
                filter.field,
                (Array.isArray(value) ? value : value != null ? [value] : []) as string[],
              )}
            />
            <IconClose
              style={{ cursor: 'pointer', color: 'var(--semi-color-text-2)', fontSize: 12 }}
              onClick={() => handleRemove(filter.field)}
            />
          </div>
        );
      })}
      {filters.some(f => f.values.length > 0) && (
        <Button size="small" theme="borderless" icon={<IconClose />} onClick={clearAll}>
          清除筛选
        </Button>
      )}
    </div>
  );
}

function renderContent(
  viewMode: ViewMode,
  showChart: boolean,
  hasPivot: boolean,
  result: ReturnType<typeof computePivot>,
  chartType: ChartType,
  isSingleRowDim: boolean,
  onChartTypeChange: (t: ChartType) => void,
) {
  if (!hasPivot) return <PivotGrid result={result} />;

  const grid = <PivotGrid result={result} />;
  const chart = showChart ? (
    <PivotChart
      result={result}
      chartType={chartType}
      onChartTypeChange={onChartTypeChange}
      isSingleRowDim={isSingleRowDim}
    />
  ) : null;

  if (!showChart || viewMode === 'table') return grid;
  if (viewMode === 'chart') return chart;

  return (
    <div style={{ display: 'flex', gap: 12, alignItems: 'flex-start' }}>
      <div style={{ flex: 1, minWidth: 0 }}>{grid}</div>
      <div style={{ flex: 1, minWidth: 0 }}>{chart}</div>
    </div>
  );
}
