import type { SortQuery } from '../hooks/useRecordSort';
import request from '../utils/request';

export interface LeadContract {
  contractNo: string;
  customer: string;
  product: string;
}

export type LeadFollowUpStatus = '线索放弃' | '中标未签署合同' | '中标已签署合同' | '跟进中';

export interface BusinessLeadRecord {
  id: number;
  leaderSummaryRead?: boolean;
  leaderSummaryVersion?: string;
  leaderSummaries?: Record<string, {
    userId: number; userName: string; roleLevel: string; modifiedAt: string;
    revision?: number;
    changes: Array<{ field: string; label: string; before: string | null; after: string | null }>;
  }>;
  customerNature?: string;
  promotionProduct?: string;
  leadDisposition?: string;
  followUpStatus?: LeadFollowUpStatus;
  outputAmount?: number;
  contractSigned?: string;
  contractNo?: string;
  expectedSignDate?: string;
  expectedBidResultDate?: string;
  contractCustomer?: string;
  contractProduct?: string;
  bidLinked?: boolean;
  contractNeedsReview?: boolean;
  expectedCompletionDate?: string;
  cycleDays?: number;
  needChange?: string;
  generateChange?: string;
  currentStage?: string;
  stakeDate?: string;
  changeType?: '投标变更' | '签合变更';
  stageRemainingDays?: number;
  stageDeadline?: string;
  groupChatReturned?: string;
  returnDate?: string;
  decisionMakerStakeDate?: string;
  competitorStakeDate?: string;
  higherPricePlanStakeDate?: string;
  winningPlanStakeDate?: string;
  influenceDecisionMakerStakeDate?: string;
  customerHasBudget?: string;
  ourCompanyIsIntendedVendor?: string;
  projectHasHandshake?: string;
  statusCategory?: string;
  followUpDescription?: string;
  customerName?: string;
  leadName?: string;
  leadConfirmationDate?: string;
  businessOwner?: string;
  customerRelationOwner?: string;
  responsibleUserId?: number;
  responsibleUserIds?: string;
  leadNumber?: string;
  createTime?: string;
  updateTime?: string;
}

export interface BusinessLeadQuery extends SortQuery {
  followUpStatuses?: string;
  leadDisposition?: string;
  customerName?: string;
  customerRelationOwner?: string;
  leadNumber?: string;
  statusCategory?: string;
  'params[dataScope]'?: string;
  pageNum?: number;
  pageSize?: number;
}

export const listBusinessLeads = (params: BusinessLeadQuery) =>
  request.get<any, { rows: BusinessLeadRecord[]; total: number }>('/crm/businessLead/list', { params });

export const markLeaderSummaryRead = (id: number, version: string) =>
  request.post(`/crm/businessLead/${id}/leaderSummary/read`, { version });

export const searchLeadContracts = (keyword: string) =>
  request.get<any, { data: LeadContract[] }>('/crm/businessLead/completedContracts', { params: { keyword } });

export const updateBusinessLead = (data: Partial<BusinessLeadRecord>) =>
  request.put<any, { data: { missingBid: boolean } }>('/crm/businessLead', data);

export const addBusinessLead = (data: Partial<BusinessLeadRecord>) =>
  request.post<any, { data: { missingBid: boolean } }>('/crm/businessLead', data);

export const deleteBusinessLeads = (ids: number[]) =>
  request.delete(`/crm/businessLead/${ids.join(',')}`);

export const exportBusinessLeads = (params: BusinessLeadQuery, ids?: number[]) =>
  request.get('/crm/businessLead/export', {
    params: ids?.length ? { ...params, ids: ids.join(',') } : params,
    responseType: 'blob',
  });

export const downloadBusinessLeadTemplate = () =>
  request.get('/crm/businessLead/importTemplate', { responseType: 'blob' });

export const importBusinessLeads = (data: FormData) =>
  request.post<any, any>('/crm/businessLead/importData', data, {
    headers: { 'Content-Type': 'multipart/form-data' }, timeout: 300000,
  });

export const BUSINESS_LEAD_STAKES = [
  { key: 'decisionMakerStakeDate', label: '搞清核心决策人' },
  { key: 'competitorStakeDate', label: '搞清最主要竞争对手' },
  { key: 'higherPricePlanStakeDate', label: '谋定更高价格方案' },
  { key: 'winningPlanStakeDate', label: '谋定中标方案' },
  { key: 'influenceDecisionMakerStakeDate', label: '拿谋定方案去影响核心决策人' },
] as const;
