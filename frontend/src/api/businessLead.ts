import request from '../utils/request';

export interface BusinessLeadRecord {
  id: number;
  customerNature?: string;
  promotionProduct?: string;
  expectedOutputAmount?: number;
  expectedCompletionDate?: string;
  cycleDays?: number;
  needChange?: string;
  expectedChangeDate?: string;
  changeCount?: number;
  anomalyReason?: string;
  currentStage?: string;
  stakeDate?: string;
  stakeStatus?: string;
  groupChatReturned?: string;
  returnDate?: string;
  fiveStakeExecution?: string;
  fiveStakeDate?: string;
  fiveStakeReviewDate?: string;
  statusCategory?: string;
  followUpDescription?: string;
  leadStatus?: string;
  leadType?: string;
  leadCategory?: string;
  customerName?: string;
  leadRegion?: string;
  businessDirection?: string;
  businessLine?: string;
  leadDescription?: string;
  productInfo?: string;
  leadName?: string;
  registrationDate?: string;
  ourParticipants?: string;
  externalParticipants?: string;
  externalParticipantTitles?: string;
  externalContact?: string;
  leadConfirmationDate?: string;
  discoveryScenario?: string;
  expectedProjectDirector?: string;
  feedbackInfo?: string;
  registrant?: string;
  projectApprovalDate?: string;
  businessOwner?: string;
  customerRelationOwner?: string;
  responsibleUserId?: number;
  responsibleUserIds?: string;
  bidFlag?: string;
  currentStakeNumber?: string;
  leadNumber?: string;
  freezeDeadline?: string;
  feedbackFrequency?: string;
  followUpPlan?: string;
  createTime?: string;
  updateTime?: string;
}

export interface BusinessLeadQuery {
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

export const updateBusinessLead = (data: Partial<BusinessLeadRecord>) =>
  request.put('/crm/businessLead', data);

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
