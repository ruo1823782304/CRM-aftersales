import type { PivotConfig, PivotResult, AggType, ValueField, ShowAs, FieldDef } from './types';
import { AGG_LABELS } from './types';
import { formatValue } from './formatValue';

/** 空值占位符 */
const EMPTY_LABEL = '(空)';

function aggregate(values: number[], agg: AggType): number {
  if (values.length === 0) return 0;
  switch (agg) {
    case 'sum': return values.reduce((a, b) => a + b, 0);
    case 'count': return values.length;
    case 'avg': return values.reduce((a, b) => a + b, 0) / values.length;
    case 'min': return Math.min(...values);
    case 'max': return Math.max(...values);
    case 'countDistinct': return new Set(values).size;
  }
}

function getVal(row: Record<string, any>, field: string): string {
  const v = row[field];
  return v == null || v === '' ? EMPTY_LABEL : String(v);
}

function getNumVal(row: Record<string, any>, field: string): number {
  const v = row[field];
  if (v == null || v === '') return 0;
  const n = Number(v);
  return isNaN(n) ? 0 : n;
}

function round2(v: number): number {
  return Math.round(v * 100) / 100;
}

/** 计算指定原始数据集合下，所有 (colKey, valueField) 单元格的聚合值 */
function computeCells(
  rows: Record<string, any>[],
  cols: FieldDef[],
  colKeys: string[],
  valueFields: ValueField[],
): Record<string, number> {
  // 先收集每个 cellKey 下的原始 number[]
  const bucket: Record<string, number[]> = {};
  for (const row of rows) {
    const colKey = cols.length > 0
      ? cols.map(c => getVal(row, c.field)).join(' | ')
      : '';
    for (const vf of valueFields) {
      const cellKey = colKey ? `${colKey}__${vf.field}` : vf.field;
      if (!bucket[cellKey]) bucket[cellKey] = [];
      if (vf.field === '_count') bucket[cellKey].push(1);
      else bucket[cellKey].push(getNumVal(row, vf.field));
    }
  }
  // 每个值字段按其 agg 聚合
  const out: Record<string, number> = {};
  for (const ck of colKeys) {
    for (const vf of valueFields) {
      const cellKey = ck ? `${ck}__${vf.field}` : vf.field;
      out[cellKey] = round2(aggregate(bucket[cellKey] || [], vf.agg));
    }
  }
  return out;
}

/** 递归构建行树：返回顶层节点数组 */
function buildRowTree(
  rows: Record<string, any>[],
  rowDims: FieldDef[],
  cols: FieldDef[],
  colKeys: string[],
  valueFields: ValueField[],
  pathPrefix: string[] = [],
): any[] {
  if (rowDims.length === 0) return [];

  const [curDim, ...restDims] = rowDims;
  const groups = new Map<string, Record<string, any>[]>();
  for (const r of rows) {
    const k = getVal(r, curDim.field);
    if (!groups.has(k)) groups.set(k, []);
    groups.get(k)!.push(r);
  }

  const result: any[] = [];
  // 按 key 排序，保证稳定性
  const keys = Array.from(groups.keys()).sort();
  for (const k of keys) {
    const sub = groups.get(k)!;
    const path = [...pathPrefix, k];
    const nodeKey = path.join(' | ');
    const cells = computeCells(sub, cols, colKeys, valueFields);

    // 行维度列值：当前 dim 填值，其它较深的 dim 为空
    const rowObj: Record<string, any> = {
      key: `pivot/${nodeKey}`,
      _depth: pathPrefix.length,
      _isSubtotal: restDims.length > 0,
      _rowPath: path,
      ...cells,
    };
    // rowDims 在每层递归已切片，当前分组维度始终是 rowDims[0]，故只有 i===0 填本层值，
    // 更深的维度留空（祖先维度不在本切片内，render 取不到即为空，Excel 大纲样式）
    rowDims.forEach((d, i) => {
      rowObj[`_row_${d.field}`] = i === 0 ? k : '';
    });

    if (restDims.length > 0) {
      rowObj.children = buildRowTree(sub, restDims, cols, colKeys, valueFields, path);
    }
    result.push(rowObj);
  }
  return result;
}

function filterPivotData(data: Record<string, any>[], config: PivotConfig) {
  let filtered = data;
  for (const s of config.slicers || []) {
    if (s.selected.length > 0) {
      filtered = filtered.filter(row => s.selected.includes(getVal(row, s.field)));
    }
  }
  // 筛选
  for (const f of config.filters) {
    if (f.values.length > 0) {
      filtered = filtered.filter(row => f.values.includes(getVal(row, f.field)));
    }
  }
  return filtered;
}

