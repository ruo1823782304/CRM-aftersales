package com.ruoyi.agent;

import java.math.BigDecimal;
import java.sql.SQLException;
import java.time.DateTimeException;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.*;
import java.util.function.BooleanSupplier;
import java.util.regex.Pattern;
import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONObject;
import com.ruoyi.common.exception.ServiceException;
import com.ruoyi.system.utils.CrmForecastOverviewUtils;

final class CrmAgentAnnualAudit {
    private static final int MAX_EXAMPLES = CrmAgentData.MAX_EVIDENCE_ROWS;
    private static final Pattern DATE = Pattern.compile("(\\d{4})[-/](\\d{1,2})[-/](\\d{1,2})(?:[ T].*)?");
    private static final List<String> GROUPS = List.of("sign", "invoice", "payment");
    private static final Map<String, String> LABELS = Map.of("sign", "新签", "invoice", "存量开票", "payment", "回款");
    static final Map<String, String> SIGN_CATEGORIES = Map.of("xinqian_standard", "维护",
        "xinqian_product", "制度包", "xinqian_work_order", "工单", "xinqian_commerce", "商务");
    private static final Map<String, List<String>> FIELDS = Map.of(
        "sign", List.of("客户", "产品", "合同编号", "签署日期", "维护或售卖金额", "全年可开票金额"),
        "invoice", List.of("回款笔次", "开票日期", "开票金额"),
        "payment", List.of("回款笔次", "回款日期", "回款金额"));
    static final String COMPLETED_DATE_SQL = """
        CASE d.sheet_type
          WHEN 'kaipiao' THEN d.data_json->>'$."实开票时间"'
          WHEN 'huikuan' THEN d.data_json->>'$."实回款时间"'
          ELSE COALESCE(
            NULLIF(NULLIF(TRIM(d.data_json->>'$."合同签署时间"'),''),'null'),
            NULLIF(NULLIF(TRIM(d.data_json->>'$."签署时间"'),''),'null'),
            d.data_json->>'$."合同签署日期"')
        END
        """;

    // One consistent snapshot read. The completed date comes from each business row, not the upload time.
    private static final String SQL = """
        WITH latest AS (
          SELECT id FROM crm_completed_upload WHERE status IS NULL OR status NOT LIKE '历史导入-%'
          ORDER BY update_time DESC,create_time DESC,id DESC LIMIT 1
        ), actual AS (
          SELECT d.id,d.sheet_type,d.data_json,
            /*business_date*/ AS business_date,
            COALESCE(NULLIF(NULLIF(TRIM(d.data_json->>'$."实际客户名称"'),''),'null'),d.data_json->>'$."客户名称"') AS customer
          FROM crm_completed_data d JOIN latest ON d.upload_id=latest.id
          WHERE d.sheet_type IN ('xinqian_standard','xinqian_product','xinqian_work_order','xinqian_commerce','kaipiao','huikuan')
        )
        SELECT 1 AS completed,id,sheet_type,NULL AS forecast_month,data_json,business_date,customer,
               NULL AS product,NULL AS contract_no,NULL AS payment_round,NULL AS amount,NULL AS category
        FROM actual WHERE (LEFT(TRIM(business_date),4)=? OR business_date IS NULL OR business_date NOT REGEXP '^[0-9]{4}[-/]')
          AND (?='' OR TRIM(customer)=?)
        UNION ALL
        SELECT 0,f.id,f.sheet_type,f.forecast_month,f.data_json,NULL,f.customer_name,
               f.product_module,f.contract_no,f.payment_round,f.amount,f.category
        FROM crm_forecast_data f JOIN crm_forecast_upload u ON u.id=f.upload_id AND u.forecast_month=f.forecast_month
        WHERE f.forecast_month BETWEEN ? AND ? AND f.sheet_type IN ('xinqian','kaipiao_stock','huikuan_stock')
          AND (?='' OR COALESCE(NULLIF(TRIM(f.customer_name),''),TRIM(f.data_json->>'$."客户名称"'))=?)
        """.replace("/*business_date*/", COMPLETED_DATE_SQL);

    record Plan(int year, List<String> groups, String customer) {}
    private record Bucket(String group, String month) {}
    private record Entry(long id, List<String> key, List<Object> fields) {}

