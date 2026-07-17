import type { NumberFormat, ShowAs } from './types';

/** 按格式输出字符串 */
export function formatValue(val: number | null | undefined, fmt?: NumberFormat): string {
  if (val == null || isNaN(val)) return '';
  const f = fmt || { kind: 'number', decimals: 2, thousand: false };
  switch (f.kind) {
    case 'raw':
      return String(val);
    case 'number':
      return formatNumber(val, f.decimals, f.thousand);
    case 'percent':
      return `${formatNumber(val * 100, f.decimals, false)}%`;
    case 'currency':
      return `${f.symbol}${formatNumber(val, f.decimals, true)}`;
  }
}

function formatNumber(val: number, decimals: number, thousand: boolean): string {
  const fixed = val.toFixed(decimals);
  if (!thousand) return fixed;
  const [intPart, decPart] = fixed.split('.');
  const withThousand = intPart.replace(/\B(?=(\d{3})+(?!\d))/g, ',');
  return decPart ? `${withThousand}.${decPart}` : withThousand;
}

export const SHOW_AS_LABELS: Record<ShowAs, string> = {
  raw: '原值',
  pctOfRow: '占行百分比',
  pctOfCol: '占列百分比',
  pctOfTotal: '占总计百分比',
};
