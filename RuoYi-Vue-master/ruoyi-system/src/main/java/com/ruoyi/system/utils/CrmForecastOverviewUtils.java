package com.ruoyi.system.utils;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 预测进度父子指标组装与类别归一化。 */
public final class CrmForecastOverviewUtils
{
    private CrmForecastOverviewUtils() {}

    public static Map<String, Object> groupMetric(String groupKey, String label,
                                                   LinkedHashMap<String, BigDecimal[]> categories)
    {
        return groupMetric(groupKey, label, categories, "");
    }

    public static Map<String, Object> groupMetric(String groupKey, String label,
                                                   LinkedHashMap<String, BigDecimal[]> categories,
                                                   String childLabelPrefix)
    {
        BigDecimal[] total = zero5();
        List<Map<String, Object>> children = new ArrayList<>();
        for (Map.Entry<String, BigDecimal[]> entry : categories.entrySet())
        {
            for (int i = 0; i < total.length; i++) total[i] = total[i].add(entry.getValue()[i]);
            children.add(metricRow(groupKey + ":" + entry.getKey(), childLabelPrefix + entry.getKey(),
                entry.getKey(), entry.getValue(), false));
        }
        Map<String, Object> parent = metricRow(groupKey, label, null, total, false);
        parent.put("children", children);
        return parent;
    }

    public static Map<String, Object> parentMetric(String groupKey, String label,
                                                    List<Map<String, Object>> children)
    {
        BigDecimal[] total = zero5();
        for (Map<String, Object> child : children)
        {
            total[0] = total[0].add(decimal(child.get("predicted")));
            total[1] = total[1].add(decimal(child.get("done")));
            total[2] = total[2].add(decimal(child.get("cannot")));
            total[3] = total[3].add(decimal(child.get("pending")));
            total[4] = total[4].add(decimal(child.get("outsideDone")));
        }
        Map<String, Object> parent = metricRow(groupKey, label, null, total, false);
        parent.put("children", children);
        return parent;
    }

    public static Map<String, Object> metricRow(String key, String label, String categoryKey,
                                                 BigDecimal[] slot, boolean income)
    {
        Map<String, Object> row = new LinkedHashMap<>();
        String groupKey = key.contains(":") ? key.substring(0, key.indexOf(':')) : key;
        row.put("key", key);
        row.put("groupKey", groupKey);
        row.put("categoryKey", categoryKey);
        row.put("label", label);
        row.put("predicted", slot[0]);
        row.put("done", slot[1]);
        row.put("pending", slot[3]);
        row.put("cannot", slot[2]);
        row.put("diff", slot[0].subtract(slot[1]));
        row.put("outsideDone", income ? null : slot[4]);
        row.put("totalDone", income ? slot[1] : slot[1].add(slot[4]));
        return row;
    }

    public static String normalizeCategory(String groupKey, String rawCategory)
    {
        String category = rawCategory == null ? "" : rawCategory.trim();
        if ("xinqian".equals(groupKey))
        {
            if (category.contains("工单")) return "工单";
            if (category.contains("商务")) return "商务";
            if (category.contains("制度")) return "制度包";
            if (category.contains("维护")) return "维护";
            return "其他";
        }
        if ("kaipiao_stock".equals(groupKey) || "huikuan_stock".equals(groupKey))
        {
            if (category.contains("商务")) return "商务款项";
            if (category.contains("项目尾款") || category.equals("尾款")) return "项目尾款";
            if (category.contains("制度")) return "制度升级";
            if (category.contains("标准维护") || category.equals("维护") || category.contains("维护款")) return "标准维护";
            return "其他";
        }
        return category.isEmpty() ? "其他" : category;
    }

    public static String normalizeNewInvoiceForecastCategory(String contractType)
    {
        String category = contractType == null ? "" : contractType.trim();
        if (category.contains("维护")) return "标准维护";
        if (category.contains("制度")) return "制度升级";
        if (category.contains("商务")) return "商务款项";
        return "其他";
    }

    public static String normalizeNewInvoiceCompletedCategory(String invoiceType)
    {
        String type = invoiceType == null ? "" : invoiceType.trim();
        if (type.contains("维护")) return "标准维护";
        if (type.contains("制度")) return "制度升级";
        if (type.contains("商务") || type.contains("工单") || type.contains("产品推广")) return "商务款项";
        return "其他";
    }

    public static String normalizeStockInvoiceCompletedCategory(String invoiceType)
    {
        String type = invoiceType == null ? "" : invoiceType.trim();
        if (type.contains("维护")) return "标准维护";
        if (type.contains("制度")) return "制度升级";
        if (type.contains("项目尾款") || "尾款".equals(type)) return "项目尾款";
        if (type.contains("产品推广") || type.contains("商务") || type.contains("工单")) return "商务款项";
        return "其他";
    }

    private static BigDecimal decimal(Object value)
    {
        if (value instanceof BigDecimal) return (BigDecimal) value;
        if (value instanceof Number) return BigDecimal.valueOf(((Number) value).doubleValue());
        if (value == null) return BigDecimal.ZERO;
        try { return new BigDecimal(String.valueOf(value)); }
        catch (Exception ignored) { return BigDecimal.ZERO; }
    }

    private static BigDecimal[] zero5()
    {
        return new BigDecimal[]{BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO};
    }
}
