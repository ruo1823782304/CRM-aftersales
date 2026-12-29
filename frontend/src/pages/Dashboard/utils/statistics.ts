/** 只隐藏已确认全零的统计行；缺失/无效值保留，合计永远保留。字段由调用方显式指定。 */
export function visibleStatisticRows<T extends Record<string, any>>(rows: T[], fields: string[]): T[] {
  return rows.flatMap(row => {
    const children = Array.isArray(row.children) ? visibleStatisticRows(row.children, fields) : undefined;
    const keep = row.isSummary || row.summary || children?.length || fields.some(field => {
      const value = row[field];
      return value == null || value === '' || !Number.isFinite(Number(value)) || Number(value) !== 0;
    });
    return keep ? [{ ...row, ...(children ? { children: children.length ? children : undefined } : {}) }] : [];
  });
}

export const statisticSummary = (value: unknown, unit: string) => value == null || !Number.isFinite(Number(value))
  ? '—' : `${Number(value).toLocaleString('zh-CN', { maximumFractionDigits: 2 })} ${unit}`;
