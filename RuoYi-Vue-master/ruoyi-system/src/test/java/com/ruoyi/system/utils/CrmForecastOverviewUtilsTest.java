package com.ruoyi.system.utils;

import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 无测试框架依赖的预测进度父子汇总测试。 */
public class CrmForecastOverviewUtilsTest
{
    public static void main(String[] args)
    {
        LinkedHashMap<String, BigDecimal[]> categories = new LinkedHashMap<>();
        categories.put("标准维护", amounts("100", "30", "10", "60", "8"));
        categories.put("商务款项", amounts("40", "10", "5", "25", "2"));

        Map<String, Object> invoice = CrmForecastOverviewUtils.groupMetric(
            "kaipiao_stock", "存量开票", categories, "存量-");
        assertEquals(new BigDecimal("140"), invoice.get("predicted"));
        assertEquals(new BigDecimal("40"), invoice.get("done"));
        assertEquals(new BigDecimal("10"), invoice.get("outsideDone"));
        assertEquals(new BigDecimal("50"), invoice.get("totalDone"));

        @SuppressWarnings("unchecked")
        List<Map<String, Object>> children = (List<Map<String, Object>>) invoice.get("children");
        assertEquals(2, children.size());
        assertEquals("存量-标准维护", children.get(0).get("label"));
        assertEquals("标准维护", children.get(0).get("categoryKey"));
        assertEquals("制度包", CrmForecastOverviewUtils.normalizeCategory("xinqian", "制度升级"));
        assertEquals("项目尾款", CrmForecastOverviewUtils.normalizeCategory("huikuan_stock", "项目尾款"));
        assertEquals("标准维护", CrmForecastOverviewUtils.normalizeNewInvoiceForecastCategory("维护合同"));
        assertEquals("商务款项", CrmForecastOverviewUtils.normalizeNewInvoiceCompletedCategory("新签工单"));
        assertEquals("标准维护", CrmForecastOverviewUtils.normalizeNewInvoiceCompletedCategory("新签标准维护开票"));
        assertEquals("制度升级", CrmForecastOverviewUtils.normalizeNewInvoiceCompletedCategory("新签开票制度升级"));
        assertEquals("商务款项", CrmForecastOverviewUtils.normalizeNewInvoiceCompletedCategory("新签产品推广"));
        assertEquals("制度升级", CrmForecastOverviewUtils.normalizeStockInvoiceCompletedCategory("存量制度包"));
        assertEquals("标准维护", CrmForecastOverviewUtils.normalizeStockInvoiceCompletedCategory("新签维护"));

        Map<String, Object> newInvoice = CrmForecastOverviewUtils.groupMetric(
            "xinqian_invoice", "新签开票", categories, "新签-");
        Map<String, Object> allInvoice = CrmForecastOverviewUtils.parentMetric(
            "invoice", "开票", java.util.Arrays.asList(invoice, newInvoice));
        assertEquals(new BigDecimal("280"), allInvoice.get("predicted"));
        assertEquals(new BigDecimal("20"), allInvoice.get("outsideDone"));
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> invoiceGroups = (List<Map<String, Object>>) allInvoice.get("children");
        assertEquals(2, invoiceGroups.size());

        Map<String, Object> income = CrmForecastOverviewUtils.metricRow(
            "income", "收入", null, amounts("100", "30", "10", "60", "0"), true);
        assertEquals(null, income.get("outsideDone"));
        assertEquals(new BigDecimal("30"), income.get("totalDone"));
    }

    private static BigDecimal[] amounts(String predicted, String done, String cannot, String pending, String outside)
    {
        return new BigDecimal[]{new BigDecimal(predicted), new BigDecimal(done), new BigDecimal(cannot),
            new BigDecimal(pending), new BigDecimal(outside)};
    }

    private static void assertEquals(Object expected, Object actual)
    {
        if (expected == null ? actual != null : !expected.equals(actual))
        {
            throw new AssertionError("expected=" + expected + ", actual=" + actual);
        }
    }
}
