package com.ruoyi.agent;

import java.math.BigDecimal;
import java.util.*;
import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import com.ruoyi.common.exception.ServiceException;

/** One business source per evidence, with complete results kept outside the model context. */
final class CrmAgentEvidence {
    static void cite(Map<String, Map<String, Object>> evidence, JSONObject result, String source, String coverage,
                     String route, JSONObject query, JSONObject preview) {
        String sourceKey = source + (query.containsKey("附件编号") ? ":" + query.get("附件编号") : "");
        Map<String, Object> item = evidence.values().stream()
            .filter(entry -> sourceKey.equals(entry.get("source_key")) && !Boolean.TRUE.equals(entry.get("historical")))
            .findFirst().orElse(null);
        var normalized = new JSONObject(query);
        if (!query.containsKey("附件编号")) {
            normalized.remove("offset");
            normalized.remove("limit");
        }
        JSONObject saved = preview == null ? new JSONObject() : new JSONObject(preview);
        saved.remove("evidence_ref");
        if (saved.get("snapshot_id") != null) normalized.put("填报批次编号", saved.get("snapshot_id"));
        if (item == null) {
            item = new LinkedHashMap<>();
            item.put("ref", "E" + (evidence.size() + 1));
            item.put("source", source);
            item.put("source_key", sourceKey);
            if (route != null && route.startsWith("/") && !route.startsWith("//")) item.put("route", route);
            evidence.put(item.get("ref").toString(), item);
        }
        var groups = new ArrayList<JSONObject>();
        if (item.get("result") instanceof JSONObject previous) {
            if (previous.get("groups") instanceof Collection<?> existing) existing.forEach(value -> groups.add((JSONObject) value));
            else groups.add(JSONObject.of("query", item.get("query"), "coverage", item.get("coverage"), "result", previous));
        }
        JSONObject group = groups.stream().filter(entry -> normalized.equals(entry.getJSONObject("query"))).findFirst().orElse(null);
        if (group == null) groups.add(JSONObject.of("query", normalized, "coverage", coverage, "result", saved));
        else {
            JSONObject previous = group.getJSONObject("result");
            for (String key : List.of("rows", "details", "samples")) {
                JSONArray oldRows = previous.getJSONArray(key), newRows = saved.getJSONArray(key);
                if (oldRows == null || newRows == null) continue;
                var merged = new LinkedHashMap<String, Object>();
                for (Object row : oldRows) merged.put(identity(row), row);
                for (Object row : newRows) {
                    String identity = identity(row);
                    if (merged.get(identity) instanceof JSONObject old && row instanceof JSONObject next) old.putAll(next);
                    else merged.put(identity, row);
                }
                saved.put(key, new JSONArray(merged.values()));
            }
            group.put("coverage", coverage);
            group.put("result", saved);
        }
        item.put("query", groups.size() == 1 ? normalized : JSONObject.of("说明", "同一来源的多个筛选范围，范围可重叠，数量金额不可直接相加"));
        item.put("coverage", groups.size() == 1 ? coverage : "包含 " + groups.size() + " 个筛选范围，按范围查看完整结果；重叠范围不重复累计");
        item.put("result", groups.size() == 1 ? saved : JSONObject.of("groups", groups));
        result.put("evidence_ref", item.get("ref"));
        result.put("evidence_group", group == null ? groups.size() : groups.indexOf(group) + 1);
    }

    private static String identity(Object value) {
        if (value instanceof Map<?, ?> row) {
            Object id = row.containsKey("id") ? row.get("id") : row.get("记录编号");
            if (id != null) return "id:" + id;
        }
        return JSON.toJSONString(value);
    }

