import request from '../utils/request';
import { clearValidationNotice, showValidationNotice, validationNoticePage } from '../utils/dataValidationNotice';

/** 获取提交进度矩阵 */
export const getMatrix = (weekKey?: string) =>
  request.get<any, { data: any[] }>('/crm/weekly/matrix', { params: { weekKey } });

/** 获取各模块汇总统计 */
export const getModuleSummary = (weekKey?: string) =>
  request.get<any, { data: any[] }>('/crm/weekly/moduleSummary', { params: { weekKey } });

/** 获取趋势数据 */
export const getTrend = (weeks = 12) =>
  request.get<any, { data: any[] }>('/crm/weekly/trend', { params: { weeks } });

/** 获取下属列表 */
export const getSubordinates = () =>
  request.get<any, { data: any[] }>('/crm/weekly/subordinates');

/** 获取当前周标识 */
export const getCurrentWeek = () =>
  request.get<any, { data: string }>('/crm/weekly/currentWeek');

/** 获取当前用户指定模块的本周提交状态 */
export const getSubmitStatus = (moduleType: string) =>
  request.get<any, { data: { weekKey: string; submitted: boolean } }>('/crm/weekly/submitStatus', { params: { moduleType } });

/** 提交本周数据（按模块），提交后周报矩阵该格置绿 */
export interface WeeklySubmissionResult {
  submitted: boolean;
  needsConfirmation: boolean;
  confirmationToken?: string;
  message?: string;
  reminders?: Array<{ id: number; publicationName: string; customerName: string; productName: string; followStatus?: string; message?: string }>;
}
export const submitWeek = async (moduleType: string, confirmationToken?: string, goalVersion?: { weekStart: string; revision: number }): Promise<{ data: WeeklySubmissionResult }> => {
  const page = validationNoticePage();
  const response = await request.post<any, { data: WeeklySubmissionResult }>('/crm/weekly/submit', null, { params: { moduleType, confirmationToken, ...goalVersion } });
  const { data } = response;
  if (data.needsConfirmation) {
    showValidationNotice({ title: data.message || '请核对数据后再次确认', warning: true,
      description: '本次尚未提交。请核对或修改以下数据，再点击“核对后确认提交”；也可继续编辑后重新提交。',
      rows: (data.reminders || []).map(row => ({ label: [row.publicationName, row.customerName, row.productName].filter(Boolean).join(' / '),
        issues: [row.message || `${row.followStatus}：进度很久没更新了，请确认跟进情况`] })),
      confirm: async () => {
        if (page !== validationNoticePage()) return;
        await submitWeek(moduleType, data.confirmationToken, goalVersion);
      },
    }, page);
  } else if (data.submitted && page === validationNoticePage()) {
    clearValidationNotice();
    window.dispatchEvent(new CustomEvent('crm-weekly-submitted', { detail: moduleType }));
  }
  return response;
};
