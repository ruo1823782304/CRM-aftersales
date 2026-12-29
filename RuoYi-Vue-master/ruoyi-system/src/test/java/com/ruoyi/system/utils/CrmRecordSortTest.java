package com.ruoyi.system.utils;

import java.lang.reflect.Field;
import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.apache.ibatis.builder.xml.XMLMapperBuilder;
import org.apache.ibatis.mapping.MappedStatement;
import org.apache.ibatis.session.Configuration;
import com.github.pagehelper.parser.defaults.DefaultOrderBySqlParser;
import com.github.pagehelper.PageHelper;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import com.ruoyi.common.exception.ServiceException;

/** Run with scripts/check-record-sort.ps1; the optional database check uses SELECT/EXPLAIN only. */
public class CrmRecordSortTest
{
    private static final Map<String, String> STATEMENTS = Map.ofEntries(
        Map.entry("contract", "CrmContractMapper.selectCrmContractList"),
        Map.entry("contractAnomaly", "CrmContractAnomalyMapper.selectAnomalyList"),
        Map.entry("invoice", "CrmInvoiceMapper.selectCrmInvoiceList"),
        Map.entry("invoiceAnomaly", "CrmInvoiceAnomalyMapper.selectAnomalyList"),
        Map.entry("invoiceChange", "CrmInvoiceChangeMapper.selectChangeList"),
        Map.entry("payment", "CrmPaymentMapper.selectCrmPaymentList"),
        Map.entry("paymentAnomaly", "CrmPaymentAnomalyMapper.selectAnomalyList"),
        Map.entry("paymentChange", "CrmPaymentChangeMapper.selectChangeList"),
        Map.entry("issue", "CrmIssueMapper.selectIssueList"),
        Map.entry("patch", "CrmPatchMapper.selectCrmPatchList"),
        Map.entry("patchAnomaly", "CrmPatchAnomalyMapper.selectAnomalyList"),
        Map.entry("customerService", "CrmCustomerServiceMapper.selectList"),
        Map.entry("customerServiceAnomaly", "CrmCustomerServiceAnomalyMapper.selectAnomalyList"),
        Map.entry("customerServiceDone", "CrmCustomerServiceDoneMapper.selectList"),
        Map.entry("handover", "CrmProjectHandoverMapper.selectList"),
        Map.entry("handoverAnomaly", "CrmProjectHandoverAnomalyMapper.selectAnomalyList"),
        Map.entry("mojiadi", "CrmMojiadiMapper.selectList"),
        Map.entry("businessLead", "CrmBusinessLeadMapper.selectList"),
        Map.entry("businessPromotion", "CrmBusinessPromotionMapper.selectList"),
        Map.entry("bidInfo", "CrmBidInfoMapper.selectList"),
        Map.entry("projectForecast", "CrmProjectForecastMapper.selectList"),
        Map.entry("customer", "CrmCustomerMapper.selectCrmCustomerList"),
        Map.entry("patchTask", "CrmPatchTaskMapper.selectCrmPatchTaskList"),
        Map.entry("patchTaskDetail", "CrmPatchTaskDetailMapper.selectDetailsByServiceManager"),
        Map.entry("promotionTask", "CrmBusinessPromotionTaskMapper.selectList"),
        Map.entry("promotionTaskDetail", "CrmBusinessPromotionTaskDetailMapper.selectMyTasks"),
        Map.entry("dispatchTask", "CrmDispatchTaskMapper.selectUnifiedMyTasks"),
        Map.entry("operationLog", "CrmOperationLogMapper.selectOperationLogList"),
        Map.entry("user", "SysUserMapper.selectUserList"),
        Map.entry("role", "SysRoleMapper.selectRoleList"),
        Map.entry("todo", "CrmTodoMapper.selectTodoList")
    );

