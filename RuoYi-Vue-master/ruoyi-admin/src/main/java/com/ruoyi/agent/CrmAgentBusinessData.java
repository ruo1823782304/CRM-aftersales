package com.ruoyi.agent;

import java.math.BigDecimal;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.*;
import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONObject;
import com.ruoyi.common.exception.ServiceException;

/** Reads a single completed snapshot; classification uses all signers before applying the requested filters. */
final class CrmAgentBusinessData {
    static JSONObject query(CrmAgentData data, CrmAgentData.Scope scope, JSONObject args, boolean masked) {
        LocalDate from = date(args, "from"), until = date(args, "until");
        if (!until.isAfter(from) || from.getYear() != until.minusDays(1).getYear()) {
            throw new ServiceException("请指定同一自然年内的开始日期和截止界限，截止界限当天不含");
        }
        String metric = args.getString("metric");
        if (!Set.of("sign", "invoice", "payment").contains(Objects.toString(metric, ""))) throw new ServiceException("请选择新签、开票或回款");
        for (String key : List.of("person", "customer", "contract", "category", "origin")) {
            if (args.getString(key, "").length() > 200) throw new ServiceException("筛选条件过长");
        }
        if (!Set.of("", "增量", "存量", "不区分", "待核实").contains(args.getString("origin", ""))) throw new ServiceException("增量存量筛选条件无效");
        String sql = """
            WITH snapshot AS (
              SELECT id,create_time FROM crm_completed_upload
              WHERE status=? OR status IS NULL OR status NOT LIKE '历史导入-%'
              ORDER BY COALESCE(status=?,0) DESC,update_time DESC,create_time DESC,id DESC LIMIT 1
            )
            SELECT s.id AS snapshot_id,s.create_time,d.id,d.sheet_type,d.data_json,d.row_index
            FROM snapshot s LEFT JOIN crm_completed_data d ON d.upload_id=s.id
              AND d.sheet_type IN ('xinqian_standard','xinqian_product','xinqian_work_order','xinqian_commerce','kaipiao','huikuan')
              AND /*owner_scope*/
            ORDER BY d.id
            """.replace("/*owner_scope*/", CrmAgentData.ownerSql(scope, "crm_completed_data", "d"));
        var source = new ArrayList<JSONObject>();
        var signed = new HashSet<String>();
        var undated = new HashSet<String>();
        Long snapshot = null;
        String uploaded = null;
        try (var connection = data.connection(); var statement = connection.prepareStatement(sql)) {
            statement.setQueryTimeout(10);
            statement.setString(1, "历史导入-" + from.getYear());
            statement.setString(2, "历史导入-" + from.getYear());
            try (var rows = statement.executeQuery()) {
                while (rows.next()) {
                    snapshot = rows.getLong("snapshot_id");
                    uploaded = rows.getString("create_time");
                    if (rows.getObject("id") == null) continue;
                    JSONObject row = normalize(rows.getLong("id"), rows.getString("sheet_type"), JSON.parseObject(rows.getString("data_json")), rows.getInt("row_index"));
                    LocalDate date = businessDate(row.getString("业务日期"));
                    String contract = row.getString("合同编号");
                    if ("新签".equals(row.getString("业务")) && contract != null && !contract.isBlank()) {
                        if (date == null) undated.add(contract);
                        else if (date.getYear() == from.getYear()) signed.add(contract);
                    }
                    String business = "sign".equals(metric) ? "新签" : "invoice".equals(metric) ? "开票" : "回款";
                    if (!business.equals(row.getString("业务")) || !matches(row, "客户经理", args, "person")
                        || !matches(row, "客户名称", args, "customer") || !matches(row, "合同编号", args, "contract")
                        || !categoryMatches(row, args)
                        || date != null && (date.isBefore(from) || !date.isBefore(until))) continue;
                    if (source.size() >= CrmAgentData.MAX_EVIDENCE_ROWS) throw new ServiceException("筛选命中超过 20000 条，请缩小期间或人员后完整核查");
                    source.add(row);
                }
            }
        } catch (SQLException ex) {
            throw new ServiceException("已完成业务数据读取失败或超时，未使用不完整结果核查");
        }
        var result = filter(source, args, from, until, masked, signed, undated);
        result.put("snapshot_id", snapshot);
        result.put("uploaded_at", uploaded);
        if (snapshot == null) throw new ServiceException("没有可用的已完成数据快照");
        return result;
    }

