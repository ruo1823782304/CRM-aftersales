import request from '../utils/request';

/** Card 1: 已完成汇总数据 */
export const getCompletedStats = () =>
  request.get('/crm/dashboard/completedStats');

/** 新签统计 */
export const getContractStats = (year?: number) =>
  request.get('/crm/dashboard/contractStats', { params: { year } });

/** 开票统计 */
export const getInvoiceStats = (year?: number) =>
  request.get('/crm/dashboard/invoiceStats', { params: { year } });

/** 回款统计 */
export const getPaymentStats = (year?: number) =>
  request.get('/crm/dashboard/paymentStats', { params: { year } });

/** 售后问题统计 */
export const getIssueStats = () =>
  request.get('/crm/dashboard/issueStats');

/** 补丁推送统计 */
export const getPatchStats = (year?: number) =>
  request.get('/crm/dashboard/patchStats', { params: { year } });

/** 客户服务统计 */
export const getServiceStats = (year?: number) =>
  request.get('/crm/dashboard/serviceStats', { params: { year } });

/** 结项转售后统计 */
export const getHandoverStats = (year?: number) =>
  request.get('/crm/dashboard/handoverStats', { params: { year } });

/** 摸家底统计 */
export const getMojiadiStats = () =>
  request.get('/crm/dashboard/mojiadiStats');

/** 环比同比趋势数据 */
export const getAnomalyTrend = (module: string, months?: number) =>
  request.get('/crm/dashboard/anomalyTrend', { params: { module, months } });

/** 异常统计卡片：按 等级×具体分类 分组 */
export const getAnomalyStats = (module: string) =>
  request.get('/crm/dashboard/anomalyStats', { params: { module } });

/** Card 3: 开票变更统计 */
export const getInvoiceChangeStats = () =>
  request.get('/crm/dashboard/invoiceChangeStats');

/** Card 3: 回款变更统计 */
export const getPaymentChangeStats = () =>
  request.get('/crm/dashboard/paymentChangeStats');