    static String preview(Object value) {
        if (!(value instanceof JSONObject data)) return JSON.toJSONString(value);
        var compact = new JSONObject(data);
        for (String key : List.of("rows", "samples", "details", "examples", "groups")) {
            JSONArray rows = data.getJSONArray(key);
            if (rows == null) continue;
            compact.put(key + "_available", rows.size());
            compact.put(key, rows.subList(0, Math.min(3, rows.size())));
            if (rows.size() > 3) compact.put("preview_only", true);
        }
        if (data.containsKey("complete")) compact.put("notice", "证据保留全部命中数据；这里仅展示少量预览，不需要翻页取证。批量核对请调用 compare_evidence，不能从预览推断全量差异。");
        // Attachment excerpts must retain their actual continuation offset, rather than skipping unread text.
        String text = data.getString("text");
        if (text != null && text.length() > 3000) {
            compact.put("text", text.substring(0, 3000));
            compact.put("next_offset", data.getIntValue("offset") + 3000);
            compact.put("has_more", true);
        }
        String output = compact.toJSONString();
        if (output.getBytes(java.nio.charset.StandardCharsets.UTF_8).length <= 12_000) return output;
        for (String key : List.of("rows", "samples", "details", "examples", "groups", "text")) compact.remove(key);
        compact.put("preview_only", true);
        compact.put("notice", "完整数据保留在证据中。批量核对请调用 compare_evidence；附件文本请缩小读取范围。");
        output = compact.toJSONString();
        if (output.getBytes(java.nio.charset.StandardCharsets.UTF_8).length <= 12_000) return output;
        var summary = new JSONObject();
        compact.forEach((key, field) -> { if (field == null || field instanceof Number || field instanceof Boolean || field instanceof String display && display.length() <= 300) summary.put(key, field); });
        return summary.toJSONString();
    }