export function getPivotDetails(data: Record<string, any>[], config: PivotConfig, rowPath: string[], columnKey?: string) {
  if (rowPath.length > config.rows.length) return [];
  return filterPivotData(data, config).filter(row =>
    rowPath.every((value, index) => getVal(row, config.rows[index].field) === value)
    && (columnKey === undefined || config.cols.map(field => getVal(row, field.field)).join(' | ') === columnKey));
}

export function computePivot(data: Record<string, any>[], config: PivotConfig): PivotResult {
  if (!config.rows.length && !config.cols.length) {
    return { columns: [], dataSource: [], chartData: [] };
  }
  const filtered = filterPivotData(data, config);

  const valueFields: ValueField[] = config.values.length > 0
    ? config.values
    : [{ field: '_count', title: '计数', agg: 'count' }];

  // colKeys
  let colKeys: string[] = [''];
  if (config.cols.length > 0) {
    const colSet = new Set<string>();
    for (const row of filtered) {
      colSet.add(config.cols.map(c => getVal(row, c.field)).join(' | '));
    }
    colKeys = Array.from(colSet).sort();
  }

  // 行树
  const tree = buildRowTree(filtered, config.rows, config.cols, colKeys, valueFields);

  // showAs 转换：需在树和总计全部计算完之后再做
  // 先收集所有"叶子"节点（最细粒度的行）用于计算占比分母
  const leafRows: Record<string, any>[] = [];
  const collectLeaves = (nodes: any[]) => {
    for (const n of nodes) {
      if (n.children && n.children.length > 0) collectLeaves(n.children);
      else leafRows.push(n);
    }
  };
  collectLeaves(tree);

  // 总计（基于全部原始行，而非子聚合相加，保证 avg/min/max 正确）
  const grandCells = computeCells(filtered, config.cols, colKeys, valueFields);

  // 应用 showAs 于 tree 所有节点 + grandCells
  applyShowAsAll(tree, grandCells, colKeys, valueFields, leafRows);

  // 构建列定义
  const columns: any[] = [];
  for (const r of config.rows) {
    const di = `_row_${r.field}`;
    // 显式 render 直接按 key 取值，避免 Semi Table 把含「.」的字段名当作嵌套路径解析（如「签署日期（原件提交）」等）
    columns.push({ title: r.title, dataIndex: di, key: di, width: 130, ellipsis: { showTitle: true }, render: (_: any, record: any) => record?.[di] ?? '' });
  }
  // 显式按 dataIndex 从 record 取值，避免 Semi Table 把含「.」的字段名当作嵌套路径解析
  const makeRender = (vf: ValueField, dataIndex: string) => (_: any, record: any) => {
    const v = record?.[dataIndex];
    if (v == null || v === '' || isNaN(Number(v))) return '';
    const showAs = vf.showAs || 'raw';
    let fmt = vf.format;
    if (showAs !== 'raw') {
      fmt = { kind: 'percent', decimals: 2 };
    } else if ((vf.agg === 'count' || vf.agg === 'countDistinct')
      && (!fmt || fmt.kind === 'number')) {
      // 计数结果必然是整数。保留用户的千分位选择，但不要沿用默认的两位小数。
      fmt = {
        kind: 'number',
        decimals: 0,
        thousand: fmt?.kind === 'number' ? fmt.thousand : false,
      };
    }
    return formatValue(Number(v), fmt);
  };
  if (config.cols.length > 0) {
    for (const ck of colKeys) {
      const children: any[] = [];
      for (const vf of valueFields) {
        const dataIndex = `${ck}__${vf.field}`;
        children.push({
          title: `${vf.alias || vf.title}(${AGG_LABELS[vf.agg]})`,
          dataIndex,
          key: dataIndex,
          width: 115,
          align: 'right',
          className: 'pivot-number-cell',
          ellipsis: { showTitle: true },
          pivotColumnKey: ck,
          metric: vf,
          render: makeRender(vf, dataIndex),
        });
      }
      columns.push(valueFields.length === 1 ? { ...children[0], title: ck } : { title: ck, key: ck, children });
    }
  } else {
    for (const vf of valueFields) {
      columns.push({
        title: `${vf.alias || vf.title}(${AGG_LABELS[vf.agg]})`,
        dataIndex: vf.field,
        key: vf.field,
        width: 140,
        align: 'right',
        className: 'pivot-number-cell',
        ellipsis: { showTitle: true },
        metric: vf,
        render: makeRender(vf, vf.field),
      });
    }
  }

  // dataSource：行树顶层 + 总计行（由 PivotGrid 渲染加分隔样式）
  const dataSource: Record<string, any>[] = [...tree];
  if (config.showGrandTotal !== false && config.rows.length > 0) {
    const totalRow: Record<string, any> = {
      key: 'pivot/__grandTotal__',
      _isGrandTotal: true,
      _depth: 0,
      ...grandCells,
    };
    config.rows.forEach((r, i) => {
      totalRow[`_row_${r.field}`] = i === 0 ? '总计' : '';
    });
    dataSource.push(totalRow);
  }

  // 图表数据：仅叶子行（最细粒度）参与图表
  const chartData = leafRows.map(row => {
    const name = (row._rowPath || []).join('-')
      || config.rows.map(r => row[`_row_${r.field}`]).filter(Boolean).join('-');
    const item: any = { name };
    if (config.cols.length > 0) {
      for (const ck of colKeys) {
        for (const vf of valueFields) {
          const label = vf.alias || vf.title;
          item[`${ck}-${label}`] = row[`${ck}__${vf.field}`] || 0;
        }
      }
    } else {
      for (const vf of valueFields) {
        item[vf.alias || vf.title] = row[vf.field] || 0;
      }
    }
    return item;
  });

  return { columns, dataSource, chartData };
}

