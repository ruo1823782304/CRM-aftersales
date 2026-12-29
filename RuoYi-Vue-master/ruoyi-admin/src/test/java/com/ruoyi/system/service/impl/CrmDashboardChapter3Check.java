package com.ruoyi.system.service.impl;

import com.ruoyi.system.domain.CrmBusinessLead;
import com.ruoyi.system.utils.CrmLeadModificationSummary;
import java.math.BigDecimal;
import java.nio.file.*;
import java.sql.*;
import java.time.*;
import java.util.*;
import org.apache.ibatis.builder.xml.XMLMapperBuilder;
import org.apache.ibatis.session.Configuration;

/** Runnable checks use connection-local temporary tables, never business-table writes. */
public class CrmDashboardChapter3Check {
    static void require(boolean value, String message) { if (!value) throw new AssertionError(message); }
    static long number(Object value) { return value == null ? 0 : ((Number)value).longValue(); }
    static Map<String,Object> params(Object... pairs) {
        Map<String,Object> result = new HashMap<>();
        for (int i=0;i<pairs.length;i+=2) result.put((String)pairs[i],pairs[i+1]);
        return result;
    }
    public static void main(String[] args) throws Exception {
        if (Arrays.asList(args).contains("--periods-only")) {
            periodRules();
            periodDatabase(configuration());
            return;
        }
        if (Arrays.asList(args).contains("--issue-closed-only")) {
            database(configuration(), true);
            System.out.println("PASS: issue closures ignore dates; totals, retention cohorts, deduplication, scopes and drilldowns");
            return;
        }
        LocalDate day = LocalDate.of(2026,12,7);
        var row = params("expectedDate","2026-12-03","amount",BigDecimal.ZERO,"customerName","A");
        require(!CrmDashboardServiceImpl.forecastMatches(row,"sign",Map.of("period","nextWeek"),day),"previous Thursday excluded from the Friday forecast");
        require(CrmDashboardServiceImpl.forecastMatches(row,"sign",Map.of("period","month"),day),"overlapping month");
        require(number(CrmDashboardServiceImpl.forecastTotal(List.of(row)).get("productCount"))==1,"zero amount retains record");
        row.put("expectedDate","2026-12-04");
        require(CrmDashboardServiceImpl.forecastMatches(row,"sign",Map.of("period","nextWeek"),day),"this Friday included");
        row.put("expectedDate","2026-12-11");
        require(!CrmDashboardServiceImpl.forecastMatches(row,"sign",Map.of("period","nextWeek"),day),"next Friday end exclusive");
        row.remove("expectedDate");
        require(!CrmDashboardServiceImpl.forecastMatches(row,"sign",null,day),"blank date is not a forecast");
        var before = new CrmBusinessLead(); before.setProjectHasHandshake("否");
        var after = new CrmBusinessLead(); after.setProjectHasHandshake("是");
        require(CrmLeadModificationSummary.changes(before,after).size()==1,"all-user change diff");
        require(CrmLeadModificationSummary.changes(after,before).size()==1,"restore is another real action");
        templateRoundTrip();
        Configuration config = configuration();
        for (String module : List.of("invoice","payment")) {
            String sql = config.getMappedStatement("com.ruoyi.system.mapper.CrmDashboardMapper.selectCashCategoryPeriodForecast")
                .getBoundSql(params("moduleType",module)).getSql();
            require(sql.contains("payment_type") && sql.contains("UNION ALL"),"cash categories and deduplicated totals");
        }
        if (args.length > 0) database(config, false);
        var json = tools.jackson.databind.json.JsonMapper.builder().build();
        var response = com.ruoyi.common.core.domain.AjaxResult.success(params("forecast",List.of(params("amount",new BigDecimal("12.50"),"rows",List.of(row)))));
        String encoded=json.writeValueAsString(response);
        require(json.readTree(encoded).get("data").get("forecast").isArray(),"actual HTTP serializer preserves nested rows");
        require(json.readTree(json.writeValueAsString(json.readValue(encoded,Object.class))).get("code").asInt()==200,"cached plain-object response");
        System.out.println("PASS chapter 3: forecast boundaries/zero records, action restore, XML, Jackson 3"+(args.length>0?", temporary-table SQL/scopes/drilldowns":""));
    }
    static void templateRoundTrip() throws Exception {
        var controller=new com.ruoyi.system.controller.CrmBusinessLeadController();
        var bytes=new java.io.ByteArrayOutputStream();
        var output=new jakarta.servlet.ServletOutputStream() {
            public void write(int value) { bytes.write(value); }
            public boolean isReady() { return true; }
            public void setWriteListener(jakarta.servlet.WriteListener listener) {}
        };
        var response=(jakarta.servlet.http.HttpServletResponse)java.lang.reflect.Proxy.newProxyInstance(
            jakarta.servlet.http.HttpServletResponse.class.getClassLoader(),new Class<?>[]{jakarta.servlet.http.HttpServletResponse.class},
            (proxy,method,args)->"getOutputStream".equals(method.getName())?output:null);
        controller.importTemplate(response);
        try(var workbook=new org.apache.poi.xssf.usermodel.XSSFWorkbook(new java.io.ByteArrayInputStream(bytes.toByteArray()))) {
            var sheet=workbook.getSheetAt(0);
            var formatter=new org.apache.poi.ss.usermodel.DataFormatter();
            int column=-1;
            for(var cell:sheet.getRow(0)) if("推广产品".equals(formatter.formatCellValue(cell))) column=cell.getColumnIndex();
            require(column>=0,"promotion product header");
            final int selectedColumn=column;
            require(sheet.getDataValidations().stream().anyMatch(v->v.getRegions().getCellRangeAddresses()[0].getFirstColumn()==selectedColumn
                && Arrays.asList(v.getValidationConstraint().getExplicitListValues()).contains("制度升级")),"new enum in real template dropdown");
            var row=sheet.getRow(1); if(row==null) row=sheet.createRow(1);
            row.createCell(column).setCellValue("制度升级");
            var saved=new java.io.ByteArrayOutputStream(); workbook.write(saved);
            try(var reopened=new org.apache.poi.xssf.usermodel.XSSFWorkbook(new java.io.ByteArrayInputStream(saved.toByteArray()))) {
                var method=controller.getClass().getDeclaredMethod("parseRow",org.apache.poi.ss.usermodel.Row.class,org.apache.poi.ss.usermodel.DataFormatter.class);
                method.setAccessible(true);
                var parsed=(CrmBusinessLead)method.invoke(controller,reopened.getSheetAt(0).getRow(1),formatter);
                require("制度升级".equals(parsed.getPromotionProduct()),"template fill/save/import enum round trip");
            }
        }
    }
    static Configuration configuration() throws Exception {
        Configuration config=new Configuration();
        for (String suffix : List.of("domain", "domain/vo"))
            try (var files=Files.list(Path.of("RuoYi-Vue-master/ruoyi-system/src/main/java/com/ruoyi/system/"+suffix))) {
                for (var file:files.filter(p->p.toString().endsWith(".java")).toList())
                    config.getTypeAliasRegistry().registerAlias(Class.forName("com.ruoyi.system."+suffix.replace('/', '.')+"."+file.getFileName().toString().replace(".java","")));
            }
        config.getTypeAliasRegistry().registerAliases("com.ruoyi.common.core.domain.entity");
        try(var files=Files.list(Path.of("RuoYi-Vue-master/ruoyi-system/src/main/resources/mapper/system"))) {
            for(var file:files.filter(p->p.toString().endsWith(".xml")).toList())
                try(var input=Files.newInputStream(file)) { new XMLMapperBuilder(input,config,file.toString(),config.getSqlFragments()).parse(); }
        }
        return config;
    }
    static List<Map<String,Object>> query(Configuration config,Connection connection,String name,Map<String,Object> params) throws Exception {
        var bound=config.getMappedStatement("com.ruoyi.system.mapper.CrmDashboardMapper."+name).getBoundSql(params);
        // MySQL cannot reopen a TEMPORARY table through multiple aliases; copies remain connection-local.
        String sql=bound.getSql();
        var names=new HashSet<String>();
        var matches=java.util.regex.Pattern.compile("(?i)(FROM|JOIN)\\s+(crm_[a-z_]+)\\b").matcher(sql);
        var rewritten=new StringBuffer();
        while(matches.find()) {
            String table=matches.group(2);
            if(!names.add(table)) {
                String copy="fixture_"+(fixtureCopy++);
                try(var setup=connection.createStatement()) {
                    setup.execute("CREATE TEMPORARY TABLE "+copy+" LIKE "+table);
                    setup.execute("INSERT INTO "+copy+" SELECT * FROM "+table);
                }
                matches.appendReplacement(rewritten,matches.group(1)+" "+copy);
            }
        }
        matches.appendTail(rewritten);
        try(var statement=connection.prepareStatement(rewritten.toString())) {
            var meta=config.newMetaObject(params);
            for(int i=0;i<bound.getParameterMappings().size();i++) {
                String key=bound.getParameterMappings().get(i).getProperty();
                statement.setObject(i+1,bound.hasAdditionalParameter(key)?bound.getAdditionalParameter(key):meta.getValue(key));
            }
            try(var result=statement.executeQuery()) {
                var rows=new ArrayList<Map<String,Object>>(); var columns=result.getMetaData();
                while(result.next()) { var row=new LinkedHashMap<String,Object>();
                    for(int i=1;i<=columns.getColumnCount();i++) row.put(columns.getColumnLabel(i),result.getObject(i));
                    rows.add(row);
                }
                return rows;
            }
        }
    }
    static void insert(Connection connection,String table,Map<String,Object> values) throws Exception {
        // Fill only required legacy columns on the temporary fixture; production records are untouched.
        var row=new LinkedHashMap<>(values);
        try(var statement=connection.createStatement();var columns=statement.executeQuery("SHOW COLUMNS FROM "+table)) {
            while(columns.next()) {
                String name=columns.getString("Field"), type=columns.getString("Type");
                if(!row.containsKey(name) && "NO".equals(columns.getString("Null")) && columns.getObject("Default")==null && !columns.getString("Extra").contains("auto_increment"))
                    row.put(name,type.contains("int")||type.contains("decimal")?0:type.contains("date")?"2026-01-01":type.contains("json")?"{}":"");
            }
        }
        String sql="INSERT INTO "+table+" (`"+String.join("`,`",row.keySet())+"`) VALUES ("+String.join(",",Collections.nCopies(row.size(),"?"))+")";
        try(var statement=connection.prepareStatement(sql)) {
            int i=0; for(Object value:row.values()) statement.setObject(++i,value); statement.executeUpdate();
        }
    }
    static int fixtureCopy=0;
    static void periodRules() throws Exception {
        var today = LocalDate.of(2026, 12, 7);
        require(CrmDashboardServiceImpl.contractNextWeekStart(today).equals(LocalDate.of(2026, 12, 4)), "12月7日新签下周从12月4日开始");
        for (String value : List.of("2026-12-04", "2026-12-10"))
            require(CrmDashboardServiceImpl.forecastMatches(params("expectedDate", value), "sign", Map.of("period", "nextWeek"), today), "新签预测含首尾日期");
        for (String value : List.of("2026-12-03", "2026-12-11"))
            require(!CrmDashboardServiceImpl.forecastMatches(params("expectedDate", value), "sign", Map.of("period", "nextWeek"), today), "新签预测排除区间外日期");
        var validate = CrmBusinessLeadServiceImpl.class.getDeclaredMethod("validateEditable", CrmBusinessLead.class);
        validate.setAccessible(true);
        var lead = new CrmBusinessLead(); lead.setCurrentStage("投标"); lead.setStatusCategory("采购竞争");
        var service = new CrmBusinessLeadServiceImpl();
        try { validate.invoke(service, lead); throw new AssertionError("确认线索日期缺失应拒绝"); }
        catch (java.lang.reflect.InvocationTargetException error) {
            require(error.getCause().getMessage().contains("确认线索日期必填"), "保存和导入共用必填校验");
        }
        lead.setLeadConfirmationDate(java.sql.Date.valueOf(today)); validate.invoke(service, lead);
        System.out.println("PASS: signing forecast example/boundaries and shared lead confirmation-date requirement");
    }

