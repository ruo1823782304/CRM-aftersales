package com.ruoyi.system.controller;

import java.util.*;
import java.math.BigDecimal;
import java.sql.*;
import com.ruoyi.common.core.domain.BaseEntity;
import com.ruoyi.common.core.domain.AjaxResult;
import com.ruoyi.system.mapper.*;
import com.ruoyi.system.service.*;
import com.ruoyi.system.service.impl.*;
import com.ruoyi.system.utils.*;
import static com.ruoyi.system.controller.CrmContractWorkspaceCheck.*;

/** 定向运行真实权限、MyBatis、分类与 HTTP 序列化器；可选数据库只写连接级临时表。 */
public class CrmDashboardUnifiedCheck
{
    public static void main(String[] args) throws Exception
    {
        CrmContractWorkspaceCheck.main(new String[0]);
        login(3);
        var normal = new BaseEntity(); CrmDataScopeUtils.setResponsibleScope(normal);
        for (String module : List.of("invoice", "payment", "issue", "patch", "service", "handover", "mojiadi", "business_lead", "bid_info", "business_promotion")) {
            var options = CrmDashboardQueryScope.options(module);
            require(((List<?>) options.get("people")).size() > 0, "module options available");
            try (var scope = new CrmDashboardQueryScope(module, Map.of())) {
                var params = new LinkedHashMap<String,Object>();
                params.put("userIds", normal.getParams().get("responsibleUserIdScope"));
                CrmDashboardQueryScope.apply(params);
                require(Objects.equals(params.get("userIds"), normal.getParams().get("responsibleUserIdScope")), "no query preserves original module scope");
            }
            for (var forged : List.of(Map.of("dashboardUserId", "8"), Map.of("dashboardDeptId", "201"), Map.of("dashboardDeptId", "301", "dashboardUserId", "4"))) {
                try (var scope = new CrmDashboardQueryScope(module, forged)) {
                    var params = new LinkedHashMap<String,Object>(); CrmDashboardQueryScope.apply(params);
                    require(params.get("userIds").equals(List.of(-1L)), "empty intersection cannot return all data");
                    require(params.get("names").equals(List.of("__IMPOSSIBLE__")), "no name fallback for empty scope");
                    require(!CrmDashboardQueryScope.matchesCompleted(4L, Map.of("客户名称", "甲"), "客户经理"), "completed respects forged scope");
                }
            }
            try (var scope = new CrmDashboardQueryScope(module, Map.of("dashboardUserId", "4", "dashboardKeyword", "客户,100%"))) {
                var params = new LinkedHashMap<String,Object>(); CrmDashboardQueryScope.apply(params);
                require(params.get("userIds").equals(List.of(4L)), "selected authorized ID preserved");
                require(CrmDashboardQueryScope.matchesCompleted(4L, Map.of("客户名称", "客户100%"), "客户经理"), "literal AND search matches");
                require(!CrmDashboardQueryScope.matchesCompleted(4L, Map.of("客户名称", "客户1000"), "客户经理"), "percent is literal");
                require(!CrmDashboardQueryScope.matchesCompleted(8L, Map.of("客户名称", "客户100%"), "客户经理"), "completed owner checked before keyword");
            }
            require(!CrmDashboardQueryScope.active(), "scope released");
        }
        try { new CrmDashboardQueryScope("issue", Map.of("dashboardUserId", "bad")); throw new AssertionError("invalid ID accepted"); }
        catch (com.ruoyi.common.exception.ServiceException expected) { require(!CrmDashboardQueryScope.active(), "failed constructor leaves no thread scope"); }
        USERS.get(4L).setNickName("重名"); USERS.get(8L).setNickName("重名");
        try (var scope = new CrmDashboardQueryScope("issue", Map.of("dashboardUserId", "4"))) {
            var params = new LinkedHashMap<String,Object>(); CrmDashboardQueryScope.apply(params);
            require(!((List<?>)params.get("names")).contains("重名"), "cross-department duplicate name fails closed");
        }
        USERS.get(4L).setNickName("人员4"); USERS.get(8L).setNickName("人员8");
        login(1);
        var details = new CrmDashboardDetailServiceImpl();
        set(details,"dashboardMapper",proxy(CrmDashboardMapper.class,(p,m,a) -> {
            var params = (Map<?,?>)a[0];
            require(Boolean.TRUE.equals(params.get("reportComplete")), "full detail query, no 5000 cap");
            require(!List.of("FORGED").equals(params.get("userIds")), "caller cannot replace permissions");
            return new ArrayList<>(Collections.nCopies(5001,params("customerName","客户", "category","标准维护", "amount",BigDecimal.ZERO, "status","待解决")));
        }));
        var records = details.getDetailRows("issue", "issue_total", Map.of("userIds", "FORGED", "dashboardQueryTerms", "FORGED"));
        eq(records.size(), 5001, "complete details returned");
        eq(details.getDetailRows("issue", "issue_total", Map.of("drillField", "status", "drillValue", "关闭")).size(), 0, "category filter preserved");
        var controller = new CrmDashboardController(); set(controller,"dashboardDetailService", details);
        var payload = (Map<?,?>)controller.classification("issue","issue_total",Map.of()).get("data");
        eq(((Map<?,?>)payload.get("total")).get("recordCount"),5001,"classification includes all records");
        eq(((Map<?,?>)payload.get("total")).get("customerCount"),1,"overall customers deduplicated");
        var total = CrmDashboardController.classificationTotal(List.of(params("customerName","甲","amount",0), params("customerName","甲","amount",-10), params("customerName","乙","amount",0.00001)));
        require(new BigDecimal(total.get("amount").toString()).compareTo(new BigDecimal("-9.99999")) == 0,"negative and sub-display amounts retained");
        eq(total.get("customerCount"),2,"total not sum of overlapping categories");
        var http = tools.jackson.databind.json.JsonMapper.builder().build();
        String json = http.writeValueAsString(AjaxResult.success(payload));
        require(http.readTree(json).get("data").get("rows").isArray(),"Jackson 3 serializes full response");
        require(http.readTree(http.writeValueAsString(http.readValue(json,Object.class))).get("data").get("total").get("recordCount").asInt()==5001,"cached plain response preserves shape");
        var config = configuration();
        for (String module : List.of("invoice", "payment", "issue", "patch", "service", "handover", "mojiadi", "business_lead", "bid_info", "business_promotion")) {
            var params = params("moduleType",module,"metricKey",module.equals("issue")?"issue_total":module+"_period", "dashboardQueryTerms",List.of("客户100%"),"reportComplete",true,"period","month");
            var sql = config.getMappedStatement("com.ruoyi.system.mapper.CrmDashboardMapper.selectDashboardDetailRows").getBoundSql(params).getSql();
            require(sql.contains("INSTR"),"module detail uses same literal keyword filter");
            require(!sql.contains("LIMIT 5000"),"target detail SQL unbounded");
        }
        var promotion = CrmDashboardController.moduleClassificationTotal("business_promotion", List.of(
            params("id",1,"publicationName","发文甲","productModule","产品甲","customerName","客户甲","dealPrice",0),
            params("id",2,"publicationName","发文甲","productModule","产品乙","customerName","客户甲","dealPrice",-1)));
        eq(promotion.get("publicationCount"),1,"publication total deduplicates statuses/products");
        eq(promotion.get("productCount"),2,"product count is not contract count");
        eq(promotion.get("customerCount"),1,"overall customers not sum of overlapping groups");
        eq(promotion.get("amount"),-1,"promotion signed money retained");
        var bid = CrmDashboardController.moduleClassificationTotal("bid_info", List.of(
            params("id",1,"customerName","客户甲","bidAmount",-1),params("id",1,"customerName","客户甲","bidAmount",0)));
        eq(bid.get("recordCount"),1,"bid products do not inflate project count");
        eq(bid.get("amount"),-1,"bid amount reads real bid field");
        for (String module : List.of("handover", "mojiadi", "business_lead", "bid_info", "business_promotion")) {
            eq(details.getDetailRows(module, module.equals("bid_info") ? "bid_year_amount" : module+"_period", Map.of()).size(),5001,"all target detail paths retain more than 5000 rows");
        }
        var adjustment = params("moduleType","mojiadi","metricKey","mojiadi_period","period","month","maintainType","changed","reportComplete",true,"dashboardQueryTerms",List.of("客户"));
        var adjustmentSql = config.getMappedStatement("com.ruoyi.system.mapper.CrmDashboardMapper.selectDashboardDetailRows").getBoundSql(adjustment).getSql();
        require(adjustmentSql.contains("maintainType != '新增数据'") && adjustmentSql.contains("thisMonth"),"mojiadi metric uses actual period/type predicate");
        var newJson = http.readTree(http.writeValueAsString(AjaxResult.success(Map.of("promotion",promotion,"bid",bid))));
        eq(newJson.get("data").get("promotion").get("productCount").asInt(),2,"target totals pass actual HTTP serializer");
        if (args.length > 0) databaseChecks(config);
        org.springframework.security.core.context.SecurityContextHolder.clearContext();
        System.out.println("PASS: all ten module scopes, forged queries, duplicate names, full classification/detail, promotion/bid deduplication and HTTP JSON");
    }