    static JSONObject normalize(long id, String sheet, JSONObject raw, int row) {
        boolean sign = sheet.startsWith("xinqian_");
        String category = sign ? CrmAgentAnnualAudit.SIGN_CATEGORIES.get(sheet)
            : first(raw, sheet.equals("kaipiao") ? "开票类型" : "回款类型");
        String paymentType = sign ? category : paymentType(category);
        String rawDate = first(raw, sign ? "合同签署时间" : sheet.equals("kaipiao") ? "实开票时间" : "实回款时间", sign ? "签署时间" : "");
        LocalDate actualDate = businessDate(rawDate);
        return JSONObject.of("记录编号", id, "业务", sign ? "新签" : sheet.equals("kaipiao") ? "开票" : "回款",
            "合同类别", "商务".equals(paymentType) || "商务款".equals(paymentType) || "工单".equals(paymentType) ? "非专职商务合同" : "维护".equals(paymentType) ? "维护合同" : "制度包".equals(paymentType) ? "制度包合同" : "",
            "款项类型", paymentType, "填报款项类型", sign ? null : category,
            "客户名称", first(raw, "实际客户名称", "客户名称"), "客户经理", first(raw, sign ? "客服专员" : "客户经理"),
            "合同编号", first(raw, "合同编号"), "产品模块", first(raw, "产品名称", "产品模块"),
            "产品编码", first(raw, "产品编码"), "回款笔次", first(raw, "回款笔次"),
            "业务日期", actualDate == null ? null : actualDate.toString(), "原填报业务日期", rawDate,
            "金额（元）", CrmAgentAnnualAudit.amount(first(raw, sign ? sheet.equals("xinqian_standard") ? "维护金额" : "售卖金额" : sheet.equals("kaipiao") ? "开票金额" : "回款金额")),
            "合同总金额（元）", CrmAgentAnnualAudit.amount(first(raw, "合同金额")),
            "全年可开票金额（元）", CrmAgentAnnualAudit.amount(first(raw, "全年可开票金额")),
            "应付金额（元）", CrmAgentAnnualAudit.amount(first(raw, "应付金额")),
            "维护开始日期", first(raw, "维护开始日期"), "维护结束日期", first(raw, "维护结束日期"),
            "应开票时间", first(raw, "应开票时间"), "应回款时间", first(raw, "应回款时间"), "填报表行号", row > 0 ? row : null);
    }

    static JSONObject filter(List<JSONObject> source, JSONObject args, LocalDate from, LocalDate until, boolean masked) {
        var signed = new HashSet<String>();
        var undatedSignContracts = new HashSet<String>();
        for (var row : source) {
            if (!"新签".equals(row.getString("业务"))) continue;
            String contract = row.getString("合同编号");
            if (contract == null || contract.isBlank()) continue;
            LocalDate date = businessDate(row.getString("业务日期"));
            if (date != null && date.getYear() == from.getYear()) signed.add(contract);
            else if (date == null) undatedSignContracts.add(contract);
        }
        return filter(source, args, from, until, masked, signed, undatedSignContracts);
    }

    private static JSONObject filter(List<JSONObject> source, JSONObject args, LocalDate from, LocalDate until, boolean masked,
                                     Set<String> signed, Set<String> undatedSignContracts) {
        String business = switch (args.getString("metric")) { case "sign" -> "新签"; case "invoice" -> "开票"; default -> "回款"; };
        var selected = new ArrayList<JSONObject>();
        long unknownDates = 0, unknownAmounts = 0, unknownOrigins = 0;
        BigDecimal total = BigDecimal.ZERO;
        var groups = new TreeMap<String, JSONObject>();
        for (var row : source) {
            if (!business.equals(row.getString("业务"))) continue;
            if (!matches(row, "客户经理", args, "person") || !matches(row, "客户名称", args, "customer")
                || !matches(row, "合同编号", args, "contract")) continue;
            if (!categoryMatches(row, args)) continue;
            LocalDate date = businessDate(row.getString("业务日期"));
            if (date != null && (date.isBefore(from) || !date.isBefore(until))) continue;
            String origin = "新签".equals(business) ? "不适用" : origin(row, signed, undatedSignContracts);
            if (!args.getString("origin", "").isBlank() && !args.getString("origin").equals(origin)) continue;
            var copy = new JSONObject(row);
            copy.put("增量／存量", origin);
            if (date == null) { unknownDates++; copy.put("核查说明", "业务日期缺失或无效，无法确认是否属于本期间，不计入期间金额"); }
            BigDecimal amount = row.getBigDecimal("金额（元）");
            if (date != null && amount == null) unknownAmounts++;
            if (date != null && amount != null) total = total.add(amount);
            if ("待核实".equals(origin)) unknownOrigins++;
            String label = "新签".equals(business) ? row.getString("合同类别") : row.getString("款项类型") + "·" + origin;
            JSONObject group = groups.computeIfAbsent(label, key -> JSONObject.of("分类", key, "期间条数", 0L, "金额（元）", BigDecimal.ZERO));
            if (date != null) {
                group.put("期间条数", group.getLongValue("期间条数") + 1);
                if (amount != null) group.put("金额（元）", group.getBigDecimal("金额（元）").add(amount));
            }
            if (masked) mask(copy);
            selected.add(copy);
        }
        return JSONObject.of("table", "crm_completed_data", "year", from.getYear(), "rows", selected, "row_count", selected.size(),
            "period_rows", selected.size() - unknownDates, "amount", total, "unknown_dates", unknownDates,
            "unknown_amounts", unknownAmounts, "unknown_origins", unknownOrigins, "breakdown", groups.values(),
            "complete", true, "truncated", false, "口径", "按实际业务日期筛选；增量以同年全部已完成新签合同编号判定，人员和客户筛选在分类后执行。日期待核实记录另列且不计入期间金额。金额为产品或笔次金额，合同总额不可按行重复相加。");
    }

