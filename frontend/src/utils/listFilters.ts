/** Legacy page states store scalar filters as strings; JSON preserves commas in option values. */
export function filterValues(value: unknown): string[] {
  if (Array.isArray(value)) return value.map(String);
  if (value == null || value === '') return [];
  if (typeof value === 'string' && value.startsWith('[')) {
    try { const values = JSON.parse(value); if (Array.isArray(values)) return values.map(String); } catch { /* scalar */ }
  }
  return [String(value)];
}

export const ALL_FILTER_VALUE = '__crm_all_filter_values__';
export const DEFAULT_FOCUS = ['已超期', '2周', '4周', '6周', '60天内', '90天内'];
export const DEFAULT_CHANGE_STATUS = ['待提交', '待审批'];
export const defaultListScope = (role: string) => ['manager', 'director', 'admin', 'sysadmin', 'data_entry'].includes(role) ? 'all' : 'self';
export const defaultManagerFilter = (permission: {
  roleLevel: string; currentUserId?: number | null; moduleWritableUserIds?: Record<string, number[]>;
}) => {
  const delegated = permission.moduleWritableUserIds?.contract ?? [];
  return permission.currentUserId != null && (defaultListScope(permission.roleLevel) === 'self' || delegated.length)
    ? [...new Set([permission.currentUserId, ...delegated])].join(',') : 'all';
};
let defaultScope = 'self';
export const setListFilterRole = (role: string, manager?: string) => {
  defaultScope = manager == null ? defaultListScope(role) : manager === 'all' ? 'all' : `user:${manager}`;
};
export const selectedFilterValues = (value: unknown, options: { value: unknown; disabled?: boolean }[]) => {
  const values = filterValues(value);
  return values.includes(ALL_FILTER_VALUE)
    ? [...new Set(options.filter(option => !option.disabled && option.value != null && option.value !== '' && option.value !== ALL_FILTER_VALUE).map(option => String(option.value)))]
    : values;
};

const enumFields = new Set(('focus paymentType needChange anomalyCategory anomalyDetail anomalySituation starred updated patchPushStatus '
  + 'serviceType customerGrade serviceYear planYear taskStatus flowStatus adjustType focusType maintainType '
  + 'customerLevel isPaidModule followUpStatuses statusCategory promotionType followStatus status issueStatus bidYear completeStatus '
  + 'originalUsage usageStatus signedLastYear forecastStatus maintainType signMonth invoiceMonth differenceReason businessStatus category todoStatus').split(' '));

/** Use the existing exact column-filter query, leaving text input and write payloads untouched. */
export function listFilterParams(params: Record<string, any>, configuredEnums: string[] = []) {
  const next = { ...params };
  if (next['params[dataScope]'] === 'user:all') next['params[dataScope]'] = 'all';
  if (!next['params[dataScope]'] && !next.params?.dataScope && !next.ids) next['params[dataScope]'] = defaultScope;
  const columns = JSON.parse(next.listFilters || '{}');
  for (const [key, value] of Object.entries(next)) {
    if (!enumFields.has(key) && !configuredEnums.includes(key)) continue;
    const values = filterValues(value);
    if (Array.isArray(value) || (typeof value === 'string' && value.startsWith('['))) {
      delete next[key];
      if (values.length) columns[key === 'followUpStatuses' ? 'followUpStatus' : key] = values;
    }
  }
  if (Object.keys(columns).length) next.listFilters = JSON.stringify(columns);
  return next;
}