    static Plan plan(JSONObject json) {
        Integer year = json == null ? null : json.getInteger("year");
        var groups = json == null ? null : json.getJSONArray("groups");
        if (year == null || year < 2000 || year > 2100 || groups == null || groups.isEmpty()
            || groups.stream().anyMatch(group -> !GROUPS.contains(group))) {
            throw new ServiceException("未能确定核查范围，请写明自然年及新签、开票或回款");
        }
        String customer = json.getString("customer", "").strip();
        if (customer.length() > 200) throw new ServiceException("客户名称过长");
        return new Plan(year, GROUPS.stream().filter(groups::contains).toList(), customer);
    }

    static JSONObject compare(CrmAgentData data, CrmAgentData.Scope scope, Plan plan, BooleanSupplier running) {
        Map<Bucket, List<Entry>> completed = new HashMap<>();
        Map<Bucket, List<Entry>> forecast = new HashMap<>();
        Map<String, List<JSONObject>> sources = new LinkedHashMap<>();
        int unknownDates = 0, unknownInvoiceGroup = 0;
        // ponytail: memory grows with the selected year's rows. Stream grouped database comparisons if year snapshots outgrow the worker heap.
        String sql = SQL.replace("WHERE d.sheet_type", "WHERE " + CrmAgentData.ownerSql(scope, "crm_completed_data", "d") + " AND d.sheet_type")
            .replace("WHERE f.forecast_month", "WHERE " + CrmAgentData.ownerSql(scope, "crm_forecast_data", "f") + " AND f.forecast_month");
        try (var connection = data.connection(120_000); var statement = connection.prepareStatement(sql)) {
            statement.setFetchSize(Integer.MIN_VALUE);
            statement.setString(1, Integer.toString(plan.year()));
            statement.setString(2, plan.customer());
            statement.setString(3, plan.customer());
            statement.setString(4, plan.year() + "-01");
            statement.setString(5, plan.year() + "-12");
            statement.setString(6, plan.customer());
            statement.setString(7, plan.customer());
            try (var rows = statement.executeQuery()) {
                int read = 0;
                while (rows.next()) {
                    if (++read % 512 == 0 && !running.getAsBoolean()) throw new ServiceException("任务已取消");
                    String sheet = rows.getString("sheet_type");
                    String group = switch (sheet) {
                        case "kaipiao", "kaipiao_stock" -> "invoice";
                        case "huikuan", "huikuan_stock" -> "payment";
                        default -> "sign";
                    };
                    if (!plan.groups().contains(group)) continue;
                    boolean actual = rows.getBoolean("completed");
                    JSONObject json = JSON.parseObject(rows.getString("data_json"));
                    String sourceName = (actual ? "已完成" : "预测") + (actual && group.equals("invoice") ? "开票" : LABELS.get(group));
                    var sourceRows = sources.computeIfAbsent(sourceName, ignored -> new ArrayList<>());
                    if (sourceRows.size() >= CrmAgentData.MAX_EVIDENCE_ROWS) throw new ServiceException("年度单个来源超过 20000 条，请缩小核查范围");
                    sourceRows.add(actual ? CrmAgentBusinessData.normalize(rows.getLong("id"), sheet, json, 0)
                        : JSONObject.of("记录编号", rows.getLong("id"), "预测月份", rows.getString("forecast_month"),
                            "客户名称", first(rows.getString("customer"), json.getString("客户名称")),
                            "客户经理", first(json.getString("客户经理")), "产品模块", first(rows.getString("product"), json.getString("产品模块")),
                            "合同编号", rows.getString("contract_no"), "回款笔次", rows.getString("payment_round"), "预测金额（元）", rows.getBigDecimal("amount"),
                            "预计签署时间", first(json.getString("预计签署时间"), json.getString("预测签署时间")),
                            "预测维护金额", first(json.getString("预测维护金额"), json.getString("预计维护金额")),
                            "预计开票金额", json.getString("预计开票金额"), "全年可开票金额", json.getString("全年可开票金额"),
                            "预计开票时间", first(json.getString("预计开票时间"), json.getString("应开票时间")),
                            "预计回款时间", first(json.getString("预计回款时间"), json.getString("应回款时间"))));
                    LocalDate date = actual ? date(rows.getString("business_date")) : null;
                    if (actual && date == null) {
                        unknownDates++;
                        continue;
                    }
                    if (actual && date.getYear() != plan.year()) continue;
                    String month = actual ? YearMonth.from(date).toString() : rows.getString("forecast_month");
                    if (actual && "invoice".equals(group)) {
                        LocalDate erpDate = date(first(json.getString("ERP登记日期")));
                        if (erpDate == null) {
                            unknownInvoiceGroup++;
                            continue;
                        }
                        if (YearMonth.from(erpDate).toString().equals(month)) continue;
                    }
                    String customer = first(rows.getString("customer"), json.getString("客户名称"));
                    String product = first(rows.getString("product"), json.getString("产品名称"), json.getString("产品模块"));
                    String contract = first(rows.getString("contract_no"), json.getString("合同编号"));
                    String round = first(rows.getString("payment_round"), json.getString("回款笔次"));
                    List<String> key = switch (group) {
                        case "sign" -> {
                            String category = actual ? SIGN_CATEGORIES.get(sheet) : CrmForecastOverviewUtils.normalizeCategory(
                                "xinqian", first(rows.getString("category"), json.getString("合同类型")));
                            yield "其他".equals(category) ? List.of() : key(category, customer, product);
                        }
                        case "invoice" -> key(customer, round);
                        default -> key(contract, round);
                    };
                    List<Object> fields = switch (group) {
                        case "sign" -> Arrays.asList(customer, product, contract,
                            actual ? date : date(first(json.getString("预计签署时间"), json.getString("预测签署时间"))),
                            amount(first(json.getString("维护金额"), json.getString("售卖金额"),
                                json.getString("预测维护金额"), json.getString("预计维护金额"))),
                            actual ? amount(json.getString("全年可开票金额"))
                                : amount(first(json.getString("全年可开票金额"), json.getString("预计开票金额"), rows.getString("amount"))));
                        case "invoice" -> Arrays.asList(round, actual ? date
                            : date(first(json.getString("预计开票时间"), json.getString("应开票时间"))),
                            actual ? amount(json.getString("开票金额")) : amount(first(rows.getString("amount"), json.getString("应付金额"))));
                        default -> Arrays.asList(round, actual ? date
                            : date(first(json.getString("预计回款时间"), json.getString("应回款时间"))),
                            actual ? amount(json.getString("回款金额")) : amount(first(rows.getString("amount"), json.getString("应付金额"))));
                    };
                    (actual ? completed : forecast).computeIfAbsent(new Bucket(group, month), ignored -> new ArrayList<>())
                        .add(new Entry(rows.getLong("id"), key, fields));
                }
            }
        } catch (SQLException ex) {
            throw new ServiceException("年度快照读取失败或超时，请检查只读表授权或缩小核查范围");
        }

        List<JSONObject> coverage = new ArrayList<>();
        List<JSONObject> fields = new ArrayList<>();
        List<JSONObject> examples = new ArrayList<>();
        int actualTotal = 0, forecastTotal = 0, differences = 0;
        Set<String> commonMonths = new TreeSet<>();
        boolean incomplete = unknownDates > 0 || unknownInvoiceGroup > 0;
        for (String group : plan.groups()) {
            if (!running.getAsBoolean()) throw new ServiceException("任务已取消");
            var labels = FIELDS.get(group);
            int[][] counts = new int[labels.size()][3];
            for (int m = 1; m <= 12; m++) {
                String month = YearMonth.of(plan.year(), m).toString();
                var bucket = new Bucket(group, month);
                var actual = completed.getOrDefault(bucket, List.of());
                var expected = forecast.getOrDefault(bucket, List.of());
                actualTotal += actual.size();
                forecastTotal += expected.size();
                boolean comparable = !actual.isEmpty() && !expected.isEmpty();
                int matched = 0, actualOnly = 0, forecastOnly = 0, ambiguous = 0, missingKey = 0;
                if (comparable) {
                    commonMonths.add(month);
                    var a = index(actual);
                    var f = index(expected);
                    missingKey = a.getOrDefault(List.of(), List.of()).size() + f.getOrDefault(List.of(), List.of()).size();
                    Set<List<String>> keys = new LinkedHashSet<>(a.keySet());
                    keys.addAll(f.keySet());
                    keys.remove(List.of());
                    for (var key : keys) {
                        var left = a.getOrDefault(key, List.of());
                        var right = f.getOrDefault(key, List.of());
                        if (left.size() > 1 || right.size() > 1) ambiguous++;
                        else if (right.isEmpty()) actualOnly++;
                        else if (left.isEmpty()) forecastOnly++;
                        else {
                            matched++;
                            Entry l = left.get(0), r = right.get(0);
                            for (int i = 0; i < labels.size(); i++) {
                                Object x = l.fields().get(i), y = r.fields().get(i);
                                if (x == null || y == null) counts[i][2]++;
                                else if (x.equals(y)) counts[i][0]++;
                                else {
                                    counts[i][1]++;
                                    differences++;
                                    if (examples.size() >= MAX_EXAMPLES) throw new ServiceException("年度字段差异超过 20000 项，请缩小核查范围");
                                    if (examples.size() < MAX_EXAMPLES) examples.add(JSONObject.of("group", LABELS.get(group),
                                        "month", month, "field", labels.get(i), "completedId", l.id(), "forecastId", r.id(),
                                        "completed", x.toString(), "forecast", y.toString()));
                                }
                            }
                        }
                    }
                }
                incomplete |= !comparable || ambiguous > 0 || missingKey > 0;
                coverage.add(JSONObject.of("group", LABELS.get(group), "month", month, "completed", actual.size(),
                    "forecast", expected.size(), "comparable", comparable, "matched", matched,
                    "completedOnly", actualOnly, "forecastOnly", forecastOnly, "ambiguous", ambiguous, "missingKey", missingKey));
            }
            for (int i = 0; i < labels.size(); i++) {
                incomplete |= counts[i][2] > 0;
                fields.add(JSONObject.of("group", LABELS.get(group), "field", labels.get(i), "equal", counts[i][0],
                    "different", counts[i][1], "missing", counts[i][2]));
            }
        }
        return JSONObject.of("year", plan.year(), "coverage", coverage, "fields", fields, "examples", examples,
            "evidence_sources", sources,
            "completedTotal", actualTotal, "forecastTotal", forecastTotal, "commonMonths", List.copyOf(commonMonths),
            "basis", "已完成按实际业务月，预测按快照月。新签按类别、客户和产品，存量开票按客户和回款笔次，回款按合同和回款笔次匹配。金额比较实际值与预测值。",
            "unknownDates", unknownDates, "unknownInvoiceGroup", unknownInvoiceGroup,
            "differences", differences, "examplesTruncated", differences > examples.size(),
            "incomplete", incomplete);
    }

