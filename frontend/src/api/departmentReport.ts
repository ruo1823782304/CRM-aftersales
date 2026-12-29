import request from '../utils/request';
import type { ReportGeneration, ReportReader } from '../pages/AiAgent/departmentReportData';

const base = '/crm/departmentReport';
export type ReportDepartment = { id: number; name: string; canArchive: boolean };
export type ReportArchive = { archiveDate: string; generatedAt: string; archivedAt: string; operatorName: string };
export const reportDepartments = () => request.get<unknown, { data: ReportDepartment[] }>(`${base}/departments`);
export const startReport = (deptId: number) => request.post<unknown, { data: ReportGeneration }>(`${base}/generate`, { deptId });
export const reportReader = (id: string): ReportReader => (url, params) => request.post(`${base}/read/${id}`, { url, params }, { timeout: 120000 });
export const reportHistory = (deptId: number) => request.get<unknown, { data: ReportArchive[] }>(`${base}/history`, { params: { deptId } });
export const reportContent = (deptId: number, date: string) => request.get<unknown, { data: { html: string } }>(`${base}/content`, { params: { deptId, date } });
export const archiveReport = (id: string, html: string) => request.post(`${base}/archive/${id}`, { html }, { timeout: 120000 });
export const downloadReportArchive = (deptId: number, date: string) => request.get<unknown, Blob>(`${base}/download`, { params: { deptId, date }, responseType: 'blob', timeout: 120000 });

export function downloadReportHtml(content: string | Blob, filename: string) {
  const url = URL.createObjectURL(typeof content === 'string' ? new Blob([content], { type: 'text/html;charset=utf-8' }) : content);
  const link = document.createElement('a');
  link.href = url;
  link.download = filename.replace(/[\\/:*?"<>|]/g, '_');
  link.click();
  window.setTimeout(() => URL.revokeObjectURL(url), 1000);
}
