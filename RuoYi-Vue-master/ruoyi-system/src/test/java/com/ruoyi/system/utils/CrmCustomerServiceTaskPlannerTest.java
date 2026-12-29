package com.ruoyi.system.utils;

import java.time.LocalDate;
import java.util.Arrays;
import java.util.List;

/** 无测试框架依赖的客户服务任务规则测试。 */
public class CrmCustomerServiceTaskPlannerTest
{
    public static void main(String[] args)
    {
        assertEquals(Arrays.asList(10), CrmCustomerServiceTaskPlanner.planMonths(1));
        assertEquals(Arrays.asList(4, 10), CrmCustomerServiceTaskPlanner.planMonths(2));
        assertEquals(Arrays.asList(1, 4, 7), CrmCustomerServiceTaskPlanner.planMonths(3));
        assertEquals(Arrays.asList(1, 4, 7, 10), CrmCustomerServiceTaskPlanner.planMonths(4));
        assertEquals(Arrays.asList(1, 3, 5, 7, 9, 11), CrmCustomerServiceTaskPlanner.planMonths(6));
        assertEquals(Arrays.asList(1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12), CrmCustomerServiceTaskPlanner.planMonths(12));
        assertEquals(0, CrmCustomerServiceTaskPlanner.planMonths(0).size());
        assertPeriod(1, 1, LocalDate.of(2026, 10, 1), LocalDate.of(2026, 12, 31));
        assertPeriod(2, 2, LocalDate.of(2026, 10, 1), LocalDate.of(2026, 12, 31));
        assertPeriod(3, 1, LocalDate.of(2026, 1, 1), LocalDate.of(2026, 3, 31));
        assertPeriod(3, 2, LocalDate.of(2026, 4, 1), LocalDate.of(2026, 6, 30));
        assertPeriod(3, 3, LocalDate.of(2026, 7, 1), LocalDate.of(2026, 9, 30));
        assertPeriod(4, 2, LocalDate.of(2026, 4, 1), LocalDate.of(2026, 6, 30));
        assertPeriod(6, 1, LocalDate.of(2026, 1, 1), LocalDate.of(2026, 2, 28));
        assertPeriod(12, 8, LocalDate.of(2026, 8, 1), LocalDate.of(2026, 8, 31));
        LocalDate dispatch = LocalDate.of(2026, 4, 1), deadline = LocalDate.of(2026, 6, 30);
        assertEquals("未激活", CrmCustomerServiceTaskPlanner.taskStatus(dispatch.minusDays(1), dispatch, deadline, "预计本季完成", false));
        assertEquals("待完成", CrmCustomerServiceTaskPlanner.taskStatus(dispatch, dispatch, deadline, "预计本季完成", false));
        assertEquals("待完成", CrmCustomerServiceTaskPlanner.taskStatus(deadline, dispatch, deadline, "预计本季完成", true));
        assertEquals("已超期", CrmCustomerServiceTaskPlanner.taskStatus(deadline.plusDays(1), dispatch, deadline, "预计本季完成", true));
        assertEquals("待完成", CrmCustomerServiceTaskPlanner.taskStatus(dispatch.minusDays(1), dispatch, deadline, "预计本季完成", true));
        assertEquals("已完成", CrmCustomerServiceTaskPlanner.taskStatus(dispatch.minusDays(1), dispatch, deadline, "历史完成", false));
        assertEquals("已完成", CrmCustomerServiceTaskPlanner.taskStatus(deadline.plusDays(1), dispatch, deadline, "本周新增", true));
        assertEquals("已完成", CrmCustomerServiceTaskPlanner.taskStatus(deadline, null, null, "历史完成", true));
        assertEquals("预计本季完成", CrmCustomerServiceTaskPlanner.plannedFocus(
            LocalDate.of(2026, 8, 13), LocalDate.of(2026, 9, 30)));
        assertEquals("预计本月完成", CrmCustomerServiceTaskPlanner.plannedFocus(
            LocalDate.of(2026, 9, 1), LocalDate.of(2026, 9, 30)));
    }

    private static void assertPeriod(int frequency, int sequence, LocalDate dispatch, LocalDate deadline)
    {
        List<CrmCustomerServiceTaskPlanner.PlanPeriod> periods =
            CrmCustomerServiceTaskPlanner.planPeriods(2026, frequency);
        CrmCustomerServiceTaskPlanner.PlanPeriod period = periods.get(sequence - 1);
        assertEquals(dispatch, period.getDispatchDate());
        assertEquals(deadline, period.getDeadline());
    }

    private static void assertEquals(Object expected, Object actual)
    {
        if (!expected.equals(actual))
        {
            throw new AssertionError("期望 " + expected + "，实际 " + actual);
        }
    }
}
