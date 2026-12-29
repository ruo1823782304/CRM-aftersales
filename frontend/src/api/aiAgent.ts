import request from '../utils/request';

const base = '/crm/agent';
type Result<T> = { code: number; data: T };
export type Policy = 'none' | 'masked' | 'business';
export type Protocol = 'compatible' | 'openai-chat' | 'openai-responses';
export interface AgentModel {
  id: number;
  name: string;
  protocol: Protocol;
  base_url: string;
  model_id: string;
  data_policy: Policy;
  enabled: boolean | number;
}
export type ModelForm = Omit<AgentModel, 'id'> & { id?: number; api_key: string };
export interface Session {
  id: number;
  title: string;
  owner_id: number;
  owner_name?: string | null;
}
export interface AgentFile {
  id: number;
  name: string;
  expires_at: string;
  expired: boolean | number;
}
export type RunStatus = 'queued' | 'running' | 'succeeded' | 'partial' | 'failed' | 'cancelled';
export interface Run {
  id: number;
  status: RunStatus;
  stage?: 'planning' | 'querying' | 'analyzing' | 'reporting';
  elapsed_seconds?: number;
  prompt: string;
  model_id: number;
  model_label?: string;
  template_id?: number;
  previous_run_id?: number;
  answer?: string;
  evidence?: string;
  audit_data?: string;
  error?: string;
  created_at: string;
}
export interface Evidence {
  ref: string;
  source: string;
  coverage: string;
  route?: string;
  query?: Record<string, unknown>;
  result?: Record<string, unknown>;
}
export interface Conversation { session: Session; runs: Run[]; attachments: AgentFile[] }
export interface AgentTemplate { id: number; name: string }
export interface CheckTemplate { id: number; name: string; instructions: string; built_in: boolean | number }
export interface Skill {
  id: number;
  name: string;
  source: string;
  revision: string;
  instructions?: string;
  description?: string;
  review_status?: ReviewStatus;
  enabled: boolean | number;
}
export type ReviewStatus = 'pending' | 'approved' | 'rejected';
export interface SkillSearch { name: string; url: string; description: string; updated: string; license: string }
export interface SkillFile { name: string; url: string }
export interface Schedule {
  id?: number;
  name: string;
  model_id?: number;
  template_id?: number;
  day_of_week: number;
  run_at: string;
  prompt: string;
  enabled: boolean | number;
}
export interface RunInput {
  model_id: number;
  prompt: string;
  template_id?: number;
  audit_template_id?: number;
  previous_run_id?: number;
  attachment_ids: number[];
  skill_ids: number[];
}

const get = <T>(path: string, params?: object) => request.get<unknown, Result<T>>(base + path, { params }).then(r => r.data);
const post = <T>(path: string, data?: object, timeout?: number) =>
  request.post<unknown, Result<T>>(base + path, data, { timeout }).then(r => r.data);
const put = <T>(path: string, data: object) => request.put<unknown, Result<T>>(base + path, data).then(r => r.data);

function upload(path: string, file: File) {
  const form = new FormData();
  form.append('file', file);
  return post<number>(path, form, 45000);
}

async function download(path: string, name: string) {
  const blob = await request.get<unknown, Blob>(base + path, { responseType: 'blob', timeout: 45000 });
  const url = URL.createObjectURL(blob);
  const link = document.createElement('a');
  link.href = url;
  link.download = name;
  link.click();
  setTimeout(() => URL.revokeObjectURL(url), 1000);
}

