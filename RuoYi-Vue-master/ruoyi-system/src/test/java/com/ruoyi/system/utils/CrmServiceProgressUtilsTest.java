package com.ruoyi.system.utils;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Arrays;
import java.util.Date;
import java.util.List;
import java.util.Map;
import com.ruoyi.system.domain.CrmCustomerService;
import com.ruoyi.system.domain.CrmCustomerServiceAnomaly;

/** 无测试框架依赖的客户服务人员进度口径测试。 */
public class CrmServiceProgressUtilsTest
{
    public static void main(String[] args)
    {
        LocalDate analysisDate = LocalDate.of(2026, 6, 22);
        CrmCustomerService first = plan(1L, "张三", "甲客户", 4, 2, 1, 0, 1, 1, 0, 0);
        CrmCustomerService second = plan(2L, "张三", "乙客户", 2, 0, 0, 0, 1, 0, 1, 0);
        CrmCustomerService duplicateCustomer = plan(3L, "张三", "甲客户", 1, 1, 0, 0, 0, 0, 0, 0);

        CrmCustomerServiceAnomaly overdue = anomaly(1L, "张三", "回访",
            analysisDate.minusDays(1), 2, 0);
        CrmCustomerServiceAnomaly future = anomaly(2L, "张三", "巡检",
            analysisDate.plusDays(1), 1, 0);

        List<Map<String, Object>> rows = CrmServiceProgressUtils.aggregate(
            Arrays.asList(first, second, duplicateCustomer), Arrays.asList(overdue, future), analysisDate);

        assertEquals(1, rows.size());
        Map<String, Object> row = rows.get(0);
        assertEquals(new BigDecimal("2"), row.get("customerCount"));
        assertEquals(new BigDecimal("3"), row.get("visitExpected"));
        assertEquals(new BigDecimal("3"), row.get("visitDone"));
        assertEquals(new BigDecimal("1"), row.get("inspectionExpected"));
        assertEquals(new BigDecimal("2"), row.get("issueTrackingExpected"));
        assertEquals(new BigDecimal("1"), row.get("serviceReportExpected"));
        assertEquals(new BigDecimal("1"), row.get("overduePending"));
        assertEquals(new BigDecimal("1"), row.get("visitOverdue"));
        assertEquals(new BigDecimal("0"), row.get("inspectionOverdue"));
        assertEquals(1, CrmServiceProgressUtils.enabled(12));
        assertEquals(0, CrmServiceProgressUtils.enabled(0));
    }

    private static CrmCustomerService plan(Long id, String responsible, String customer,
                                            int visitFreq, int visitDone,
                                            int inspectionFreq, int inspectionDone,
                                            int issueFreq, int issueDone,
                                            int reportFreq, int reportDone)
    {
        CrmCustomerService plan = new CrmCustomerService();
        plan.setId(id);
        plan.setResponsible(responsible);
        plan.setCustomerName(customer);
        plan.setVisitFreq(visitFreq);
        plan.setVisitDoneCount(visitDone);
        plan.setInspectionFreq(inspectionFreq);
        plan.setInspectionDoneCount(inspectionDone);
        plan.setIssueTrackingFreq(issueFreq);
        plan.setIssueTrackingDoneCount(issueDone);
        plan.setServiceReportFreq(reportFreq);
        plan.setServiceReportDoneCount(reportDone);
        return plan;
    }

    private static CrmCustomerServiceAnomaly anomaly(Long serviceId, String responsible, String type,
                                                       LocalDate deadline, int expected, int done)
    {
        CrmCustomerServiceAnomaly anomaly = new CrmCustomerServiceAnomaly();
        anomaly.setServiceId(serviceId);
        anomaly.setResponsible(responsible);
        anomaly.setServiceType(type);
        anomaly.setDeadlineDate(Date.from(deadline.atStartOfDay(ZoneId.systemDefault()).toInstant()));
        anomaly.setExpectedCount(expected);
        anomaly.setDoneCount(done);
        return anomaly;
    }

    private static void assertEquals(Object expected, Object actual)
    {
        if (expected == null ? actual != null : !expected.equals(actual))
        {
            throw new AssertionError("expected=" + expected + ", actual=" + actual);
        }
    }
}
