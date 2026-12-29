package com.ruoyi.system.service;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.ArrayList;
import java.util.Objects;

/** 新签预测的固定业务规则；表头和选项可以配置，列含义及权限不随名称变化。 */
public final class CrmSignForecastRules
{
    private CrmSignForecastRules() {}
    public record Field(String key, String label, String type, List<String> options, boolean editable) {}
    public static boolean isAdmin(String name) { return "admin".equals(name); }
    public static boolean isManager(String name) { return Set.of("zhangyaoyao", "yanyue", "xieminghao").contains(name); }
    public static BigDecimal amount(Object value)
    {
        if (value == null || value.toString().isBlank()) return null;
        BigDecimal n = new BigDecimal(value.toString().trim().replace(",", "")).stripTrailingZeros();
        if ((long) n.precision() - n.scale() > 16 || n.scale() > 30)
            throw new IllegalArgumentException("金额超出允许范围（整数最多16位，小数最多30位）");
        return n;
    }
    public static void normalize(Map<String, Object> row, List<Field> fields)
    {
        for (Field f : fields)
        {
            if (f.key().equals("difference")) continue;
            Object raw = row.get(f.key());
            String text = raw == null ? "" : raw.toString().trim();
            Object value = text.isEmpty() ? null : text;
            try
            {
                if (f.type().equals("amount")) value = amount(raw);
                if (value != null && f.type().equals("date")) value = LocalDate.parse(text).toString();
            }
            catch (NumberFormatException e) { throw new IllegalArgumentException(f.label() + "请填写有效金额"); }
            catch (DateTimeParseException e) { throw new IllegalArgumentException(f.label() + "请填写有效日期"); }
            catch (IllegalArgumentException e) { throw new IllegalArgumentException(f.label() + "：" + e.getMessage()); }
            if (value != null && f.type().equals("enum") && !f.options().contains(text))
                throw new IllegalArgumentException(f.label() + "请从下拉选项选择");
            if (text.length() > (Set.of("customerName", "productName", "serviceManager").contains(f.key()) ? 200 : 1000))
                throw new IllegalArgumentException(f.label() + "内容过长");
            row.put(f.key(), value);
        }
    }
    public static void validate(Map<String, Object> row)
    {
        List<String> errors = validationErrors(row);
        if (!errors.isEmpty()) throw new IllegalArgumentException(errors.get(0));
    }
    public static List<String> validationErrors(Map<String, Object> row)
    {
        List<String> errors = new ArrayList<>();
        for (String key : List.of("customerName", "productName", "serviceManager"))
            if (row.get(key) == null) errors.add("客户名称、产品名称和客服专员必填");
        for (String key : List.of("signedAmount", "estimatedAmount", "firstInvoiceAmount", "annualInvoiceAmount", "annualPaymentAmount"))
            if (amount(row.get(key)) != null && amount(row.get(key)).signum() < 0)
                errors.add("金额不能为负数");
        lessOrEqual(row, "annualInvoiceAmount", "estimatedAmount", "全年可开票金额不能大于预计维护金额", errors);
        lessOrEqual(row, "annualPaymentAmount", "estimatedAmount", "全年可回款金额不能大于预计维护金额", errors);
        lessOrEqual(row, "firstInvoiceAmount", "annualInvoiceAmount", "首次开票金额不能大于全年可开票金额", errors);
        for (String[] pair : List.of(new String[]{"historyStart", "historyEnd"}, new String[]{"maintainStart", "maintainEnd"}))
            if (row.get(pair[0]) != null && row.get(pair[1]) != null && row.get(pair[0]).toString().compareTo(row.get(pair[1]).toString()) > 0)
                errors.add("维护结束日期不能早于开始日期");
        return errors.stream().distinct().toList();
    }
    private static void lessOrEqual(Map<String, Object> row, String a, String b, String message, List<String> errors)
    {
        BigDecimal left = amount(row.get(a)), right = amount(row.get(b));
        if (left != null && (right == null || left.compareTo(right) > 0)) errors.add(message);
    }
    public static BigDecimal difference(Map<String, Object> row)
    {
        BigDecimal a = amount(row.get("estimatedAmount")), b = amount(row.get("signedAmount"));
        return a == null || b == null ? null : a.subtract(b);
    }