export const aiAgent = {
  models: () => get<AgentModel[]>('/models'),
  saveModel: (input: ModelForm) => put<number>('/models', input),
  deleteModel: (id: number) => request.delete<unknown, Result<void>>(`${base}/models/${id}`).then(r => r.data),
  testModel: (input: ModelForm, action: 'models' | 'text' | 'tools') =>
    post<string[] | { passed: boolean }>('/models/test', { ...input, action }, 105000),
  sessions: (archived: boolean, before?: number) => get<Session[]>('/sessions', { archived, before }),
  createSession: () => post<number>('/sessions', {}),
  rename: (id: number, title: string) => put<void>(`/sessions/${id}`, { title }),
  archiveSession: (id: number) => put<void>(`/sessions/${id}/archive`, {}),
  deleteSession: (id: number) => request.delete<unknown, Result<{ attachments_purged: boolean }>>(`${base}/sessions/${id}`).then(r => r.data),
  conversation: (id: number, before?: number) => get<Conversation>(`/sessions/${id}`, { before }),
  run: (id: number, input: RunInput) => post<number>(`/sessions/${id}/runs`, input),
  cancel: (id: number, run: number) => post<void>(`/sessions/${id}/runs/${run}/cancel`),
  upload: (id: number, file: File) => upload(`/sessions/${id}/attachments`, file),
  attachment: (id: number, file: AgentFile) => download(`/sessions/${id}/attachments/${file.id}`, file.name),
  report: (id: number, run: number) => download(`/sessions/${id}/runs/${run}/report`, `核查报告-${run}.docx`),
  evidence: (id: number, run: number, ref: string) => get<Evidence>(`/sessions/${id}/runs/${run}/evidence/${encodeURIComponent(ref)}`),
  templates: () => get<AgentTemplate[]>('/templates'),
  checkTemplates: () => get<CheckTemplate[]>('/check-templates'),
  createCheckTemplate: (name: string, instructions: string) => post<number>('/check-templates', { name, instructions }),
  updateCheckTemplate: (id: number, name: string, instructions: string) =>
    put<void>(`/check-templates/${id}`, { name, instructions }),
  deleteCheckTemplate: (id: number) => request.delete<unknown, Result<void>>(`${base}/check-templates/${id}`).then(r => r.data),
  uploadTemplate: (file: File) => upload('/templates', file),
  skills: () => get<Skill[]>('/skills'),
  search: (q: string) => get<SkillSearch[]>('/skills/search', { q }),
  repositorySkills: (url: string) => get<SkillFile[]>('/skills/repository', { url }),
  importSkill: (input: { url?: string; name?: string; instructions?: string }) => post<void>('/skills', input, 50000),
  reviewSkill: (id: number, review_status: Exclude<ReviewStatus, 'pending'>) =>
    put<void>(`/skills/${id}/review`, { review_status }),
  enableSkill: (id: number, enabled: boolean) => put<void>(`/skills/${id}`, { enabled }),
  schedules: () => get<Schedule[]>('/schedules'),
  saveSchedule: (input: Schedule) => put<number>('/schedules', input),
  enableSchedule: (id: number, enabled: boolean) => put<void>(`/schedules/${id}/enabled`, { enabled }),
};

export interface DataCheckRule {
  id: string; name: string; sourceCode: string; source: string; target: string; matching: string; fields: string; reason: string; description?: string;
}
export interface DataCheckJob {
  id: number; source_code: string; source: string; check_year: number; check_month: number; as_of: string;
  rule_version: string; status: RunStatus; rule_total: number; rule_done: number; checked_count: number | null;
  finding_count: number | null; readable: boolean; error?: string; created_at: string; started_at?: string; finished_at?: string;
}
export interface DataCheckFinding {
  fingerprint: string; ruleId: string; rule: string; kind: string; source: string; target: string; sourceId: string; targetId: string;
  businessKey: string; customer: string; field: string; leftField?: string; rightField?: string; left: string; right: string; difference: string; reason: string; basis: string; suggestion: string; ruleDescription?: string;
}
export interface DataCheckResult {
  id: number; source: string; status: RunStatus; error?: string; createdAt: string; readAt?: string; year?: number; month?: number; asOf?: string;
  ruleVersion?: string; findingCount?: number; findings: DataCheckFinding[];
  rules: { ruleId: string; name: string; checked: number; findingCount: number; status: string; error?: string; definition: DataCheckRule }[];
  batches?: { source: string; count: number; batches: string[]; note?: string }[];
}
export const dataCheck = {
  options: () => get<{ tables: { code: string; name: string }[]; rules: DataCheckRule[]; version: string }>('/data-check/options'),
  jobs: () => get<{ jobs: DataCheckJob[]; busy: string[] }>('/data-check/jobs'),
  start: (input: { tables: string[]; year: number; month: number; asOf: string }) => post<number[]>('/data-check/jobs', input),
  result: (id: number) => get<DataCheckResult>(`/data-check/jobs/${id}`),
  export: (id: number) => download(`/data-check/jobs/${id}/export`, `数据校验-${id}.xlsx`),
};

