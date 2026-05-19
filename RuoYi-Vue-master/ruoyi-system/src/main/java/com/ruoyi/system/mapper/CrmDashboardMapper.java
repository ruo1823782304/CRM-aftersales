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

    List<Map<String, Object>> selectContractMonthlyStats(Map<String, Object> params);

    Map<String, Object> selectContractYearSummary(Map<String, Object> params);

    List<Map<String, Object>> selectContractAnomalyByCategory(Map<String, Object> params);

    List<Map<String, Object>> selectContractAnomalyDetails(Map<String, Object> params);

    // ===== 开票统计 =====

    List<Map<String, Object>> selectInvoiceMonthlyStats(Map<String, Object> params);

    Map<String, Object> selectInvoiceYearSummary(Map<String, Object> params);

    List<Map<String, Object>> selectInvoiceAnomalyStats6Weeks(Map<String, Object> params);

    List<Map<String, Object>> selectInvoiceAnomalyDetails(Map<String, Object> params);

    // ===== 回款统计 =====

    List<Map<String, Object>> selectPaymentMonthlyStats(Map<String, Object> params);

    Map<String, Object> selectPaymentYearSummary(Map<String, Object> params);

    List<Map<String, Object>> selectPaymentAnomalyStats6Weeks(Map<String, Object> params);

    List<Map<String, Object>> selectPaymentAnomalyDetails(Map<String, Object> params);

    // ===== 售后问题 =====

    List<Map<String, Object>> selectIssueAnomalyStats(Map<String, Object> params);

    List<Map<String, Object>> selectIssueAnomalyDetails(Map<String, Object> params);

    // ===== 补丁推送 =====

    List<Map<String, Object>> selectPatchMonthlyStats(Map<String, Object> params);

    List<Map<String, Object>> selectPatchAnomalyStats(Map<String, Object> params);

    List<Map<String, Object>> selectPatchAnomalyDetails(Map<String, Object> params);

    // ===== 客户服务 =====

    List<Map<String, Object>> selectServiceProgressByManager(Map<String, Object> params);

    List<Map<String, Object>> selectServiceAnomalyStats(Map<String, Object> params);

    /** 按部门层级获取可见用户姓名 */
    List<String> selectVisibleNickNames(@Param("deptId") Long deptId);

    // ===== 环比同比趋势 =====

    List<Map<String, Object>> selectContractAnomalyTrend(Map<String, Object> params);

    List<Map<String, Object>> selectInvoiceAnomalyTrend(Map<String, Object> params);

    List<Map<String, Object>> selectPaymentAnomalyTrend(Map<String, Object> params);

    List<Map<String, Object>> selectPatchAnomalyTrend(Map<String, Object> params);

    List<Map<String, Object>> selectServiceAnomalyTrend(Map<String, Object> params);
}
