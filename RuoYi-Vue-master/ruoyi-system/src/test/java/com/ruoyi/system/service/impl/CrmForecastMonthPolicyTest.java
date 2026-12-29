package com.ruoyi.system.service.impl;

import java.time.LocalDate;

/** 月度预测修改期限回归检查。 */
public class CrmForecastMonthPolicyTest
{
    public static void main(String[] args)
    {
        assertEditable("2026-09", "2026-09-01", true);
        assertEditable("2026-08", "2026-09-01", true);
        assertEditable("2026-08", "2026-09-05", true);
        assertEditable("2026-08", "2026-09-06", false);
        assertEditable("2026-07", "2026-09-01", false);
        assertEditable("2026-12", "2027-01-05", true);
        assertEditable("2026-12", "2027-01-06", false);
    }

    private static void assertEditable(String forecastMonth, String today, boolean expected)
    {
        boolean actual = CrmForecastServiceImpl.isForecastMonthEditable(
            forecastMonth, LocalDate.parse(today));
        if (actual != expected)
        {
            throw new AssertionError(forecastMonth + " 在 " + today + " 的可编辑状态应为 " + expected);
        }
    }
}
