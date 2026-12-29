package com.ruoyi.system.service;

import java.util.List;
import java.util.Map;

/**
 * 首页看板Service接口
 */
public interface ICrmDashboardService
{
    /**
     * Card 1: 已完成统计 - 按数据中人员归属统计
     * @param dataScope null=全部, "1"=全部, "4"=本部门及以下, "5"=仅本人
     * @param nickName 当前用户姓名
     * @param deptId 当前用户部门ID
     */
    Map<String, Object> getCompletedStats(String dataScope, String nickName, Long deptId);

    /** Card 1: 已完成透视数据 */
    List<Map<String, Object>> getCompletedPivotData(String sheetType, String month, String responsible, String customerName);

    List<Map<String, Object>> getSigningForecastRows(String kind, Map<String, String> filters);

    /** 首页本月预测与下钻共用预测填报当月明细。 */
    List<Map<String, Object>> getMonthlyForecastRows(String module, Map<String, String> filters);

    /** 新签统计 */
    default Map<String, Object> getContractStats(int year) { return getContractStats(year, null); }

    Map<String, Object> getContractStats(int year, String focusRanges);

    /** 开票统计 */
    Map<String, Object> getInvoiceStats(int year);

    /** 回款统计 */
    Map<String, Object> getPaymentStats(int year);

    /** 售后问题统计 */
    Map<String, Object> getIssueStats();

    /** 补丁推送统计 */
    Map<String, Object> getPatchStats(int year);

    /** 客户服务统计 */
    Map<String, Object> getServiceStats(int year);

    /** 结项转售后统计 */
    Map<String, Object> getHandoverStats(int year);

    /** 摸家底统计 */
    Map<String, Object> getMojiadiStats();

    List<Map<String, Object>> getMojiadiAdjustmentStats(String manager, String customerName);

    /** 线索跟进统计 */
    Map<String, Object> getBusinessLeadStats();

    /** 中标信息统计 */
    Map<String, Object> getBidInfoStats();

    /** 商务推广统计 */
    default Map<String, Object> getBusinessPromotionStats(boolean byPublication) { return getBusinessPromotionStats(byPublication, null); }
    Map<String, Object> getBusinessPromotionStats(boolean byPublication, String promotionType);

    /** 异常趋势数据 */
    List<Map<String, Object>> getAnomalyTrend(String module, int months);

    /** 异常统计卡片：按 等级×具体分类 分组 */
    Map<String, Object> getAnomalyStats(String module);

    /** 开票变更统计（Card 3） */
    Map<String, Object> getInvoiceChangeStats();

    /** 回款变更统计（Card 3） */
    Map<String, Object> getPaymentChangeStats();
}