    public record Problem(String fieldKey, String field, String originalValue, String rule, String reason) {}
    private static final List<String> CHECK_RULES = List.of(
        "非空枚举须属于当前选项；签署预测、维护属性必填且不能为“-”",
        "原始在用状态、备注说明的在用/停用前缀须与在用状态一致",
        "26年已签署时，签署金额非空且≥0，历史维护开始日期必填",
        "不能签署时预计维护金额为0或空、属性非延续/新增，新签日期至全年回款金额均为空",
        "能签署时维护属性为延续性维护或新增类，预计维护金额必填且≥0",
        "延续性维护须26年已签署；增加-历史连签多年仅豁免此项",
        "新增类须26年未签署，历史签署金额为0或空",
        "不再签类须预计维护金额为0或空、预测为一定不能签署",
        "预计维护金额>0时，新签日期、签署/开票月份、开票/回款金额必填",
        "差异=预计维护金额-历史签署金额（允许的空金额按0），差异为0时说明可留空，非0必填；已填说明须与金额对应",
        "金额须非负且首次开票≤全年开票≤预计维护、全年回款≤全年开票；日期严格递增、开票月份不早于签署月份",
        "有在建项目且不能签署时，制度产品为不涉及-产品制度，其他为不涉及-项目在建",
        "免费维保期内：不能签为不涉及-免维期内/产品制度，能签为新增客户/产品维护-免维到期",
        "备注说明包含停用情形时必须为一定不能签署",
        "备注说明包含免费维保期内、在用-有在建项目或在用-仅签署驻场维保时，26年是否签署须为否");

