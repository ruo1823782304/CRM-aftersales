import { ISSUE_ANOMALY_OPTIONS } from '../Issue/anomalyOptions';

/** 异常统计卡片各模块路由（跳转目标异常页） */
export const ANOMALY_ROUTE: Record<string, string> = {
  contract: '/contract/anomaly',
  invoice: '/invoice/anomaly',
  payment: '/payment/anomaly',
  issue: '/issue/anomaly',
  patch: '/patch/anomaly',
  service: '/care/anomaly',
  handover: '/handover/anomaly',
};

export const ANOMALY_MODULE_LABEL: Record<string, string> = {
  contract: '新签',
  invoice: '开票',
  payment: '回款',
  issue: '售后问题',
  patch: '补丁推送',
  service: '客户服务',
  handover: '结项转售后',
};

/** 等级 → 具体分类（固定顺序，与异常页 ANOMALY_DETAIL_MAP / 后端存库口径一致） */
export interface LevelGroup {
  category: string;
  details: string[];
}

export const CONTRACT_TAXONOMY: LevelGroup[] = [
  { category: '一类', details: ['不能应签尽签', '超期2个月未签署', '实际签署金额低于预测金额', '预售已到期'] },
  { category: '二类', details: ['已超期但未超过2个月', '没有按照90/60/30/0期限跟进且提醒后第二周仍未完成'] },
  { category: '三类', details: ['没有按照90/60/30/0的期限跟进新签任务', '已超期但客户流程较长已签署预售'] },
];

export const INVOICE_TAXONOMY: LevelGroup[] = [
  { category: '一类', details: ['已超期且未开出发票', '变更次数≥3次', '变更累计天数≥180天'] },
  { category: '二类', details: ['到期前一周且需要变更开票', '已超期但实际是系统问题导致'] },
];

export const PAYMENT_TAXONOMY: LevelGroup[] = [
  { category: '一类', details: ['已超期且未回款', '变更次数≥3次', '变更累计天数≥180天'] },
  { category: '二类', details: ['到期前一周且需要变更回款', '已超期但实际是系统问题导致'] },
];

export const PATCH_TAXONOMY: LevelGroup[] = [
  { category: '一类', details: ['建议更新日期截止前仍未推送补丁'] },
  { category: '二类', details: ['通知补丁推送当周未推送', '补丁推送但未跟客户二次确认'] },
];

/** 售后问题：仅按 具体分类(异常情况) 分组，无等级 */
export const ISSUE_SITUATIONS: string[] = [...ISSUE_ANOMALY_OPTIONS, '无问题'];

/** 动态补充未知分类后，仍保证“无问题”位于分类末尾、汇总之前。 */
export function moveNoProblemLast(values: string[]): string[] {
  return [...values.filter((value) => value !== '无问题'), ...values.filter((value) => value === '无问题')];
}

/** 客户服务：服务类型 × 等级（生成时自动分类为 一级/二级） */
export const SERVICE_TYPES = ['回访', '巡检', '问题追踪记录表', '服务报告'];
export const SERVICE_LEVELS = ['一级', '二级'];

/** 结项转售后：仅按 异常情况 分组，无等级 */
export const HANDOVER_SITUATIONS: string[] = ['已打回', '超期未处理'];

/** 未分类兜底行标识 */
export const UNCLASSIFIED = '未分类';
