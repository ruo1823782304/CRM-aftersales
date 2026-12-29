package com.ruoyi.agent;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.regex.Pattern;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import com.ruoyi.common.core.domain.entity.SysUser;
import com.ruoyi.common.exception.ServiceException;
import com.ruoyi.system.utils.CrmDataScopeUtils;

@Component
class CrmAgentData {
    private static final Map<String, String> SCOPED_TABLES = Map.ofEntries(
        Map.entry("crm_contract", "contract"), Map.entry("crm_invoice", "invoice"), Map.entry("crm_payment", "payment"),
        Map.entry("crm_completed_data", "completed"), Map.entry("crm_forecast_data", "forecast"), Map.entry("crm_mojiadi", "mojiadi"),
        Map.entry("crm_business_lead", "businessLead"), Map.entry("crm_bid_info", "bidInfo"), Map.entry("crm_issue", "issue"),
        Map.entry("crm_market_research_record", "marketResearch"),
        Map.entry("crm_customer", "customer"), Map.entry("crm_customer_service", "customerService"),
        Map.entry("crm_customer_service_done", "customerServiceDone"), Map.entry("crm_project_handover", "projectHandover"),
        Map.entry("crm_patch", "patch"), Map.entry("crm_patch_task_detail", "patchTask"),
        Map.entry("crm_business_promotion", "businessPromotion"), Map.entry("crm_business_promotion_task_detail", "businessPromotionTask"),
        Map.entry("crm_project_forecast", "projectForecast"), Map.entry("crm_sign_forecast", "signForecast"),
        Map.entry("crm_signing_change", "signingChange"), Map.entry("crm_invoice_change", "invoiceChange"), Map.entry("crm_payment_change", "paymentChange"),
        Map.entry("crm_visit", "visit"), Map.entry("crm_inspection", "inspection"), Map.entry("crm_other_service", "otherService"),
        Map.entry("crm_dispatch_contract", "dispatch"), Map.entry("crm_dispatch_task", "dispatch"));
    private static final Set<String> REFERENCE_TABLES = Set.of("sys_dict_type", "sys_dict_data");
    private static final Pattern SECRET = Pattern.compile("(?i)(password|passwd|credential|secret|token|api_?key|mobile|phone|e_?mail|contact|address|file_path|file_url|attachment|download_url)");
    private static final Pattern READ_GRANT = Pattern.compile(
        "(?i)^GRANT SELECT ON `[A-Za-z0-9_]+`\\.`(?:crm_[A-Za-z0-9_]+|sys_dict_type|sys_dict_data)` TO .+$");
    private static final Pattern USAGE_GRANT = Pattern.compile("(?i)^GRANT USAGE ON \\*\\.\\* TO .+$");
    private static final Set<String> SNAPSHOT_FIELDS = Set.of("客户名称", "实际客户名称", "合同编号", "合同名称", "产品名称",
        "产品模块", "回款笔次", "签署时间", "合同签署日期", "合同签署时间", "实开票时间", "实回款时间",
        "维护金额", "售卖金额", "全年可开票金额",
        "开票金额", "回款金额", "金额", "合同金额", "实际回款金额", "实际开票金额",
        "实际签署金额", "签署金额", "客服专员", "客户经理", "售前经理", "合同类型", "款项类型",
        "产品编码", "开票大类", "开票类型", "回款大类", "回款类型", "ERP登记日期", "应付金额",
        "应开票时间", "应回款时间", "维护开始日期", "维护结束日期", "预计签署时间", "预测签署时间",
        "预测维护金额", "预计维护金额", "预计开票金额", "全年可确认收入", "预计开票时间", "预计回款时间", "完成情况");
    static final int MAX_EVIDENCE_ROWS = 20_000;

    @Value("${crm.agent.read-jdbc-url:}")
    private String jdbcUrl;
    @Value("${crm.agent.read-user:}")
    private String user;
    @Value("${crm.agent.read-password:}")
    private String password;

    record Restriction(List<String> ids, List<String> names) {}
    record Scope(boolean full, Map<String, Restriction> restrictions, String key) {}
    record Column(String type, String label) {}
    record Table(String label, Map<String, Column> columns) {}

    Scope scope(boolean full, Set<String> permissions) {
        return scope(full, permissions, full ? null : com.ruoyi.system.utils.CrmRoleLevelUtils.getCurrentResolvedUser());
    }

