package com.ruoyi.system.service.impl;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.apache.ibatis.builder.xml.XMLMapperBuilder;
import org.apache.ibatis.datasource.unpooled.UnpooledDataSource;
import org.apache.ibatis.mapping.Environment;
import org.apache.ibatis.session.Configuration;
import org.apache.ibatis.session.SqlSessionFactoryBuilder;
import org.apache.ibatis.transaction.jdbc.JdbcTransactionFactory;
import com.ruoyi.system.mapper.CrmDashboardMapper;

/** 批次二：仅会话临时表造数，断开即消失，不修改真实业务表。通过 scripts/check-dashboard-batch2.ps1 运行。 */
public class CrmDashboardBatch2Check
{
    private static final List<String> CONDITIONS = List.of("customerHasBudget", "ourCompanyIsIntendedVendor", "projectHasHandshake");

    public static void main(String[] args) throws Exception
    {
        var ds = new UnpooledDataSource("com.mysql.cj.jdbc.Driver", System.getenv("CRM_DASHBOARD_CHECK_JDBC"),
            System.getenv("CRM_DASHBOARD_CHECK_USER"), System.getenv("CRM_DASHBOARD_CHECK_PASSWORD"));
        var config = new Configuration(new Environment("batch2", new JdbcTransactionFactory(), ds));
        try (var files = Files.list(Path.of("RuoYi-Vue-master/ruoyi-system/src/main/java/com/ruoyi/system/domain")))
        {
            for (var file : files.filter(path -> path.toString().endsWith(".java")).toList())
                config.getTypeAliasRegistry().registerAlias(Class.forName("com.ruoyi.system.domain." + file.getFileName().toString().replace(".java", "")));
        }
        config.getTypeAliasRegistry().registerAliases("com.ruoyi.common.core.domain.entity");
        var root = Path.of("RuoYi-Vue-master/ruoyi-system/src/main/resources/mapper/system");
        for (String name : List.of("CrmBusinessLead", "CrmBusinessPromotion", "CrmContract", "CrmCustomerServiceDone",
            "CrmInvoice", "CrmPatchAnomaly", "CrmPayment", "CrmProjectHandover", "CrmBidInfo", "CrmDashboard"))
        {
            var path = root.resolve(name + "Mapper.xml");
            try (var input = Files.newInputStream(path))
            {
                new XMLMapperBuilder(input, config, path.toString(), config.getSqlFragments()).parse();
            }
        }
        try (var session = new SqlSessionFactoryBuilder().build(config).openSession())
        {
            try (var sql = session.getConnection().createStatement())
            {
                for (String table : List.of("crm_issue", "crm_mojiadi", "crm_business_lead", "crm_project_handover", "crm_project_handover_anomaly"))
                {
                    String ddl;
                    try (var definition = sql.executeQuery("SHOW CREATE TABLE " + table))
                    {
                        definition.next();
                        ddl = definition.getString(2);
                    }
                    sql.execute(ddl.replaceFirst("CREATE TABLE", "CREATE TEMPORARY TABLE"));
                }
                sql.execute("SET @monday = DATE_SUB(DATE(UTC_TIMESTAMP() + INTERVAL 8 HOUR), INTERVAL WEEKDAY(DATE(UTC_TIMESTAMP() + INTERVAL 8 HOUR)) DAY)");
                sql.execute("""
                    INSERT INTO crm_issue (id, primary_responsible_user_id, primary_responsible, submit_time, create_time, retain_nature, issue_status) VALUES
                    (1,1,'甲',@monday - INTERVAL 35 DAY,@monday,'历史问题','已解决'),
                    (2,1,'甲',@monday,@monday,'历史问题','已解决'),
                    (3,1,'甲',@monday + INTERVAL 7 DAY - INTERVAL 1 SECOND,@monday,'新增问题','已解决'),
                    (4,1,'甲',NULL,@monday,'历史问题','挂起'),
                    (5,1,'甲',@monday + INTERVAL 7 DAY,@monday,'历史问题','技术支持处理中'),
                    (6,NULL,'甲',@monday - INTERVAL 1 SECOND,@monday,'新增问题','客户验证中'),
                    (7,2,'乙',@monday,@monday,'新增问题','已解决'),
                    (8,1,'甲',NULL,@monday,NULL,NULL),
                    (9,2,'乙',NULL,@monday,NULL,'')
                    """);
                sql.execute("""
                    INSERT INTO crm_mojiadi (id,responsible_user_id,service_manager,maintain_type,focus_type,update_time,create_time) VALUES
                    (1,1,'甲','新增数据','历史完成',@monday,@monday - INTERVAL 30 DAY),
                    (2,1,'甲','新增数据','本周新增',@monday - INTERVAL 1 SECOND,@monday - INTERVAL 30 DAY),
                    (3,1,'甲','历史数据修正','本周新增',@monday,@monday),
                    (4,NULL,'甲','新增数据','历史完成',NULL,@monday + INTERVAL 7 DAY - INTERVAL 1 SECOND),
                    (5,1,'甲','新增数据','本周新增',@monday + INTERVAL 7 DAY,@monday),
                    (6,2,'乙','新增数据','历史完成',@monday,@monday)
                    """);
                sql.execute("""
                    INSERT INTO crm_business_lead (id,lead_number,lead_name,responsible_user_id,responsible_user_ids,customer_relation_owner,
                        lead_status,contract_signed,status_category,customer_has_budget,our_company_is_intended_vendor,project_has_handshake) VALUES
                    (1,'check-1','测试1',1,'1','甲','跟进中','否','意向沟通','是','否',NULL),
                    (2,'check-2','测试2',1,'1','甲','中标','是','合同签署','否','是',''),
                    (3,'check-3','测试3',NULL,NULL,'甲','放弃','否','需求确认','',NULL,'是'),
                    (4,'check-4','测试4',2,'2','乙','跟进中','否','意向沟通','是','是','是'),
                    (5,'check-5','测试5',2,'2,1','甲、乙','中标','是','合同签署',NULL,' 否 ','否')
                    """);
                sql.execute("INSERT INTO crm_project_handover (id,flow_status,legacy_issue_solution) VALUES (1,'已打回','方案原文'),(2,'已打回','')");
            }
            var mapper = session.getMapper(CrmDashboardMapper.class);
            for (boolean scoped : List.of(false, true))
            {
                Map<String, Object> scope = scoped ? Map.of("userIds", List.of(1L), "names", List.of("甲")) : Map.of();
                var issue = mapper.selectIssueKeyMetrics(scope);
                equal(scoped ? 2 : 3, issue.get("weekNewCount"));
                equal(4, issue.get("historicalCount"));
                equal(issue.get("weekNewCount"), detail(mapper, scope, "issue", "issue_week_new", Map.of()).size());
                equal(issue.get("historicalCount"), detail(mapper, scope, "issue", "issue_historical", Map.of()).size());
                equal(scoped ? 4 : 5, issue.get("pendingCount"));
                equal(issue.get("pendingCount"), detail(mapper, scope, "issue", "issue_pending", Map.of()).size());
                equal(scoped ? Set.of(4L, 5L, 6L, 8L) : Set.of(4L, 5L, 6L, 8L, 9L),
                    ids(detail(mapper, scope, "issue", "issue_pending", Map.of())));
                equal(issue.get("totalCount"), detail(mapper, scope, "issue", "issue_total", Map.of()).size());
                equal(Set.of(3L, 6L), ids(detail(mapper, Map.of("userIds", List.of(1L), "names", List.of("甲")), "issue", "issue_week_new", Map.of())));
                var mojiadi = mapper.selectMojiadiKeyMetrics(scope);
                equal(scoped ? 2 : 3, mojiadi.get("thisWeek"));
                equal(mojiadi.get("thisWeek"), detail(mapper, scope, "mojiadi", "mojiadi_week_new", Map.of()).size());
                equal(mojiadi.get("thisWeek"), mapper.selectMojiadiManagerStats(scope).stream().mapToLong(row -> ((Number) row.get("thisWeek")).longValue()).sum());
                for (var manager : mapper.selectMojiadiManagerStats(scope))
                    equal(manager.get("thisWeek"), detail(mapper, scope, "mojiadi", "mojiadi_week_new", Map.of("manager", manager.get("serviceManager"))).size());
                long total = mapper.selectBusinessLeadAnalysisStats(scope).stream().mapToLong(row -> ((Number) row.get("count")).longValue()).sum();
                equal(scoped ? 4 : 5, total);
                equal(total, detail(mapper, scope, "business_lead", "business_lead_total", Map.of()).size());
                equal(total, mapper.selectBusinessLeadStatusCategoryStats(scope).stream().mapToLong(row -> ((Number) row.get("count")).longValue()).sum());
                for (var category : mapper.selectBusinessLeadStatusCategoryStats(scope))
                    equal(category.get("count"), detail(mapper, scope, "business_lead", "business_lead_active_category", Map.of("statusCategory", category.get("statusCategory"))).size());
                var conditions = mapper.selectBusinessLeadConditionStats(scope);
                for (String condition : CONDITIONS)
                    equal(total, conditions.stream().filter(row -> condition.equals(row.get("conditionKey"))).mapToLong(row -> ((Number) row.get("count")).longValue()).sum());
                for (var row : conditions)
                    equal(row.get("count"), detail(mapper, scope, "business_lead", "business_lead_condition", row).size());
            }
            equal(Set.of("跟进中", "中标已签署合同", "线索放弃"), detail(mapper, Map.of(), "business_lead", "business_lead_total", Map.of()).stream()
                .map(row -> String.valueOf(row.get("followUpStatus"))).collect(Collectors.toSet()));
            var returned = detail(mapper, Map.of(), "handover", "handover_returned", Map.of());
            equal("", returned.get(0).get("returnReason"));
            equal("方案原文", returned.get(1).get("returnReason"));
            var columns = new CrmDashboardDetailServiceImpl();
            equal("打回原因", columns.getDetailColumns("handover", "handover_returned").get("returnReason"));
            equal("实际提出时间", columns.getDetailColumns("issue", "issue_week_new").get("submitTime"));
            for (String condition : CONDITIONS)
                if (!columns.getDetailColumns("business_lead", "business_lead_condition").containsKey(condition)) throw new AssertionError(condition);
            for (var invalid : List.of(Map.<String, String>of(), Map.of("conditionKey", "unexpected", "conditionValue", "未填写")))
            {
                try {
                    columns.getDetailRows("business_lead", "business_lead_condition", invalid);
                    throw new AssertionError("Invalid condition should be rejected");
                } catch (com.ruoyi.common.exception.ServiceException expected) { }
            }
            session.rollback();
        }
        // 新连接只读核对真实数据，临时表已随上一连接关闭消失。
        try (var live = new SqlSessionFactoryBuilder().build(config).openSession())
        {
            live.getConnection().setReadOnly(true);
            var mapper = live.getMapper(CrmDashboardMapper.class);
            for (var entry : Map.of("issue_week_new", "weekNewCount", "issue_historical", "historicalCount", "issue_pending", "pendingCount").entrySet())
                equal(mapper.selectIssueKeyMetrics(Map.of()).get(entry.getValue()), detail(mapper, Map.of(), "issue", entry.getKey(), Map.of()).size());
            var all = mapper.selectBusinessLeadAnalysisStats(Map.of()).stream().mapToLong(row -> ((Number) row.get("count")).longValue()).sum();
            equal(all, mapper.selectBusinessLeadStatusCategoryStats(Map.of()).stream().mapToLong(row -> ((Number) row.get("count")).longValue()).sum());
            var conditions = mapper.selectBusinessLeadConditionStats(Map.of());
            for (String condition : CONDITIONS)
                equal(all, conditions.stream().filter(row -> condition.equals(row.get("conditionKey"))).mapToLong(row -> ((Number) row.get("count")).longValue()).sum());
            for (var row : conditions)
                equal(row.get("count"), detail(mapper, Map.of(), "business_lead", "business_lead_condition", row).size());
        }
        System.out.println("PASS: batch 2 week boundaries, resolved/history overlap, create-time fallback, full leads, three conditions, return reasons and scoped drilldowns");
    }

    private static List<Map<String, Object>> detail(CrmDashboardMapper mapper, Map<String, Object> scope,
        String module, String metric, Map<String, Object> filters)
    {
        var params = new HashMap<String, Object>(scope);
        params.putAll(filters);
        params.put("moduleType", module);
        params.put("metricKey", metric);
        return mapper.selectDashboardDetailRows(params);
    }

    private static Set<Long> ids(List<Map<String, Object>> rows)
    {
        return rows.stream().map(row -> ((Number) row.get("id")).longValue()).collect(Collectors.toSet());
    }

    private static void equal(Object expected, Object actual)
    {
        if (expected instanceof Number left && actual instanceof Number right)
        {
            if (left.longValue() == right.longValue()) return;
        }
        else if (java.util.Objects.equals(expected, actual)) return;
        throw new AssertionError("expected " + expected + ", actual " + actual);
    }
}
