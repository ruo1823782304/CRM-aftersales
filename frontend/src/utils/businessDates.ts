import dayjs from 'dayjs';
import utc from 'dayjs/plugin/utc';

dayjs.extend(utc);

const fieldKey = (key: string) => key.replace(/_/g, '').toLowerCase();

// 来自字段目录、已完成/预测模板及下钻接口的明确日期字段；创建/修改等审计时间保留精度。
const DATE_FIELDS = new Set([
  'signDate', 'maintainStart', 'maintainEnd', 'presaleExpireDate', 'expectedChangeTime',
  'invoiceDueDate', 'expectedInvoiceTime', 'firstInvoiceTime', 'currentTime', 'changedTime', 'approvalTime',
  'expectedPaymentTime', 'paymentDueDate', 'firstPaymentTime', 'invoiceTime', 'firstSigningTime',
  'submitTime', 'registerTime', 'closeTime', 'resolveTime', 'patchNotifyTime', 'patchPushTime',
  'suggestUpdateTime', 'customerUpdateTime', 'deadlineDate', 'expectedCompletionTime', 'completionTime', 'dispatchDate',
  'flowArriveTime', 'flowHandleTime', 'beforeConfirmDate', 'afterConfirmDate', 'maintainStartTime', 'maintainEndTime',
  'notificationDate', 'expectedCompletionDate', 'expectedChangeDate', 'stakeDate', 'returnDate',
  'fiveStakeDate', 'fiveStakeReviewDate', 'stageDeadline', 'decisionMakerStakeDate', 'competitorStakeDate', 'higherPricePlanStakeDate', 'winningPlanStakeDate', 'influenceDecisionMakerStakeDate', 'leadConfirmationDate', 'bidDate', 'contractSignDate',
  'expectedDate', 'plannedActionDate', 'actualCompleteDate', 'expectedSignDate', 'expectedBidResultDate', 'date', 'applyTime', 'deadline',
  'invoiceDate', 'paymentDate', 'latestSignDate', 'latestBusinessDate', 'dispatchedAt',
  '预计签署时间', '预计投果时间', '维护开始时间', '维护结束时间', '预售到期时间', '预计变更时间', '应开票时间', '预计开票时间',
  '第一次应开票时间（自动计算）', '第一次应开票时间', '当前系统时间', '变更后时间', '审批时间',
  '预计回款时间', '应回款时间', '第一次应回款时间（自动计算）', '第一次应回款时间', '开票时间',
  '首次签合截止日期', '当前签合截止日期', '提出时间', '登记时间', '关闭时间', '解决时间',
  '补丁通知时间', '补丁推送时间', '建议更新时间', '客户更新时间', '截止日期', '预计完成时间', '完成时间', '下发日期',
  '流程到达时间', '流程处理时间', '调整前_确认日期', '调整后_确认日期', '通知时间', '应完成时间',
  '截止时间', '首次截止时间', '当前截止时间', '搞清核心决策人打桩日期', '搞清最主要竞争对手打桩日期', '谋定更高价格方案打桩日期', '谋定中标方案打桩日期', '拿谋定方案去影响核心决策人打桩日期',
  '打桩日期', '回传日期', '五个桩子打桩日期', '五个桩子review日期', '确认线索日期', '中标日期',
  '合同签署日期', '预计行动日期', '实际完成日期', '签署时间', '合同签署时间', '维护开始日期', '维护结束日期',
  'ERP登记日期', '签署日期（原件提交）', '立项时间', '免费维护到期日', '配置项预期达成日期', '配置项实际达成日期',
  '原始应开票时间', '实开票时间', '送达日期', '实回款时间', '年度日期', '年底时间', '开始日期', '结束日期',
  '最新签署日期', '最新业务日期', '实开票日期', '实回款日期', '调整后确认日期',
].map(fieldKey));

export const isBusinessDateField = (key: unknown) => typeof key === 'string' && DATE_FIELDS.has(fieldKey(key));

export function formatBusinessDate<T>(value: T): T | string {
  if (value == null || value === '' || !['string', 'number'].includes(typeof value) && !(value instanceof Date)) return value;
  const parsed = dayjs(value as string | number | Date);
  if (!parsed.isValid()) return value;
  const zoned = value instanceof Date || typeof value === 'number' || /(?:Z|[+-]\d{2}:?\d{2})$/i.test(String(value));
  return (zoned ? parsed.utcOffset(8) : parsed).format('YYYY-MM-DD');
}

// 仅当前业务表单使用；查询条件及已完成实绩不限制历史日期。
export const EXPECTED_DATE_FIELDS = new Set(['signDate', 'expectedInvoiceTime', 'expectedPaymentTime',
  'expectedChangeTime', 'expectedSignDate', 'expectedBidResultDate', 'expectedCompletionTime', 'plannedActionDate']);

export function isPastBusinessDate(value: unknown, now: Date = new Date()): boolean {
  if (value == null || value === '') return false;
  const date = dayjs(value as string | Date);
  return date.isValid() && date.format('YYYY-MM-DD') < dayjs(now).utcOffset(8).format('YYYY-MM-DD');
}
