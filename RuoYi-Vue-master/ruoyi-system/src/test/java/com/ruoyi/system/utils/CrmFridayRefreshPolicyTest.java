package com.ruoyi.system.utils;

import java.time.LocalDateTime;
import org.springframework.scheduling.support.CronExpression;

/** 无测试框架依赖的周五导入窗口回归测试。 */
public class CrmFridayRefreshPolicyTest
{
    public static void main(String[] args)
    {
        LocalDateTime fridayBeforeOne = LocalDateTime.of(2026, 8, 28, 0, 59, 59);
        LocalDateTime fridayOne = LocalDateTime.of(2026, 8, 28, 1, 0, 0);
        LocalDateTime fridayLate = LocalDateTime.of(2026, 8, 28, 23, 59, 59);
        LocalDateTime saturday = LocalDateTime.of(2026, 8, 29, 0, 0, 0);

        assertFalse(CrmFridayRefreshPolicy.shouldRecalculateImport(fridayBeforeOne, "2周", "已完成"));
        assertTrue(CrmFridayRefreshPolicy.shouldRecalculateImport(fridayOne, "2周", "已完成"));
        assertTrue(CrmFridayRefreshPolicy.shouldRecalculateImport(fridayLate, "2周", "已完成"));
        assertFalse(CrmFridayRefreshPolicy.shouldRecalculateImport(saturday, "2周", "已完成"));
        assertFalse(CrmFridayRefreshPolicy.shouldRecalculateImport(fridayOne, "已完成", "已完成"));
        assertFalse(CrmFridayRefreshPolicy.shouldRecalculateImport(fridayOne, "历史完成", "历史完成"));
        CronExpression.parse("0 0 1 * * FRI");
        CronExpression.parse("0 0 1 * * MON-THU,SAT,SUN");
        CronExpression.parse("0 30 17 ? * FRI");
    }

    private static void assertTrue(boolean value)
    {
        if (!value) throw new AssertionError("expected true");
    }

    private static void assertFalse(boolean value)
    {
        if (value) throw new AssertionError("expected false");
    }
}
