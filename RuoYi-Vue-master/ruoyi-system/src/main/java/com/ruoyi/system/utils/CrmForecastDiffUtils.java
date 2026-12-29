package com.ruoyi.system.utils;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 新签截止当前月预测与去年同期累计完成差异口径。 */
public final class CrmForecastDiffUtils
{
    private static final String MAINTENANCE = "维护合同";
    private static final String WORK_ORDER = "工单合同";
    private static final String BUSINESS = "商务合同";
    private static final String PRODUCT = "制度包";

    private CrmForecastDiffUtils() {}

    public static Map<String, BigDecimal> emptyCategories()
    {
        Map<String, BigDecimal> result = new LinkedHashMap<>();
        result.put(MAINTENANCE, BigDecimal.ZERO);
        result.put(WORK_ORDER, BigDecimal.ZERO);
        result.put(BUSINESS, BigDecimal.ZERO);
        result.put(PRODUCT, BigDecimal.ZERO);
        return result;
    }

    public static void addCompleted(Map<String, BigDecimal> target, String sheetType,
                                    LocalDate signDate, YearMonth targetMonth, BigDecimal amount)
    {
        addCompletedRange(target, sheetType, signDate, targetMonth, targetMonth, amount);
    }

    public static void addCompletedRange(Map<String, BigDecimal> target, String sheetType,
                                         LocalDate signDate, YearMonth startMonth,
                                         YearMonth endMonth, BigDecimal amount)
    {
        if (signDate == null || startMonth == null || endMonth == null || endMonth.isBefore(startMonth)) return;
        YearMonth actualMonth = YearMonth.from(signDate);
        if (actualMonth.isBefore(startMonth) || actualMonth.isAfter(endMonth)) return;
        String category;
        switch (sheetType)
        {
            case "xinqian_standard": category = MAINTENANCE; break;
            case "xinqian_product": category = PRODUCT; break;
            case "xinqian_work_order": category = WORK_ORDER; break;
            case "xinqian_commerce": category = BUSINESS; break;
            default: return;
        }
        target.merge(category, amount == null ? BigDecimal.ZERO : amount, BigDecimal::add);
    }

    public static Map<String, Object> build(Map<String, BigDecimal> monthForecast,
                                             Map<String, BigDecimal> monthForecastDone,
                                             Map<String, BigDecimal> lastYearMonthCompleted,
                                             Map<String, BigDecimal> yearToDateForecast,
                                             Map<String, BigDecimal> lastYearCompleted)
    {
        List<Map<String, Object>> rows = new ArrayList<>();
        BigDecimal monthForecastTotal = BigDecimal.ZERO;
        BigDecimal monthForecastDoneTotal = BigDecimal.ZERO;
        BigDecimal lastYearMonthCompletedTotal = BigDecimal.ZERO;
        BigDecimal yearToDateForecastTotal = BigDecimal.ZERO;
        BigDecimal lastYearCompletedTotal = BigDecimal.ZERO;
        for (String category : Arrays.asList(MAINTENANCE, WORK_ORDER, BUSINESS, PRODUCT))
        {
            BigDecimal currentMonth = value(monthForecast, category);
            BigDecimal currentMonthDone = value(monthForecastDone, category);
            BigDecimal lastYearMonth = value(lastYearMonthCompleted, category);
            BigDecimal currentYearToDate = value(yearToDateForecast, category);
            BigDecimal lastYearToDate = value(lastYearCompleted, category);
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("category", category);
            row.put("monthForecast", currentMonth);
            row.put("monthForecastDone", currentMonthDone);
            row.put("monthForecastPending", currentMonth.subtract(currentMonthDone));
            row.put("lastYearMonthCompleted", lastYearMonth);
            row.put("monthDiff", currentMonth.subtract(lastYearMonth));
            row.put("yearToDateForecast", currentYearToDate);
            row.put("lastYearCompleted", lastYearToDate);
            row.put("diff", currentYearToDate.subtract(lastYearToDate));
            rows.add(row);
            monthForecastTotal = monthForecastTotal.add(currentMonth);
            monthForecastDoneTotal = monthForecastDoneTotal.add(currentMonthDone);
            lastYearMonthCompletedTotal = lastYearMonthCompletedTotal.add(lastYearMonth);
            yearToDateForecastTotal = yearToDateForecastTotal.add(currentYearToDate);
            lastYearCompletedTotal = lastYearCompletedTotal.add(lastYearToDate);
        }

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("rows", rows);
        result.put("total", Arrays.asList(
            monthForecastTotal,
            monthForecastDoneTotal,
            monthForecastTotal.subtract(monthForecastDoneTotal),
            lastYearMonthCompletedTotal,
            monthForecastTotal.subtract(lastYearMonthCompletedTotal),
            yearToDateForecastTotal,
            lastYearCompletedTotal,
            yearToDateForecastTotal.subtract(lastYearCompletedTotal)));
        return result;
    }

    private static BigDecimal value(Map<String, BigDecimal> values, String key)
    {
        BigDecimal value = values == null ? null : values.get(key);
        return value == null ? BigDecimal.ZERO : value;
    }
}