/** 递归对所有节点应用 showAs 转换 */
function applyShowAsAll(
  tree: any[],
  grandCells: Record<string, number>,
  colKeys: string[],
  valueFields: ValueField[],
  leafRows: Record<string, any>[],
) {
  for (const vf of valueFields) {
    const showAs: ShowAs = vf.showAs || 'raw';
    if (showAs === 'raw') continue;

    // 叶子层的 rowTotal / colTotal / grand
    const rowTotalByLeaf = new Map<string, number>();
    const colTotal: Record<string, number> = {};
    let grand = 0;
    for (const row of leafRows) {
      let s = 0;
      for (const ck of colKeys) {
        const cellKey = ck ? `${ck}__${vf.field}` : vf.field;
        const v = Number(row[cellKey] || 0);
        s += v;
        colTotal[ck] = (colTotal[ck] || 0) + v;
      }
      rowTotalByLeaf.set(row.key, s);
      grand += s;
    }

    // 对每个节点（包含中间小计）根据 showAs 转换
    const transform = (nodes: any[]) => {
      for (const n of nodes) {
        for (const ck of colKeys) {
          const cellKey = ck ? `${ck}__${vf.field}` : vf.field;
          const v = Number(n[cellKey] || 0);
          let denom = 1;
          if (showAs === 'pctOfRow') {
            // 对叶子用叶子行总，对中间节点用节点本身全行总
            if (n.children && n.children.length > 0) {
              denom = colKeys.reduce((acc, c) => {
                const k = c ? `${c}__${vf.field}` : vf.field;
                return acc + Number(n[k] || 0);
              }, 0) || 1;
            } else {
              denom = rowTotalByLeaf.get(n.key) || 1;
            }
          } else if (showAs === 'pctOfCol') {
            denom = colTotal[ck] || 1;
          } else if (showAs === 'pctOfTotal') {
            denom = grand || 1;
          }
          n[cellKey] = denom === 0 ? 0 : v / denom;
        }
        if (n.children) transform(n.children);
      }
    };
    transform(tree);

    // 总计行也转换
    for (const ck of colKeys) {
      const cellKey = ck ? `${ck}__${vf.field}` : vf.field;
      const v = Number(grandCells[cellKey] || 0);
      let denom = 1;
      if (showAs === 'pctOfRow') {
        denom = colKeys.reduce((a, c) => a + Number(grandCells[c ? `${c}__${vf.field}` : vf.field] || 0), 0) || 1;
      } else if (showAs === 'pctOfCol') {
        denom = colTotal[ck] || 1;
      } else if (showAs === 'pctOfTotal') {
        denom = grand || 1;
      }
      grandCells[cellKey] = denom === 0 ? 0 : v / denom;
    }
  }
}

export function getUniqueValues(data: Record<string, any>[], field: string): string[] {
  const set = new Set<string>();
  for (const row of data) set.add(getVal(row, field));
  return Array.from(set).sort();
}
