package com.ruoyi.system.utils;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import com.ruoyi.system.domain.CrmCustomerService;
import com.ruoyi.system.domain.CrmCustomerServiceAnomaly;

/** 客户服务人员进度聚合，口径与首页看板一致。 */
public final class CrmServiceProgressUtils
{
    private CrmServiceProgressUtils() {}

    public static List<Map<String, Object>> aggregate(List<CrmCustomerService> plans,
                                                       List<CrmCustomerServiceAnomaly> anomalies,
                                                       LocalDate analysisDate)
    {
        Map<String, Map<String, Object>> byManager = new LinkedHashMap<>();
        Map<String, Set<String>> customersByManager = new LinkedHashMap<>();

        if (plans != null)
        {
            for (CrmCustomerService plan : plans)
            {
                String responsible = valueOr(plan.getResponsible(), "未分配");
                Map<String, Object> row = byManager.computeIfAbsent(responsible,
                    CrmServiceProgressUtils::newProgressRow);
                if (plan.getCustomerName() != null && !plan.getCustomerName().trim().isEmpty())
                {
                    customersByManager.computeIfAbsent(responsible, key -> new LinkedHashSet<>())
                        .add(plan.getCustomerName().trim());
                }

                add(row, "visitExpected", enabled(plan.getVisitFreq()));
                add(row, "visitDone", count(plan.getVisitDoneCount()));
                add(row, "inspectionExpected", enabled(plan.getInspectionFreq()));
                add(row, "inspectionDone", count(plan.getInspectionDoneCount()));
                add(row, "issueTrackingExpected", enabled(plan.getIssueTrackingFreq()));
                add(row, "issueTrackingDone", count(plan.getIssueTrackingDoneCount()));
                add(row, "serviceReportExpected", enabled(plan.getServiceReportFreq()));
                add(row, "serviceReportDone", count(plan.getServiceReportDoneCount()));
            }
        }

        for (Map.Entry<String, Map<String, Object>> entry : byManager.entrySet())
        {
            Set<String> customers = customersByManager.get(entry.getKey());
            entry.getValue().put("customerCount",
                BigDecimal.valueOf(customers == null ? 0 : customers.size()));
        }

        if (anomalies != null)
        {
            LocalDate asOf = analysisDate == null ? LocalDate.now() : analysisDate;
            for (CrmCustomerServiceAnomaly anomaly : anomalies)
            {
                String responsible = valueOr(anomaly.getResponsible(), "未分配");
                Map<String, Object> row = byManager.get(responsible);
                if (row == null || !isOverdue(anomaly, asOf)) continue;

                add(row, "overduePending", 1);
                String serviceType = valueOr(anomaly.getServiceType(), "");
                if ("回访".equals(serviceType)) add(row, "visitOverdue", 1);
                else if ("巡检".equals(serviceType)) add(row, "inspectionOverdue", 1);
                else if (serviceType.contains("问题追踪")) add(row, "issueTrackingOverdue", 1);
                else if ("服务报告".equals(serviceType)) add(row, "serviceReportOverdue", 1);
            }
        }

        return new ArrayList<>(byManager.values());
    }

    /** 首页口径：某服务类型频率大于 0 时计 1 个应完成项，而不是把频次数值直接相加。 */
    public static int enabled(Integer frequency)
    {
        return frequency != null && frequency > 0 ? 1 : 0;
    }

    private static Map<String, Object> newProgressRow(String responsible)
    {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("responsible", responsible);
        row.put("customerCount", BigDecimal.ZERO);
        row.put("visitExpected", BigDecimal.ZERO);
        row.put("visitDone", BigDecimal.ZERO);
        row.put("inspectionExpected", BigDecimal.ZERO);
        row.put("inspectionDone", BigDecimal.ZERO);
        row.put("issueTrackingExpected", BigDecimal.ZERO);
        row.put("issueTrackingDone", BigDecimal.ZERO);
        row.put("serviceReportExpected", BigDecimal.ZERO);
        row.put("serviceReportDone", BigDecimal.ZERO);
        row.put("overduePending", BigDecimal.ZERO);
        row.put("visitOverdue", BigDecimal.ZERO);
        row.put("inspectionOverdue", BigDecimal.ZERO);
        row.put("issueTrackingOverdue", BigDecimal.ZERO);
        row.put("serviceReportOverdue", BigDecimal.ZERO);
        return row;
    }

    private static boolean isOverdue(CrmCustomerServiceAnomaly anomaly, LocalDate analysisDate)
    {
        Date deadline = anomaly.getDeadlineDate();
        if (deadline == null) return false;
        LocalDate deadlineDate = deadline.toInstant().atZone(ZoneId.systemDefault()).toLocalDate();
        int actual = anomaly.getDoneCount() == null ? count(anomaly.getActualCount()) : count(anomaly.getDoneCount());
        return deadlineDate.isBefore(analysisDate) && actual < count(anomaly.getExpectedCount());
    }

    private static int count(Integer value)
    {
        return value == null ? 0 : value;
    }

    private static void add(Map<String, Object> row, String key, int value)
    {
        BigDecimal current = row.get(key) instanceof BigDecimal
            ? (BigDecimal) row.get(key) : BigDecimal.ZERO;
        row.put(key, current.add(BigDecimal.valueOf(value)));
    }

    private static String valueOr(String value, String fallback)
    {
        return value == null || value.trim().isEmpty() ? fallback : value.trim();
    }
}