    Scope scope(boolean full, Set<String> permissions, SysUser actor) {
        boolean wildcard = permissions.contains("*:*:*");
        if (full && !wildcard && !permissions.contains(CrmAgentService.USE)) {
            throw new ServiceException("当前账号没有 AI 核查权限");
        }
        Map<String, Restriction> restrictions = new TreeMap<>();
        if (!full) {
            Set<Long> visible = CrmDataScopeUtils.getReadableUserIds(actor);
            List<Long> ids = visible == null || visible.isEmpty() ? List.of(-1L) : new ArrayList<>(visible);
            List<String> names = com.ruoyi.common.utils.spring.SpringUtils.getBean(com.ruoyi.system.mapper.SysUserMapper.class).selectNickNamesByUserIds(ids);
            SCOPED_TABLES.forEach((table, module) -> {
                if (!wildcard && !permissions.contains("system:" + module + ":list")) return;
                restrictions.put(table, new Restriction(strings(ids), strings(names == null ? List.of("__IMPOSSIBLE__") : names)));
            });
        }
        String key = sha256(JSON.toJSONString(List.of(full, restrictions)));
        return new Scope(full, restrictions, key);
    }

    private static List<String> strings(Object value) {
        return value instanceof Collection<?> items
            ? items.stream().map(Object::toString).distinct().sorted().toList() : null;
    }

    JSONObject countMojiadi(Scope scope, long personId, String person, LocalDate from, LocalDate until) {
        String name = "crm_mojiadi";
        var conditions = new ArrayList<String>(List.of("(responsible_user_id=? OR (responsible_user_id IS NULL AND service_manager=?))",
            "after_confirm_date>=?", "after_confirm_date<?"));
        var values = new ArrayList<Object>(List.of(personId, person, from, until));
        var columns = Map.of("responsible_user_id", new Column("bigint", ""), "service_manager", new Column("varchar", ""));
        addScope(scope, name, new Table("摸家底信息", columns), conditions, values);
        String sql = "SELECT COUNT(*) OVER() AS row_count,id,after_confirm_date FROM crm_mojiadi WHERE "
            + String.join(" AND ", conditions) + " ORDER BY after_confirm_date,id LIMIT 20001";
        List<JSONObject> samples = new ArrayList<>();
        long count = 0;
        try (var connection = connection(); var statement = connection.prepareStatement(sql)) {
            statement.setQueryTimeout(8);
            for (int i = 0; i < values.size(); i++) statement.setObject(i + 1, values.get(i));
            try (var rows = statement.executeQuery()) {
                while (rows.next()) {
                    if (samples.size() >= MAX_EVIDENCE_ROWS) throw new ServiceException("摸家底命中超过 20000 条，请缩小范围后完整核查");
                    count = rows.getLong("row_count");
                    samples.add(JSONObject.of("记录 ID", rows.getLong("id"), "调整后确认日期", rows.getDate("after_confirm_date").toLocalDate()));
                }
            }
        } catch (SQLException ex) {
            throw new ServiceException("摸家底只读统计失败或超时");
        }
        return JSONObject.of("table", name, "row_count", count, "rows", samples, "complete", true, "truncated", false);
    }

    JSONObject countCompleted(Scope scope, LocalDate from, LocalDate until) {
        return countCompleted(scope, from, until, false);
    }