    static void databaseChecks(org.apache.ibatis.session.Configuration config) throws Exception
    {
        String password = System.getenv("MYSQL_PWD");
        if (password == null) throw new IllegalStateException("MYSQL_PWD required for temporary-table checks");
        try (var connection = DriverManager.getConnection("jdbc:mysql://localhost:3306/crm_db?useSSL=false&serverTimezone=Asia/Shanghai&allowPublicKeyRetrieval=true", "root", password)) {
            try (var statement = connection.createStatement()) {
                for (String table : List.of("crm_contract", "crm_contract_anomaly", "crm_invoice", "crm_invoice_change", "crm_invoice_anomaly", "crm_payment", "crm_payment_change", "crm_payment_anomaly", "crm_issue", "crm_patch", "crm_patch_anomaly", "crm_customer_service", "crm_customer_service_done", "crm_customer_service_anomaly",
                    "crm_project_handover", "crm_project_handover_anomaly", "crm_mojiadi", "crm_business_lead", "crm_business_lead_activity", "crm_business_promotion", "crm_bid_info", "crm_completed_data", "crm_completed_upload")) {
                    String ddl; try (var result = statement.executeQuery("SHOW CREATE TABLE " + table)) { result.next(); ddl = result.getString(2); }
                    statement.execute(ddl.replaceFirst("CREATE TABLE", "CREATE TEMPORARY TABLE"));
                }
                for (String module : List.of("invoice", "payment")) statement.execute("INSERT INTO crm_"+module+"(id, customer_name, responsible, responsible_user_id, payment_round, amount, focus, payment_type, expected_"+module+"_time) VALUES (1,'客户100%','人员4',4,'R1',0,'2周','维护',CURDATE()),(2,'客户100%','人员4',4,'R2',-10,'4周','工单',CURDATE()),(3,'其他客户','人员8',8,'R3',900,'2周','维护',CURDATE())");
                statement.execute("INSERT INTO crm_project_handover(id,customer_name,service_manager,responsible_user_id,project_name,flow_status,flow_arrive_time,adjust_type) VALUES (1,'客户100%','人员4',4,'项目甲','待处理',CURDATE(),'本周新增'),(2,'其他客户','人员8',8,'项目乙','已办结',CURDATE(),'本周新增')");
                statement.execute("INSERT INTO crm_mojiadi(id,before_customer_name,service_manager,responsible_user_id,maintain_type,adjust_content,create_time,update_time) VALUES (1,'客户100%','人员4',4,'新增数据','客户名称调整',CURDATE(),CURDATE()),(2,'客户100%','人员4',4,'历史数据修正','客户名称调整',CURDATE(),CURDATE()),(3,'其他客户','人员8',8,'新增数据','客户名称调整',CURDATE(),CURDATE())");
                statement.execute("INSERT INTO crm_business_lead(id,customer_name,customer_relation_owner,responsible_user_id,responsible_user_ids,lead_number,status_category,current_stage,lead_status,expected_bid_result_date,output_amount,create_time) VALUES (1,'客户100%','人员4',4,'4','L1','意向沟通','投标','跟进中',CURDATE(),0,CURDATE()),(2,'其他客户','人员8',8,'8','L2','意向沟通','投标','跟进中',CURDATE(),1,CURDATE())");
                statement.execute("INSERT INTO crm_bid_info(id,customer_name,customer_relation_owner,responsible_user_id,lead_number,bid_time_type,bid_date,bid_amount,contract_signed) VALUES (1,'客户100%','人员4',4,'B1','本周中标',CURDATE(),-1,'否'),(2,'其他客户','人员8',8,'B2','本周中标',CURDATE(),100,'否')");
                statement.execute("INSERT INTO crm_business_promotion(id,publication_name,product_name,customer_name,service_manager,responsible_user_id,promotion_type,notification_date,follow_status,deal_price) VALUES (1,'发文甲','产品甲','客户100%','人员4',4,'制度升级',CURDATE(),'已签署合同',0),(2,'发文乙','产品乙','客户100%','人员4',4,'市场推广',CURDATE(),'客服跟进',-1),(3,'发文甲','产品甲','其他客户','人员8',8,'制度升级',CURDATE(),'客服跟进',100)");
            }
            for (String module : List.of("invoice", "payment")) {
                var p = params("moduleType",module,"userIds",List.of(4L),"names",List.of("人员4"),"dashboardQueryTerms",List.of("客户100%"), "asOf",java.time.LocalDate.now(java.time.ZoneId.of("Asia/Shanghai")));
                var kpi = query(config,connection,"select"+ (module.equals("invoice")?"Invoice":"Payment")+"KeyMetrics",p).get(0);
                eq(kpi.get("forecastAmount"),-10,"forecast KPI preserves zero and negative records, excludes other customer");
                var forecast = query(config,connection,"selectCashCategoryPeriodForecast",p);
                var month = forecast.stream().filter(row -> "本月".equals(row.get("focus")) && "合计".equals(row.get("category"))).findFirst().orElseThrow();
                eq(month.get("roundCount"),2,"period total counts zero-valued records");
                eq(month.get("amount"),-10,"independent month total");
            }
            for (String module : List.of("invoice", "payment", "issue", "patch", "service")) {
                for (String metric : module.equals("invoice") || module.equals("payment") ? List.of(module+"_pending_approval",module+"_period_forecast",module+"_anomaly") : List.of(module+"_period",module+"_anomaly")) {
                    query(config,connection,"selectDashboardDetailRows",params("moduleType",module,"metricKey",metric,"dashboardQueryTerms",List.of("客户"),"reportComplete",true,"period","month"));
                }
            }
            var scoped = params("userIds",List.of(4L),"names",List.of("人员4"),"dashboardQueryTerms",List.of("客户100%"),"reportComplete",true,"period","month","asOf",java.time.LocalDate.now(java.time.ZoneId.of("Asia/Shanghai")));
            eq(query(config,connection,"selectHandoverStatusStats",scoped).get(0).get("count"),1,"handover query keyword and owner reach summary");
            eq(query(config,connection,"selectMojiadiKeyMetrics",scoped).get(0).get("totalCount"),2,"mojiadi before-customer query uses actual column");
            eq(query(config,connection,"selectBusinessLeadOverview",scoped).get(0).get("totalCount"),1,"lead custom scope plus customer query");
            for (String module : List.of("handover","mojiadi","business_lead","bid_info")) {
                var p = new LinkedHashMap<>(scoped); p.put("moduleType",module); p.put("metricKey",module.equals("bid_info")?"bid_month_amount":module+"_period");
                var actual = query(config,connection,"selectDashboardDetailRows",p);
                eq(actual.size(),module.equals("mojiadi")?2:1,"target complete detail retains same customer and owner");
                p.put("userIds",List.of(-1L)); p.put("names",List.of("__IMPOSSIBLE__"));
                eq(query(config,connection,"selectDashboardDetailRows",p).size(),0,"forged scope never falls back to all rows");
            }
            for (String type : List.of("制度升级","市场推广")) {
                var p = new LinkedHashMap<>(scoped); p.put("promotionType",type);
                var rollup = query(config,connection,"selectBusinessPromotionPeriodAnalysis",p);
                var total = rollup.stream().filter(row -> row.get("publicationName")==null && "month".equals(row.get("period"))).findFirst().orElseThrow();
                eq(total.get("recordCount"),1,"promotion type isolated in backend rollup");
                p.put("moduleType","business_promotion"); p.put("metricKey","business_promotion_period");
                var records = query(config,connection,"selectDashboardDetailRows",p);
                eq(records.size(),1,"promotion period detail matches scoped rollup");
                eq(records.get(0).get("dealPrice"),type.equals("制度升级")?0:-1,"zero/negative business records preserved");
            }
            checkActualServiceRecords(config, connection);
            checkUngeneratedAnomalies(config, connection);
        }
        System.out.println("PASS: temporary SQL fixtures reconcile customer keyword, zero/negative money, month totals and five module detail queries");
    }

