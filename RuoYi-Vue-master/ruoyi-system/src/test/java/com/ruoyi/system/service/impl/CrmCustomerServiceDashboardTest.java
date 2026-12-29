package com.ruoyi.system.service.impl;

import java.nio.file.*;
import java.sql.*;
import java.time.LocalDate;
import java.util.*;
import org.apache.ibatis.builder.xml.XMLMapperBuilder;
import org.apache.ibatis.session.Configuration;

/** 仅使用连接内临时表验证真实 MyBatis SQL；不写业务记录。 */
public class CrmCustomerServiceDashboardTest
{
    static final String NS = "com.ruoyi.system.mapper.CrmDashboardMapper.";
    static void check(boolean value, String message) { if (!value) throw new AssertionError(message); }
    static long number(Object value) { return value == null ? 0 : ((Number) value).longValue(); }
    public static void main(String[] args) throws Exception
    {
        Configuration config = new Configuration();
        config.getTypeAliasRegistry().registerAliases("com.ruoyi.system.domain");
        config.getTypeAliasRegistry().registerAliases("com.ruoyi.system.domain.vo");
        config.getTypeAliasRegistry().registerAliases("com.ruoyi.common.core.domain.entity");
        try (var paths = Files.list(Path.of("RuoYi-Vue-master/ruoyi-system/src/main/resources/mapper/system")))
        {
            for (Path file : paths.filter(p -> p.toString().endsWith(".xml")).toList())
                try (var input = Files.newInputStream(file))
                { new XMLMapperBuilder(input, config, file.toString(), config.getSqlFragments()).parse(); }
        }
        Map<String, Object> params = new HashMap<>();
        params.put("period", "week"); params.put("asOf", LocalDate.of(2026, 12, 8));
        params.put("userIds", List.of(100L));
        params.put("moduleType", "service"); params.put("metricKey", "service_period");
        check(config.getMappedStatement(NS + "selectServiceModuleStats").getBoundSql(params).getSql().contains("JSON_TABLE"), "week uses snapshots");
        if (args.length == 0) { System.out.println("PASS: customer service mapper XML; SQL execution not requested."); return; }
        try (Connection connection = DriverManager.getConnection(
                "jdbc:mysql://localhost:3306/crm_db?useUnicode=true&characterEncoding=UTF-8&serverTimezone=Asia/Shanghai",
                "root", System.getenv("MYSQL_PWD")); var setup = connection.createStatement())
        {
            setup.execute("CREATE TEMPORARY TABLE crm_customer_service_done (id BIGINT, responsible_user_id BIGINT, responsible VARCHAR(200), customer_name VARCHAR(200), service_type VARCHAR(50), plan_year INT, plan_month INT, expected_completion_time DATETIME, deadline_date DATETIME, completion_time DATETIME, focus VARCHAR(50), service_requirement_id BIGINT, dispatch_date DATE, activated_at DATETIME)");
            setup.execute("INSERT INTO crm_customer_service_done(id,responsible_user_id,responsible,customer_name,service_type,plan_year,focus,expected_completion_time,completion_time,activated_at) VALUES (1,100,'A','客户A','回访',2026,'预计本月完成','2026-12-20',NULL,NOW()),(2,100,'A','客户A','回访',2026,'本周新增',NULL,'2020-01-01',NOW()),(3,100,'A','客户A','回访',2026,'历史完成',NULL,'2026-11-27',NOW()),(4,200,'B','客户B','巡检',2026,'本周新增',NULL,'2026-12-01',NOW())");
            setup.execute("CREATE TEMPORARY TABLE fixture_completed LIKE crm_customer_service_done");
            setup.execute("INSERT INTO fixture_completed SELECT * FROM crm_customer_service_done");
            setup.execute("CREATE TEMPORARY TABLE crm_customer_service_submission(user_id BIGINT,submission_date DATE,submit_time DATETIME,snapshot_json JSON,PRIMARY KEY(user_id,submission_date))");
            String snapshot = """
                [{"id":1,"responsible":"A","responsibleUserId":100,"customerName":"客户A","serviceType":"回访","planYear":2026,"focus":"预计下周完成","expectedCompletionTime":"2026-11-27 00:00:00"},
                 {"id":3,"responsible":"A","responsibleUserId":100,"customerName":"客户A","serviceType":"回访","planYear":2026,"focus":"预计下周完成","expectedCompletionTime":"2026-12-03 23:59:59"},
                 {"id":11,"responsible":"A","responsibleUserId":100,"customerName":"客户A","serviceType":"回访","planYear":2026,"focus":"预计本月完成","expectedCompletionTime":"2026-12-01 00:00:00"},
                 {"id":12,"responsible":"A","responsibleUserId":100,"customerName":"客户A","serviceType":"回访","expectedCompletionTime":"2026-12-04 00:00:00"},
                 {"id":13,"responsible":"A","responsibleUserId":100,"customerName":"客户A","serviceType":"回访","expectedCompletionTime":"2026-11-26 23:59:59"}]
                """;
            saveSnapshot(config, connection, 100L, snapshot);
            setup.execute("UPDATE crm_customer_service_submission SET submission_date='2026-11-27'");
            setup.execute("INSERT INTO crm_customer_service_submission VALUES (100,'2026-11-28',NOW(),'[]'),(200,'2026-11-27',NOW(),'[]')");
            var stats = query(config, connection, "selectServiceKeyMetrics", params).get(0);
            check(number(stats.get("expected")) == 3, "only first-day snapshot dates in closed week count, including deleted/changed plans");
            check(number(stats.get("completed")) == 1, "current 本周新增 alone, no completion-date restriction or historical completion");
            check(number(stats.get("pending")) == 2, "pending uses snapshot cohort and current completion state");
            check(number(query(config, connection, "selectServiceWeekSubmissionCount", params).get(0).values().iterator().next()) == 1, "submission scope excludes another owner and wrong day");
            for (String metric : List.of("expected", "completed", "pending"))
            {
                params.put("taskMetric", metric);
                check(query(config, connection, "selectDashboardDetailRows", params).size() == number(stats.get(metric)), "drilldown matches " + metric);
            }
            params.put("taskMetric", "expected");
            params.put("dashboardQueryTerms", List.of("不存在"));
            check(query(config, connection, "selectDashboardDetailRows", params).isEmpty(), "customer query applies to snapshot details");
            params.remove("dashboardQueryTerms");
            params.put("userIds", List.of(200L));
            stats = query(config, connection, "selectServiceKeyMetrics", params).get(0);
            check(number(stats.get("expected")) == 0 && number(stats.get("completed")) == 1, "empty successful snapshot is distinct from missing snapshot");
            params.put("userIds", List.of(300L));
            check(number(query(config, connection, "selectServiceWeekSubmissionCount", params).get(0).values().iterator().next()) == 0, "missing snapshot not fabricated");
            params.put("userIds", List.of(100L));
            params.put("asOf", LocalDate.of(2026, 12, 10));
            check(number(query(config, connection, "selectServiceKeyMetrics", params).get(0).get("expected")) == 3, "Thursday retains the closed week");
            params.put("asOf", LocalDate.of(2026, 12, 11));
            check(number(query(config, connection, "selectServiceKeyMetrics", params).get(0).get("expected")) == 0, "Friday switches snapshot date");
            // 同日再提交替换最后快照；后续其他日提交不能改写首日快照。
            saveSnapshot(config, connection, 900L, snapshot);
            saveSnapshot(config, connection, 900L, "[]");
            try (var result = setup.executeQuery("SELECT snapshot_json FROM crm_customer_service_submission WHERE user_id=900"))
            { check(result.next() && "[]".equals(result.getString(1)) && !result.next(), "daily upsert keeps one final successful submission"); }
            System.out.println("PASS: service closed-week SQL, snapshot dates/changes/deletions, independent completions, scopes, empty/missing snapshots, first-day selection, upsert and matching drilldowns.");
        }
    }
    static void saveSnapshot(Configuration config, Connection connection, Long userId, String snapshot) throws Exception
    {
        var bound = config.getMappedStatement("com.ruoyi.system.mapper.CrmWeeklyUpdateLogMapper.saveCustomerServiceSubmission")
            .getBoundSql(Map.of("userId", userId, "snapshot", snapshot));
        try (var statement = connection.prepareStatement(bound.getSql()))
        { statement.setLong(1, userId); statement.setString(2, snapshot); statement.executeUpdate(); }
    }
    static List<Map<String,Object>> query(Configuration config, Connection connection, String name, Map<String,Object> params) throws Exception
    {
        var bound = config.getMappedStatement(NS + name).getBoundSql(params);
        // MySQL 临时表不能重复别名读取；完成状态副本亦只在当前连接。
        String sql = bound.getSql().replace("crm_customer_service_done completed", "fixture_completed completed");
        try (var statement = connection.prepareStatement(sql))
        {
            var meta = config.newMetaObject(params);
            for (int i=0; i<bound.getParameterMappings().size(); i++)
            {
                String key = bound.getParameterMappings().get(i).getProperty();
                statement.setObject(i+1, bound.hasAdditionalParameter(key) ? bound.getAdditionalParameter(key) : meta.getValue(key));
            }
            try (var results = statement.executeQuery())
            {
                List<Map<String,Object>> rows = new ArrayList<>(); var columns = results.getMetaData();
                while (results.next())
                {
                    Map<String,Object> row = new LinkedHashMap<>();
                    for (int i=1; i<=columns.getColumnCount(); i++) row.put(columns.getColumnLabel(i), results.getObject(i));
                    rows.add(row);
                }
                return rows;
            }
        }
    }
}