    static void periodDatabase(Configuration config) throws Exception {
        try (var connection = DriverManager.getConnection("jdbc:mysql://localhost:3306/crm_db?useSSL=false&serverTimezone=Asia/Shanghai&allowPublicKeyRetrieval=true", "root", System.getenv("MYSQL_PWD"))) {
            try (var statement = connection.createStatement()) {
                statement.execute("SET SESSION optimizer_switch='derived_merge=off'");
                for (String table : List.of("crm_patch", "crm_project_handover", "crm_business_lead", "crm_business_lead_activity", "crm_bid_info", "crm_completed_data", "crm_completed_upload", "crm_contract")) {
                    String ddl; try (var result = statement.executeQuery("SHOW CREATE TABLE " + table)) { result.next(); ddl = result.getString(2); }
                    statement.execute(ddl.replaceFirst("CREATE TABLE", "CREATE TEMPORARY TABLE"));
                }
            }
            var filters = params("asOf", "2026-12-07", "userIds", List.of(1L));
            var timestamps = List.of("2026-11-26 23:59:59", "2026-11-27 00:00:00", "2026-12-03 23:59:59", "2026-12-04 00:00:00");
            for (int i = 0; i < timestamps.size(); i++) {
                insert(connection, "crm_patch", params("id", i + 1, "customer_name", "客户" + i, "product_module", "产品", "patch_version", "V1", "push_status", "未推送", "service_manager_user_id", 1, "patch_notify_time", timestamps.get(i)));
                insert(connection, "crm_business_lead", params("id", i + 1, "lead_number", "L" + i, "responsible_user_id", 1, "lead_confirmation_date", timestamps.get(i), "update_time", timestamps.get(i), "create_time", "2026-12-07 00:00:00"));
                insert(connection, "crm_contract", params("id", i + 1, "customer_name", "客户" + i, "responsible_user_id", 1, "focus", "2周", "sign_date", timestamps.get(i)));
            }
            insert(connection, "crm_patch", params("id", 5, "customer_name", "越权客户", "service_manager_user_id", 2, "patch_notify_time", timestamps.get(1)));
            insert(connection, "crm_business_lead", params("id", 5, "lead_number", "other", "responsible_user_id", 2, "lead_confirmation_date", timestamps.get(1), "update_time", timestamps.get(1)));
            insert(connection, "crm_business_lead", params("id", 6, "lead_number", "blank", "responsible_user_id", 1));
            filters.put("dimension", "total");
            var patch = query(config, connection, "selectPatchVersionStats", filters).get(0);
            require(number(patch.get("weekShouldPush")) == 2, "补丁本周11月27日至12月3日，保留权限范围");
            filters.putAll(Map.of("moduleType", "patch", "metricKey", "patch_period", "period", "week"));
            require(query(config, connection, "selectDashboardDetailRows", filters).size() == 2, "补丁汇总和下钻一致");
            var leads = query(config, connection, "selectBusinessLeadOverview", filters).get(0);
            require(number(leads.get("weekNewCount")) == 2 && number(leads.get("weekActivityCount")) == 2, "线索按确认日期和最新修改时间，不取创建时间或动作日志");
            filters.put("moduleType", "business_lead");
            for (String metric : List.of("business_lead_week_new", "business_lead_week_changed")) {
                filters.put("metricKey", metric);
                require(query(config, connection, "selectDashboardDetailRows", filters).size() == 2, "线索卡片与下钻一致：" + metric);
            }
            String change = "[{\"field\":\"projectHasHandshake\",\"label\":\"工程是否握手\",\"before\":\"否\",\"after\":\"是\"}]";
            insert(connection, "crm_business_lead_activity", params("lead_id", 2, "actor", "staff", "changes_json", change, "occurred_at", timestamps.get(1)));
            insert(connection, "crm_business_lead_activity", params("lead_id", 2, "actor", "leader", "changes_json", change, "occurred_at", timestamps.get(2)));
            for (String outside : List.of(timestamps.get(0), timestamps.get(3)))
                insert(connection, "crm_business_lead_activity", params("lead_id", 2, "actor", "outside", "changes_json", change, "occurred_at", outside));
            insert(connection, "crm_business_lead_activity", params("lead_id", 4, "actor", "staff", "changes_json", change, "occurred_at", timestamps.get(1)));
            var changeFilters = new HashMap<>(filters);
            changeFilters.putAll(Map.of("metricKey", "business_lead_changes", "changeScope", "week_changed"));
            var changeRows = query(config, connection, "selectDashboardDetailRows", changeFilters);
            require(changeRows.size() == 3 && changeRows.stream().map(row -> number(row.get("leadId"))).distinct().count() == 2,
                "卡片新表包含同一范围两条线索，修改多次不影响线索去重，缺日志的线索也保留");
            require(changeRows.stream().filter(row -> number(row.get("leadId")) == 2).map(row -> row.get("actor")).toList().equals(List.of("leader", "staff")),
                "日志包含周期首尾及全部修改人，排除周期外日志和最新修改时间在周期外的线索");
            require(changeRows.stream().anyMatch(row -> number(row.get("leadId")) == 3 && row.get("actionId") == null && timestamps.get(2).equals(row.get("updateTime"))),
                "缺日志保留最新修改时间，不虚构修改人或字段");
            changeFilters.put("dashboardQueryTerms", List.of("不存在的客户"));
            require(query(config, connection, "selectDashboardDetailRows", changeFilters).isEmpty(), "新表沿用客户关键词范围");
            changeFilters.remove("dashboardQueryTerms");
            changeFilters.put("userIds", List.of(-1L));
            require(query(config, connection, "selectDashboardDetailRows", changeFilters).isEmpty(), "新表不得扩大人员权限");
            changeFilters.put("userIds", List.of(1L));
            try (var statement = connection.createStatement()) { statement.executeUpdate("UPDATE crm_business_lead SET update_time='2026-12-07 00:00:00' WHERE id=2"); }
            require(number(query(config, connection, "selectBusinessLeadOverview", filters).get(0).get("weekActivityCount")) == 1, "再修改后按最新时间重新归属");
            require(query(config, connection, "selectDashboardDetailRows", filters).size() == 1, "最新修改下钻一致");
            require(query(config, connection, "selectDashboardDetailRows", changeFilters).stream().map(row -> number(row.get("leadId"))).toList().equals(List.of(3L)),
                "再次修改后新表与卡片同步重新归属，不能靠旧日志留在本周");
            for (int i = 1; i <= 4; i++) {
                var row = params("id", i, "customer_name", "结项" + i, "responsible_user_id", i == 4 ? 2 : 1, "adjust_type", i == 3 ? "历史完成" : "本周新增", "flow_status", "已办结");
                if (i != 2) row.put("flow_arrive_time", i == 1 ? "2020-01-01" : "2026-12-07");
                insert(connection, "crm_project_handover", row);
            }
            filters.putAll(Map.of("moduleType", "handover", "metricKey", "handover_period", "period", "week"));
            var handover = query(config, connection, "selectHandoverPeriodStats", filters);
            require(handover.stream().mapToLong(row -> number(row.get("count"))).sum() == 2, "结项本周只按本周新增，包括空或历史流程日期");
            require(query(config, connection, "selectDashboardDetailRows", filters).size() == 2, "结项汇总与下钻一致");
            for (int i = 1; i <= 4; i++) {
                var row = params("id", i, "lead_number", "B" + i, "customer_name", "中标" + i, "responsible_user_id", i == 4 ? 2 : 1, "bid_time_type", i == 3 ? "历史中标" : "本周中标", "bid_amount", i * 10);
                if (i != 2) row.put("bid_date", i == 1 ? "2020-01-01" : "2026-12-07");
                insert(connection, "crm_bid_info", row);
            }
            var bid = query(config, connection, "selectBidInfoStats", filters).get(0);
            require(number(bid.get("weekCount")) == 2 && number(bid.get("weekAmount")) == 30, "中标本周按中标时间选项，忽略日期范围");
            filters.put("dimension", "customer");
            var dimensions = query(config, connection, "selectBidInfoByDimension", filters);
            require(dimensions.stream().mapToLong(row -> number(row.get("weekAmount"))).sum() == 30, "中标维度金额一致");
            filters.putAll(Map.of("moduleType", "bid_info", "metricKey", "bid_week_amount"));
            require(query(config, connection, "selectDashboardDetailRows", filters).size() == 2, "中标下钻一致");
            filters.putAll(Map.of("moduleType", "contract", "metricKey", "contract_next_week"));
            require(query(config, connection, "selectDashboardDetailRows", filters).size() == 1, "新签下周SQL包含12月4日而非12月11日");
            System.out.println("PASS: temporary-table patch/lead/handover/bid/signing SQL, scopes, blank values, timestamp boundaries and matching drilldowns; no business-table writes");
        }
    }
    static void database(Configuration config, boolean issueClosedOnly) throws Exception {
        try(var connection=DriverManager.getConnection("jdbc:mysql://localhost:3306/crm_db?useSSL=false&serverTimezone=Asia/Shanghai&allowPublicKeyRetrieval=true","root",System.getenv("MYSQL_PWD"))) {
            try(var statement=connection.createStatement()) {
                statement.execute("SET SESSION optimizer_switch='derived_merge=off'");
                for(String table:issueClosedOnly ? List.of("crm_issue") : List.of("crm_invoice","crm_payment","crm_issue","crm_patch","crm_customer_service_done","crm_project_handover","crm_project_handover_anomaly","crm_mojiadi","crm_business_lead","crm_business_lead_activity","crm_business_promotion","crm_bid_info","crm_contract","crm_completed_data","crm_completed_upload")) {
                    String ddl; try(var result=statement.executeQuery("SHOW CREATE TABLE "+table)) { result.next(); ddl=result.getString(2); }
                    statement.execute(ddl.replaceFirst("CREATE TABLE","CREATE TEMPORARY TABLE"));
                }
            }
            LocalDate today=LocalDate.now(ZoneId.of("Asia/Shanghai"));
            if (!issueClosedOnly) for(String module:List.of("invoice","payment")) {
                int i=0;
                for(String type:List.of("维护","制度包","商务款","工单","项目尾款"))
                    insert(connection,"crm_"+module,params("id",++i,"customer_name","A","responsible_user_id",1,"payment_round","R"+i,"payment_type",type,"amount",i==1?0:10,"expected_"+module+"_time",today.toString()));
                var result=query(config,connection,"selectCashCategoryPeriodForecast",params("moduleType",module,"asOf",today));
                var total=result.stream().filter(r->"合计".equals(r.get("category"))&&"合计".equals(r.get("focus"))).findFirst().orElseThrow();
                require(number(total.get("roundCount"))==5 && number(total.get("customerCount"))==1,"cash union and distinct customers");
                for(String category:List.of("标准维护","制度升级","商务款","项目尾款")) {
                    var summary=result.stream().filter(r->category.equals(r.get("category"))&&"本月".equals(r.get("focus"))).findFirst().orElseThrow();
                    var detail=query(config,connection,"selectDashboardDetailRows",params("moduleType",module,"metricKey",module+"_period_forecast","period","month","category",category,"asOf",today));
                    require(detail.size()==number(summary.get("roundCount")),"cash classification drilldown "+category);
                }
                require(query(config,connection,"selectCashCategoryPeriodForecast",params("moduleType",module,"asOf",today,"userIds",List.of(2))).isEmpty(),"cash permission boundary");
            }
            String[] states={"关闭","关闭","审核打回到分配人","验证打回到分配人","已解决"};
            for(int i=0;i<states.length;i++) insert(connection,"crm_issue",params("id",i+1,"issue_no","Q"+i,"issue_status",states[i],"primary_responsible","P","primary_responsible_user_id",1,"customer_name","A","retain_nature",i==0?"新增问题":"历史问题","close_time",i<2?today.toString():null,"create_time",today.minusMonths(1).toString()));
            insert(connection,"crm_issue",params("id",20,"issue_no","Q0","issue_status","关闭","primary_responsible","P","primary_responsible_user_id",1,"customer_name","A","retain_nature","新增问题","close_time",today.toString(),"update_time",today.toString()));
            var issue=query(config,connection,"selectIssueKeyMetrics",params()).get(0);
            require(number(issue.get("totalCount"))==5 && number(issue.get("weekClosedCount"))==2 && number(issue.get("pendingCount"))==2,"issues: duplicate import, both closed cohorts, returns, legacy status");
            require(number(issue.get("weekClosedNewCount"))==1 && number(issue.get("weekClosedHistoricalCount"))==1,"closed retention cohorts");
            require(query(config,connection,"selectDashboardDetailRows",params("moduleType","issue","metricKey","issue_week_closed")).size()==2,"issue closure drilldown");
            require(query(config,connection,"selectIssueStatusSummary",params()).stream().mapToLong(r->number(r.get("count"))).sum()==5,"issue cohort reconciliation");
            LocalDate monday=today.with(java.time.DayOfWeek.MONDAY);
            String[] closedDates={monday+" 00:00:00",monday.plusDays(6)+" 23:59:59",monday.minusDays(1)+" 23:59:59",monday.plusDays(7)+" 00:00:00",null,today.toString(),today.toString()};
            for(int i=0;i<closedDates.length;i++) insert(connection,"crm_issue",params("id",30+i,"issue_no","BOUNDARY"+i,"issue_status",i==6?"待解决":"关闭","primary_responsible_user_id",2,"retain_nature",i==5?null:i==1?"历史问题":"新增问题","close_time",closedDates[i]));
            var closed=query(config,connection,"selectIssueKeyMetrics",params()).get(0);
            require(number(closed.get("weekClosedCount"))==8 && number(closed.get("weekClosedNewCount"))==5 && number(closed.get("weekClosedHistoricalCount"))==2,"all closed statuses count, including adjacent weeks, missing dates and missing retention; reopened and legacy statuses excluded");
            require(query(config,connection,"selectDashboardDetailRows",params("moduleType","issue","metricKey","issue_week_closed")).stream().map(r->number(r.get("id"))).toList().equals(List.of(35L,34L,33L,32L,31L,30L,20L,2L)),"closed total drilldown matches deduplicated summary");
            for(String cohort:List.of("本周新增问题","历史问题"))
                require(query(config,connection,"selectDashboardDetailRows",params("moduleType","issue","metricKey","issue_week_closed","cohort",cohort)).size()==("历史问题".equals(cohort)?2:5),"closed cohort drilldown "+cohort);
            require(query(config,connection,"selectDashboardDetailRows",params("moduleType","issue","metricKey","issue_week_closed","cohort","其他留存性质")).size()==1,"blank retention contributes only to closed total");
            require(number(query(config,connection,"selectIssueKeyMetrics",params("userIds",List.of(1))).get(0).get("weekClosedCount"))==2,"closed stats respect owner scope");
            require(query(config,connection,"selectDashboardDetailRows",params("moduleType","issue","metricKey","issue_week_closed","userIds",List.of(1))).size()==2,"closed details respect owner scope");
            require(number(query(config,connection,"selectIssueKeyMetrics",params("dashboardQueryTerms",List.of("a"))).get(0).get("weekClosedCount"))==2,"closed stats respect customer search");
            if (issueClosedOnly) return;
            for(int i=1;i<=2;i++) insert(connection,"crm_patch",params("id",i,"customer_name","A","product_module","M"+i,"patch_version","V"+i,"patch_notify_time",today.toString(),"push_status",i==1?"已推送":"未推送"));
            var patch=query(config,connection,"selectPatchVersionStats",params("dimension","total")).get(0);
            require(number(patch.get("monthShouldCustomers"))==1&&number(patch.get("monthShouldPush"))==2&&number(patch.get("monthProductCount"))==2,"patch customer vs task/product units");
            insert(connection,"crm_customer_service_done",params("id",1,"service_type","回访","service_requirement_id",1,"plan_year",today.getYear(),"deadline_date",today.toString(),"focus","历史完成"));
            insert(connection,"crm_customer_service_done",params("id",2,"service_type","回访","service_requirement_id",1,"plan_year",today.getYear()-1,"deadline_date",today.minusYears(1).toString(),"focus","待完成"));
            var service=query(config,connection,"selectServiceModuleStats",params("period","month")).get(0);
            require(number(service.get("expected"))==1&&number(service.get("completed"))==1&&number(service.get("backlog"))==1,"current plans vs historical backlog");
            require(query(config,connection,"selectDashboardDetailRows",params("moduleType","service","metricKey","service_backlog","period","month")).size()==1,"backlog drilldown keeps previous years");
            insert(connection,"crm_project_handover",params("id",1,"flow_arrive_time",today.toString(),"flow_status","已办结"));
            require(query(config,connection,"selectHandoverPeriodStats",params("period","month")).size()==1,"handover arrival period");
            require(query(config,connection,"selectDashboardDetailRows",params("moduleType","handover","metricKey","handover_total","period","month","status","已办结")).size()==1,"handover period drilldown");
            insert(connection,"crm_mojiadi",params("id",1,"maintain_type","历史数据修正","adjust_content","版本调整","before_customer_name","A","before_product_name","P","update_time",today.toString()));
            var adjustments=query(config,connection,"selectMojiadiAdjustmentStats",params());
            require(number(adjustments.get(0).get("thisMonth"))==1,"one changed record counts once");
            require(query(config,connection,"selectDashboardDetailRows",params("moduleType","mojiadi","metricKey","mojiadi_adjustments","period","month","changeOnly","true","adjustContent","版本调整")).size()==1,"mojiadi period/type drilldown");
            for(String type:List.of("制度升级","市场推广")) for(int i=1;i<=2;i++)
                insert(connection,"crm_business_promotion",params("publication_name","发文"+type,"promotion_type",type,"product_name","产品"+i,"customer_name","A","notification_date",today.toString(),"follow_status",i==1?"客服跟进":"已签署合同","deal_price",i*10));
            for(String type:List.of("制度升级","市场推广")) {
                var all=query(config,connection,"selectBusinessPromotionPeriodAnalysis",params("promotionType",type,"asOf",today));
                var total=all.stream().filter(r->"month".equals(r.get("period"))&&r.get("publicationName")==null).findFirst().orElseThrow();
                require(number(total.get("publicationCount"))==1&&number(total.get("productCount"))==2&&number(total.get("customerCount"))==1&&number(total.get("recordCount"))==2,"promotion rollup and type isolation");
            }
            var promotionDrill=params("moduleType","business_promotion","metricKey","business_promotion_period","promotionType","制度升级","publicationName","发文制度升级","period","month","customerName","A");
            require(query(config,connection,"selectDashboardDetailRows",promotionDrill).size()==2,"customer drill keeps both products of that customer");
            promotionDrill.put("customerName","不存在的客户");
            require(query(config,connection,"selectDashboardDetailRows",promotionDrill).isEmpty(),"customer drill cannot include other customers");
            insert(connection,"crm_business_promotion",params("publication_name","发文制度升级","promotion_type","制度升级","product_name"," 产品一 ","customer_name"," B ","notification_date",today.toString(),"follow_status"," 客服跟进 ","quotation",12.34,"deal_price",5.67));
            promotionDrill.putAll(params("customerName","B","productName","产品一","followStatus","客服跟进"));
            var promotionSelected=query(config,connection,"selectDashboardDetailRows",promotionDrill);
            require(promotionSelected.size()==1
                &&new BigDecimal(promotionSelected.get(0).get("quotation").toString()).compareTo(new BigDecimal("12.34"))==0
                &&new BigDecimal(promotionSelected.get(0).get("dealPrice").toString()).compareTo(new BigDecimal("5.67"))==0,"trimmed customer/product/status filters preserve both prices");
            promotionDrill.put("userIds",List.of(-1L));
            require(query(config,connection,"selectDashboardDetailRows",promotionDrill).isEmpty(),"customer/product filters cannot expand the authorized personnel scope");
            promotionDrill.remove("userIds");
            promotionDrill.put("completed","true");
            require(query(config,connection,"selectDashboardDetailRows",promotionDrill).isEmpty(),"completed drill must not include ongoing tasks");
            insert(connection,"crm_business_lead",params("id",1,"lead_number","L1","promotion_product","制度升级","current_stage","投标","customer_name","A","expected_sign_date",today.toString(),"expected_bid_result_date",today.toString(),"output_amount",2));
            require(query(config,connection,"selectSigningForecastRows",params("moduleType","business_lead","forecastKind","sign")).isEmpty(),"institutional signing forecasts now come from business promotion");
            var lead=query(config,connection,"selectSigningForecastRows",params("moduleType","business_lead","forecastKind","bid")).get(0);
            require("制度包".equals(lead.get("category"))&&number(lead.get("amount"))==20000,"bid classification and yuan conversion unchanged");
            String change="[{\"field\":\"projectHasHandshake\",\"label\":\"工程是否握手\",\"before\":\"否\",\"after\":\"是\"}]";
            for(int i=0;i<2;i++) insert(connection,"crm_business_lead_activity",params("lead_id",1,"actor","staff","changes_json",i==0?change:change.replace("\"before\":\"否\",\"after\":\"是\"","\"before\":\"是\",\"after\":\"否\"")));
            require(number(query(config,connection,"selectBusinessLeadOverview",params()).get(0).get("weekActivityCount"))==1,"same lead multiple actions counts once");
            require(query(config,connection,"selectDashboardDetailRows",params("moduleType","business_lead","metricKey","business_lead_activity")).size()==2,"all action detail retained");
            require(query(config,connection,"selectSigningForecastRows",params("moduleType","business_lead","forecastKind","bid")).size()==1,"bid uses result date");
            insert(connection,"crm_bid_info",params("lead_number","L1","bid_date",today.toString()));
            require(query(config,connection,"selectSigningForecastRows",params("moduleType","business_lead","forecastKind","bid")).isEmpty(),"actual bid excluded from forecast");
            String stake="[{\"field\":\"decisionMakerStakeDate\",\"label\":\"决策人打桩\",\"before\":null,\"after\":\""+today+"\"}]";
            insert(connection,"crm_business_lead_activity",params("lead_id",1,"actor","staff","changes_json",stake));
            var changes = query(config,connection,"selectDashboardDetailRows",params("moduleType","business_lead","metricKey","business_lead_changes"));
            require(changes.size()==3 && changes.stream().map(row->row.get("id")).distinct().count()==3,"one row per actual field change, including restored values");
            require(changes.stream().anyMatch(row->"否".equals(row.get("beforeValue"))&&"是".equals(row.get("afterValue")))
                && changes.stream().anyMatch(row->"是".equals(row.get("beforeValue"))&&"否".equals(row.get("afterValue"))),"old/new values remain directional");
            require(changes.stream().allMatch(row->"staff".equals(row.get("actor"))&&row.get("actionTime")!=null),"modifier and precise action time retained");
            require(changes.stream().anyMatch(row->"decisionMakerStakeDate".equals(row.get("changeField"))&&row.get("beforeValue")==null),"empty previous values retained");
            require(query(config,connection,"selectDashboardDetailRows",params("moduleType","business_lead","metricKey","business_lead_changes","dashboardQueryTerms",List.of("其他客户"))).isEmpty(),"change detail respects shared customer query");
            require(query(config,connection,"selectDashboardDetailRows",params("moduleType","business_lead","metricKey","business_lead_changes","userIds",List.of(-1L))).isEmpty(),"change detail cannot widen owner permissions");
            var json = tools.jackson.databind.json.JsonMapper.builder().build();
            String response = json.writeValueAsString(com.ruoyi.common.core.domain.AjaxResult.success(params("rows",changes)));
            var body = json.readTree(response).get("data").get("rows");
            require(body.size()==3 && body.get(0).get("actionTime").asText().length()==19,"field details and precise action time survive HTTP serialization");
            require(json.readTree(json.writeValueAsString(json.readValue(response,Object.class))).get("data").get("rows").size()==3,"cached field details preserve response shape");
            require(number(query(config,connection,"selectBusinessLeadStakeWeekStats",params()).get(0).get("count"))==1,"new stake business date is this week");
            insert(connection,"crm_business_lead",params("id",2,"lead_number","L2","promotion_product","版本升级类","customer_name","B","expected_sign_date",today.toString()));
            require(query(config,connection,"selectSigningForecastRows",params("moduleType","business_lead","forecastKind","sign")).stream().anyMatch(r->"L2".equals(r.get("leadNumber"))&&"商务".equals(r.get("category"))),"old version-upgrade enum remains business");
        }
    }
}