    static void checkActualServiceRecords(org.apache.ibatis.session.Configuration config, Connection connection) throws Exception
    {
        var today = java.time.LocalDate.now(java.time.ZoneId.of("Asia/Shanghai"));
        var lastYear = today.withDayOfYear(1).minusDays(1);
        try (var statement = connection.createStatement()) {
            statement.execute("INSERT INTO crm_customer_service_done(id,customer_name,responsible,responsible_user_id,service_type,plan_year,plan_sequence,deadline_date,focus,service_requirement_id,dispatch_date,activated_at,expected_completion_month) VALUES "
                + "(1,'客户100%','人员4',4,'回访',"+today.getYear()+",1,'"+today+"','预计本季完成',NULL,NULL,NULL,NULL),"
                + "(2,'客户100%','人员4',4,'回访',"+today.getYear()+",2,'"+today+"','历史完成',1,NULL,NULL,NULL),"
                + "(3,'客户100%','人员4',4,'回访',"+today.getYear()+",3,'"+lastYear+"','预计本季完成',NULL,NULL,NULL,NULL),"
                + "(4,'客户100%','人员4',4,'回访',"+today.getYear()+",4,'"+today+"','预计下月完成',1,'"+today.plusDays(30)+"',NULL,NULL),"
                + "(5,'客户100%','人员8',8,'回访',"+today.getYear()+",5,'"+today+"','预计下月完成',NULL,NULL,NULL,NULL),"
                + "(6,'客户100%','人员4',4,'回访',"+lastYear.getYear()+",6,'"+lastYear+"','历史完成',NULL,NULL,NULL,NULL),"
                + "(7,'客户100%','人员4',4,'回访',"+today.getYear()+",7,'"+today+"','预计下周完成',NULL,'"+today.plusDays(30)+"','"+today+"',NULL),"
                + "(8,'客户100%','人员4',4,'回访',"+today.getYear()+",8,'"+today+"','预计下月完成',NULL,NULL,NULL,NULL),"
                + "(9,'客户100%','人员4',NULL,'回访',"+today.getYear()+",9,'"+today+"','预计本月完成',NULL,NULL,NULL,NULL),"
                + "(10,'客户100%','人员4',4,'回访',"+today.getYear()+",10,NULL,'历史完成',NULL,NULL,NULL,"+today.getMonthValue()+"),"
                + "(11,'其他客户','人员4',4,'回访',"+today.getYear()+",11,'"+today+"','预计下月完成',NULL,NULL,NULL,NULL),"
                + "(12,'客户100%','人员4',4,'回访',"+today.getYear()+",12,'"+today+"','预计下月完成',NULL,'"+today.plusDays(30)+"',NULL,NULL)");
        }
        var scoped = params("userIds",List.of(4L),"names",List.of("人员4"),"dashboardQueryTerms",List.of("客户100%"),"reportComplete",true);
        for (String period : List.of("week","month","quarter","year")) {
            var p = new LinkedHashMap<>(scoped); p.put("period",period);
            var start = switch (period) {
                case "week" -> today.with(java.time.DayOfWeek.MONDAY);
                case "month" -> today.withDayOfMonth(1);
                case "quarter" -> today.withMonth((today.getMonthValue()-1)/3*3+1).withDayOfMonth(1);
                default -> today.withDayOfYear(1);
            };
            var end = switch (period) { case "week" -> start.plusWeeks(1); case "month" -> start.plusMonths(1); case "quarter" -> start.plusMonths(3); default -> start.plusYears(1); };
            var fallback = today.withDayOfMonth(today.lengthOfMonth());
            int extra = !fallback.isBefore(start) && fallback.isBefore(end) ? 1 : 0;
            var row = query(config,connection,"selectServiceModuleStats",p).get(0);
            eq(row.get("expected"),5+extra,period+": imported/manual and linked records count once; invisible/unauthorized records excluded");
            eq(row.get("completed"),1+extra,period+": completed focus and missing-deadline month fallback");
            eq(row.get("pending"),4,period+": pending records need no requirement ID");
            eq(row.get("backlog"),1,period+": unlinked overdue backlog");
            for (String metric : List.of("expected","completed","pending","backlog")) {
                p.putAll(params("moduleType","service","metricKey",metric.equals("backlog") ? "service_backlog" : "service_period","taskMetric",metric));
                eq(query(config,connection,"selectDashboardDetailRows",p).size(),row.get(metric),period+metric+": summary and drilldown match");
            }
        }
        var kpi = query(config,connection,"selectServiceKeyMetrics",scoped).get(0);
        eq(kpi.get("expected"),6,"annual KPI includes unlinked records");
        var module = query(config,connection,"selectServiceModuleStats",scoped).get(0);
        for (String metric : List.of("nextWeekForecast","monthForecast","nextMonthForecast","quarterForecast")) {
            eq(module.get(metric),metric.equals("quarterForecast") ? 2 : 1,"forecast includes visible unlinked records");
            var p = new LinkedHashMap<>(scoped); p.putAll(params("moduleType","service","metricKey","service_tasks","taskMetric",metric));
            eq(query(config,connection,"selectDashboardDetailRows",p).size(),module.get(metric),metric+": forecast drilldown matches");
        }
        var managers = new LinkedHashMap<>(scoped); managers.put("year",today.getYear());
        var manager = query(config,connection,"selectServiceProgressByManager",managers).get(0);
        eq(manager.get("expectedTaskCount"),7,"manager includes visible unlinked tasks and name fallback");
        eq(manager.get("doneTaskCount"),2,"manager completed count");
        eq(manager.get("pendingTaskCount"),4,"manager pending count");
        eq(manager.get("overduePending"),1,"manager overdue count");
        for (var metric : Map.of("all","expectedTaskCount","done","doneTaskCount","pending","pendingTaskCount","overdue","overduePending").entrySet()) {
            var p = new LinkedHashMap<>(scoped); p.putAll(params("moduleType","service","metricKey","service_tasks","manager","人员4","planYear",today.getYear(),"managerMetric",metric.getKey()));
            eq(query(config,connection,"selectDashboardDetailRows",p).size(),manager.get(metric.getValue()),"manager "+metric.getKey()+": drilldown matches");
        }
        var denied = new LinkedHashMap<>(scoped); denied.putAll(params("userIds",List.of(-1L),"names",List.of("__IMPOSSIBLE__")));
        eq(query(config,connection,"selectServiceModuleStats",denied).size(),0,"no scope broadening");
        var http = tools.jackson.databind.json.JsonMapper.builder().build();
        var response = http.readTree(http.writeValueAsString(AjaxResult.success(Map.of("keyMetrics",kpi,"moduleStats",List.of(module),"progressByManager",List.of(manager)))));
        eq(response.get("data").get("keyMetrics").get("expected").asInt(),6,"actual HTTP serializer preserves service totals");
        System.out.println("PASS: actual service records, four periods, forecasts, manager drilldowns, activation, owner/keyword scope and HTTP JSON");
    }

