export interface ValidationRow { label: string; issues: string[] }
export interface ValidationNotice {
  title: string;
  rows: ValidationRow[];
  description?: string;
  warning?: boolean;
  confirm?: () => Promise<unknown>;
  exportName?: string;
}

export function validationNoticeCsv(rows: ValidationRow[]) {
  const cell = (value: string) => `"${(/^[\s\uFEFF]*[=+\-@]/.test(value) ? "'" : '') + value.replace(/"/g, '""')}"`;
  return '\uFEFF' + [['数据位置', '错误原因'], ...rows.flatMap(row => row.issues.map(issue => [row.label, issue]))]
    .map(row => row.map(cell).join(',')).join('\r\n');
}

export function exportValidationNotice(notice: ValidationNotice) {
  const url = URL.createObjectURL(new Blob([validationNoticeCsv(notice.rows)], { type: 'text/csv;charset=utf-8' }));
  const link = document.createElement('a');
  link.href = url; link.download = notice.exportName || '导入错误明细.csv'; link.click();
  URL.revokeObjectURL(url);
}

export const VALIDATION_NOTICE_EVENT = 'crm-data-validation-notice';
let pageVersion = 0;
export const validationNoticePage = () => pageVersion;
export function clearValidationNotice() {
  pageVersion++;
  window.dispatchEvent(new CustomEvent(VALIDATION_NOTICE_EVENT, { detail: null }));
}
export function showValidationNotice(notice: ValidationNotice, page = pageVersion) {
  if (page === pageVersion) window.dispatchEvent(new CustomEvent(VALIDATION_NOTICE_EVENT, { detail: notice }));
}

// 系统异常沿用原提示；仅将提交和导入的数据校验交给可固定提示。
export const isSystemError = (message: string) => /联系.{0,8}管理员|SQL|Exception|\b[\w$.]+Error\b|Error querying|###|bad grammar|Unknown column|nested|NullPointer|stacktrace|ORA-|at com\.|at java\.|(?:程序|系统|服务|后台|未知)(?:异常|错误)|服务器|网络|超时|权限|登录|token/i.test(message);
export const isImportRequest = (url = '') => /\/(?:crm|system)\/[^?]*\/import(?!Template)[^/?]*(?:\?|$)/i.test(url);
export const isValidationRequest = (url = '') => url === '/crm/weekly/submit' || isImportRequest(url);

export function validationRows(message: string): ValidationRow[] {
  const text = message.replace(/<br\s*\/?\s*>/gi, '\n').trim();
  const prefix = text.match(/^(.*?)本周数据存在\d+条错误，无法提交：/)?.[1] || '';
  // 兼容升级前用分号拼接的周提交错误，新接口每条记录单独一行。
  return text.replace(/^.*?本周数据存在\d+条错误，无法提交：\s*/, '')
    .split(text.includes('\n') ? /\r?\n(?=\d+[.、]|第\s*\d+\s*行)/ : /；(?=\d+\.)/).filter(Boolean).map((line, index) => {
      const value = line.replace(/^\d+[.、]\s*/, '').trim();
      const match = value.match(/^(.*?\])[:：]\s*([\s\S]*)$/);
      return { label: prefix + (match?.[1] || `数据 ${index + 1}`), issues: [match?.[2] || value] };
    });
}

export function importValidationRows(details: any[]): ValidationRow[] {
  const rows = new Map<string, ValidationRow>();
  details.forEach((detail, index) => {
    const sheet = detail.sheetName || detail.sheet || '';
    const label = `${sheet ? `${sheet} · ` : ''}${detail.row != null ? `第 ${detail.row} 行` : `数据 ${index + 1}`}`;
    const key = detail.row != null ? `${sheet}:${detail.row}` : `item:${index}`;
    const row = rows.get(key) || { label, issues: [] };
    const message = String(detail.msg || detail.message || '数据校验未通过');
    if (!row.issues.includes(message)) row.issues.push(message);
    rows.set(key, row);
  });
  return [...rows.values()];
}

export function showValidationFailure(url: string | undefined, message: string, data?: any, page?: number) {
  const importDetails = url?.split('?')[0] === '/crm/signForecast/importData' && data?.validationFailure === true;
  if (!isValidationRequest(url) || !importDetails && isSystemError(message)) return false;
  const details = Array.isArray(data) ? data : Array.isArray(data?.failDetails) ? data.failDetails : undefined;
  if (!importDetails && Array.isArray(details) && details.some(row => isSystemError(String(row.msg || row.message || '')))) return false;
  if (!details?.length && !/本周数据存在|校验|缺少|必填|不能为空|未填写|至少|目标|模板|格式|表样|第\s*\d+\s*行|重复|不能早于|日期无效|客户管理|未找到线索|账号不存在|匹配到多个|只能填写|内容过长|超出系统允许范围/.test(message)) return false;
  const weekly = url === '/crm/weekly/submit';
  showValidationNotice({ title: weekly ? '本周数据校验未通过，尚未提交' : '导入数据校验未通过',
    description: details?.length ? message : undefined,
    exportName: url?.split('?')[0] === '/crm/signForecast/importData' && details?.length ? '新签预测导入错误明细.csv' : undefined,
    rows: details?.length ? importValidationRows(details) : validationRows(message) }, page);
  return true;
}

export function showImportValidationResult(url: string | undefined, result: any, page?: number) {
  if (!isImportRequest(url) || !result || typeof result !== 'object') return false;
  if (Array.isArray(result.formulaErrors) && result.formulaErrors.length) {
    showValidationNotice({ title: `导入完成：发现 ${result.formulaErrorCount} 个公式错误单元格`, warning: true,
      description: `这些单元格已按空值导入，请回到 Excel 修正公式。${result.formulaErrorTruncated ? `当前返回前 ${result.formulaErrors.length} 个单元格的定位信息。` : ''}`,
      rows: importValidationRows(result.formulaErrors.map((cell: any) => ({ ...cell,
        row: cell.row ?? cell.cell?.match(/\d+$/)?.[0], msg: `${cell.cell} · ${cell.columnName}：${cell.errorValue}` }))),
    }, page);
    return true;
  }
  const details = result.failDetails;
  if (!Array.isArray(details) || !details.length || details.some(row => isSystemError(String(row.msg || '')))) return false;
  const skipped = Number(result.skipCount || 0);
  showValidationNotice({ title: `导入完成：成功 ${result.successCount || 0} 条，失败 ${result.failCount || details.length} 条`,
    rows: importValidationRows(details),
    description: skipped ? `跳过 ${skipped} 条。${result.skipSummary || '已保留原数据'}${result.skipDetails?.length ? `：${result.skipDetails.join('、')}` : ''}` : undefined }, page);
  return true;
}
