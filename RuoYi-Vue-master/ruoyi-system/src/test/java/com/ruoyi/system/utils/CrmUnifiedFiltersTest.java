package com.ruoyi.system.utils;

import java.lang.reflect.Proxy;
import java.util.List;
import java.util.Map;
import com.github.pagehelper.PageHelper;
import com.github.pagehelper.BoundSqlInterceptor;
import com.ruoyi.common.exception.ServiceException;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

/** Targeted SQL checks; no database mutations or running server needed. */
public class CrmUnifiedFiltersTest
{
    public static void main(String[] args) throws Exception
    {
        checkDefaultFocus();
        checkIssueStatus();
        String scoped = "select i.id, i.customer_name from crm_invoice i where (i.responsible_user_id in (7,8) or i.responsible = '本人')";
        String filtered = CrmRecordSort.filterSql("invoice", scoped, Map.of("paymentType", List.of("含,逗号", "另一个")), Map.of(),
            Map.of("customerName", List.of("字%_'; OR 1=1 --")));
        check(filtered.contains("responsible_user_id IN (7, 8)"), "Preserve ID permissions");
        check(filtered.contains("i.responsible = '本人'"), "Preserve legacy owner permissions");
        check(filtered.toLowerCase().contains("instr("), "Literal substring search, including percent and underscore");
        check(!filtered.contains("OR 1=1 --") && !filtered.contains("含,逗号"), "User values must never become SQL syntax");
        String intersection = CrmRecordSort.filterSql("invoice", filtered, Map.of("paymentType", List.of("另一个")), Map.of());
        check(intersection.length() > filtered.length(), "Header and top filters are conjunctive");
        String blank = CrmRecordSort.filterSql("invoiceAnomaly", "select a.id from crm_invoice_anomaly a join crm_invoice i on i.id=a.invoice_id",
            Map.of("anomalyDetail", List.of("未分类", "已超期")), Map.of());
        check(blank.toLowerCase().contains("coalesce(nullif("), "Unclassified includes null and empty data");
        try { CrmRecordSort.columnFilters("invoice", "{\"customerName) or 1=1\":[\"x\"]}"); throw new AssertionError("Unknown field accepted"); }
        catch (ServiceException expected) { }

        HttpServletRequest request = (HttpServletRequest) Proxy.newProxyInstance(CrmUnifiedFiltersTest.class.getClassLoader(),
            new Class<?>[] { HttpServletRequest.class }, (proxy, method, values) -> method.getName().equals("getParameter") ? null : null);
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));
        try
        {
            CrmRecordSort.startExport("invoice");
            var page = PageHelper.getLocalPage();
            check(page.getPageSize() == 0 && Boolean.TRUE.equals(page.getPageSizeZero()) && !page.isCount(), "Export must include all filtered rows");
            check(page.getBoundSqlInterceptor() != null, "Export keeps the common filter interceptor");
        }
        finally { PageHelper.clearPage(); RequestContextHolder.resetRequestAttributes(); }
        System.out.println("PASS: exact multi-value SQL, literal text search, permission preservation, header intersection and unpaginated export.");
    }

    private static void checkDefaultFocus() throws Exception
    {
        for (var entry : Map.of("contract", "focus", "contractAnomaly", "focus", "invoice", "focus", "invoiceAnomaly", "focus",
            "payment", "focus", "paymentAnomaly", "focus", "customerServiceDone", "focus", "handover", "adjustType", "mojiadi", "focusType").entrySet())
        {
            String list = entry.getKey(), field = entry.getValue();
            String alias = switch (list) { case "contractAnomaly" -> "c"; case "invoiceAnomaly" -> "i"; case "paymentAnomaly" -> "p"; default -> ""; };
            String column = com.ruoyi.common.utils.StringUtils.toUnderScoreCase(field);
            String sql = "select " + (alias.isEmpty() ? "id" : alias + ".id") + " from crm_focus_check_data "
                + alias + " where responsible_user_id in (7,8)";
            String filtered = requestSql(list, sql, Map.of(), false);
            check(filtered.contains("NOT IN ('已完成', '历史完成')"), list + " excludes both completed focuses by default");
            check(filtered.toLowerCase().contains("coalesce(" + (alias.isEmpty() ? "" : alias + ".") + "`" + column + "`, '')"), "Null/blank focus stays visible on the correct column");
            check(filtered.contains("responsible_user_id IN (7, 8)"), "Default exclusions preserve permissions");
            check(filtered.equals(requestSql(list, sql, Map.of(field, ""), false)), "Cleared/reset focus returns to default");
            check(filtered.equals(requestSql(list, sql, Map.of(), true)), "Export and list share default filters");
            for (String completed : List.of("已完成", "历史完成"))
            {
                check(!requestSql(list, sql, Map.of(field, completed), false).contains("NOT IN"), "Scalar explicit focus overrides default");
                for (String key : List.of("listFilters", "columnFilters", "textSearch"))
                {
                    String selected = "{\"" + field + "\":[\"" + completed + "\",\"本周新增\"]}";
                    String explicit = requestSql(list, sql, Map.of(key, selected), false);
                    check(!explicit.contains("NOT IN"), key + " overrides default");
                    check(explicit.equals(requestSql(list, sql, Map.of(key, selected), true)), "Explicit export matches list");
                }
            }
        }
        String sql = "select id, focus from crm_contract where responsible_user_id=7";
        check(!requestSql("contract", sql, Map.of("forecastStatus", "已完成"), false).contains("NOT IN"), "Dashboard completed drill-down stays usable");
        check(!requestSql("issue", "select id from crm_issue", Map.of(), false).contains("NOT IN"), "Unrelated lists are unchanged");
        String password = System.getenv("MYSQL_PWD");
        if (password != null) try (var connection = java.sql.DriverManager.getConnection(
            "jdbc:mysql://localhost:3306/crm_db?useSSL=false&serverTimezone=Asia/Shanghai&allowPublicKeyRetrieval=true", "root", password))
        {
            String rows = "select id from (select 1 id, null focus, 7 responsible_user_id union all select 2,'',7 "
                + "union all select 3,'本周新增',7 union all select 4,'已完成',7 union all select 5,'历史完成',7 "
                + "union all select 6,'自定义关注项',7 union all select 7,'本周新增',8) focus_rows where responsible_user_id=7";
            try (var statement = connection.createStatement(); var result = statement.executeQuery(requestSql("contract", rows, Map.of(), false)))
            {
                var ids = new java.util.ArrayList<Integer>();
                while (result.next()) ids.add(result.getInt(1));
                check(ids.equals(List.of(1,2,3,6)), "Actual SQL preserves null, blank, custom focus and permissions while excluding completed rows");
            }
            try (var statement = connection.createStatement(); var result = statement.executeQuery(requestSql("contract", rows,
                Map.of("listFilters", "{\"focus\":[\"已完成\",\"历史完成\"]}"), true)))
            {
                var ids = new java.util.ArrayList<Integer>();
                while (result.next()) ids.add(result.getInt(1));
                check(ids.equals(List.of(4,5)), "Actual export SQL can explicitly select completed rows");
            }
        }
        System.out.println("PASS: default focus exclusions, explicit selections, reset, drill-down, permissions and consistent export.");
    }

    private static void checkIssueStatus() throws Exception
    {
        var configuration = new org.apache.ibatis.session.Configuration();
        var mapper = java.nio.file.Path.of("RuoYi-Vue-master/ruoyi-system/src/main/resources/mapper/system/CrmIssueMapper.xml");
        try (var input = java.nio.file.Files.newInputStream(mapper))
        {
            new org.apache.ibatis.builder.xml.XMLMapperBuilder(input, configuration, mapper.toString(), configuration.getSqlFragments()).parse();
        }
        for (String statement : List.of("selectIssueList", "selectAnomalyList"))
        {
            String id = "com.ruoyi.system.mapper.CrmIssueMapper." + statement;
            for (boolean export : List.of(false, true))
            {
                check(hidesClosed(issueSql(configuration, id, Map.of(), false, export)), "Default issue list/export hides closed");
                check(hidesClosed(issueSql(configuration, id, Map.of("issueStatus", ""), false, export)), "Clearing status restores the default");
                check(hidesClosed(issueSql(configuration, id, Map.of("columnFilters", "{\"customerName\":[\"客户\"]}"), false, export)), "Other column filters keep the default");
                for (String value : List.of("待分配", "待解决", "待审核", "待验证", "审核打回到分配人", "验证打回到分配人", "关闭"))
                    check(!hidesClosed(issueSql(configuration, id, Map.of("issueStatus", value), false, export)), "Scalar status remains compatible: " + value);
                for (String source : List.of("listFilters", "columnFilters"))
                    for (List<String> values : List.of(List.of("关闭"), List.of("待解决"), List.of("待解决", "关闭"),
                        List.of("待分配", "待解决", "待审核", "待验证", "审核打回到分配人", "验证打回到分配人", "关闭")))
                    {
                        String sql = issueSql(configuration, id, Map.of(source, com.alibaba.fastjson2.JSON.toJSONString(Map.of("issueStatus", values))), false, export);
                        check(!hidesClosed(sql), statement + ": explicit " + source + " must override only the default exclusion");
                        check(sql.contains("issue_status") && sql.contains(" IN (CONVERT("), "Use exact status values in both list and export");
                        check(sql.contains("primary_responsible_user_id"), "Status selection preserves the existing owner scope");
                    }
            }
            check(!hidesClosed(issueSql(configuration, id, Map.of(), true, false)), "Internal imports may still read closed records");
        }
        var internal = new com.ruoyi.system.domain.CrmIssue();
        check(hidesClosed(configuration.getMappedStatement("com.ruoyi.system.mapper.CrmIssueMapper.selectIssueList").getBoundSql(internal).getSql()),
            "Calls without an HTTP request keep the original default");
        System.out.println("PASS: actual issue list/anomaly Mapper SQL, all seven statuses, multi/all/header filters, reset, export and import scope.");
    }

    private static boolean hidesClosed(String sql)
    {
        return java.util.regex.Pattern.compile("coalesce\\(issue_status, ''\\)\\s*(?:!=|<>)\\s*'关闭'", java.util.regex.Pattern.CASE_INSENSITIVE)
            .matcher(sql.replaceAll("\\s+", " ")).find();
    }

    private static String issueSql(org.apache.ibatis.session.Configuration configuration, String id,
                                   Map<String, String> params, boolean includeClosed, boolean export)
    {
        HttpServletRequest request = (HttpServletRequest) Proxy.newProxyInstance(CrmUnifiedFiltersTest.class.getClassLoader(),
            new Class<?>[]{HttpServletRequest.class}, (p,m,a) -> m.getName().equals("getParameter") ? params.get(a[0]) : null);
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));
        try
        {
            var query = new com.ruoyi.system.domain.CrmIssue();
            query.setIssueStatus(params.get("issueStatus"));
            query.getParams().put("includeClosed", includeClosed);
            query.getParams().put("responsibleUserIdScope", List.of(7L, 8L));
            return requestSql("issue", configuration.getMappedStatement(id).getBoundSql(query).getSql(), params, export);
        }
        finally { RequestContextHolder.resetRequestAttributes(); }
    }

    private static String requestSql(String list, String sql, Map<String, String> params, boolean export)
    {
        HttpServletRequest request = (HttpServletRequest) Proxy.newProxyInstance(CrmUnifiedFiltersTest.class.getClassLoader(),
            new Class<?>[]{HttpServletRequest.class}, (p,m,a) -> m.getName().equals("getParameter") ? params.get(a[0]) : null);
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));
        try
        {
            if (export) CrmRecordSort.startExport(list); else CrmRecordSort.startPage(list);
            var bound = new org.apache.ibatis.mapping.BoundSql(new org.apache.ibatis.session.Configuration(), sql, List.of(), null);
            PageHelper.getLocalPage().getBoundSqlInterceptor().boundSql(BoundSqlInterceptor.Type.ORIGINAL, bound,
                new org.apache.ibatis.cache.CacheKey(), (type, value, key) -> value);
            return bound.getSql();
        }
        finally { PageHelper.clearPage(); RequestContextHolder.resetRequestAttributes(); }
    }

    private static void check(boolean condition, String message) { if (!condition) throw new AssertionError(message); }
}
