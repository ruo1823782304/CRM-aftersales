package com.ruoyi.system.utils;

import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.Date;

/** 开票/回款累计变更时间计算。 */
public final class CrmChangeTimeUtils
{
    private CrmChangeTimeUtils() {}

    public static String calculate(Date expectedChangeTime, Date firstTime)
    {
        if (expectedChangeTime == null || firstTime == null) return null;
        ZoneId zone = ZoneId.systemDefault();
        LocalDate expected = toLocalDate(expectedChangeTime, zone);
        LocalDate first = toLocalDate(firstTime, zone);
        return ChronoUnit.DAYS.between(first, expected) + "天";
    }

    private static LocalDate toLocalDate(Date value, ZoneId zone)
    {
        if (value instanceof java.sql.Date sqlDate) return sqlDate.toLocalDate();
        return value.toInstant().atZone(zone).toLocalDate();
    }
}
