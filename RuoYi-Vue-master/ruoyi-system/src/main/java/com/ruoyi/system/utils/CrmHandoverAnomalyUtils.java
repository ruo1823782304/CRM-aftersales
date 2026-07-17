package com.ruoyi.system.utils;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Date;

/** 结项转售后异常规则：仅“待处理且流程到达已满 7 天”属于异常。 */
public final class CrmHandoverAnomalyUtils
{
    private CrmHandoverAnomalyUtils() {}

    public static String situation(String flowStatus, Date flowArriveTime, LocalDate analysisDate)
    {
        if (!"待处理".equals(flowStatus) || flowArriveTime == null) return "";
        LocalDate asOf = analysisDate == null ? LocalDate.now() : analysisDate;
        LocalDate arriveDate = flowArriveTime.toInstant().atZone(ZoneId.systemDefault()).toLocalDate();
        return !arriveDate.isAfter(asOf.minusDays(7)) ? "超期未处理" : "";
    }
}
