package com.ruoyi.system.service.impl;

/** 已完成开票按 ERP 登记月份进入预测新签/预测存量的最小回归检查。 */
public class CrmForecastInvoiceClassificationTest
{
    public static void main(String[] args)
    {
        assertEquals("xinqian_invoice", CrmForecastServiceImpl.classifyCompletedInvoiceGroup(
            "2026-09-01", "2026-09", "新签维护"));
        assertEquals("xinqian_invoice", CrmForecastServiceImpl.classifyCompletedInvoiceGroup(
            "2026/09/30", "2026-09", "新签产品推广"));
        assertEquals("kaipiao_stock", CrmForecastServiceImpl.classifyCompletedInvoiceGroup(
            "2026-01-22", "2026-09", "新签维护"));
        assertEquals("", CrmForecastServiceImpl.classifyCompletedInvoiceGroup(
            "2026-09-01", "2026-09", "存量维护"));
        assertEquals("", CrmForecastServiceImpl.classifyCompletedInvoiceGroup(
            "", "2026-09", "新签维护"));
    }

    private static void assertEquals(Object expected, Object actual)
    {
        if (expected == null ? actual != null : !expected.equals(actual))
        {
            throw new AssertionError("expected=" + expected + ", actual=" + actual);
        }
    }
}