    static String origin(JSONObject row, Set<String> signed, Set<String> undated) {
        String type = Objects.toString(row.getString("款项类型"), "");
        if (type.equals("项目尾款")) return "不区分";
        if (type.isBlank() || type.equals("待核实")) return "待核实";
        String contract = row.getString("合同编号"), round = row.getString("回款笔次");
        if (round == null || !round.matches(".+-[1-9][0-9]*")) return "待核实";
        String derived = round.substring(0, round.lastIndexOf('-'));
        if (contract == null || contract.isBlank()) contract = derived;
        if (!contract.equals(derived)) return "待核实";
        return signed.contains(contract) ? "增量" : undated.contains(contract) ? "待核实" : "存量";
    }

    static void mask(JSONObject row) {
        for (String key : List.of("客户名称", "客户经理", "合同编号", "产品模块", "产品编码", "回款笔次")) {
            String value = row.getString(key);
            if (value != null && !value.isBlank()) row.put(key, "标识-" + CrmAgentData.sha256(value).substring(0, 12));
        }
    }

    private static boolean matches(JSONObject row, String field, JSONObject args, String key) {
        String expected = args.getString(key, "").strip();
        return expected.isEmpty() || expected.equals(row.getString(field));
    }
    private static boolean categoryMatches(JSONObject row, JSONObject args) {
        String category = args.getString("category", "").strip();
        category = switch (category) {
            case "标准维护" -> "维护";
            case "制度升级" -> "制度包";
            case "非专职商务" -> "非专职商务合同";
            case "商务合同", "商务款项" -> "商务款";
            default -> category;
        };
        if (category.equals("商务款") && "商务".equals(row.getString("款项类型"))) return true;
        return category.isEmpty() || category.equals(row.getString("合同类别")) || category.equals(row.getString("款项类型")) || category.equals(row.getString("填报款项类型"));
    }
    private static String paymentType(String value) {
        return switch (Objects.toString(value, "")) {
            case "维护", "新签维护", "存量维护" -> "维护";
            case "制度包", "新签制度包", "存量制度包" -> "制度包";
            case "工单", "新签工单", "存量工单" -> "工单";
            case "商务款", "新签商务开票", "存量商务开票", "新签商务回款", "存量商务回款", "新签产品推广", "存量产品推广" -> "商务款";
            case "项目尾款" -> "项目尾款";
            default -> "待核实";
        };
    }
    static LocalDate businessDate(String value) {
        try {
            var date = com.ruoyi.common.utils.poi.CrmExcelDates.parse(value, "业务日期");
            return date == null ? null : LocalDate.parse(com.ruoyi.common.utils.poi.CrmExcelDates.format(date));
        } catch (IllegalArgumentException ex) { return null; }
    }
    private static String first(JSONObject raw, String... keys) {
        return CrmAgentAnnualAudit.first(Arrays.stream(keys).map(raw::getString).toArray(String[]::new));
    }
    private static LocalDate date(JSONObject args, String key) {
        try { return LocalDate.parse(args.getString(key, "")); }
        catch (java.time.DateTimeException ex) { throw new ServiceException("日期格式应为 YYYY-MM-DD"); }
    }
}
