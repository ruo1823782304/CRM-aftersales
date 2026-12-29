import request from '../utils/request';
import type { FieldDef } from '../components/PivotTable/types';

export type ResearchField = { id: string; label: string; required: boolean; options: string[]; type: 'text' | 'number' | 'date' };
export type ResearchMetric = { label: string; fieldId: string; kind: 'count' | 'distribution'; values: string[]; completedOnly: boolean };
export type ResearchAnalysis = { version?: string; completionMode: 'none' | 'manual' | 'field'; completionField?: string; completedValues: string[]; incompleteValues: string[]; metrics: ResearchMetric[] };
export type ResearchTask = { id: number; name: string; displayName?: string; status: string; fields: ResearchField[]; rulesVersion: string; createTime?: string; analysis?: ResearchAnalysis; recommendedAnalysis?: ResearchAnalysis; canConfigureAnalysis?: boolean; recordCount?: number; completedCount?: number };
export type ResearchRecord = { id?: number; taskId: number; taskName: string; rulesVersion?: string; responsibleUserId?: number; serviceManager: string; institutionName: string; values: Record<string, string>; completionStatus?: string };
export type ResearchPreview = { token?: string; appendTaskId?: number; taskName: string; sheet: string; fields: ResearchField[]; rows: ResearchRecord[]; errors: string[]; analysis?: ResearchAnalysis };
const base = '/crm/marketResearch';
export const researchPivotData = (id: number, params: Record<string, string>) => request.get<any, { data: { data: Record<string, unknown>[]; fields: FieldDef[] } }>(`/crm/dashboard/marketResearchPivot/${id}`, { params });
export const researchPivotConfig = (id: number) => request.get<any, { data: { configJson: string } }>(`${base}/tasks/${id}/pivotConfig`);
export const saveResearchPivotConfig = (id: number, configJson: string) => request.put(`${base}/tasks/${id}/pivotConfig`, { configJson });
export const researchTasks = (management = false) => request.get<any, { data: ResearchTask[] }>(`${base}/tasks`, { params: { management } });
export const researchRows = (params: Record<string, unknown>) => request.get<any, { rows: ResearchRecord[]; total: number }>(`${base}/list`, { params });
export const saveResearch = (row: ResearchRecord) => row.id ? request.put(base, row) : request.post(base, row);
export const researchDeletionPreview = (ids: React.Key[]) => request.get<any, { data: { wholeTask: boolean; count: number } }>(`${base}/deletionPreview`, { params: { ids: ids.join(',') } });
export const deleteResearch = (ids: React.Key[], wholeTask = false) => request.delete(`${base}/${ids.join(',')}`, { params: { wholeTask } });
export const researchPreview = (file: File, appendTaskId?: number) => {
  const data = new FormData(); data.append('file', file);
  return request.post<any, { data: ResearchPreview }>(`${base}/preview`, data, { params: { appendTaskId } });
};
export const researchConfirm = (token: string) => request.post(`${base}/confirm`, { token });
export const saveResearchRules = (id: number, version: string, fields: ResearchField[]) => request.put(`${base}/tasks/${id}/rules`, { version, fields });
export const confirmResearchCompletion = (ids: React.Key[], status: 'completed' | 'incomplete', force = false) =>
  request.put<any, { data: { updated: boolean; count: number; missing: string[] } }>(`${base}/completion`, { ids, status, force });
export const researchImport = (taskId: number, file: File) => {
  const data = new FormData(); data.append('file', file);
  return request.post(`${base}/importData`, data, { params: { taskId } });
};
export const researchExport = (params: Record<string, unknown>, template = false) => request.get(`${base}/${template ? 'importTemplate' : 'export'}`, { params, responseType: 'blob' });