    public static void main(String[] args) throws Exception
    {
        checkStartPage("contract", Map.of());
        checkStartPage("contract", Map.of("orderByColumn", "customerName", "isAsc", "asc"));
        reject(() -> checkStartPage("contract", Map.of("orderByColumn", "customerName; select 1", "isAsc", "asc")));
        reject(() -> checkStartPage("contract", Map.of("orderByColumn", "customerName", "isAsc", "desc; select 1")));
        check(CrmRecordSort.orderBy("issue", null, null) == null, "Keep default ordering without parameters");
        String causeOrder = CrmRecordSort.orderBy("issue", "cause", "asc");
        check(causeOrder.contains("(\u0060cause\u0060) asc"), "Use selected column");
        check(CrmRecordSort.orderBy("issue", "starred", "desc").contains("is_starred"), "Map nonstandard storage fields");
        reject(() -> CrmRecordSort.orderBy("issue", "cause desc; drop table crm_issue", "asc"));
        reject(() -> CrmRecordSort.orderBy("issue", "cause", "asc, submit_time desc"));
        reject(() -> CrmRecordSort.orderBy("issue", "cause", null));
        reject(() -> CrmRecordSort.orderBy("issue", null, "asc"));
        reject(() -> CrmRecordSort.orderBy("issue", "unknown", "asc", Map.of("unknown", "cause")));
        String originalDepartment = CrmRecordSort.orderBy("user", "deptName", "asc");
        check(CrmRecordSort.orderBy("user", "deptName", "asc", Map.of("deptName", "'可见部门'"))
            .contains("'可见部门'"), "Use server-owned scoped labels");
        check(originalDepartment.equals(CrmRecordSort.orderBy("user", "deptName", "asc")), "Scoped labels must not leak across requests");
        checkColumnFilters();
        DefaultOrderBySqlParser parser = new DefaultOrderBySqlParser();
        String replaced = parser.converToOrderBySql("select id, cause from crm_issue order by submit_time desc", causeOrder);
        check(!replaced.toLowerCase().contains("submit_time"), "Replace old business ordering");

        Path repo = Path.of(args.length == 0 ? "." : args[0]);
        Configuration config = new Configuration();
        config.getTypeAliasRegistry().registerAliases("com.ruoyi.system.domain");
        config.getTypeAliasRegistry().registerAliases("com.ruoyi.common.core.domain.entity");
        Path mapperRoot = repo.resolve("RuoYi-Vue-master/ruoyi-system/src/main/resources/mapper/system");
        try (var paths = Files.list(mapperRoot))
        {
            for (Path path : paths.filter(p -> p.toString().endsWith(".xml")).toList())
                try (var input = Files.newInputStream(path))
                {
                    new XMLMapperBuilder(input, config, path.toString(), config.getSqlFragments()).parse();
                }
        }
        Field field = CrmRecordSort.class.getDeclaredField("COLUMNS");
        field.setAccessible(true);
        @SuppressWarnings("unchecked")
        Map<String, Map<String, String>> lists = (Map<String, Map<String, String>>) field.get(null);
        var catalog = com.alibaba.fastjson2.JSON.parseArray(Files.readString(repo.resolve(
            "RuoYi-Vue-master/ruoyi-system/src/main/resources/crm/field-maintenance-catalog.json")));
        String url = System.getenv("CRM_SORT_CHECK_JDBC_URL");
        try (Connection db = url == null ? null : DriverManager.getConnection(url,
            System.getenv("CRM_SORT_CHECK_USER"), System.getenv("CRM_SORT_CHECK_PASSWORD")))
        {
            int count = 0;
            int explained = 0;
            for (var list : lists.entrySet())
            {
                MappedStatement statement = config.getMappedStatement("com.ruoyi.system.mapper." + STATEMENTS.get(list.getKey()));
                Object query;
                if (list.getKey().equals("projectForecast"))
                {
                    Map<String, Object> values = new HashMap<>();
                    values.put("query", new com.ruoyi.system.domain.CrmProjectForecast());
                    values.put("visibleUserIds", null);
                    query = values;
                }
                else query = statement.getParameterMap().getType().getDeclaredConstructor().newInstance();
                String sql = statement.getBoundSql(query).getSql();
                String catalogKey = list.getKey().replace("handover", "projectHandover");
                for (Object entry : catalog)
                {
                    var table = (com.alibaba.fastjson2.JSONObject) entry;
                    if (!catalogKey.equals(table.getString("key"))) continue;
                    for (Object definition : table.getJSONArray("fields"))
                    {
                        var enumField = (com.alibaba.fastjson2.JSONObject) definition;
                        if (!"ENUM".equals(enumField.getString("type")) || !enumField.getBooleanValue("displayed")) continue;
                        String key = enumField.getString("key");
                        check(list.getValue().containsKey(key), "Enum column must allow filtering: " + list.getKey() + "." + key);
                        Map<String, List<String>> filters = CrmRecordSort.columnFilters(list.getKey(),
                            com.alibaba.fastjson2.JSON.toJSONString(Map.of(key, List.of("筛选测试"))));
                        String filtered = CrmRecordSort.filterSql(list.getKey(), sql, filters, Map.of());
                        parser.converToOrderBySql(filtered, CrmRecordSort.orderBy(list.getKey(), key, "asc"));
                        if (db != null) try (var explain = db.createStatement())
                        {
                            explain.executeQuery("explain " + filtered.replace("?", "NULL")).close();
                        }
                    }
                }
                boolean explainList = db != null;
                if (db != null)
                    try (var explain = db.createStatement()) { explain.executeQuery("explain " + sql.replace("?", "NULL")).close(); }
                    catch (java.sql.SQLException ex)
                    {
                        if (ex.getErrorCode() != 1054 && ex.getErrorCode() != 1146) throw ex;
                        explainList = false;
                        System.out.println("Existing schema mismatch, SQL parsing only for " + list.getKey() + ": " + ex.getMessage());
                    }
                for (String column : list.getValue().keySet())
                    for (String direction : List.of("asc", "desc"))
                    {
                        checkStartPage(list.getKey(), Map.of("orderByColumn", column, "isAsc", direction));
                        String ordered = parser.converToOrderBySql(sql, CrmRecordSort.orderBy(list.getKey(), column, direction));
                        if (explainList)
                            try (var explain = db.createStatement())
                            {
                                explain.executeQuery("explain " + ordered.replace("?", "NULL")).close();
                                explained++;
                            }
                            catch (Exception ex) { throw new AssertionError(list.getKey() + "." + column + ": " + ex.getMessage(), ex); }
                        count++;
                    }
            }
            if (db != null) checkDatabaseValues(db);
            System.out.println("Record sort: " + lists.size() + " query whitelists, " + count
                + " generated orders parsed; " + explained + " read-only database EXPLAIN checks" + (db == null ? "" : " + value checks passed"));
        }
    }

