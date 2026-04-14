import type { PivotConfig, PivotResult, AggType, ValueField } from './types';

function aggregate(values: number[], agg: AggType): number {
  if (values.length === 0) return 0;
  switch (agg) {
    case 'sum': return values.reduce((a, b) => a + b, 0);
    case 'count': return values.length;
    case 'avg': return values.reduce((a, b) => a + b, 0) / values.length;
    case 'min': return Math.min(...values);
    case 'max': return Math.max(...values);
  }
}

function getVal(row: Record<string, any>, field: string): string {
  const v = row[field];
  return v == null || v === '' ? '(空)' : String(v);
}

function getNumVal(row: Record<string, any>, field: string): number {
  const v = row[field];
  if (v == null || v === '') return 0;
  const n = Number(v);
  return isNaN(n) ? 0 : n;
}

export function computePivot(data: Record<string, any>[], config: PivotConfig): PivotResult {
  if (!config.rows.length && !config.cols.length) {
    return { columns: [], dataSource: [], chartData: [] };
  }

  // 应用筛选
  let filtered = data;
  for (const f of config.filters) {
    if (f.values.length > 0) {
      filtered = filtered.filter(row => f.values.includes(getVal(row, f.field)));
    }
  }

  const valueFields = config.values.length > 0
    ? config.values
    : [{ field: '_count', title: '计数', agg: 'count' as AggType }];

  // 获取列维度所有唯一值组合
  let colKeys: string[] = [''];
  if (config.cols.length > 0) {
    const colSet = new Set<string>();
    for (const row of filtered) {
      const key = config.cols.map(c => getVal(row, c.field)).join(' | ');
      colSet.add(key);
    }
    colKeys = Array.from(colSet).sort();
  }

  // 获取行维度所有唯一值组合
  const rowMap = new Map<string, Record<string, number[]>>();
  for (const row of filtered) {
    const rowKey = config.rows.map(r => getVal(row, r.field)).join(' | ');
    const colKey = config.cols.length > 0
      ? config.cols.map(c => getVal(row, c.field)).join(' | ')
      : '';

    if (!rowMap.has(rowKey)) rowMap.set(rowKey, {});
    const rowData = rowMap.get(rowKey)!;

    for (const vf of valueFields) {
      const cellKey = colKey ? `${colKey}__${vf.field}` : vf.field;
      if (!rowData[cellKey]) rowData[cellKey] = [];
      if (vf.field === '_count') {
        rowData[cellKey].push(1);
      } else {
        rowData[cellKey].push(getNumVal(row, vf.field));
      }
    }
  }

  // 构建列定义
  const columns: any[] = [];

  // 行维度列
  for (const r of config.rows) {
    columns.push({ title: r.title, dataIndex: `_row_${r.field}`, key: `_row_${r.field}`, width: 120 });
  }

  // 值列（按列维度分组）
  if (config.cols.length > 0) {
    for (const ck of colKeys) {
      const children: any[] = [];
      for (const vf of valueFields) {
        const dataIndex = `${ck}__${vf.field}`;
        children.push({
          title: `${vf.title}(${vf.agg === 'sum' ? '合计' : vf.agg === 'count' ? '计数' : vf.agg === 'avg' ? '均值' : vf.agg})`,
          dataIndex,
          key: dataIndex,
          width: 100,
          align: 'right',
        });
      }
      columns.push({ title: ck, key: ck, children });
    }
  } else {
    for (const vf of valueFields) {
      columns.push({
        title: `${vf.title}(${vf.agg === 'sum' ? '合计' : vf.agg === 'count' ? '计数' : vf.agg === 'avg' ? '均值' : vf.agg})`,
        dataIndex: vf.field,
        key: vf.field,
        width: 120,
        align: 'right',
      });
    }
  }

  // 构建数据行
  const dataSource: Record<string, any>[] = [];
  let idx = 0;
  for (const [rowKey, cellData] of rowMap) {
    const row: Record<string, any> = { key: `pivot-${idx++}` };
    // 行维度值
    const rowParts = rowKey.split(' | ');
    config.rows.forEach((r, i) => { row[`_row_${r.field}`] = rowParts[i] || ''; });

    // 聚合值
    for (const ck of colKeys) {
      for (const vf of valueFields) {
        const cellKey = ck ? `${ck}__${vf.field}` : vf.field;
        const nums = cellData[cellKey] || [];
        row[cellKey] = Math.round(aggregate(nums, vf.agg) * 100) / 100;
      }
    }
    dataSource.push(row);
  }

  // 图表数据（取前20行）
  const chartData = dataSource.slice(0, 20).map(row => {
    const name = config.rows.map(r => row[`_row_${r.field}`]).join('-');
    const item: any = { name };
    if (config.cols.length > 0) {
      for (const ck of colKeys) {
        for (const vf of valueFields) {
          item[`${ck}-${vf.title}`] = row[`${ck}__${vf.field}`] || 0;
        }
      }
    } else {
      for (const vf of valueFields) {
        item[vf.title] = row[vf.field] || 0;
      }
    }
    return item;
  });

  return { columns, dataSource, chartData };
}

/** 获取某字段所有唯一值（用于筛选） */
export function getUniqueValues(data: Record<string, any>[], field: string): string[] {
  const set = new Set<string>();
  for (const row of data) set.add(getVal(row, field));
  return Array.from(set).sort();
}