    private static Map<List<String>, List<Entry>> index(List<Entry> rows) {
        Map<List<String>, List<Entry>> result = new LinkedHashMap<>();
        for (var row : rows) result.computeIfAbsent(row.key(), ignored -> new ArrayList<>()).add(row);
        return result;
    }

    private static List<String> key(String... values) {
        var normalized = new ArrayList<String>(values.length);
        for (String value : values) {
            if (value == null) return List.of();
            normalized.add(value.toLowerCase(Locale.ROOT));
        }
        return normalized;
    }

    static String first(String... values) {
        for (String value : values) if (value != null && !value.isBlank() && !"null".equals(value)) return value.strip();
        return null;
    }

    static LocalDate date(String text) {
        if (text == null) return null;
        var match = DATE.matcher(text.strip());
        if (!match.matches()) return null;
        try {
            return LocalDate.of(Integer.parseInt(match.group(1)), Integer.parseInt(match.group(2)), Integer.parseInt(match.group(3)));
        } catch (DateTimeException ex) {
            return null;
        }
    }

    static BigDecimal amount(String text) {
        if (text == null || !text.matches("[+-]?(?:\\d+|\\d{1,3}(?:,\\d{3})+)(?:\\.\\d+)?")) return null;
        return new BigDecimal(text.replace(",", "")).stripTrailingZeros();
    }
}
