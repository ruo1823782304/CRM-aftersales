package com.ruoyi.system.utils;

import java.util.*;
import com.ruoyi.common.exception.ServiceException;
import com.ruoyi.system.domain.CrmMarketResearch.*;
import com.ruoyi.system.domain.CrmMarketResearch.Record;

/** 每个任务独立配置，推荐只生成待确认的规则，不推断业务成果。 */
public final class CrmMarketResearchAnalysis
{
    private CrmMarketResearchAnalysis() { }

    public static Analysis recommend(List<Field> fields)
    {
        Analysis result = new Analysis(); result.completionMode = "manual";
        for (Field field : fields)
        {
            if (CrmMarketResearchExcel.KEYS.containsValue(field.id)) continue;
            if (field.label.contains("完成调研") && field.options.contains("是") && field.options.contains("否"))
            {
                result.completionMode = "field"; result.completionField = field.id;
                result.completedValues = List.of("是"); result.incompleteValues = List.of("否");
            }
        }
        for (Field field : fields)
        {
            if (CrmMarketResearchExcel.KEYS.containsValue(field.id) || Objects.equals(result.completionField, field.id)) continue;
            if (field.options.isEmpty() && !field.label.startsWith("是否") && !field.label.contains("是否")) continue;
            AnalysisMetric metric = new AnalysisMetric(); metric.fieldId = field.id; metric.label = field.label;
            metric.kind = "distribution";
            result.metrics.add(metric);
            if (result.metrics.size() == 3) break;
        }
        return result;
    }

    public static Field field(List<Field> fields, String id)
    {
        return fields.stream().filter(field -> Objects.equals(field.id, id) && !CrmMarketResearchExcel.KEYS.containsValue(id))
            .findFirst().orElseThrow(() -> new ServiceException("分析字段不属于当前任务"));
    }

    private static void values(Field field, List<String> values)
    {
        if (values == null || values.size() > 100 || new HashSet<>(values).size() != values.size()
            || values.stream().anyMatch(value -> value == null || value.isBlank() || value.length() > 200
                || !field.options.isEmpty() && !field.options.contains(value))) throw new ServiceException("分析取值无效或不在任务枚举中");
    }

    public static Analysis validate(List<Field> fields, Analysis config)
    {
        if (config == null || config.completionMode == null || !Set.of("none", "manual", "field").contains(config.completionMode)
            || config.metrics == null || config.metrics.size() > 3) throw new ServiceException("完成口径无效或分析项超过3个");
        if ("field".equals(config.completionMode))
        {
            Field field = field(fields, config.completionField);
            values(field, config.completedValues); values(field, config.incompleteValues);
            if (config.completedValues.isEmpty() || !Collections.disjoint(config.completedValues, config.incompleteValues))
                throw new ServiceException("请选择完成取值，且完成与未完成取值不能重叠");
        }
        for (AnalysisMetric metric : config.metrics)
        {
            if (metric == null || metric.label == null || metric.label.isBlank() || metric.label.length() > 100
                || metric.kind == null || !Set.of("count", "distribution").contains(metric.kind)) throw new ServiceException("分析项名称或统计方式无效");
            values(field(fields, metric.fieldId), metric.values);
            if ("count".equals(metric.kind) && metric.values.isEmpty()) throw new ServiceException("计数分析项必须选择匹配值");
            if (metric.completedOnly && "none".equals(config.completionMode)) throw new ServiceException("仅统计已完成需要先配置完成口径");
        }
        return config;
    }

    public static String completion(Task task, Record row)
    {
        return Boolean.TRUE.equals(row.completed) ? "已完成" : "未完成";
    }

    public static boolean matches(Map<String, Object> row, AnalysisMetric metric, String value, boolean bucket)
    {
        if (metric.completedOnly && !"已完成".equals(row.get("completionStatus"))) return false;
        String actual = Objects.toString(row.get(metric.fieldId), "");
        return bucket ? (actual.isBlank() ? "" : actual).equals(value) : metric.values.contains(actual);
    }

    public static Map<String, Object> summary(Task task, List<Map<String, Object>> rows)
    {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("taskId", task.id); result.put("name", task.name); result.put("status", task.status);
        result.put("configured", true); result.put("completionMode", "manual");
        result.put("version", task.analysis == null ? null : task.analysis.version);
        result.put("recordCount", rows.size()); result.put("managerCount", rows.stream().map(row -> row.get("responsibleUserId")).distinct().count());
        result.put("institutionCount", rows.stream().map(row -> row.get("institutionName")).distinct().count());
        for (var entry : Map.of("completedCount", "已完成", "incompleteCount", "未完成", "unknownCount", "未确认").entrySet())
            result.put(entry.getKey(), rows.stream().filter(row -> entry.getValue().equals(row.get("completionStatus"))).count());
        long unknown = ((Number)result.get("unknownCount")).longValue();
        result.put("completionRate", unknown > 0 || rows.isEmpty() ? null
            : ((Number)result.get("completedCount")).doubleValue() * 100 / rows.size());
        List<Map<String, Object>> metrics = new ArrayList<>();
        if (task.analysis != null) for (int index = 0; index < task.analysis.metrics.size(); index++)
        {
            AnalysisMetric metric = task.analysis.metrics.get(index);
            List<Map<String, Object>> eligible = rows.stream().filter(row -> !metric.completedOnly || "已完成".equals(row.get("completionStatus"))).toList();
            Map<String, Object> item = new LinkedHashMap<>(); item.put("index", index); item.put("label", metric.label); item.put("kind", metric.kind);
            item.put("completedOnly", metric.completedOnly); item.put("scopeCount", eligible.size());
            if ("count".equals(metric.kind)) item.put("count", eligible.stream().filter(row -> matches(row, metric, null, false)).map(row -> row.get("institutionName")).distinct().count());
            else
            {
                // ponytail: 原值分布最多100组；长文本更多分组时改用任务内搜索/专属分析，避免首页返回全文。
                Set<String> distinct = new LinkedHashSet<>();
                eligible.forEach(row -> { String value = Objects.toString(row.get(metric.fieldId), ""); distinct.add(value.isBlank() ? "" : value); });
                List<Map<String, Object>> buckets = new ArrayList<>();
                distinct.stream().limit(100).forEach(value -> buckets.add(Map.of("value", value, "label", value.isBlank() ? "未填写（空白）" : value,
                    "count", eligible.stream().filter(row -> matches(row, metric, value, true)).map(row -> row.get("institutionName")).distinct().count())));
                item.put("buckets", buckets); item.put("truncated", distinct.size() > 100);
            }
            metrics.add(item);
        }
        result.put("metrics", metrics);
        List<Map<String, Object>> managers = new ArrayList<>();
        Map<Object, List<Map<String, Object>>> grouped = new LinkedHashMap<>();
        rows.forEach(row -> grouped.computeIfAbsent(row.get("responsibleUserId"), ignored -> new ArrayList<>()).add(row));
        grouped.forEach((id, records) -> {
            Map<String, Object> manager = new LinkedHashMap<>(); manager.put("userId", id); manager.put("name", records.get(0).get("serviceManager")); manager.put("recordCount", records.size());
            manager.put("completedCount", records.stream().filter(row -> "已完成".equals(row.get("completionStatus"))).count());
            managers.add(manager);
        });
        result.put("managers", managers);
        return result;
    }
}