    static JSONObject compare(Map<String, Map<String, Object>> evidence, JSONObject args) {
        var leftData = dataset(evidence, args.getString("left_ref"), args.getIntValue("left_group", 1));
        var rightData = dataset(evidence, args.getString("right_ref"), args.getIntValue("right_group", 1));
        if (leftData.get("snapshot_id") != null && rightData.get("snapshot_id") != null && leftData.getInteger("year") != null
            && Objects.equals(leftData.getInteger("year"), rightData.getInteger("year"))
            && !Objects.equals(leftData.getLong("snapshot_id"), rightData.getLong("snapshot_id"))) {
            throw new ServiceException("两侧同年度的已完成数据来自不同批次，请重新取得同一批次后核对");
        }
        var left = rows(leftData);
        var right = rows(rightData);
        JSONArray keys = args.getJSONArray("keys"), fields = args.getJSONArray("fields");
        if (keys == null || keys.isEmpty() || keys.size() > 6 || fields == null || fields.isEmpty() || fields.size() > 8) {
            throw new ServiceException("请指定 1 至 6 个匹配字段及 1 至 8 个核对字段");
        }
        for (Object value : keys) mapping((JSONObject) value);
        for (Object value : fields) {
            var field = (JSONObject) value;
            mapping(field);
            if (!Set.of("text", "amount", "date").contains(field.getString("type", "text"))) throw new ServiceException("核对类型只能为文字、金额或日期");
            String op = field.getString("op", "eq");
            if (!Set.of("eq", "ne", "lt", "lte", "gt", "gte").contains(op)
                || field.getString("type", "text").equals("text") && !Set.of("eq", "ne").contains(op)) throw new ServiceException("核对条件无效，文字仅支持相等或不相等");
        }
        for (String side : List.of("left", "right")) {
            if (!Set.of("none", "sum", "unique").contains(args.getString(side + "_aggregate", "none"))) throw new ServiceException("汇总方式无效");
        }
        var a = index(left, keys, "left");
        var b = index(right, keys, "right");
        var all = new LinkedHashSet<List<String>>(a.keySet());
        all.addAll(b.keySet());
        var differences = new ArrayList<JSONObject>();
        long equal = 0, uncertain = 0;
        for (var key : all) {
            String businessKey = java.util.stream.IntStream.range(0, keys.size()).mapToObj(i ->
                businessLabel(keys.getJSONObject(i).getString("label", keys.getJSONObject(i).getString("left"))) + "：" + key.get(i)).reduce((x, y) -> x + "；" + y).orElse("");
            var l = a.getOrDefault(key, List.of());
            var r = b.getOrDefault(key, List.of());
            l = aggregate(l, fields, "left", args.getString("left_aggregate", "none"));
            r = aggregate(r, fields, "right", args.getString("right_aggregate", "none"));
            if (key.contains("") || l.size() > 1 || r.size() > 1) {
                uncertain++;
                differences.add(JSONObject.of("匹配依据", businessKey, "核查说明", key.contains("") ? "匹配字段缺失" : "同一业务键存在多条记录，无法唯一匹配", "基准条数", l.size(), "对照条数", r.size()));
            } else if (l.isEmpty() || r.isEmpty()) {
                differences.add(JSONObject.of("匹配依据", businessKey, "核查说明", l.isEmpty() ? "仅对照方存在" : "仅基准方存在", "基准条数", l.size(), "对照条数", r.size()));
            } else {
                boolean same = true;
                for (Object value : fields) {
                    JSONObject field = (JSONObject) value;
                    String type = field.getString("type", "text");
                    Object x = converted(l.get(0).get(field.getString("left")), type);
                    Object y = converted(r.get(0).get(field.getString("right")), type);
                    if (x == null || y == null || !satisfies(x, y, field.getString("op", "eq"))) {
                        same = false;
                        if (x == null || y == null) uncertain++;
                        differences.add(JSONObject.of("匹配依据", businessKey, "核对字段", businessLabel(field.getString("label", field.getString("left"))),
                            "基准值", x, "对照值", y, "差额（对照减基准，元）", x instanceof BigDecimal n && y instanceof BigDecimal m ? m.subtract(n) : null,
                            "日期差（对照减基准，天）", type.equals("date") && x != null && y != null ? java.time.temporal.ChronoUnit.DAYS.between(java.time.LocalDate.parse(x.toString()), java.time.LocalDate.parse(y.toString())) : null,
                            "核查说明", x == null || y == null ? "字段缺失或无效，待核实" : "未符合核对条件"));
                    }
                }
                if (same) equal++;
            }
        }
        var categories = new TreeMap<String, JSONObject>();
        for (var difference : differences) {
            String label = difference.getString("核对字段", "关联完整性") + "：" + difference.getString("核查说明");
            var category = categories.computeIfAbsent(label, ignored -> JSONObject.of("差异类型", label, "条数", 0L));
            category.put("条数", category.getLongValue("条数") + 1);
            BigDecimal amount = difference.getBigDecimal("差额（对照减基准，元）");
            if (amount != null) {
                category.put("净差额（元）", Objects.requireNonNullElse(category.getBigDecimal("净差额（元）"), BigDecimal.ZERO).add(amount));
                String direction = amount.signum() < 0 ? "减少合计（元）" : "增加合计（元）";
                category.put(direction, Objects.requireNonNullElse(category.getBigDecimal(direction), BigDecimal.ZERO).add(amount.abs()));
            }
            Long days = difference.getLong("日期差（对照减基准，天）");
            if (days != null) {
                String direction = days < 0 ? "最大提前天数" : "最大延后天数";
                category.put(direction, Math.max(category.getLongValue(direction), Math.abs(days)));
            }
        }
        return JSONObject.of("基准记录数", left.size(), "对照记录数", right.size(), "核查业务项数", all.size(), "符合核对条件业务项数", equal,
            "未通过或待核实业务项数", all.size() - equal, "差异分类", categories.values(),
            "差异及待核实项数", differences.size(), "待核实字段或业务项数", uncertain, "rows", differences, "complete", true,
            "口径", "按完整业务键双向核对，差额为对照减基准；重复键、缺键和无效值不强行匹配。差异明细含字段差异及单侧记录，不能当作合同数量。");
    }

    private static void mapping(JSONObject mapping) {
        if (mapping == null || mapping.getString("left", "").isBlank() || mapping.getString("right", "").isBlank()) throw new ServiceException("请指定两侧字段名称");
    }
    private static boolean satisfies(Object baseline, Object actual, String op) {
        int comparison = baseline instanceof BigDecimal x && actual instanceof BigDecimal y ? y.compareTo(x) : actual.toString().compareTo(baseline.toString());
        return switch (op) {
            case "eq" -> comparison == 0;
            case "ne" -> comparison != 0;
            case "lt" -> comparison < 0;
            case "lte" -> comparison <= 0;
            case "gt" -> comparison > 0;
            default -> comparison >= 0;
        };
    }
    private static String businessLabel(String field) {
        if (field != null && field.matches(".*[\\p{IsHan}].*")) return field;
        return switch (Objects.toString(field, "")) {
            case "customer_name", "customer" -> "客户名称";
            case "contract_no" -> "合同编号";
            case "product_mode", "product_module" -> "产品模块";
            case "payment_round" -> "回款笔次";
            case "responsible" -> "客户经理";
            case "contract_amount" -> "合同总金额";
            case "estimated_amount" -> "预测维护金额";
            case "actual_amount" -> "预计／实际签署金额";
            case "invoice_amount" -> "实际开票金额";
            case "paid_amount" -> "实际回款金额";
            case "amount" -> "金额";
            case "maintain_start" -> "维护开始时间";
            default -> "业务字段";
        };
    }

