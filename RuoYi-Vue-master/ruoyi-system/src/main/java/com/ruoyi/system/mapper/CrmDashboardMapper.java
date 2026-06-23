package com.ruoyi.system.mapper;

import java.util.List;
import java.util.Map;
import org.apache.ibatis.annotations.Param;

/**
 * 首页看板数据Mapper
 * 所有模块统计方法都接收 Map 参数，其中包含：
 *   - year/months: 时间范围
 *   - userIds: 可见的负责人 userId 列表（null=管理员，不过滤）
 *   - names:   兼容无 user_id 的旧数据，负责人昵称列表
 */
public interface CrmDashboardMapper
{
    // ===== 新签统计 =====

    List<Map<String, Object>> selectContractForecast(Map<String, Object> params);

    List<Map<String, Object>> selectContractForecastProgress(Map<String, Object> params);

    /** 已完成与预测分析：在已完成范围内按合同字段「签署金额变更方向」分组（含客户数/产品数/预测/实际/差异） */
    List<Map<String, Object>> selectContractGrowthByDirection(Map<String, Object> params);

    List<Map<String, Object>> selectContractMonthlyStats(Map<String, Object> params);

    Map<String, Object> selectContractYearSummary(Map<String, Object> params);

    List<Map<String, Object>> selectContractAnomalyByCategory(Map<String, Object> params);

    List<Map<String, Object>> selectContractAnomalyDetails(Map<String, Object> params);

    // ===== 开票统计 =====

    List<Map<String, Object>> selectInvoiceForecast(Map<String, Object> params);

    List<Map<String, Object>> selectInvoicePendingChangeDetails(Map<String, Object> params);

    List<Map<String, Object>> selectInvoiceMonthlyStats(Map<String, Object> params);

    Map<String, Object> selectInvoiceYearSummary(Map<String, Object> params);

    List<Map<String, Object>> selectInvoiceAnomalyStats6Weeks(Map<String, Object> params);

    List<Map<String, Object>> selectInvoiceAnomalyDetails(Map<String, Object> params);

    // ===== 回款统计 =====

    List<Map<String, Object>> selectPaymentForecast(Map<String, Object> params);

    List<Map<String, Object>> selectPaymentPendingChangeDetails(Map<String, Object> params);

    List<Map<String, Object>> selectPaymentMonthlyStats(Map<String, Object> params);

    Map<String, Object> selectPaymentYearSummary(Map<String, Object> params);

    List<Map<String, Object>> selectPaymentAnomalyStats6Weeks(Map<String, Object> params);

    List<Map<String, Object>> selectPaymentAnomalyDetails(Map<String, Object> params);

    // ===== 售后问题 =====

    List<Map<String, Object>> selectIssueAnomalyStats(Map<String, Object> params);

    List<Map<String, Object>> selectIssueAnomalyDetails(Map<String, Object> params);

    List<Map<String, Object>> selectIssueStatusSummary(Map<String, Object> params);

    List<Map<String, Object>> selectIssueByManager(Map<String, Object> params);

    // ===== 补丁推送 =====

    List<Map<String, Object>> selectPatchMonthlyStats(Map<String, Object> params);

    Map<String, Object> selectPatchOverallStats(Map<String, Object> params);

    /** 按产品模块汇总补丁客户推送情况 */
    List<Map<String, Object>> selectPatchModuleStats(Map<String, Object> params);

    /** 按产品模块 + 补丁版本汇总今年下发的补丁任务 */
    List<Map<String, Object>> selectPatchTaskModuleStats(Map<String, Object> params);

    List<Map<String, Object>> selectPatchDetails(Map<String, Object> params);

    List<Map<String, Object>> selectPatchByManager(Map<String, Object> params);

    List<Map<String, Object>> selectPatchAnomalyStats(Map<String, Object> params);

    List<Map<String, Object>> selectPatchAnomalyDetails(Map<String, Object> params);

    // ===== 客户服务 =====

    List<Map<String, Object>> selectServiceProgressByManager(Map<String, Object> params);

    List<Map<String, Object>> selectServiceAnomalyStats(Map<String, Object> params);

    // ===== 结项转售后 =====

    /** 按流程状态计数（已办结/已打回/待处理） */
    List<Map<String, Object>> selectHandoverStatusStats(Map<String, Object> params);

    /** 按月（流程到达时间）计数 */
    List<Map<String, Object>> selectHandoverMonthlyStats(Map<String, Object> params);

    /** 异常情况计数（已打回/超期未处理），供异常统计卡片 */
    List<Map<String, Object>> selectHandoverAnomalyStats(Map<String, Object> params);

    /** 结项异常按人明细：责任人/客户/项目/异常原因 */
    List<Map<String, Object>> selectHandoverAnomalyByManager(Map<String, Object> params);

    // ===== 摸家底 =====

    /** 按客户经理统计本周/本月/本年修改条数 */
    List<Map<String, Object>> selectMojiadiManagerStats(Map<String, Object> params);

    /** 按部门层级获取可见用户姓名 */
    List<String> selectVisibleNickNames(@Param("deptId") Long deptId);

    // ===== 异常统计卡片 =====

    List<Map<String, Object>> selectContractAnomalyDetailStats(Map<String, Object> params);

    List<Map<String, Object>> selectInvoiceAnomalyDetailStats(Map<String, Object> params);

    List<Map<String, Object>> selectPaymentAnomalyDetailStats(Map<String, Object> params);

    List<Map<String, Object>> selectPatchAnomalyDetailStats(Map<String, Object> params);

    List<Map<String, Object>> selectIssueSituationStats(Map<String, Object> params);

    // ===== 环比同比趋势 =====

    List<Map<String, Object>> selectContractAnomalyTrend(Map<String, Object> params);

    List<Map<String, Object>> selectInvoiceAnomalyTrend(Map<String, Object> params);

    List<Map<String, Object>> selectPaymentAnomalyTrend(Map<String, Object> params);

    List<Map<String, Object>> selectPatchAnomalyTrend(Map<String, Object> params);

    List<Map<String, Object>> selectServiceAnomalyTrend(Map<String, Object> params);
}
