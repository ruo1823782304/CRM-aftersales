package com.ruoyi.system.service.impl;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import com.ruoyi.system.domain.CrmCompletedData;

public class CrmDashboardContractComparisonCheck
{
    @SuppressWarnings("unchecked")
    public static void main(String[] args) throws Exception
    {
        var dashboard = new CrmDashboardServiceImpl();
        var build = CrmDashboardServiceImpl.class.getDeclaredMethod("buildCompletedSection",
            List.class, List.class, LocalDate.class, String[].class, boolean.class);
        build.setAccessible(true);
        String[] sheets = {"xinqian_standard", "xinqian_product"};
        List<CrmCompletedData> current = List.of(signing(sheets[0], "2026-11-06", "130.25"),
            signing(sheets[0], "2026-11-12", "20.75"), signing(sheets[0], "2026-11-13", "200"),
            signing(sheets[0], "", "400"));
        List<CrmCompletedData> history = List.of(signing(sheets[0], "2025-01-01", "50.25"),
            signing(sheets[0], "2025-11-06", "100.75"), signing(sheets[0], "2025-11-12", "20"),
            signing(sheets[0], "2025-11-13", "900"), signing(sheets[1], "2025-11-06", "10"));
        LocalDate today = LocalDate.of(2026, 11, 12);
        var result = (Map<String, Object>) build.invoke(dashboard, current, history, today, sheets, true);
        var rows = (List<Map<String, Object>>) result.get("rows");
        checkAmount(rows.get(0), "monthYearOverYearDiff", "30.25");
        checkAmount(rows.get(0), "yearOverYearDiff", "-20.75");
        checkAmount(rows.get(1), "yearOverYearDiff", "-10");
        checkAmount(result, "totalMonthYearOverYearDiff", "20.25");
        checkAmount(result, "totalYearOverYearDiff", "-30.75");
        checkAmount(result, "totalThisMonth", "351");
        checkAmount(result, "totalThisYear", "751");
        checkAmount(result, "totalLastYear", "161");

        var noHistory = (Map<?, ?>) build.invoke(dashboard, current, List.of(), today, sheets, true);
        var firstWeek = (Map<?, ?>) build.invoke(dashboard, current, history, LocalDate.of(2026, 1, 4), sheets, true);
        if (noHistory.containsKey("totalMonthYearOverYearDiff") || noHistory.containsKey("totalYearOverYearDiff")
            || firstWeek.containsKey("totalYearOverYearDiff")) throw new AssertionError("没有可比较的同期区间");
    }

    private static CrmCompletedData signing(String sheet, String date, String amount)
    {
        CrmCompletedData row = new CrmCompletedData();
        row.setSheetType(sheet);
        String amountField = "xinqian_standard".equals(sheet) ? "维护金额" : "售卖金额";
        row.setDataJson("{\"签署时间\":\"%s\",\"%s\":\"%s\"}".formatted(date, amountField, amount));
        return row;
    }

    private static void checkAmount(Map<String, Object> row, String key, String expected)
    {
        Object actual = row.get(key);
        if (!(actual instanceof BigDecimal amount) || amount.compareTo(new BigDecimal(expected)) != 0)
        {
            throw new AssertionError(key + " expected=" + expected + ", actual=" + actual);
        }
    }
}
