import request from '../utils/request';
import dayjs from 'dayjs';

export type RestrictionType = 'NONE' | 'ENUM' | 'AMOUNT' | 'DATE';
export interface FieldOption { id: string; value: string }
export interface FieldRule { fieldKey: string; type: RestrictionType; required: boolean; options: FieldOption[] }
export interface MaintainedField {
  key: string; label: string; ruleKey: string; column: string; excelLabels: string[];
  storage: 'TEXT' | 'DATE' | 'AMOUNT' | 'INTEGER';
  length: number; precision: number; scale: number; format: string;
  type: RestrictionType; options: FieldOption[]; required: boolean; requiredLocked: boolean;
  editable: boolean; reason: string; requirements: string; configured?: FieldRule;
  displayed?: boolean;
}
export interface EffectiveFields { tableKey: string; version: number; writeVersion?: number; fields: MaintainedField[]; installed: boolean; filterOptions?: Record<string, string[]> }
export const saveTableSettings = (tableKey: string, version: number, fields: MaintainedField[]) =>
  request.post('/crm/tableSettings', { tableKey, version, fields });

/** 业务页的增量配置读取失败不产生新提示；服务端仍阻止过期规则提交。 */
export async function readEffectiveFields(tableKey: string): Promise<EffectiveFields | undefined> {
  try {
    const token = localStorage.getItem('token');
    const response = await fetch(`/api/crm/tableSettings/effective?tableKey=${encodeURIComponent(tableKey)}`, {
      headers: token ? { Authorization: `Bearer ${token}` } : {},
    });
    if (!response.ok) return undefined;
    const result = await response.json();
    return result.code === 200 ? result.data : undefined;
  } catch { return undefined; }
}

/** 提示直接复用服务端周提交规则，不加入保存校验；取消旧请求，忽略过期响应。 */
export function watchWeeklyRequiredFields(
  tableKey: string | undefined,
  form: { getFieldsValue: () => Record<string, unknown>; __subscribe: (listener: () => void) => () => void },
  record: Record<string, unknown> | undefined,
  update: (fields: Set<string>) => void,
) {
  update(new Set());
  if (!tableKey) return () => {};
  let generation = 0;
  let timer: ReturnType<typeof setTimeout>;
  let pending: AbortController | undefined;
  const refresh = () => {
    const current = ++generation;
    clearTimeout(timer);
    pending?.abort();
    timer = setTimeout(async () => {
      const controller = new AbortController();
      pending = controller;
      const values = Object.fromEntries(Object.entries({ ...record, ...form.getFieldsValue() }).map(([key, value]) =>
        [key, dayjs.isDayjs(value) || value instanceof Date ? dayjs(value).format('YYYY-MM-DD') : value]));
      try {
        const result = await request.post<unknown, { data?: unknown }>('/crm/tableSettings/weeklyRequired',
          { tableKey, values }, { signal: controller.signal });
        if (current === generation && Array.isArray(result.data))
          update(new Set(result.data.filter((key: unknown): key is string => typeof key === 'string')));
      } catch { /* 原有保存与提交仍独立执行各自校验。 */ }
    }, 200);
  };
  const unsubscribe = form.__subscribe(refresh);
  refresh();
  return () => { generation++; clearTimeout(timer); pending?.abort(); unsubscribe(); };
}