    private static List<JSONObject> aggregate(List<JSONObject> rows, JSONArray fields, String side, String mode) {
        if (rows.size() <= 1 || mode.equals("none")) return rows;
        var result = new JSONObject();
        for (Object value : fields) {
            JSONObject field = (JSONObject) value;
            String name = field.getString(side), type = field.getString("type", "text");
            var values = rows.stream().map(row -> converted(row.get(name), type)).toList();
            if (values.contains(null)) result.put(name, null);
            else if (mode.equals("sum") && type.equals("amount")) result.put(name, values.stream().map(BigDecimal.class::cast).reduce(BigDecimal.ZERO, BigDecimal::add));
            else if (values.stream().distinct().count() == 1) result.put(name, values.get(0));
            else return rows; // Conflicting totals or dates cannot be collapsed into one business fact.
        }
        return List.of(result);
    }

    private static Object converted(Object value, String type) {
        if (value == null || value.toString().isBlank()) return null;
        return switch (type) {
            case "amount" -> value instanceof BigDecimal number ? number.stripTrailingZeros() : CrmAgentAnnualAudit.amount(value.toString());
            case "date" -> {
                try { yield com.ruoyi.common.utils.poi.CrmExcelDates.format(com.ruoyi.common.utils.poi.CrmExcelDates.parse(value.toString(), "核对日期")); }
                catch (IllegalArgumentException ex) { yield null; }
            }
            default -> value.toString().strip();
        };
    }

    private static Map<List<String>, List<JSONObject>> index(List<JSONObject> rows, JSONArray keys, String side) {
        var result = new LinkedHashMap<List<String>, List<JSONObject>>();
        for (var row : rows) {
            var key = keys.stream().map(JSONObject.class::cast)
                .map(field -> Objects.toString(row.get(field.getString(side)), "").strip()).toList();
            result.computeIfAbsent(key, ignored -> new ArrayList<>()).add(row);
        }
        return result;
    }

    private static JSONObject dataset(Map<String, Map<String, Object>> evidence, String ref, int group) {
        Map<String, Object> item = ref == null ? null : evidence.get(ref);
        if (item == null) throw new ServiceException("请使用本轮有效证据编号");
        JSONObject result = item.get("result") instanceof JSONObject stored ? stored : JSON.parseObject(JSON.toJSONString(item.get("result")));
        if (result == null) throw new ServiceException("证据没有保存可核对的业务明细");
        JSONArray groups = result.getJSONArray("groups");
        if (groups != null) {
            if (group < 1 || group > groups.size()) throw new ServiceException("证据范围序号无效");
            result = groups.getJSONObject(group - 1).getJSONObject("result");
        }
        return result;
    }

    private static List<JSONObject> rows(JSONObject result) {
        if (result.getBooleanValue("truncated") || result.getBooleanValue("samples_truncated") || result.getBooleanValue("另有待核对样本")
            || result.containsKey("complete") && !result.getBooleanValue("complete")) {
            throw new ServiceException("该证据只包含部分记录，请重新取得完整业务数据后核对");
        }
        JSONArray rows = result.getJSONArray("rows");
        if (rows == null) rows = result.getJSONArray("details");
        if (rows == null) throw new ServiceException("该证据仅有汇总，不能代替业务明细核对");
        if (result.getIntValue("offset") > 0 || result.getLongValue("row_count", rows.size()) > rows.size()) {
            throw new ServiceException("该历史证据的明细不完整，请重新取得完整业务数据");
        }
        var flattened = new ArrayList<JSONObject>();
        for (Object value : rows) {
            var row = new JSONObject((JSONObject) JSON.toJSON(value));
            if (row.get("data_json") instanceof JSONObject json) row.putAll(json);
            flattened.add(row);
        }
        return flattened;
    }
}
