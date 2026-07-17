package com.ruoyi.system.utils;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 新签本月预测与去年同期完成差异口径。 */
public final class CrmForecastDiffUtils
{
    private static final String MAINTENANCE = "维护合同";
    private static final String BUSINESS = "商务合同";
    private static final String PRODUCT = "制度包";

    private CrmForecastDiffUtils() {}

    public static Map<String, BigDecimal> emptyCategories()
    {
        Map<String, BigDecimal> result = new LinkedHashMap<>();
        result.put(MAINTENANCE, BigDecimal.ZERO);
        result.put(BUSINESS, BigDecimal.ZERO);
        result.put(PRODUCT, BigDecimal.ZERO);
        return result;
    }

    public static void addCompleted(Map<String, BigDecimal> target, String sheetType,
                                    LocalDate signDate, YearMonth targetMonth, BigDecimal amount)
    {
        if (signDate == null || targetMonth == null || !YearMonth.from(signDate).equals(targetMonth)) return;
        String category;
        switch (sheetType)
        {
            case "xinqian_standard": category = MAINTENANCE; break;
            case "xinqian_product": category = PRODUCT; break;
            case "xinqian_work_order":
            case "xinqian_commerce": category = BUSINESS; break;
            default: return;
        }
        target.merge(category, amount == null ? BigDecimal.ZERO : amount, BigDecimal::add);
    }

    public static Map<String, Object> build(Map<String, BigDecimal> forecast,
                                             Map<String, BigDecimal> lastYearCompleted)
    {
        List<Map<String, Object>> rows = new ArrayList<>();
        BigDecimal forecastTotal = BigDecimal.ZERO;
        BigDecimal completedTotal = BigDecimal.ZERO;
        for (String category : Arrays.asList(MAINTENANCE, BUSINESS, PRODUCT))
        {
            BigDecimal monthForecast = value(forecast, category);
            BigDecimal completed = value(lastYearCompleted, category);
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("category", category);
            row.put("monthForecast", monthForecast);
            row.put("lastYearCompleted", completed);
            row.put("diff", monthForecast.subtract(completed));
            rows.add(row);
            forecastTotal = forecastTotal.add(monthForecast);
            completedTotal = completedTotal.add(completed);
        }

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("rows", rows);
        result.put("total", Arrays.asList(forecastTotal, completedTotal, forecastTotal.subtract(completedTotal)));
        return result;
    }

    private static BigDecimal value(Map<String, BigDecimal> values, String key)
    {
        BigDecimal value = values == null ? null : values.get(key);
        return value == null ? BigDecimal.ZERO : value;
    }
}
