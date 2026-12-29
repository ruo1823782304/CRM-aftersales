package com.ruoyi.system.utils;

import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.Map;
import com.ruoyi.common.exception.ServiceException;
import com.ruoyi.common.utils.poi.CrmExcelDates;

/** 首页年度只用于年度指标；实时预测、待办和权限仍使用原来的查询范围。 */
public final class CrmDashboardYearScope implements AutoCloseable
{
    private static final ThreadLocal<Integer> CURRENT = new ThreadLocal<>();
    private final Integer previous = CURRENT.get();

    public CrmDashboardYearScope(Map<String, String> filters)
    {
        String raw = filters == null ? null : filters.get("dashboardYear");
        int year = previous == null ? today().getYear() : previous;
        if (raw != null && !raw.isBlank())
        {
            try { year = Integer.parseInt(raw); }
            catch (NumberFormatException error) { throw new ServiceException("年度须为2000至2100年的整数"); }
            if (year < 2000 || year > 2100) throw new ServiceException("年度须为2000至2100年的整数");
        }
        CURRENT.set(year);
    }

    public static LocalDate today() { return LocalDate.now(CrmExcelDates.ZONE); }
    public static int year() { return CURRENT.get() == null ? today().getYear() : CURRENT.get(); }
    public static void apply(Map<String, Object> params) {
        params.put("dashboardYear", year());
        params.put("dashboardComparisonDate", today().withYear(year()));
    }

    public static Map<String, Object> options(Map<String, Object> source)
    {
        Map<String, Object> result = new LinkedHashMap<>(source);
        result.put("currentYear", today().getYear());
        return result;
    }

    @Override public void close()
    {
        if (previous == null) CURRENT.remove(); else CURRENT.set(previous);
    }
}
