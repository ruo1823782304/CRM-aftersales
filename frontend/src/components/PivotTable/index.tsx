import { useState, useMemo, useCallback } from 'react';
import type { FieldDef, PivotConfig, ValueField, AggType, DropZoneType } from './types';
import { EMPTY_CONFIG } from './types';
import { computePivot } from './pivotEngine';
import FieldPanel from './FieldPanel';
import DropZone from './DropZone';
import PivotGrid from './PivotGrid';
import PivotChart from './PivotChart';

interface PivotTableProps {
  data: Record<string, any>[];
  fields: FieldDef[];
  initialConfig?: PivotConfig;
  onConfigChange?: (config: PivotConfig) => void;
  showChart?: boolean;
}

export default function PivotTable({ data, fields, initialConfig, onConfigChange, showChart = true }: PivotTableProps) {
  const [config, setConfig] = useState<PivotConfig>(initialConfig || EMPTY_CONFIG);

  const updateConfig = useCallback((newConfig: PivotConfig) => {
    setConfig(newConfig);
    onConfigChange?.(newConfig);
  }, [onConfigChange]);

  // 已使用的字段集合
  const usedFields = useMemo(() => {
    const set = new Set<string>();
    config.rows.forEach(f => set.add(f.field));
    config.cols.forEach(f => set.add(f.field));
    config.values.forEach(f => set.add(f.field));
    config.filters.forEach(f => set.add(f.field));
    return set;
  }, [config]);

  // 计算透视结果
  const result = useMemo(() => computePivot(data, config), [data, config]);

  const handleDrop = useCallback((zone: DropZoneType, field: FieldDef, from: DropZoneType) => {
    const newConfig = { ...config };

    // 从来源区域移除
    if (from !== 'available') {
      const removeFrom = (arr: any[]) => arr.filter((f: any) => f.field !== field.field);
      if (from === 'rows') newConfig.rows = removeFrom(config.rows);
      if (from === 'cols') newConfig.cols = removeFrom(config.cols);
      if (from === 'values') newConfig.values = removeFrom(config.values);
      if (from === 'filters') newConfig.filters = removeFrom(config.filters);
    }

    // 添加到目标区域
    if (zone === 'rows' && !config.rows.find(f => f.field === field.field)) {
      newConfig.rows = [...(newConfig.rows || config.rows), field];
    } else if (zone === 'cols' && !config.cols.find(f => f.field === field.field)) {
      newConfig.cols = [...(newConfig.cols || config.cols), field];
    } else if (zone === 'values' && !config.values.find(f => f.field === field.field)) {
      const vf: ValueField = { field: field.field, title: field.title, agg: field.type === 'number' ? 'sum' : 'count' };
      newConfig.values = [...(newConfig.values || config.values), vf];
    } else if (zone === 'filters' && !config.filters.find(f => f.field === field.field)) {
      newConfig.filters = [...(newConfig.filters || config.filters), { field: field.field, values: [] }];
    } else if (zone === 'available') {
      // 移回可用区域 - 已在上面 removeFrom 中处理
    }

    updateConfig(newConfig);
  }, [config, updateConfig]);

  const handleRemove = useCallback((zone: DropZoneType, field: string) => {
    const newConfig = { ...config };
    if (zone === 'rows') newConfig.rows = config.rows.filter(f => f.field !== field);
    if (zone === 'cols') newConfig.cols = config.cols.filter(f => f.field !== field);
    if (zone === 'values') newConfig.values = config.values.filter(f => f.field !== field);
    if (zone === 'filters') newConfig.filters = config.filters.filter(f => f.field !== field);
    updateConfig(newConfig);
  }, [config, updateConfig]);

  const handleAggChange = useCallback((field: string, agg: AggType) => {
    const newConfig = {
      ...config,
      values: config.values.map(v => v.field === field ? { ...v, agg } : v),
    };
    updateConfig(newConfig);
  }, [config, updateConfig]);

  return (
    <div>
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

      <PivotGrid result={result} />
      {showChart && <PivotChart result={result} />}
    </div>
  );
}