    private static void checkColumnFilters()
    {
        String raw = "{\"canSign\":[\"是\",\"否\"]}";
        Map<String, List<String>> filters = CrmRecordSort.columnFilters("contract", raw);
        check(filters.get("canSign").equals(List.of("是", "否")), "Read multiple enum values");
        String filtered = CrmRecordSort.filterSql("contract",
            "select id, can_sign from crm_contract where responsible_user_id = ? or responsible_user_id = ? order by id desc",
            filters, Map.of());
        check(filtered.contains("(responsible_user_id = ? OR responsible_user_id = ?) AND"), "Keep scope parentheses");
        check(filtered.contains("can_sign") && filtered.contains("USING utf8mb4"), "Filter in SQL before pagination: " + filtered);
        check(filtered.contains("ORDER BY id DESC"), "Keep default order");
        check(new com.github.pagehelper.parser.defaults.DefaultCountSqlParser().getSmartCountSql(filtered).contains("can_sign"),
            "Count uses the same filter");
        String hostile = "'\\\\\" OR 1=1 -- 中文";
        String safe = CrmRecordSort.filterSql("contract", "select id from crm_contract", Map.of("canSign", List.of(hostile)), Map.of());
        check(!safe.contains(hostile) && safe.contains(java.util.HexFormat.of().formatHex(hostile.getBytes(java.nio.charset.StandardCharsets.UTF_8))),
            "Quotes, backslashes and Unicode stay in hex text literals");
        check(CrmRecordSort.filterSql("customerServiceDone", "select id, case when focus = '已完成' then '完成' else '待办' end as task_status from crm_customer_service_done",
            Map.of("taskStatus", List.of("已完成")), Map.of()).contains("CASE"), "Calculated filters use the server expression");
        reject(() -> CrmRecordSort.columnFilters("contract", "{\"id) or 1=1 --\":[\"x\"]}"));
        reject(() -> CrmRecordSort.columnFilters("contract", "{\"canSign\":\"是\"}"));
        reject(() -> CrmRecordSort.columnFilters("contract", "{\"canSign\":[1]}"));
        reject(() -> CrmRecordSort.columnFilters("contract", "{\"canSign\":[]}"));
        reject(() -> CrmRecordSort.columnFilters("contract", "null"));
    }