    static void checkUngeneratedAnomalies(org.apache.ibatis.session.Configuration config, Connection connection) throws Exception
    {
        try (var statement = connection.createStatement()) {
            statement.execute("INSERT INTO crm_contract(id,customer_name,responsible,responsible_user_id,focus,maintain_start,estimated_amount) VALUES (1,'客户100%','人员4',4,'已超期',CURDATE(),0),(2,'客户100%','人员4',4,'已超期',CURDATE(),-10),(3,'其他客户','人员8',8,'已超期',CURDATE(),900)");
            statement.execute("INSERT INTO crm_contract_anomaly(id,contract_id,anomaly_category,anomaly_detail) VALUES (1,2,'一类','')");
            for (String module : List.of("invoice", "payment")) {
                statement.execute("UPDATE crm_" + module + " SET focus='已超期', " + module + "_due_date=DATE_SUB(CURDATE(), INTERVAL 1 DAY)");
                statement.execute("INSERT INTO crm_" + module + "_anomaly(id," + module + "_id,anomaly_category,anomaly_detail) VALUES (1,2,'一类','')");
            }
            statement.execute("UPDATE crm_project_handover SET flow_arrive_time=DATE_SUB(CURDATE(), INTERVAL 8 DAY)");
        }
        login(1);
        var mapper = proxy(CrmDashboardMapper.class, (p,m,a) -> query(config,connection,m.getName(),(Map<String,Object>)a[0]));
        var service = new CrmDashboardServiceImpl(); set(service,"dashboardMapper",mapper);
        var details = new CrmDashboardDetailServiceImpl(); set(details,"dashboardMapper",mapper);
        for (String module : List.of("contract", "invoice", "payment", "handover")) {
            var filters = Map.of("dashboardUserId","4","dashboardKeyword","客户100%");
            try (AutoCloseable scope = module.equals("contract") ? new CrmContractDashboardScope(Map.of("dashboardUserId","4")) : new CrmDashboardQueryScope(module, filters)) {
                var stats = service.getAnomalyStats(module);
                var groups = (List<Map<String,Object>>)stats.get("rows");
                var http = tools.jackson.databind.json.JsonMapper.builder().build();
                String response = http.writeValueAsString(AjaxResult.success(stats));
                require(http.readTree(response).get("data").get("rows").isArray(),module+": anomaly groups survive HTTP serialization");
                eq(http.readTree(http.writeValueAsString(http.readValue(response,Object.class))).get("data").get("rows").size(),groups.size(),module+": cached response preserves anomaly groups");
                var records = details.getDetailRows(module, module+"_anomaly", filters);
                if (module.equals("handover")) {
                    var p = params("userIds",List.of(4L),"names",List.of("人员4"),"dashboardQueryTerms",List.of("客户100%"));
                    eq(query(config,connection,"selectHandoverAnomalyByManager",p).size(),records.size(),"handover manager table includes ungenerated anomalies");
                    eq(query(config,connection,"selectHandoverAnomalyStats",p).get(0).get("count"),records.size(),"handover statistics share source conditions");
                }
                String countKey = module.equals("contract") ? "productCount" : "count";
                eq(groups.stream().mapToInt(row -> ((Number)row.get(countKey)).intValue()).sum(),records.size(),module+": ungenerated anomalies cannot disappear from groups");
                require(!groups.isEmpty(),module+": real anomalous source records exist");
                for (var group : groups) {
                    var drill = new HashMap<>(filters);
                    if (module.equals("handover")) drill.put("anomalySituation",group.get("situation").toString());
                    else { drill.put("anomalyCategory",group.get("category").toString()); drill.put("anomalyDetail",group.get("detail").toString()); }
                    var selected = details.getDetailRows(module,module+"_anomaly",drill);
                    eq(selected.size(),group.get(countKey),module+": each grouped count equals its drilldown");
                    if (!module.equals("handover")) {
                        eq(group.get("amount"),selected.stream().map(row -> amount(row.get(module.equals("contract") ? "estimatedAmount" : "amount"))).reduce(BigDecimal.ZERO,BigDecimal::add),module+": zero/negative anomaly amount reconciles");
                        eq(group.get("customerCount"),1,module+": grouped customers deduplicated");
                    }
                }
            }
        }
        System.out.println("PASS: ungenerated/classified anomalies, grouped drilldown, owner/keyword scope and zero/negative amounts");
    }
}
