package com.ruoyi.system.utils;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Date;

/** 无测试框架依赖的结项转售后异常规则测试。 */
public class CrmHandoverAnomalyUtilsTest
{
    public static void main(String[] args)
    {
        LocalDate today = LocalDate.of(2026, 7, 14);
        Date eightDaysAgo = date(today.minusDays(8));
        Date sixDaysAgo = date(today.minusDays(6));

        assertEquals("超期未处理", CrmHandoverAnomalyUtils.situation("待处理", eightDaysAgo, today));
        assertEquals("", CrmHandoverAnomalyUtils.situation("待处理", sixDaysAgo, today));
        assertEquals("", CrmHandoverAnomalyUtils.situation("已打回", eightDaysAgo, today));
        assertEquals("", CrmHandoverAnomalyUtils.situation("已办结", eightDaysAgo, today));
    }

    private static Date date(LocalDate value)
    {
        return Date.from(value.atStartOfDay(ZoneId.systemDefault()).toInstant());
    }

    private static void assertEquals(Object expected, Object actual)
    {
        if (expected == null ? actual != null : !expected.equals(actual))
        {
            throw new AssertionError("expected=" + expected + ", actual=" + actual);
        }
    }
}
