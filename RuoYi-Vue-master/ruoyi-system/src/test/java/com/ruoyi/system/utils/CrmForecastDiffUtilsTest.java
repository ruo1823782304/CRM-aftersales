package com.ruoyi.system.utils;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;
import java.util.Map;

/** 无测试框架依赖的新签预测同期差异口径测试。 */
public class CrmForecastDiffUtilsTest
{
    public static void main(String[] args)
    {
        YearMonth july2025 = YearMonth.of(2025, 7);
        Map<String, BigDecimal> completed = CrmForecastDiffUtils.emptyCategories();
        CrmForecastDiffUtils.addCompleted(completed, "xinqian_standard", LocalDate.of(2025, 7, 8), july2025, amount("10"));
        CrmForecastDiffUtils.addCompleted(completed, "xinqian_work_order", LocalDate.of(2025, 7, 9), july2025, amount("20"));
        CrmForecastDiffUtils.addCompleted(completed, "xinqian_commerce", LocalDate.of(2025, 7, 10), july2025, amount("30"));
        CrmForecastDiffUtils.addCompleted(completed, "xinqian_product", LocalDate.of(2025, 7, 11), july2025, amount("40"));
        CrmForecastDiffUtils.addCompleted(completed, "xinqian_standard", LocalDate.of(2025, 6, 30), july2025, amount("999"));

        assertEquals(amount("10"), completed.get("维护合同"));
        assertEquals(amount("50"), completed.get("商务合同"));
        assertEquals(amount("40"), completed.get("制度包"));

        Map<String, BigDecimal> forecast = CrmForecastDiffUtils.emptyCategories();
        forecast.put("维护合同", amount("100"));
        forecast.put("商务合同", amount("200"));
        forecast.put("制度包", amount("300"));

        Map<String, Object> result = CrmForecastDiffUtils.build(forecast, completed);
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> rows = (List<Map<String, Object>>) result.get("rows");
        assertEquals("维护合同", rows.get(0).get("category"));
        assertEquals(amount("100"), rows.get(0).get("monthForecast"));
        assertEquals(amount("10"), rows.get(0).get("lastYearCompleted"));
        assertEquals(amount("90"), rows.get(0).get("diff"));

        @SuppressWarnings("unchecked")
        List<BigDecimal> total = (List<BigDecimal>) result.get("total");
        assertEquals(amount("600"), total.get(0));
        assertEquals(amount("100"), total.get(1));
        assertEquals(amount("500"), total.get(2));
    }

    private static BigDecimal amount(String value)
    {
        return new BigDecimal(value);
    }

    private static void assertEquals(Object expected, Object actual)
    {
        if (expected == null ? actual != null : !expected.equals(actual))
        {
            throw new AssertionError("expected=" + expected + ", actual=" + actual);
        }
    }
}
