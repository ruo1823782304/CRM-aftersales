package com.ruoyi.system.utils;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

/** 无测试框架依赖的预测进度开票父子汇总测试。 */
public class CrmForecastOverviewUtilsTest
{
    public static void main(String[] args)
    {
        BigDecimal[] stock = amounts("100", "30", "10", "60");
        BigDecimal[] newSign = amounts("40", "10", "5", "25");

        Map<String, Object> invoice = CrmForecastOverviewUtils.invoiceMetric(stock, newSign);

        assertEquals("开票", invoice.get("label"));
        assertEquals(new BigDecimal("140"), invoice.get("predicted"));
        assertEquals(new BigDecimal("40"), invoice.get("done"));
        assertEquals(new BigDecimal("15"), invoice.get("cannot"));
        assertEquals(new BigDecimal("85"), invoice.get("pending"));
        assertEquals(new BigDecimal("100"), invoice.get("diff"));

        @SuppressWarnings("unchecked")
        List<Map<String, Object>> children = (List<Map<String, Object>>) invoice.get("children");
        assertEquals(2, children.size());
        assertEquals("存量开票", children.get(0).get("label"));
        assertEquals(new BigDecimal("100"), children.get(0).get("predicted"));
        assertEquals("新签开票", children.get(1).get("label"));
        assertEquals(new BigDecimal("40"), children.get(1).get("predicted"));
    }

    private static BigDecimal[] amounts(String predicted, String done, String cannot, String pending)
    {
        return new BigDecimal[]{new BigDecimal(predicted), new BigDecimal(done),
                new BigDecimal(cannot), new BigDecimal(pending)};
    }

    private static void assertEquals(Object expected, Object actual)
    {
        if (expected == null ? actual != null : !expected.equals(actual))
        {
            throw new AssertionError("expected=" + expected + ", actual=" + actual);
        }
    }
}
