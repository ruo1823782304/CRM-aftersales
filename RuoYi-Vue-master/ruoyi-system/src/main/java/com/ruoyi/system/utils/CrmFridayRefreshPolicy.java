package com.ruoyi.system.utils;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.Arrays;

/** 周五定时刷新与导入重算共用的日期、终态判断。 */
public final class CrmFridayRefreshPolicy
{
    public static final ZoneId CRM_ZONE = ZoneId.of("Asia/Shanghai");

    private CrmFridayRefreshPolicy()
    {
    }

    public static LocalDate today()
    {
        return LocalDate.now(CRM_ZONE);
    }

    public static LocalDateTime now()
    {
        return LocalDateTime.now(CRM_ZONE);
    }

    public static boolean isFriday(LocalDate date)
    {
        return date != null && date.getDayOfWeek() == DayOfWeek.FRIDAY;
    }

    /** 周五 01:00（含）至周六 00:00（不含）导入才重算；历史/完成终态保持导入值。 */
    public static boolean shouldRecalculateImport(LocalDateTime now, String currentValue, String... terminalValues)
    {
        if (now == null || !isFriday(now.toLocalDate()) || now.toLocalTime().isBefore(LocalTime.of(1, 0)))
        {
            return false;
        }
        String normalized = currentValue == null ? "" : currentValue.trim();
        return terminalValues == null || Arrays.stream(terminalValues).noneMatch(normalized::equals);
    }
}
