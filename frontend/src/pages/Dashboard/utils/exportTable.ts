// 看板表格客户端导出：把已在前端的聚合表数据导出为 CSV（带 BOM，Excel 直接打开中文不乱码）。
// 看板各块都是小聚合表、数据已在前端，无需后端导出端点。

export type CsvCol = { title: string; get: (row: any) => any };

const esc = (v: any): string => {
  const s = v == null ? '' : String(v);
  return /[",\n\r]/.test(s) ? `"${s.replace(/"/g, '""')}"` : s;
};

export function exportTableToCsv(filename: string, cols: CsvCol[], rows: any[]): void {
  const lines = [cols.map((c) => esc(c.title)).join(',')];
  rows.forEach((r) => lines.push(cols.map((c) => esc(c.get(r))).join(',')));
  const BOM = String.fromCharCode(0xfeff);
  const csv = BOM + lines.join('\r\n');
  const blob = new Blob([csv], { type: 'text/csv;charset=utf-8;' });
  const url = URL.createObjectURL(blob);
  const a = document.createElement('a');
  a.href = url;
  a.download = filename.endsWith('.csv') ? filename : `${filename}.csv`;
  document.body.appendChild(a);
  a.click();
  document.body.removeChild(a);
  URL.revokeObjectURL(url);
}
