package com.ruoyi.system.utils;

import java.sql.Date;

/** 无测试框架依赖的累计变更时间规则测试。 */
public class CrmChangeTimeUtilsTest
{
    public static void main(String[] args)
    {
        assertEquals("7天", CrmChangeTimeUtils.calculate(
                Date.valueOf("2026-07-20"), Date.valueOf("2026-07-13")));
        assertEquals("-2天", CrmChangeTimeUtils.calculate(
                Date.valueOf("2026-07-11"), Date.valueOf("2026-07-13")));
        assertEquals(null, CrmChangeTimeUtils.calculate(null, Date.valueOf("2026-07-13")));
        assertEquals(null, CrmChangeTimeUtils.calculate(Date.valueOf("2026-07-20"), null));
    }

    private static void assertEquals(String expected, String actual)
    {
        if (expected == null ? actual != null : !expected.equals(actual))
        {
            throw new AssertionError("expected=" + expected + ", actual=" + actual);
        }
    }
}
