import { exportTableToCsv, type CsvCol } from './exportTable';

export function exportContractCsv(title: string, columns: CsvCol[], rows: any[]) {
  return exportTableToCsv(title, columns, rows);
}

export const contractRangeLabel = (filters: Record<string, unknown> = {}) => Object.entries(filters)
  .filter(([key, value]) => key !== 'dashboardScopeLabel' && value != null && value !== '')
  .map(([key, value]) => `${({ dashboardDeptId: '部门ID', dashboardUserId: '人员ID', dashboardKeyword: '搜索',
    focusRanges: '关注档位', focus: '关注区间', period: '期间', category: '分类', yearMonth: '月份',
    forecastStatus: '完成状态', amountChangeDirection: '金额变更方向', drillField: '分类字段', drillValue: '分类值',
    anomalyCategory: '问题等级', anomalyDetail: '异常分类', year: '年份', datedOnly: '仅含签署日期', focusPresent: '仅含非空关注标识',
    serviceType: '服务类型', taskMetric: '任务口径', managerMetric: '责任人任务口径', planYear: '计划年度', manager: '责任人',
    status: '状态', cohort: '问题留存性质', pushStatus: '推送状态', patchVersion: '补丁版本', productModule: '产品模块', customerName: '客户',
    needChange: '是否需要变更', legacyStatus: '存量旧状态', showCounts: '问题数量摘要' } as Record<string, string>)[key] || key}：${({ nextWeek: '下周', month: '本月', week: '本周', quarter: '本季', year: '本年', union: '期间并集', thisWeek: '本周', biWeek: '双周', thisMonth: '本月', thisYear: '本年', lastYearSamePeriod: '去年同期', category: '业务分类', focus: '关注档位', responsible: '责任人', customerName: '客户', productName: '产品', productModule: '产品模块', true: '是',
      primaryResponsible: '首要责任人', serviceManager: '客服经理', status: '状态', retainNature: '问题留存性质', serviceType: '服务类型', patchVersion: '补丁版本', pushStatusLabel: '推送状态',
      expected: '应完成', completed: '已完成', done: '已完成', pending: '待完成', overdue: '超期待完成', backlog: '历史积压',
      nextWeekForecast: '下周预测', nextMonthForecast: '下月预测', quarterForecast: '本季预测', pushed: '已推送', not_pushed: '未推送' } as Record<string, string>)[String(value)] || value}`)
  .join('；') || '当前角色授权范围';