    /** 显式检查独立于保存校验；不修改源数据，字段标题只用于展示。 */
    public static List<Problem> check(Map<String, Object> row, List<Field> fields)
    {
        List<Problem> problems = new ArrayList<>();
        Map<String, Field> schema = new java.util.HashMap<>();
        fields.forEach(f -> schema.put(f.key(), f));
        java.util.function.Function<String, String> text = key -> Objects.toString(row.get(key), "").trim();
        java.util.function.Predicate<String> empty = key -> text.apply(key).isEmpty();
        class Report {
            void add(String key, int rule, String reason) {
                Field f = schema.get(key);
                Object raw = row.get(key);
                problems.add(new Problem(key, f == null ? key : f.label(), raw instanceof BigDecimal decimal ? decimal.stripTrailingZeros().toPlainString() : Objects.toString(raw, ""), "规则" + rule + "：" + CHECK_RULES.get(rule - 1), reason));
            }
            void required(String key, int rule) { if (empty.test(key)) add(key, rule, "必须填写"); }
            void equals(String key, String expected, int rule) {
                if (!text.apply(key).equals(expected)) add(key, rule, "应为“" + expected + "”");
            }
        }
        Report report = new Report();
        for (String key : List.of("usageStatus", "signedLastYear", "forecastStatus", "maintainType", "signMonth", "invoiceMonth", "differenceReason")) {
            String value = text.apply(key);
            if (Set.of("forecastStatus", "maintainType").contains(key) && (value.isEmpty() || value.equals("-")))
                report.add(key, 1, "必填，空白或“-”均为缺失");
            else if (!value.isEmpty() && (schema.get(key) == null || !schema.get(key).options().contains(value)))
                report.add(key, 1, "不属于当前规定的下拉选项");
        }
        for (String key : List.of("originalUsage", "originalRemark")) {
            String value = text.apply(key);
            for (String prefix : List.of("在用", "停用"))
                if (value.startsWith(prefix) && !text.apply("usageStatus").equals(prefix))
                    report.add("usageStatus", 2, (schema.get(key) == null ? key : schema.get(key).label()) + "以“" + prefix + "”开头，在用状态应一致");
        }
        Map<String, BigDecimal> amounts = new java.util.HashMap<>();
        for (String key : List.of("signedAmount", "estimatedAmount", "firstInvoiceAmount", "annualInvoiceAmount", "annualPaymentAmount")) {
            try {
                BigDecimal value = amount(row.get(key)); amounts.put(key, value);
                if (value != null && value.signum() < 0) report.add(key, 11, "金额不能为负数");
            } catch (IllegalArgumentException e) { report.add(key, 11, "金额无效：" + e.getMessage()); }
        }
        BigDecimal h = amounts.get("signedAmount"), m = amounts.get("estimatedAmount");
        String g = text.apply("signedLastYear"), k = text.apply("forecastStatus"), l = text.apply("maintainType"), v = text.apply("differenceReason");
        boolean cannot = k.equals("一定不能签署"), can = Set.of("27年肯定能签署", "27年可能能签署").contains(k);
        boolean renewal = l.equals("延续性维护"), added = l.startsWith("新增");
        if (g.equals("是")) { report.required("signedAmount", 3); report.required("historyStart", 3); }
        if (cannot) {
            if (m != null && m.signum() != 0) report.add("estimatedAmount", 4, "不能签署时预计维护金额只能为0或空");
            if (renewal || added) report.add("maintainType", 4, "不能签署时不得为延续性维护或新增类");
            for (String key : List.of("maintainStart", "maintainEnd", "signMonth", "invoiceMonth", "firstInvoiceAmount", "annualInvoiceAmount", "annualPaymentAmount"))
                if (!empty.test(key)) report.add(key, 4, "不能签署时必须为空，数值0不算空");
        }
        if (can) {
            if (!renewal && !added) report.add("maintainType", 5, "能签署时应为延续性维护或新增类");
            report.required("estimatedAmount", 5);
        }
        if (renewal && !v.equals("增加-历史连签多年")) report.equals("signedLastYear", "是", 6);
        if (added) {
            report.equals("signedLastYear", "否", 7);
            if (h != null && h.signum() != 0) report.add("signedAmount", 7, "新增类的历史签署金额只能为0或空");
        }
        if (l.startsWith("不再签")) {
            if (m != null && m.signum() != 0) report.add("estimatedAmount", 8, "不再签类预计维护金额只能为0或空");
            report.equals("forecastStatus", "一定不能签署", 8);
        }
        if (m != null && m.signum() > 0)
            for (String key : List.of("maintainStart", "maintainEnd", "signMonth", "invoiceMonth", "firstInvoiceAmount", "annualInvoiceAmount", "annualPaymentAmount")) report.required(key, 9);
        // U为派生字段；仅在本次检查中将允许为空的金额按0计算，保留原字段空值。
        if ((h != null || empty.test("signedAmount")) && (m != null || empty.test("estimatedAmount"))) {
            BigDecimal history = h == null ? BigDecimal.ZERO : h, estimated = m == null ? BigDecimal.ZERO : m;
            int sign = estimated.subtract(history).signum();
            if (v.isEmpty() && sign != 0) {
                report.add("differenceReason", 10, "须填写与差异金额一致的说明");
            } else if (!v.isEmpty()) {
                String expected = sign > 0 ? "增加-" : sign < 0 ? "减少-" : history.signum() == 0 && estimated.signum() == 0 ? "不变-金额为0" : "不变-金额延续";
                if (!(sign == 0 ? v.equals(expected) : v.startsWith(expected))) report.add("differenceReason", 10, "差异=" + estimated.subtract(history).toPlainString() + "，说明应为“" + expected + "”" + (sign == 0 ? "" : "类"));
            }
        }
        for (String[] pair : List.of(new String[]{"firstInvoiceAmount", "annualInvoiceAmount"}, new String[]{"annualInvoiceAmount", "estimatedAmount"}, new String[]{"annualPaymentAmount", "annualInvoiceAmount"})) {
            BigDecimal a = amounts.get(pair[0]), b = amounts.get(pair[1]);
            if (a != null && b != null && a.compareTo(b) > 0) report.add(pair[0], 11, "不得大于“" + schema.get(pair[1]).label() + "”");
        }
        for (String[] pair : List.of(new String[]{"historyStart", "historyEnd"}, new String[]{"maintainStart", "maintainEnd"})) {
            LocalDate start = null, end = null;
            for (String key : pair) if (!empty.test(key)) {
                try {
                    LocalDate date = com.ruoyi.common.utils.poi.CrmExcelDates.parse(text.apply(key), schema.get(key).label()).toInstant().atZone(java.time.ZoneId.of("Asia/Shanghai")).toLocalDate();
                    if (key.equals(pair[0])) start = date; else end = date;
                } catch (IllegalArgumentException e) { report.add(key, 11, "日期无效：" + e.getMessage()); }
            }
            if (start != null && end != null && !start.isBefore(end)) report.add(pair[1], 11, "结束日期必须晚于开始日期");
        }
        Field months = schema.get("signMonth"), invoiceMonths = schema.get("invoiceMonth");
        // 月份按实际数值比较，不能按“10月”“2月”的字符串或可编辑的选项顺序比较。
        if (months != null && invoiceMonths != null && months.options().contains(text.apply("signMonth")) && invoiceMonths.options().contains(text.apply("invoiceMonth"))) {
            String p = text.apply("signMonth"), q = text.apply("invoiceMonth");
            try {
                if (Integer.parseInt(q.replace("月", "")) < Integer.parseInt(p.replace("月", ""))) report.add("invoiceMonth", 11, "首次开票月份不得早于预计签署月份");
            } catch (NumberFormatException e) { report.add("invoiceMonth", 11, "月份选项无法识别为月份，无法比较先后"); }
        }
        String remark = text.apply("originalRemark");
        if (remark.contains("有在建项目") && cannot) report.equals("maintainType", text.apply("productName").contains("制度") ? "不涉及-产品制度" : "不涉及-项目在建", 12);
        if (remark.contains("免费维保期内")) {
            if (cannot && !Set.of("不涉及-免维期内", "不涉及-产品制度").contains(l)) report.add("maintainType", 13, "免维期内且不能签署时应为不涉及-免维期内或不涉及-产品制度");
            if (can) report.equals("maintainType", "新增客户/产品维护-免维到期", 13);
        }
        if (remark.contains("停用")) report.equals("forecastStatus", "一定不能签署", 14);
        if (List.of("免费维保期内", "在用-有在建项目", "在用-仅签署驻场维保").stream().anyMatch(remark::contains)) report.equals("signedLastYear", "否", 15);
        return problems;
    }
}