    private static void checkStartPage(String list, Map<String, String> parameters)
    {
        HttpServletRequest request = (HttpServletRequest) Proxy.newProxyInstance(
            CrmRecordSortTest.class.getClassLoader(), new Class<?>[]{HttpServletRequest.class},
            (proxy, method, args) -> {
                if (method.getName().equals("getParameter")) return parameters.get(args[0]);
                throw new UnsupportedOperationException(method.getName());
            });
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));
        try
        {
            CrmRecordSort.startPage(list);
            var page = PageHelper.getLocalPage();
            check(page.getPageNum() == 1 && page.getPageSize() == 10 && page.getReasonable(), "Preserve pagination defaults");
            check(java.util.Objects.equals(page.getOrderBy(), CrmRecordSort.orderBy(list,
                parameters.get("orderByColumn"), parameters.get("isAsc"))), "PageHelper must accept whitelisted expression ordering");
            check(page.getBoundSqlInterceptor() != null, "Preserve column filter interceptor");
        }
        finally
        {
            PageHelper.clearPage();
            RequestContextHolder.resetRequestAttributes();
        }
    }

    private static void checkDatabaseValues(Connection db) throws Exception
    {
        String values = "(select 1 id, cast(null as decimal(10,2)) v union all select 2, 10 union all select 3, 2 union all select 4, 0) q";
        for (String direction : List.of("asc", "desc"))
        {
            String sql = "select id from " + values + " order by " + CrmRecordSort.orderExpression("q.v", direction, "q.id asc");
            try (var statement = db.createStatement(); var rows = statement.executeQuery(sql))
            {
                int[] expected = direction.equals("asc") ? new int[]{4, 3, 2, 1} : new int[]{2, 3, 4, 1};
                for (int id : expected) check(rows.next() && rows.getInt(1) == id, "Numeric values, zero and null ordering");
            }
        }
        String text = "(select 1 id, cast(null as char(30)) v union all select 2, '' union all select 3, '原因乙' union all select 4, '原因甲') q";
        try (var statement = db.createStatement(); var rows = statement.executeQuery("select id from " + text + " order by "
            + CrmRecordSort.orderExpression("q.v", "desc", "q.id asc")))
        {
            check(rows.next() && rows.getInt(1) > 2, "Nonempty Chinese text first");
            check(rows.next() && rows.getInt(1) > 2, "Nonempty Chinese text second");
            check(rows.next() && rows.getInt(1) <= 2, "Empty values last in descending order");
        }
        StringBuilder many = new StringBuilder("(select 0 id, cast(null as decimal(10,2)) v");
        for (int id = 1; id <= 65; id++) many.append(" union all select ").append(id).append(", ").append(66 - id);
        many.append(") q");
        for (String direction : List.of("asc", "desc"))
        {
            int position = 0;
            for (int offset = 0; offset < 66; offset += 20)
                try (var statement = db.createStatement(); var rows = statement.executeQuery("select id from " + many + " order by "
                    + CrmRecordSort.orderExpression("q.v", direction, "q.id asc") + " limit " + offset + ", 20"))
                {
                    while (rows.next())
                    {
                        int expected = position == 65 ? 0 : direction.equals("asc") ? 65 - position : position + 1;
                        check(rows.getInt(1) == expected, "Global ordering across more than two pages");
                        position++;
                    }
                }
            check(position == 66, "Pagination must preserve all rows");
        }
        String dates = "(select 1 id, cast('2026-10-27 13:00:00' as datetime) v union all select 2, '2026-02-01 08:00:00' union all select 3, null union all select 4, '2026-10-27 09:00:00') q";
        try (var statement = db.createStatement(); var rows = statement.executeQuery("select id from " + dates + " order by "
            + CrmRecordSort.orderExpression("cast(q.v as datetime)", "asc", "q.id asc")))
        {
            for (int id : new int[]{2, 4, 1, 3}) check(rows.next() && rows.getInt(1) == id, "Date and time ordering");
        }
    }

    private static void reject(Runnable action)
    {
        try { action.run(); throw new AssertionError("Invalid sort must be rejected"); }
        catch (ServiceException expected) { /* expected */ }
    }

    private static void check(boolean condition, String message)
    {
        if (!condition) throw new AssertionError(message);
    }
}