    JSONObject countCompleted(Scope scope, LocalDate from, LocalDate until, boolean masked) {
        String sql = """
            WITH snapshot AS (
              SELECT id FROM crm_completed_upload WHERE status IS NULL OR status NOT LIKE '历史导入-%'
              ORDER BY update_time DESC,create_time DESC,id DESC LIMIT 1
            )
            SELECT s.id,d.id AS record_id,d.sheet_type,d.data_json,d.row_index,/*business_date*/ AS business_date
            FROM snapshot s LEFT JOIN crm_completed_data d ON d.upload_id=s.id
              AND d.sheet_type IN ('xinqian_standard','xinqian_product','xinqian_work_order','xinqian_commerce','kaipiao','huikuan')
              AND /*owner_scope*/
            ORDER BY d.id
            """.replace("/*business_date*/", CrmAgentAnnualAudit.COMPLETED_DATE_SQL)
                .replace("/*owner_scope*/", ownerSql(scope, "crm_completed_data", "d"));
        var groups = new TreeMap<String, Map<LocalDate, Long>>();
        Long snapshot = null;
        long unknown = 0;
        var details = new ArrayList<JSONObject>();
        try (var connection = connection(); var statement = connection.prepareStatement(sql)) {
            statement.setQueryTimeout(8);
            try (var rows = statement.executeQuery()) {
                while (rows.next()) {
                    snapshot = rows.getLong(1);
                    String sheet = rows.getString("sheet_type");
                    if (sheet == null) continue;
                    LocalDate date = CrmAgentBusinessData.businessDate(rows.getString("business_date"));
                    if (date == null) unknown++;
                    else groups.computeIfAbsent(sheet, ignored -> new TreeMap<>()).merge(date, 1L, Long::sum);
                    if (date == null || !date.isBefore(from) && date.isBefore(until)) {
                        if (details.size() >= MAX_EVIDENCE_ROWS) throw new ServiceException("已完成记录超过 20000 条，请缩小期间后完整核查");
                        var detail = CrmAgentBusinessData.normalize(rows.getLong("record_id"), sheet, JSON.parseObject(rows.getString("data_json")), rows.getInt("row_index"));
                        if (masked) CrmAgentBusinessData.mask(detail);
                        details.add(detail);
                    }
                }
            }
        } catch (SQLException ex) {
            throw new ServiceException("已完成快照只读统计失败或超时");
        }
        var result = completedSummary(snapshot, groups, unknown, from, until);
        result.put("rows", details);
        result.put("complete", snapshot != null);
        return result;
    }

    JSONObject completedSignAmount(Scope scope, String person, int year, LocalDate today) {
        String sql = """
            WITH snapshot AS (
              SELECT id,batch_no,create_time FROM crm_completed_upload WHERE status=? OR status IS NULL OR status NOT LIKE '历史导入-%'
              ORDER BY COALESCE(status=?,0) DESC,update_time DESC,create_time DESC,id DESC LIMIT 1
            )
            SELECT s.id,s.batch_no,s.create_time,d.sheet_type,d.row_index,/*business_date*/ AS business_date,
              COALESCE(NULLIF(TRIM(d.responsible),''),TRIM(d.data_json->>'$."客服专员"'))=? AS person_match,
              COALESCE(NULLIF(NULLIF(TRIM(d.data_json->>'$."实际客户名称"'),''),'null'),d.data_json->>'$."客户名称"') AS customer,
              d.data_json->>'$."合同编号"' AS contract_no,d.data_json->>'$."产品名称"' AS product,
              CASE WHEN d.sheet_type='xinqian_standard' THEN d.data_json->>'$."维护金额"'
                   ELSE d.data_json->>'$."售卖金额"' END AS signed_amount
            FROM snapshot s LEFT JOIN crm_completed_data d ON d.upload_id=s.id
              AND d.sheet_type IN ('xinqian_standard','xinqian_product','xinqian_work_order','xinqian_commerce')
              AND /*owner_scope*/
            ORDER BY d.sheet_type,d.row_index,d.id
            """.replace("/*business_date*/", CrmAgentAnnualAudit.COMPLETED_DATE_SQL)
                .replace("/*owner_scope*/", ownerSql(scope, "crm_completed_data", "d"));
        var amounts = new TreeMap<String, BigDecimal>();
        var counts = new TreeMap<String, Long>();
        var details = new ArrayList<JSONObject>();
        long sourceRows = 0, periodRows = 0, matched = 0, unknownDates = 0, unknownAmounts = 0;
        Long snapshot = null;
        String batch = null, uploaded = null;
        LocalDate latest = null;
        try (var connection = connection(); var statement = connection.prepareStatement(sql)) {
            statement.setQueryTimeout(8);
            String history = "历史导入-" + year;
            statement.setString(1, history);
            statement.setString(2, history);
            statement.setString(3, person);
            try (var rows = statement.executeQuery()) {
                while (rows.next()) {
                    snapshot = rows.getLong("id");
                    batch = rows.getString("batch_no");
                    uploaded = rows.getString("create_time");
                    String sheet = rows.getString("sheet_type");
                    if (sheet == null) continue;
                    sourceRows++;
                    boolean personMatch = rows.getBoolean("person_match");
                    String category = CrmAgentAnnualAudit.SIGN_CATEGORIES.get(sheet);
                    LocalDate signed = CrmAgentAnnualAudit.date(rows.getString("business_date"));
                    if (signed == null) {
                        if (personMatch) unknownDates++;
                        continue;
                    }
                    if (signed.getYear() != year || signed.isAfter(today)) continue;
                    periodRows++;
                    if (!personMatch) continue;
                    matched++;
                    counts.merge(category, 1L, Long::sum);
                    if (latest == null || signed.isAfter(latest)) latest = signed;
                    BigDecimal amount = CrmAgentAnnualAudit.amount(rows.getString("signed_amount"));
                    if (amount == null) unknownAmounts++;
                    else amounts.merge(category, amount, BigDecimal::add);
                    if (details.size() >= MAX_EVIDENCE_ROWS) throw new ServiceException("新签命中超过 20000 条，请缩小期间或人员范围后完整核查");
                    {
                        details.add(JSONObject.of("合同类别", "维护".equals(category) ? "标准维护" : category,
                            "客户名称", projection("customer_name", rows.getString("customer"), false),
                            "产品名称", projection("product_name", rows.getString("product"), false),
                            "合同编号", projection("contract_no", rows.getString("contract_no"), false),
                            "签署日期", signed.toString(), "纳入金额（元）", amount, "填报表行号", rows.getInt("row_index")));
                    }
                }
            }
        } catch (SQLException ex) {
            throw new ServiceException("已完成新签金额汇总失败或超时");
        }
        return JSONObject.of("snapshot_id", snapshot, "batch_no", batch, "uploaded_at", uploaded, "source_rows", sourceRows,
            "period_rows", periodRows, "row_count", matched, "category_counts", counts, "details", details,
            "amount", amounts.values().stream().reduce(BigDecimal.ZERO, BigDecimal::add), "complete", true,
            "breakdown", amounts, "latest_sign_date", latest, "unknown_dates", unknownDates, "unknown_amounts", unknownAmounts);
    }

