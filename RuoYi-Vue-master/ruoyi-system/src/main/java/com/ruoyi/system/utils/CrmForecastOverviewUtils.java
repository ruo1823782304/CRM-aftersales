package com.ruoyi.system.utils;

import java.math.BigDecimal;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Map;

/** 预测进度概览父子指标组装。 */
public final class CrmForecastOverviewUtils
{
    private CrmForecastOverviewUtils() {}

    public static Map<String, Object> invoiceMetric(BigDecimal[] stock, BigDecimal[] newSign)
    {
        BigDecimal[] total = new BigDecimal[4];
        for (int i = 0; i < total.length; i++) total[i] = stock[i].add(newSign[i]);

        Map<String, Object> invoice = metricRow("invoice", "开票", total);
        invoice.put("children", Arrays.asList(
                metricRow("kaipiao_stock", "存量开票", stock),
                metricRow("xinqian_invoice", "新签开票", newSign)));
        return invoice;
    }

    private static Map<String, Object> metricRow(String key, String label, BigDecimal[] slot)
    {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("key", key);
        row.put("label", label);
        row.put("predicted", slot[0]);
        row.put("done", slot[1]);
        row.put("cannot", slot[2]);
        row.put("pending", slot[3]);
        row.put("diff", slot[0].subtract(slot[1]));
        return row;
    }
}
