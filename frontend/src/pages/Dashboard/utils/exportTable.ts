import request from '../../../utils/request';

export type CsvCol = { title: string; get: (row: any) => any; type?: 'auto' | 'text' | 'number' | 'percent' | 'date' | 'datetime' };

// 保留原调用入口，复用服务器 POI 生成真实 xlsx，避免 CSV 丢失单元格类型。
export async function exportTableToCsv(filename: string, cols: CsvCol[], rows: any[]): Promise<void> {
  try {
    const blob = await request.post('/crm/dashboard/table/export', {
      headers: cols.map(column => column.title),
      types: cols.map(column => column.type || 'auto'),
      rows: rows.map(row => cols.map(column => {
        const value = column.get(row);
        return typeof value === 'number' && !Number.isFinite(value) ? null : value ?? null;
      })),
    }, { responseType: 'blob' }) as unknown as Blob;
    const url = URL.createObjectURL(blob);
    const link = document.createElement('a');
    link.href = url;
    link.download = `${filename.replace(/\.(csv|xlsx)$/i, '')}.xlsx`;
    link.click();
    URL.revokeObjectURL(url);
  } catch { /* 请求拦截器统一展示失败，失败时不生成文件。 */ }
}
