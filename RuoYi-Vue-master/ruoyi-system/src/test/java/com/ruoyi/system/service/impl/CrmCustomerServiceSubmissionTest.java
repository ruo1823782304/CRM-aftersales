package com.ruoyi.system.service.impl;

import java.time.LocalDate;
import java.util.List;
import com.alibaba.fastjson2.JSON;
import com.ruoyi.system.domain.CrmCustomerServiceDone;

/** 提交计划独立保存日期与归属，不随台账后续清空而变化。 */
public class CrmCustomerServiceSubmissionTest
{
    public static void main(String[] args)
    {
        LocalDate today = LocalDate.of(2026, 12, 8);
        assert LocalDate.of(2026, 12, 18).equals(com.ruoyi.system.utils.CrmCustomerServiceTaskPlanner.expectedCompletionDate("预计下周完成", today));
        assert LocalDate.of(2026, 12, 31).equals(com.ruoyi.system.utils.CrmCustomerServiceTaskPlanner.expectedCompletionDate("预计本月完成", today));
        assert LocalDate.of(2027, 1, 31).equals(com.ruoyi.system.utils.CrmCustomerServiceTaskPlanner.expectedCompletionDate("预计下月完成", today));
        assert LocalDate.of(2026, 12, 31).equals(com.ruoyi.system.utils.CrmCustomerServiceTaskPlanner.expectedCompletionDate("预计本季完成", today));
        assert LocalDate.of(2028, 2, 29).equals(com.ruoyi.system.utils.CrmCustomerServiceTaskPlanner.expectedCompletionDate("预计下月完成", LocalDate.of(2028, 1, 8)));
        assert LocalDate.of(2027, 1, 1).equals(com.ruoyi.system.utils.CrmCustomerServiceTaskPlanner.expectedCompletionDate("预计下周完成", LocalDate.of(2026, 12, 27)));
        CrmCustomerServiceDone row = new CrmCustomerServiceDone();
        row.setId(8L);
        row.setResponsibleUserId(100L);
        row.setResponsible("客户经理");
        row.setCustomerName("测试客户");
        row.setFocus("预计下周完成");
        row.setExpectedCompletionTime(java.sql.Date.valueOf("2026-12-03"));
        String snapshot = CrmWeeklyReportServiceImpl.customerServiceSnapshot(List.of(row));
        CrmCustomerServiceDoneServiceImpl.clearExpiredExpectedCompletionTime(row, LocalDate.of(2026, 12, 8));
        assert row.getExpectedCompletionTime() == null;
        var saved = JSON.parseArray(snapshot).getJSONObject(0);
        assert "2026-12-03 00:00:00".equals(saved.getString("expectedCompletionTime"));
        assert saved.getLongValue("responsibleUserId") == 100L;
        assert saved.getLongValue("id") == 8L;
        assert "[]".equals(CrmWeeklyReportServiceImpl.customerServiceSnapshot(List.of()));
        System.out.println("PASS: service submission snapshot preserves dates, identity and empty submissions.");
    }
}