    static JSONObject completedSummary(Long snapshot, Map<String, Map<LocalDate, Long>> groups, long unknown,
                                       LocalDate from, LocalDate until) {
        var breakdown = new LinkedHashMap<String, Long>();
        breakdown.put("新签", 0L);
        breakdown.put("开票", 0L);
        breakdown.put("回款", 0L);
        LocalDate latest = null;
        for (var group : groups.entrySet()) {
            String label = switch (group.getKey()) {
                case "kaipiao" -> "开票";
                case "huikuan" -> "回款";
                default -> "新签";
            };
            for (var entry : group.getValue().entrySet()) {
                LocalDate date = entry.getKey();
                if (latest == null || date.isAfter(latest)) latest = date;
                if (!date.isBefore(from) && date.isBefore(until)) breakdown.merge(label, entry.getValue(), Long::sum);
            }
        }
        return JSONObject.of("table", "crm_completed_data", "snapshot_id", snapshot,
            "row_count", breakdown.values().stream().mapToLong(Long::longValue).sum(), "breakdown", breakdown,
            "latest_business_date", latest, "unknown_dates", unknown,
            "coverage_warning", latest == null || latest.isBefore(until.minusDays(1)) || unknown > 0);
    }

    static String sha256(String text) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                .digest(text.getBytes(StandardCharsets.UTF_8)));
        } catch (java.security.NoSuchAlgorithmException ex) {
            throw new IllegalStateException(ex);
        }
    }

    Connection connection() throws SQLException {
        return connection(12_000);
    }

    Connection connection(int socketTimeout) throws SQLException {
        if (jdbcUrl.isBlank() || user.isBlank() || password.isBlank()) {
            throw new ServiceException("服务端未配置 AI 核查只读数据库，请联系系统管理员");
        }
        var properties = new java.util.Properties();
        properties.setProperty("user", user);
        properties.setProperty("password", password);
        properties.setProperty("connectTimeout", "4000");
        properties.setProperty("socketTimeout", Integer.toString(socketTimeout));
        Connection connection = DriverManager.getConnection(jdbcUrl, properties);
        try {
            boolean hasSelect = false;
            try (var statement = connection.createStatement(); var grants = statement.executeQuery("SHOW GRANTS")) {
                while (grants.next()) {
                    String grant = grants.getString(1);
                    boolean select = READ_GRANT.matcher(grant).matches();
                    if (grant.toUpperCase(Locale.ROOT).contains("WITH GRANT OPTION")
                        || (!select && !USAGE_GRANT.matcher(grant).matches())) {
                        throw new ServiceException("Agent 数据库账号必须仅授予业务表 SELECT 权限");
                    }
                    hasSelect |= select;
                }
            }
            if (!hasSelect) throw new ServiceException("Agent 数据库账号尚无业务表读取权限");
            connection.setReadOnly(true);
            return connection;
        } catch (SQLException | RuntimeException ex) {
            connection.close();
            throw ex;
        }
    }

    Map<String, Table> catalog(Scope scope) {
        Map<String, Table> result = new TreeMap<>();
        String sql = """
            SELECT c.TABLE_NAME,c.COLUMN_NAME,c.DATA_TYPE,c.COLUMN_COMMENT,t.TABLE_COMMENT
            FROM information_schema.COLUMNS c JOIN information_schema.TABLES t
              ON t.TABLE_SCHEMA=c.TABLE_SCHEMA AND t.TABLE_NAME=c.TABLE_NAME
            WHERE c.TABLE_SCHEMA=DATABASE() AND t.TABLE_TYPE='BASE TABLE'
              AND (LEFT(c.TABLE_NAME,4)='crm_' OR c.TABLE_NAME IN ('sys_dict_type','sys_dict_data'))
            ORDER BY c.TABLE_NAME,c.ORDINAL_POSITION
            """;
        try (Connection connection = connection(); var statement = connection.prepareStatement(sql)) {
            statement.setQueryTimeout(8);
            try (var rows = statement.executeQuery()) {
                while (rows.next()) {
                    String table = rows.getString(1);
                    String field = rows.getString(2);
                    String type = rows.getString(3);
                    if ((!scope.full() && !scope.restrictions().containsKey(table))
                        || !(table.startsWith("crm_") || REFERENCE_TABLES.contains(table))
                        || !identifier(table) || !identifier(field)
                        || "leader_summary_json".equals(field) || SECRET.matcher(field).find() || type.contains("blob") || type.contains("binary")) continue;
                    String tableLabel = rows.getString(5);
                    result.computeIfAbsent(table, key -> new Table(tableLabel, new LinkedHashMap<>()))
                        .columns().put(field, new Column(type, rows.getString(4)));
                }
            }
            return result;
        } catch (SQLException ex) {
            throw new ServiceException("Agent 只读数据库连接或数据目录不可用");
        }
    }

    Object describe(Map<String, Table> catalog, String name) {
        if (name != null && !name.isBlank()) return table(catalog, name);
        Map<String, String> names = new TreeMap<>();
        catalog.forEach((key, value) -> names.put(key, value.label()));
        return names;
    }

    JSONObject query(Scope scope, Map<String, Table> catalog, JSONObject request, boolean masked) {
        String name = request.getString("table");
        Table metadata = table(catalog, name);
        List<String> fields = fields(request.getJSONArray("fields"), metadata);
        String group = request.getString("group_by");
        String sum = request.getString("sum");
        if (sum != null && !numeric(column(metadata, sum).type())) {
            throw new ServiceException("汇总字段必须是数值列");
        }
        boolean aggregate = group != null || sum != null || request.getBooleanValue("count_only");
        if (group != null) column(metadata, group);
        if (aggregate && group != null && "data_json".equals(group)) {
            throw new ServiceException("请使用快照的结构化字段分组");
        }
        String select;
        if (aggregate) {
            select = (group == null ? "" : quoted(group) + ",") + "COUNT(*) AS row_count"
                + (sum == null ? "" : ",SUM(" + quoted(sum) + ") AS amount_sum");
        } else {
            if (metadata.columns().containsKey("id") && !fields.contains("id")) fields.add(0, "id");
            select = fields.stream().map(CrmAgentData::quoted).reduce((a, b) -> a + "," + b).orElseThrow();
        }
        List<Object> parameters = new ArrayList<>();
        List<String> where = new ArrayList<>();
        addScope(scope, name, metadata, where, parameters);
        addFilters(request.getJSONArray("filters"), metadata, where, parameters);
        String from = " FROM " + quoted(name) + (where.isEmpty() ? "" : " WHERE " + String.join(" AND ", where));
        String order = request.getString("sort_by");
        if (order != null) column(metadata, order);
        String suffix = aggregate
            ? (group == null ? "" : " GROUP BY " + quoted(group) + " ORDER BY " + quoted(group))
            : (order != null ? " ORDER BY " + quoted(order) + (request.getBooleanValue("descending") ? " DESC" : "")
                : metadata.columns().containsKey("id") ? " ORDER BY `id`" : "");
        if (!aggregate && order != null && !"id".equals(order) && metadata.columns().containsKey("id")) suffix += ",`id`";
        // ponytail: keep one bounded result in memory; use persisted evidence paging if a single scope exceeds 20000 rows.
        JSONObject result = select("SELECT " + select + from + suffix, parameters, name, group, sum, MAX_EVIDENCE_ROWS, 0, masked);
        if (!aggregate) result.put("row_count", result.getJSONArray("rows").size());
        return result;
    }

    JSONObject contractInvoiceDifferences(Scope scope, Map<String, Table> catalog, JSONObject args, boolean masked) {
        Table contracts = table(catalog, "crm_contract");
        Table invoices = table(catalog, "crm_invoice");
        java.time.LocalDate from = date(args, "maintain_start_from");
        java.time.LocalDate to = date(args, "maintain_start_to");
        java.time.LocalDate through = date(args, "invoice_through");
        if (to.isBefore(from) || to.isAfter(from.plusYears(2))) throw new ServiceException("维护开始期间无效或超过两年");
        List<Object> parameters = new ArrayList<>();
        List<String> where = new ArrayList<>(List.of("contract_no<>''", "customer_name<>''"));
        addScope(scope, "crm_contract", contracts, where, parameters);
        String contractWhere = String.join(" AND ", where);
        parameters.add(from);
        parameters.add(to);
        where = new ArrayList<>(List.of("contract_no<>''", "customer_name<>''", "invoice_date<=?"));
        parameters.add(through);
        addScope(scope, "crm_invoice", invoices, where, parameters);
        String sql = """
            WITH c AS (
              SELECT customer_name,contract_no,MIN(id) AS id,MIN(actual_amount) AS signed_amount
              FROM crm_contract WHERE %s GROUP BY customer_name,contract_no
              HAVING COUNT(*)=1 AND MIN(actual_amount)>0 AND MIN(maintain_start) BETWEEN ? AND ?
            ), i AS (
              SELECT customer_name,contract_no,SUM(invoice_amount) AS invoiced_amount,COUNT(*) AS invoice_rounds
              FROM crm_invoice WHERE %s GROUP BY customer_name,contract_no
            )
            SELECT c.id,c.customer_name,c.contract_no,c.signed_amount,i.invoiced_amount,i.invoice_rounds,
              i.invoiced_amount-c.signed_amount AS difference,COUNT(*) OVER () AS matched_differences
            FROM c JOIN i ON i.customer_name=c.customer_name AND i.contract_no=c.contract_no
            WHERE i.invoiced_amount>c.signed_amount ORDER BY difference DESC,c.id
            """.formatted(contractWhere, String.join(" AND ", where));
        return select(sql, parameters, "crm_contract / crm_invoice", null, null, MAX_EVIDENCE_ROWS, 0, masked);
    }

    private static java.time.LocalDate date(JSONObject input, String field) {
        String value = input.getString(field, "");
        try {
            return java.time.LocalDate.parse(value);
        } catch (java.time.format.DateTimeParseException ex) {
            throw new ServiceException("日期格式应为 YYYY-MM-DD");
        }
    }

    private JSONObject select(String sql, List<Object> parameters, String name, String group, String sum,
        int limit, int offset, boolean masked) {
        try (Connection connection = connection();
             var statement = connection.prepareStatement(sql + " LIMIT ? OFFSET ?")) {
            statement.setQueryTimeout(8);
            int pos = 1;
            for (Object value : parameters) statement.setObject(pos++, value);
            statement.setInt(pos++, limit + 1);
            statement.setInt(pos, offset);
            List<Map<String, Object>> results = new ArrayList<>();
            boolean truncated = false;
            try (ResultSet rows = statement.executeQuery()) {
                var output = rows.getMetaData();
                while (rows.next()) {
                    if (results.size() == limit) throw new ServiceException("筛选命中超过 20000 条，请缩小范围后完整核查，未将样本作为全量结果");
                    Map<String, Object> row = new LinkedHashMap<>();
                    for (int i = 1; i <= output.getColumnCount(); i++) {
                        String label = output.getColumnLabel(i);
                        row.put(label, projection(label, rows.getObject(i), masked));
                    }
                    results.add(row);
                }
            }
            return JSONObject.of("table", name, "rows", results, "result_rows", results.size(), "complete", true, "truncated", truncated,
                "group_by", group == null ? "" : group, "sum", sum == null ? "" : sum);
        } catch (SQLException ex) {
            throw new ServiceException("只读查询失败或超时，请缩小查询范围");
        }
    }

    private static List<String> fields(JSONArray requested, Table metadata) {
        List<String> result = new ArrayList<>();
        if (requested == null || requested.isEmpty()) {
            result.addAll(metadata.columns().keySet().stream().limit(10).toList());
        } else {
            if (requested.size() > 14) throw new ServiceException("单次最多查询 14 个字段");
            for (int i = 0; i < requested.size(); i++) {
                String field = requested.getString(i);
                column(metadata, field);
                if (!result.contains(field)) result.add(field);
            }
        }
        return result;
    }

    private static void addScope(Scope scope, String name, Table table, List<String> where, List<Object> values) {
        if (scope.full()) return;
        if (SCOPED_TABLES.containsKey(name)) {
            where.add(ownerSql(scope, name, ""));
            return;
        }
        Restriction restriction = scope.restrictions().get(name);
        if (restriction == null) throw new ServiceException("无权读取此业务表");
        if (restriction.ids() == null && restriction.names() == null) return;
        List<String> choices = new ArrayList<>();
        boolean hasId = table.columns().containsKey("responsible_user_id");
        if (hasId && restriction.ids() != null && !restriction.ids().isEmpty()) {
            choices.add("`responsible_user_id` IN (" + placeholders(restriction.ids().size()) + ")");
            values.addAll(restriction.ids());
        }
        String responsible = "crm_mojiadi".equals(name) ? "service_manager" : "responsible";
        if (restriction.names() != null && !restriction.names().isEmpty() && table.columns().containsKey(responsible)) {
            String match = quoted(responsible) + " IN (" + placeholders(restriction.names().size()) + ")";
            choices.add(hasId && restriction.ids() != null ? "(`responsible_user_id` IS NULL AND " + match + ")" : match);
            values.addAll(restriction.names());
        }
        where.add(choices.isEmpty() ? "1=0" : "(" + String.join(" OR ", choices) + ")");
    }

    /** 专用快照/对账 SQL 也先裁剪归属再统计；只插入服务端 ID 和十六进制姓名常量。 */
    static String ownerSql(Scope scope, String table, String alias) {
        if (scope.full()) return "1=1";
        Restriction restriction = scope.restrictions().get(table);
        if (restriction == null) throw new ServiceException("无权读取此业务表");
        if (restriction.ids() == null) throw new ServiceException("未能确定当前会话的部门数据范围");
        String prefix = alias.isEmpty() ? "" : alias + ".";
        String idSql = restriction.ids().isEmpty() ? "-1" : String.join(",", restriction.ids().stream()
            .map(id -> Long.toString(Long.parseLong(id))).toList());
        String names = restriction.names() == null || restriction.names().isEmpty() ? "NULL" : String.join(",", restriction.names().stream()
            .map(name -> "CONVERT(0x" + HexFormat.of().formatHex(name.getBytes(StandardCharsets.UTF_8)) + " USING utf8mb4) COLLATE utf8mb4_general_ci").toList());
        String ownerId = switch (table) {
            case "crm_issue" -> "primary_responsible_user_id";
            case "crm_patch" -> "service_manager_user_id";
            case "crm_project_forecast" -> "customer_manager_user_id";
            case "crm_sign_forecast" -> "owner_id";
            default -> "responsible_user_id";
        };
        String ownerName = switch (table) {
            case "crm_issue" -> "primary_responsible";
            case "crm_bid_info", "crm_business_lead" -> "customer_relation_owner";
            case "crm_mojiadi", "crm_patch", "crm_project_handover", "crm_business_promotion", "crm_market_research_record",
                "crm_business_promotion_task_detail", "crm_patch_task_detail" -> "service_manager";
            case "crm_customer", "crm_project_forecast" -> "customer_manager";
            default -> "responsible";
        };
        if (Set.of("crm_customer", "crm_patch_task_detail", "crm_invoice_change", "crm_payment_change").contains(table))
            return prefix + ownerName + " IN (" + names + ")";
        if ("crm_sign_forecast".equals(table)) return prefix + ownerId + " IN (" + idSql + ")";
        String idMatch = prefix + ownerId + " IN (" + idSql + ")";
        if ("crm_business_lead".equals(table))
            for (String id : restriction.ids()) idMatch += " OR FIND_IN_SET(" + Long.parseLong(id) + "," + prefix + "responsible_user_ids)>0";
        return "(" + idMatch + " OR (" + prefix
            + ownerId + " IS NULL AND " + prefix + ownerName + " IN (" + names + ")))";
    }

    /** 仅用于代码内固定的台账核查 SQL：在原表进入 JOIN/聚合前套用数据范围。 */
    static String scopedAuditSql(Scope scope, String sql) {
        if (scope.full()) return sql;
        var tables = Pattern.compile("(?i)\\b(FROM|JOIN)\\s+(crm_[a-z_]+)\\b").matcher(sql);
        StringBuilder result = new StringBuilder();
        while (tables.find()) {
            String table = tables.group(2).toLowerCase(Locale.ROOT);
            if (!SCOPED_TABLES.containsKey(table)) continue;
            var next = Pattern.compile("^\\s+([A-Za-z_]+)").matcher(sql.substring(tables.end()));
            boolean alias = next.find() && !Set.of("WHERE", "LEFT", "RIGHT", "INNER", "JOIN", "CROSS", "GROUP", "ORDER", "UNION", "ON")
                .contains(next.group(1).toUpperCase(Locale.ROOT));
            tables.appendReplacement(result, java.util.regex.Matcher.quoteReplacement(tables.group(1)
                + " (SELECT * FROM " + table + " WHERE " + ownerSql(scope, table, "") + ")" + (alias ? "" : " " + table)));
        }
        tables.appendTail(result);
        return result.toString();
    }

    private static String placeholders(int size) {
        return String.join(",", java.util.Collections.nCopies(size, "?"));
    }

    private static void addFilters(JSONArray filters, Table table, List<String> where, List<Object> values) {
        if (filters == null) return;
        if (filters.size() > 12) throw new ServiceException("单次最多使用 12 个查询条件");
        for (int i = 0; i < filters.size(); i++) {
            JSONObject filter = filters.getJSONObject(i);
            String name = filter.getString("column");
            Column column = column(table, name);
            if ("data_json".equals(name)) throw new ServiceException("请按快照的结构化字段筛选");
            String quoted = quoted(name);
            String op = filter.getString("op");
            String value = filter.getString("value");
            if ("empty".equals(op)) {
                where.add("(" + quoted + " IS NULL OR CAST(" + quoted + " AS CHAR)='')");
                continue;
            }
            if (value == null || value.length() > 300 || op == null) throw new ServiceException("查询条件无效");
            if ("contains".equals(op)) {
                where.add("LOCATE(?," + quoted + ")>0");
                values.add(value);
                continue;
            }
            String symbol = switch (op) {
                case "eq" -> "=";
                case "ne" -> "<>";
                case "gt" -> ">";
                case "gte" -> ">=";
                case "lt" -> "<";
                case "lte" -> "<=";
                default -> throw new ServiceException("查询比较方式无效");
            };
            where.add(quoted + symbol + "?");
            try {
                values.add(numeric(column.type()) ? new java.math.BigDecimal(value) : value);
            } catch (NumberFormatException ex) {
                throw new ServiceException("查询条件中的金额或数值格式无效");
            }
        }
    }

    private static Object projection(String label, Object value, boolean masked) {
        if (value == null || value instanceof Number || value instanceof Boolean) return value;
        if (value instanceof java.util.Date || value instanceof java.time.temporal.TemporalAccessor) return value.toString();
        String text = value.toString();
        if (masked) return text.isBlank() ? "" : "标识-" + sha256(text).substring(0, 12);
        if ("data_json".equals(label)) {
            try {
                JSONObject data = JSON.parseObject(text);
                JSONObject projected = new JSONObject();
                data.forEach((key, field) -> {
                    if (SNAPSHOT_FIELDS.contains(key) && field != null) {
                        String display = field.toString();
                        projected.put(key, display.substring(0, Math.min(240, display.length())));
                    }
                });
                return projected;
            } catch (RuntimeException ex) {
                return "快照字段无法解析";
            }
        }
        return text.substring(0, Math.min(320, text.length()));
    }

    private static boolean numeric(String type) {
        return Set.of("tinyint", "smallint", "mediumint", "int", "bigint", "decimal", "float", "double").contains(type);
    }

    private static Table table(Map<String, Table> catalog, String name) {
        Table table = name == null ? null : catalog.get(name);
        if (table == null) throw new ServiceException("数据表未授权或不存在");
        return table;
    }

    private static Column column(Table table, String name) {
        Column column = name == null ? null : table.columns().get(name);
        if (column == null) throw new ServiceException("数据字段未授权或不存在");
        return column;
    }

    private static boolean identifier(String name) {
        return name != null && name.matches("[A-Za-z_][A-Za-z0-9_]*");
    }

    private static String quoted(String name) {
        if (!identifier(name)) throw new ServiceException("数据标识无效");
        return "`" + name + "`";
    }
}

