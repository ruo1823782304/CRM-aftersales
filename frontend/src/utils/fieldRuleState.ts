/** 不依赖 React/API，避免请求工具与页面配置形成循环依赖。未启用时没有附加行为。 */
const states = new Map<string, { version: number; enumFields: string[]; validate: (payload: Record<string, unknown>) => string | undefined }>();

export function setFieldRuleRequestState(api: string, version: number, validate: (payload: Record<string, unknown>) => string | undefined, enumFields: string[] = []) {
  if (version > 0) states.set(api, { version, validate, enumFields });
  else states.delete(api);
}

export function fieldRuleRequestState(url?: string) {
  if (!url) return undefined;
  for (const [api, state] of states) if (url === api || url.startsWith(`${api}/`)) return state;
  return undefined;
}
