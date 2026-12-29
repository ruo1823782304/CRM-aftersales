import request from '../utils/request';

export interface ShortGoal {
  content: string;
  startDate: string | null;
  endDate: string | null;
  completed: boolean;
  delayed: boolean;
  continued?: boolean;
  submittable: boolean;
  delayKey?: string;
}
export interface GoalWeek { start: string; end: string; label: string }
export interface ShortGoalHistoryWeek { week: GoalWeek; goals: ShortGoal[] }
export interface ShortGoalBoard {
  week: GoalWeek;
  nextWeek: GoalWeek;
  currentWeekStart: string;
  ownerId: number;
  revision: number;
  editable: boolean;
  submitted: boolean;
  current: ShortGoal[];
  next: ShortGoal[];
}
export interface ShortGoalOptions {
  currentWeekStart: string;
  currentUserId: number;
  weeks: GoalWeek[];
  owners: { userId: number; nickName: string }[];
}
export const getShortGoalOptions = (year?: number) =>
  request.get<any, { data: ShortGoalOptions }>('/crm/shortGoal/options', { params: { year } });
export const getShortGoalWeek = (weekStart: string, ownerId?: number) =>
  request.get<any, { data: ShortGoalBoard }>('/crm/shortGoal/week', { params: { weekStart, ownerId } });
export const getShortGoalHistory = (ownerId?: number) =>
  request.get<any, { data: ShortGoalHistoryWeek[] }>('/crm/shortGoal/history', { params: { ownerId } });
export const saveShortGoalWeek = (data: { weekStart: string; revision: number; current: ShortGoal[]; next: ShortGoal[] }) =>
  request.put<any, { data: ShortGoalBoard }>('/crm/shortGoal', data);
export const exportShortGoalWeek = (weekStart: string, ownerId: number) =>
  request.get<unknown, Blob>('/crm/shortGoal/export', { params: { weekStart, ownerId }, responseType: 'blob' });
