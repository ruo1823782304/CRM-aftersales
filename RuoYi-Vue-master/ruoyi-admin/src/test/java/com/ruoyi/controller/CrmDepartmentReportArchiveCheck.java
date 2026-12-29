package com.ruoyi.system.controller;

import java.lang.reflect.*;
import java.nio.file.*;
import java.time.*;
import java.util.*;
import java.util.concurrent.TimeUnit;
import com.fasterxml.jackson.databind.*;
import com.ruoyi.common.core.domain.entity.*;
import com.ruoyi.common.core.domain.model.LoginUser;
import com.ruoyi.common.core.redis.RedisCache;
import com.ruoyi.common.exception.ServiceException;
import com.ruoyi.common.utils.spring.SpringUtils;
import com.ruoyi.system.mapper.*;
import com.ruoyi.system.service.*;
import com.ruoyi.system.utils.*;
import org.apache.ibatis.builder.xml.XMLMapperBuilder;
import org.apache.ibatis.datasource.unpooled.UnpooledDataSource;
import org.apache.ibatis.mapping.Environment;
import org.apache.ibatis.session.*;
import org.apache.ibatis.transaction.jdbc.JdbcTransactionFactory;
import org.springframework.beans.factory.support.DefaultListableBeanFactory;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

/** 不启动应用、不构建；数据库部分仅在连接级临时表造数。 */
public class CrmDepartmentReportArchiveCheck
{
    private static final ObjectMapper JSON = new ObjectMapper();
    private static SysUser actor;
    private static final Set<String> PERMS = Set.of("system:dashboard:list", "system:completed:list", "system:forecast:list", "system:departmentReport:view", "system:departmentReport:export", "system:departmentReport:archive");

    public static void main(String[] args) throws Exception
    {
        verifiesSpringWiringWithoutLegacyJsonBean();
        var overlapping = List.of(Map.<String,Object>of("customerName","客户甲","status","待审核","amount",10),
            Map.<String,Object>of("customerName","客户甲","status","关闭","amount",-3),
            Map.<String,Object>of("customerName","客户乙","status","关闭","amount",0));
        var classified = JSON.valueToTree(CrmDashboardController.classifyRows("issue", "status", overlapping));
        assert classified.path("total").path("customerCount").asInt() == 2 : "中心客户数按整体去重";
        assert classified.path("total").path("amount").asInt() == 7 : "金额保留负数调整";
        assert classified.path("rows").get(1).path("customerCount").asInt() == 2 : "各分类客户独立去重，不能相加当总计";
        var beans = new DefaultListableBeanFactory();
        beans.registerSingleton("sysUserMapper", proxy(SysUserMapper.class, (p,m,a) -> switch (m.getName()) {
            case "selectUserByUserName" -> actor;
            case "selectUserById" -> {
                if (Objects.equals(a[0], actor.getUserId())) yield actor;
                SysUser member = new SysUser(); member.setUserId((Long)a[0]); member.setRoles(List.of()); yield member;
            }
            case "selectAllRetainedUserBriefs" -> List.of(Map.of("userId",2L,"nickName","人员2"),Map.of("userId",3L,"nickName","人员3"),Map.of("userId",4L,"nickName","人员4"),Map.of("userId",5L,"nickName","人员5"));
            case "selectUserIdsByDeptIdAndChildren" -> Long.valueOf(303).equals(a[0]) ? List.of(2L) : Long.valueOf(200).equals(a[0]) ? List.of(2L,3L) : List.of(4L,5L);
            case "selectNickNamesByUserIds" -> ((List<?>) a[0]).stream().map(id -> "人员" + id).toList();
            default -> List.of();
        }));
        beans.registerSingleton("sysDeptMapper", proxy(SysDeptMapper.class, (p,m,a) -> {
            SysDept dept = new SysDept(); dept.setDeptId((Long)a[0]); dept.setAncestors(Long.valueOf(303).equals(a[0]) ? "0,100,200" : "0,100"); dept.setDeptName("部门" + a[0]); return dept;
        }));
        new SpringUtils().postProcessBeanFactory(beans);
        var controller = new CrmDepartmentReportController();
        var cache = new MemoryRedis();
        set(controller,"redis",cache);
        set(controller,"users",beans.getBean(SysUserMapper.class)); set(controller,"depts",beans.getBean(SysDeptMapper.class));
        final int[] saved = {0};
        set(controller,"archives",proxy(CrmDepartmentReportMapper.class,(p,m,a) -> { if (m.getName().equals("save")) { saved[0]++; return 1; } return List.of(); }));
        var datedRow = new LinkedHashMap<String,Object>();
        datedRow.put("submitTime", LocalDateTime.of(2026,11,26,0,5,6,123000000));
        datedRow.put("deadlineDate", LocalDate.of(2028,2,29));
        datedRow.put("sqlDate", java.sql.Date.valueOf("2028-02-29"));
        datedRow.put("updateTime", java.sql.Timestamp.from(Instant.parse("2026-11-25T16:05:06.123Z")));
        datedRow.put("legacyDate", Date.from(Instant.parse("2026-11-25T16:05:06.123Z")));
        datedRow.put("emptyDate", null);
        final int[] datedReads = {0};
        set(controller,"details",proxy(ICrmDashboardDetailService.class,(p,m,a) -> {
            assert CrmDepartmentReportScope.userIds().equals(Long.valueOf(201).equals(actor.getDeptId()) ? Set.of(4L,5L) : Set.of(2L,3L));
            if (m.getName().equals("getDetailColumns")) return Map.of("customerName","客户");
            if ("issue".equals(a[0])) {
                datedReads[0]++;
                return Long.valueOf(201).equals(actor.getDeptId())
                    ? new ArrayList<>(List.of(new LinkedHashMap<>(datedRow))) : new ArrayList<Map<String,Object>>();
            }
            var rows = new ArrayList<Map<String,Object>>();
            for(int i=0;i<6001;i++) rows.add(new HashMap<>(Map.of("customerName","客户"+i,"reportTotal",6001)));
            return rows;
        }));
        login("admin",1L,100L);
        verifiesForecastDetailReuse(controller, cache);
        var generation = JSON.valueToTree(controller.generate(Map.of("deptId","200")).get("data"));
        String id = generation.path("id").asText();
        var dashboard = new com.ruoyi.system.service.impl.CrmDashboardServiceImpl();
        set(dashboard,"forecastService",proxy(com.ruoyi.system.service.ICrmForecastService.class,(p,m,a) -> List.of()));
        set(dashboard,"dashboardMapper",proxy(CrmDashboardMapper.class,(p,m,a) -> {
            assert Set.copyOf((List<?>) ((Map<?,?>) a[0]).get("userIds")).equals(Set.of(2L,3L));
            return switch (m.getName()) {
                case "selectPatchOverallStats" -> Map.of("noPushCustomerCount",0);
                case "selectBusinessPromotionKeyMetrics" -> Map.of("totalCount",2);
                case "selectContractKeyMetrics", "selectContractYearSummary", "selectInvoiceKeyMetrics", "selectPaymentKeyMetrics", "selectInvoiceYearSummary", "selectPaymentYearSummary" -> Map.of();
                case "selectContractPeriodForecast" -> List.of(Map.of("focus","本月","estimatedAmount",120,"customerCount",2,"productCount",3));
                case "selectDashboardDetailRows" -> List.of(
                    new HashMap<>(Map.of("anomalyCategory","一类","anomalyDetail","不能应签尽签","customerName","客户甲","estimatedAmount",10)),
                    new HashMap<>(Map.of("customerName","客户乙","estimatedAmount",20)));
                case "selectCashPeriodForecast" -> List.of(Map.of("needChange","无需变更","focus","下周","amount",30,"roundCount",2,"customerCount",1));
                case "selectBusinessPromotionPeriodStats" -> List.of(Map.of("publicationName","发文甲","period","week","customerCount",1,"dealPrice",30,"completedCustomerCount",1,"completedDealPrice",20));
                case "selectPatchVersionStats" -> List.of(Map.of("weekShouldPush",33));
                default -> Map.class.isAssignableFrom(m.getReturnType()) ? new LinkedHashMap<>() : List.of();
            };
        }));
        set(dashboard,"completedService",proxy(ICrmCompletedService.class,(p,m,a) -> m.getName().equals("getLatestUpload") ? null : List.of()));
        set(dashboard,"uploadMapper",proxy(CrmCompletedUploadMapper.class,(p,m,a) -> List.of()));
        set(controller,"dashboard",dashboard);
        var homepage = new CrmDashboardController();
        set(homepage,"dashboardService",dashboard);
        set(homepage,"dashboardDetailService",get(controller,"details"));
        var market = new CrmMarketResearchService();
        set(market,"mapper",proxy(CrmMarketResearchMapper.class,(p,m,a) -> {
            assert CrmDepartmentReportScope.active();
            assert Set.of("records", "tasks").contains(m.getName());
            if (m.getName().equals("records")) assert Set.copyOf((List<?>) a[1]).equals(Set.of(2L,3L));
            return List.of();
        }));
        set(homepage,"marketPromotionService",market);
        set(controller,"homepage",homepage);
        for (String module : List.of("invoice", "payment", "issue", "handover", "mojiadi", "business_lead", "business_promotion", "market_promotion")) {
            Map<String, String> query = Map.of("promotionType", "制度升级");
            Object expected;
            try (var reportScope = new CrmDepartmentReportScope(Set.of(2L, 3L))) {
                expected = homepage.overview(module, query).get("data");
            }
            for (int attempt = 0; attempt < 2; attempt++) {
                var actual = JSON.readTree(httpResponse(controller.read(id, Map.of("url", "/crm/dashboard/overview", "params", Map.of("moduleType", module))))).path("data");
                assert actual.equals(JSON.readTree(httpResponse(com.ruoyi.common.core.domain.AjaxResult.success(expected))).path("data")) : "汇报与首页聚合必须一致：" + module;
                assert !CrmDashboardQueryScope.active() && !CrmDepartmentReportScope.active();
            }
        }
        Object expectedContract;
        try (var reportScope = new CrmDepartmentReportScope(Set.of(2L, 3L))) {
            expectedContract = homepage.contractOverview(Map.of("focusRanges", "2周,4周,6周,已超期")).get("data");
        }
        for (int attempt = 0; attempt < 2; attempt++) {
            var actual = JSON.readTree(httpResponse(controller.read(id, Map.of("url", "/crm/dashboard/contractOverview", "params", Map.of("dashboardDeptId", "201"))))).path("data");
            assert actual.equals((left, right) -> left.isNumber() && right.isNumber() ? left.decimalValue().compareTo(right.decimalValue()) : left.equals(right) ? 0 : 1,
                JSON.readTree(httpResponse(com.ruoyi.common.core.domain.AjaxResult.success(expectedContract))).path("data")) : "新签汇总、明细范围及数值与首页一致";
            assert !CrmContractDashboardScope.active() && !CrmDepartmentReportScope.active();
        }
        datedReads[0] = 0;
        // Spring Boot 4 的 HTTP 响应使用 Jackson 3，不能只用 Jackson 2 的树模型检查。
        var httpJson = tools.jackson.databind.json.JsonMapper.builder().build();
        for (int attempt=0; attempt<2; attempt++) {
            var contract = JSON.readTree(httpJson.writeValueAsString(controller.read(id,Map.of("url","/crm/dashboard/contractStats")))).path("data");
            assert contract.path("periodForecast").get(0).path("estimatedAmount").asInt() == 120;
        }
        try (var scope = new CrmDepartmentReportScope(Set.of(2L,3L))) {
            var anomalies = JSON.readTree(httpJson.writeValueAsString(com.ruoyi.common.core.domain.AjaxResult.success(dashboard.getAnomalyStats("contract")))).path("data").path("rows");
            assert anomalies.size() == 2 : "有无异常处理记录的源数据都进入分类列表";
            for (var group : anomalies) {
                assert group.path("totalCustomerCount").asInt() == 2;
                assert group.path("customerCount").asInt() == 1;
            }
        }
        for (String metric : List.of("contract_next_week", "contract_period_forecast")) {
            var columns = new com.ruoyi.system.service.impl.CrmDashboardDetailServiceImpl().getDetailColumns("contract",metric);
            assert "预计/实际签署金额".equals(columns.get("actualAmount"));
        }
        for (int attempt=0; attempt<2; attempt++) {
            var patch = JSON.readTree(httpJson.writeValueAsString(controller.read(id,Map.of("url","/crm/dashboard/patchStats")))).path("data");
            assert patch.path("periodTotals").path("weekShouldPush").asInt() == 33 : "汇报首次读取和缓存读取均须返回补丁期间合计";
            assert patch.has("patchModuleStats") && patch.has("customerStats") && patch.has("periodRanges");
            assert !CrmDepartmentReportScope.active();
        }
        for (String type : List.of("制度升级", "市场推广")) for (int attempt=0; attempt<2; attempt++) {
            var promotion = JSON.readTree(httpJson.writeValueAsString(controller.read(id,Map.of("url","/crm/dashboard/businessPromotionStats","params",Map.of("promotionType",type))))).path("data");
            assert promotion.path("periodStats").isArray();
            assert promotion.path("periodStats").get(0).path("completedDealPrice").asInt() == 20;
            assert promotion.path("keyMetrics").path("totalCount").asInt() == 2;
        }
        for (String module : List.of("invoice", "payment")) for (int attempt=0; attempt<2; attempt++) {
            var cash = JSON.readTree(httpJson.writeValueAsString(controller.read(id,Map.of("url","/crm/dashboard/"+module+"Stats")))).path("data");
            assert cash.path("periodForecast").isArray();
            assert cash.path("periodForecast").get(0).path("amount").asInt() == 30;
            assert cash.has("forecast") && cash.has("monthlyStats");
            var cashToday = LocalDate.now(ZoneId.of("Asia/Shanghai"));
            var cashFriday = com.ruoyi.system.service.impl.CrmDashboardServiceImpl.contractNextWeekStart(cashToday);
            assert cash.path("periodDateLabels").path("nextWeek").asText().equals(cashFriday + " ~ " + cashFriday.plusDays(6));
            assert cash.path("periodDateLabels").path("month").asText().equals(cashToday.withDayOfMonth(1) + " ~ " + cashToday.withDayOfMonth(cashToday.lengthOfMonth()));
            assert new com.ruoyi.system.service.impl.CrmDashboardDetailServiceImpl().getDetailColumns(module,module+"_period_forecast",Map.of("needChange","需要变更"))
                .containsValue(module.equals("invoice") ? "预计开票时间" : "预计回款时间");
        }
        var detail = JSON.readTree(httpJson.writeValueAsString(controller.read(id,Map.of("url","/crm/dashboard/detail","params",Map.of("moduleType","patch","metricKey","patch_period"))))).path("data");
        assert detail.path("rows").size() == 6001;
        var emptyIssue = JSON.readTree(httpJson.writeValueAsString(controller.read(id,Map.of("url","/crm/dashboard/detail","params",Map.of("moduleType","issue","metricKey","issue_pending"))))).path("data");
        assert emptyIssue.path("rows").isEmpty() : "一部空明细可以正常生成";
        assert !CrmDepartmentReportScope.active() : "请求结束必须清除范围";
        rejected(() -> controller.read(id,Map.of("url","/crm/dashboard/detail","params",Map.of("moduleType","patch","userIds","4"))));
        assert !CrmDepartmentReportScope.active();
        rejected(() -> controller.save(id,Map.of("html","bad")));
        assert saved[0] == 0 : "失败不能覆盖档案";
        rejected(() -> controller.read(id, Map.of("url", "/crm/completed/analysisDetail", "params",
            Map.of("moduleType", "issue", "metricKey", "contract_completed", "completedAnalysis", "true"))));
        rejected(() -> controller.read(id, Map.of("url", "/crm/completed/analysisDetail", "params",
            Map.of("moduleType", "invoice", "metricKey", "payment_completed", "completedAnalysis", "true"))));
        var report = JSON.createObjectNode();
        for(String field:List.of("generatedAt","date","department")) report.set(field,generation.path(field));
        report.put("readOnly",true);
        var sections = report.putArray("sections"); for(int i=0;i<4;i++) sections.addObject();
        sections.get(0).deepCopy();
        ((com.fasterxml.jackson.databind.node.ObjectNode) sections.get(0)).put("drill","test");
        var payload = JSON.createObjectNode(); payload.set("report",report);
        payload.putObject("details").putObject("test").put("total",6001).set("rows",detail.path("rows"));
        String html = document(payload);
        controller.validateDocument(html,generation);
        ((com.fasterxml.jackson.databind.node.ObjectNode)payload.path("details").path("test")).put("total",6002);
        rejected(() -> controller.validateDocument(document(payload),generation));
        if (System.getenv("CRM_REPORT_ARCHIVE_CHECK_FIXTURE") != null) {
            JsonNode fixture = JSON.readTree(Files.readString(Path.of(System.getenv("CRM_REPORT_ARCHIVE_CHECK_FIXTURE"))));
            var fresh = JSON.valueToTree(controller.generate(Map.of("deptId","200")).get("data"));
            String freshId = fresh.path("id").asText();
            var fixtureReport = (com.fasterxml.jackson.databind.node.ObjectNode)fixture.path("payload").path("report");
            for(String field:List.of("generatedAt","date","department")) fixtureReport.set(field,fresh.path(field));
            fixture.path("reads").properties().forEach(entry -> {
                String key = entry.getKey();
                // 固定样例使用 2026-11；留档日期换成今天后，同步本月明细凭据的月份。
                if (key.startsWith("/crm/forecast/analysis/diff/detail"))
                    key = key.replaceAll("\"month\":\"\\d{4}-\\d{2}\"", "\"month\":\"" + fresh.path("date").asText().substring(0, 7) + "\"");
                cache.setCacheMapValue("crm:department-report:"+freshId+":reads",key,entry.getValue().toString());
            });
            assert fixtureReport.findValuesAsText("id").contains("promotion-period/制度升级") : "使用现行合并发文表成品";
            assert fixtureReport.findValuesAsText("id").stream().noneMatch(table -> table.startsWith("promotion/制度升级/")) : "不再生成逐发文独立表";
            String numericReceiptKey = null;
            for (var entry : cache.<String>getCacheMap("crm:department-report:" + freshId + ":reads").entrySet()) {
                JsonNode receipt = JSON.readTree(entry.getValue());
                if (!receipt.has("classifications")) continue;
                for (JsonNode parent : receipt.path("classifications").findParents("amount")) {
                    JsonNode amount = parent.path("amount");
                    if (!amount.isIntegralNumber()) continue;
                    ((com.fasterxml.jackson.databind.node.ObjectNode)parent).put("amount", amount.doubleValue());
                    cache.setCacheMapValue("crm:department-report:" + freshId + ":reads", entry.getKey(), receipt.toString());
                    numericReceiptKey = entry.getKey();
                    break;
                }
                if (numericReceiptKey != null) break;
            }
            assert numericReceiptKey != null : "覆盖后台100.00经浏览器往返变成100的真实数值类型变化";
            controller.save(freshId,Map.of("html",document(fixture.path("payload"))));
            assert saved[0]==1 : "包含合并发文表的完整汇报应能留档";
            JsonNode numericReceipt = JSON.readTree(cache.<String>getCacheMapValue("crm:department-report:" + freshId + ":reads", numericReceiptKey));
            var amountParent = (com.fasterxml.jackson.databind.node.ObjectNode)numericReceipt.path("classifications").findParents("amount").get(0);
            JsonNode originalAmount = amountParent.path("amount");
            amountParent.put("amount", originalAmount.decimalValue().add(new java.math.BigDecimal("0.01")));
            cache.setCacheMapValue("crm:department-report:" + freshId + ":reads", numericReceiptKey, numericReceipt.toString());
            rejected(() -> controller.save(freshId,Map.of("html",document(fixture.path("payload")))));
            assert saved[0]==1 : "金额相差0.01仍须拒绝覆盖旧档案";
            amountParent.put("amount", originalAmount.asText());
            cache.setCacheMapValue("crm:department-report:" + freshId + ":reads", numericReceiptKey, numericReceipt.toString());
            rejected(() -> controller.save(freshId,Map.of("html",document(fixture.path("payload")))));
            assert saved[0]==1 : "数字与文本不能混同";
            amountParent.set("amount", originalAmount);
            cache.setCacheMapValue("crm:department-report:" + freshId + ":reads", numericReceiptKey, numericReceipt.toString());
            JsonNode missingForecast = fixture.path("payload").deepCopy();
            for (JsonNode section : missingForecast.path("report").path("sections")) for (JsonNode group : section.path("groups"))
                for (JsonNode item : group.path("tables")) if ("forecast/invoice".equals(item.path("id").asText()))
                    ((com.fasterxml.jackson.databind.node.ObjectNode)item).remove("views");
            rejected(() -> controller.save(freshId,Map.of("html",document(missingForecast))));
            assert saved[0]==1 : "缺少日期预测不能覆盖完整档案";
            JsonNode missingMarket = fixture.path("payload").deepCopy();
            for (JsonNode section : missingMarket.path("report").path("sections")) for (JsonNode group : section.path("groups"))
                for (JsonNode item : group.path("tables")) if ("market/analysis".equals(item.path("id").asText()))
                    ((com.fasterxml.jackson.databind.node.ObjectNode)item).remove("views");
            rejected(() -> controller.save(freshId,Map.of("html",document(missingMarket))));
            assert saved[0]==1 : "缺少市场推广期间不能覆盖完整档案";
            JsonNode missingChart = fixture.path("payload").deepCopy();
            for (JsonNode item : missingChart.path("details")) if (item.has("classifications")) {
                ((com.fasterxml.jackson.databind.node.ObjectNode)item).remove("classifications"); break;
            }
            rejected(() -> controller.save(freshId,Map.of("html",document(missingChart))));
            assert saved[0]==1 : "分类图表缺失不能覆盖完整档案";
            JsonNode changedValues = fixture.path("payload").deepCopy();
            boolean changed = false;
            for (JsonNode item : changedValues.path("details")) {
                for (JsonNode values : item.path("classificationValues")) if (!values.isEmpty()) {
                    ((com.fasterxml.jackson.databind.node.ArrayNode)values).set(0, JSON.getNodeFactory().textNode("篡改分类"));
                    changed = true; break;
                }
                if (changed) break;
            }
            assert changed : "覆盖分类值与明细的对应关系";
            rejected(() -> controller.save(freshId,Map.of("html",document(changedValues))));
            assert saved[0]==1 : "分类值变化不能覆盖完整档案";
            JsonNode missingPublication = fixture.path("payload").deepCopy();
            boolean removed = false;
            for (JsonNode section : missingPublication.path("report").path("sections"))
                for (JsonNode group : section.path("groups"))
                    if (group.path("tables") instanceof com.fasterxml.jackson.databind.node.ArrayNode tables)
                        for (int i = tables.size() - 1; i >= 0; i--)
                            if (tables.get(i).path("id").asText().equals("promotion-period/制度升级")) { tables.remove(i); removed = true; }
            assert removed : "前端成品必须包含制度升级合并发文表";
            rejected(() -> controller.save(freshId,Map.of("html",document(missingPublication))));
            assert saved[0]==1 : "缺少合并发文表不能覆盖完整档案";
            for (String field : List.of("views", "metrics")) {
                JsonNode incompletePromotion = fixture.path("payload").deepCopy();
                for (JsonNode section : incompletePromotion.path("report").path("sections"))
                    for (JsonNode group : section.path("groups")) for (JsonNode table : group.path("tables"))
                        if (table.path("id").asText().equals("promotion-period/制度升级"))
                            ((com.fasterxml.jackson.databind.node.ArrayNode)table.path(field)).remove(0);
                rejected(() -> controller.save(freshId,Map.of("html",document(incompletePromotion))));
                assert saved[0]==1 : "合并发文表缺期间或指标不能覆盖完整档案";
            }
            var fixtureDetails = (com.fasterxml.jackson.databind.node.ObjectNode) fixture.path("payload").path("details");
            fixtureDetails.remove(fixtureDetails.fieldNames().next());
            rejected(() -> controller.save(freshId,Map.of("html",document(fixture.path("payload")))));
            assert saved[0]==1 : "缺明细必须保留上次成功版本";
        }
        login("data_entry",4L,201L);
        var secondDepartment = JSON.valueToTree(controller.departments().get("data"));
        assert secondDepartment.size() == 1 && secondDepartment.get(0).path("id").asLong() == 201L;
        assert secondDepartment.get(0).path("canArchive").asBoolean() : "部门管理员本部留档权限";
        rejected(() -> controller.generate(Map.of("deptId","200")));
        rejected(() -> controller.history(200L));
        rejected(() -> controller.read(id,Map.of("url","/crm/dashboard/patchStats")));
        var secondGeneration = JSON.valueToTree(controller.generate(Map.of("deptId","201")).get("data"));
        assert !secondGeneration.has("focusRanges") : "汇报不再接受关注区间筛选";
        controller.read(secondGeneration.path("id").asText(),Map.of("url","/crm/dashboard/detail","params",Map.of("moduleType","patch","metricKey","patch_period")));
        for (int attempt=0; attempt<2; attempt++) {
            var dated = JSON.readTree(httpJson.writeValueAsString(controller.read(secondGeneration.path("id").asText(),
                Map.of("url","/crm/dashboard/detail","params",Map.of("moduleType","issue","metricKey","issue_pending"))))).path("data");
            var row = dated.path("rows").get(0);
            assert dated.path("total").asInt() == 1;
            assert row.path("submitTime").isTextual() && row.path("submitTime").asText().equals("2026-11-26T00:05:06.123") : "Java时间保留时分秒及毫秒，禁止转数组";
            assert row.path("deadlineDate").asText().equals("2028-02-29") && row.path("sqlDate").asText().equals("2028-02-29") : "闰日和SQL日期不偏移";
            for (String field : List.of("updateTime","legacyDate")) {
                var time = OffsetDateTime.parse(row.path(field).asText());
                assert time.getOffset().equals(ZoneOffset.ofHours(8)) && time.toInstant().equals(Instant.parse("2026-11-25T16:05:06.123Z")) : "日期输出按上海时区保留原始精度";
            }
            assert row.has("emptyDate") && row.path("emptyDate").isNull();
        }
        String secondId = secondGeneration.path("id").asText();
        for (int attempt = 0; attempt < 2; attempt++) {
            var classifiedDetail = JSON.readTree(httpJson.writeValueAsString(controller.read(secondId,
                Map.of("url", "/crm/dashboard/detail", "params", Map.of("moduleType", "issue", "metricKey", "issue_total", "classification", "true"))))).path("data");
            assert classifiedDetail.path("classifications").size() == CrmDashboardQueryScope.classificationFields("issue").size();
            assert classifiedDetail.path("classifications").path("status").path("total").path("recordCount").asInt() == 1;
            assert classifiedDetail.path("classificationValues").path("status").size() == classifiedDetail.path("total").asInt();
            assert !CrmDepartmentReportScope.active() && !CrmDashboardQueryScope.active();
        }
        assert datedReads[0] == 3 : "首次读取与缓存读取一致，缓存命中不重复取数";
        assert datedRow.get("submitTime") instanceof LocalDateTime && datedRow.get("sqlDate") instanceof java.sql.Date : "不修改源数据类型";
        assert !CrmDepartmentReportScope.active();
        login("staff",2L,200L);
        assert JSON.valueToTree(controller.departments().get("data")).size()==1;
        rejected(() -> controller.history(201L));
        login("manager",2L,200L);
        var partial = JSON.valueToTree(controller.departments().get("data"));
        assert partial.get(0).path("canArchive").asBoolean();
        login("manager",2L,303L);
        assert !JSON.valueToTree(controller.departments().get("data")).get(0).path("canArchive").asBoolean();
        var limited = JSON.valueToTree(controller.generate(Map.of("deptId","200")).get("data"));
        login("manager",2L,200L);
        rejected(() -> controller.save(limited.path("id").asText(),Map.of("html",html)));
        login("staff",2L,200L);
        assert !JSON.valueToTree(controller.departments().get("data")).get(0).path("canArchive").asBoolean();
        for(String method:List.of("history","content","download","save"))
            assert Arrays.stream(CrmDepartmentReportController.class.getDeclaredMethods()).filter(m -> m.getName().equals(method)).allMatch(m -> m.isAnnotationPresent(PreAuthorize.class));
        database();
        SecurityContextHolder.clearContext();
        System.out.println("Batch 7 scope, completeness, permissions, failure protection and archive SQL checks passed");
    }

    private static void verifiesForecastDetailReuse(CrmDepartmentReportController controller, MemoryRedis cache) throws Exception
    {
        int[] computations = {0};
        boolean[] fail = {false};
        set(controller, "forecast", proxy(ICrmForecastService.class, (p, m, a) -> {
            assert m.getName().equals("getDiffDetails");
            assert CrmDepartmentReportScope.userIds().equals(new HashSet<>((List<Long>) a[4]));
            computations[0]++;
            if (fail[0]) throw new ServiceException("模拟实绩读取失败");
            var rows = new ArrayList<Map<String, Object>>();
            for (String category : CrmForecastDiffUtils.emptyCategories().keySet())
                if (a[2] == null || category.equals(a[2])) rows.add(Map.of("category", category,
                    "metricKey", a[3], "amount", category.equals("工单合同") ? -5 : 10, "owner", a[4].toString()));
            return rows;
        }));
        String id = JSON.valueToTree(controller.generate(Map.of("deptId", "200")).get("data")).path("id").asText();
        String month = LocalDate.now(ZoneId.of("Asia/Shanghai")).toString().substring(0, 7);
        List<String> categories = new ArrayList<>(CrmForecastDiffUtils.emptyCategories().keySet());
        categories.add("");
        for (String metric : List.of("monthForecast", "monthForecastDone", "monthForecastPending", "lastYearMonthCompleted",
            "monthDiff", "yearToDateForecast", "lastYearCompleted", "diff"))
            for (String category : categories)
            {
                var params = new TreeMap<>(Map.of("month", month, "metricKey", metric));
                if (!category.isEmpty()) params.put("category", category);
                JsonNode rows = JSON.valueToTree(controller.read(id, Map.of("url", "/crm/forecast/analysis/diff/detail", "params", params)).get("data"));
                assert rows.size() == (category.isEmpty() ? 4 : 1) : rows;
                for (JsonNode row : rows) {
                    assert category.isEmpty() || category.equals(row.path("category").asText());
                    assert metric.equals(row.path("metricKey").asText());
                    assert row.path("owner").asText().contains("2") && !row.path("owner").asText().contains("4");
                }
                assert cache.getCacheMapValue("crm:department-report:" + id + ":reads",
                    "/crm/forecast/analysis/diff/detail" + JSON.writeValueAsString(params)) != null : "保留逐类别留档凭据";
            }
        assert computations[0] == 8 : "40个类别/总计读取应只计算8次，实际：" + computations[0];
        String second = JSON.valueToTree(controller.generate(Map.of("deptId", "201")).get("data")).path("id").asText();
        var request = Map.<String, Object>of("url", "/crm/forecast/analysis/diff/detail", "params", Map.of("month", month, "metricKey", "diff"));
        fail[0] = true;
        rejected(() -> controller.read(second, request));
        assert Boolean.TRUE.equals(cache.getCacheObject("crm:department-report:" + second + ":failed"));
        fail[0] = false;
        JsonNode other = JSON.valueToTree(controller.read(second, request).get("data"));
        assert computations[0] == 10 : "重新生成及不同部门不能复用旧结果，失败不能缓存为空";
        assert other.get(0).path("owner").asText().contains("4") && !other.get(0).path("owner").asText().contains("2");
        rejected(() -> controller.read(second, Map.of("url", "/crm/forecast/analysis/diff/detail", "params", Map.of("metricKey", "diff", "category", "无效类别"))));
        System.out.println("PASS: forecast report calculations 40 -> 8, category receipts, department/generation isolation and failure protection.");
    }

    private static void verifiesSpringWiringWithoutLegacyJsonBean()
    {
        try (var context = new AnnotationConfigApplicationContext())
        {
            for (Class<?> type : List.of(CrmDepartmentReportMapper.class, SysDeptMapper.class, SysUserMapper.class,
                ICrmDashboardService.class, ICrmDashboardDetailService.class, ICrmCompletedService.class, ICrmForecastService.class))
                context.getBeanFactory().registerSingleton(type.getSimpleName(),
                    Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{type}, (p,m,a) -> null));
            context.getBeanFactory().registerSingleton("homepage", new CrmDashboardController());
            context.getBeanFactory().registerSingleton("redis", new MemoryRedis());
            context.register(CrmDepartmentReportController.class);
            context.refresh();
            assert context.getBean(CrmDepartmentReportController.class) != null;
            assert context.getBeansOfType(ObjectMapper.class).isEmpty() : "不能依赖旧版JSON Bean";
        }
    }

    private static Object get(Object target, String field) throws Exception {
        Field f = target.getClass().getDeclaredField(field); f.setAccessible(true); return f.get(target);
    }
    private static String httpResponse(Object value) throws Exception {
        JsonNode tree = JSON.readTree(tools.jackson.databind.json.JsonMapper.builder().build().writeValueAsString(value));
        removeGeneratedAt(tree);
        return tree.toString();
    }
    private static void removeGeneratedAt(JsonNode node) {
        if (node.isObject()) ((com.fasterxml.jackson.databind.node.ObjectNode) node).remove("generatedAt");
        if (node.isContainerNode()) for (JsonNode child : node) removeGeneratedAt(child);
    }

    private static String document(JsonNode payload) { return "connect-src 'none'<script type=\"application/json\" id=\"report-data\">"+payload.toString().replace("<", "\\u003c")+"</script>"; }
    private static void login(String roleKey,Long id,Long deptId)
    {
        actor = new SysUser(); actor.setUserId(id);actor.setDeptId(deptId);actor.setUserName("check");actor.setNickName("检查员");actor.setStatus("0");actor.setDelFlag("0");
        SysRole role = new SysRole();role.setRoleKey(roleKey);role.setStatus("0");role.setDataScope("4");actor.setRoles(List.of(role));
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(new LoginUser(id,deptId,actor,PERMS),null,List.of()));
    }

    private static void database() throws Exception
    {
        if (System.getenv("MYSQL_PWD") == null) return;
        var ds = new UnpooledDataSource("com.mysql.cj.jdbc.Driver","jdbc:mysql://localhost:3306/crm_db?useSSL=false&serverTimezone=Asia/Shanghai&allowPublicKeyRetrieval=true","root",System.getenv("MYSQL_PWD"));
        var config = new Configuration(new Environment("batch7",new JdbcTransactionFactory(),ds));
        config.addMapper(CrmDepartmentReportMapper.class);
        config.getTypeAliasRegistry().registerAliases("com.ruoyi.common.core.domain.entity");
        try(var files=Files.list(Path.of("RuoYi-Vue-master/ruoyi-system/src/main/java/com/ruoyi/system/domain"))) {
            for(var file:files.filter(f -> f.toString().endsWith(".java")).toList()) config.getTypeAliasRegistry().registerAlias(Class.forName("com.ruoyi.system.domain."+file.getFileName().toString().replace(".java","")));
        }
        var root=Path.of("RuoYi-Vue-master/ruoyi-system/src/main/resources/mapper/system");
        for(String name:List.of("CrmBusinessLead","CrmBusinessPromotion","CrmContract","CrmCustomerServiceDone","CrmInvoice","CrmPatchAnomaly","CrmPayment","CrmProjectHandover","CrmBidInfo", "CrmDashboard")) {
            var path=root.resolve(name+"Mapper.xml");try(var in=Files.newInputStream(path)){new XMLMapperBuilder(in,config,path.toString(),config.getSqlFragments()).parse();}
        }
        try(var session=new SqlSessionFactoryBuilder().build(config).openSession()) {
            var sql=session.getConnection().createStatement();
            for(String table:List.of("crm_department_report_archive","crm_mojiadi")) {
                String ddl;
                try(var definition=sql.executeQuery("SHOW CREATE TABLE "+table)) { definition.next(); ddl=definition.getString(2); }
                sql.execute(ddl.replaceFirst("CREATE TABLE","CREATE TEMPORARY TABLE"));
            }
            var archive=session.getMapper(CrmDepartmentReportMapper.class);
            var row=new HashMap<String,Object>(Map.of("deptId",200L,"date","2026-11-24","generatedAt",LocalDateTime.now(),"archivedAt",LocalDateTime.now(),"operatorId",1L,"operatorName","检查员","html","first"));
            archive.save(row);row.put("html","latest");archive.save(row);
            row.put("date","2026-11-25");archive.save(row);
            row.put("deptId",201L);row.put("html","other department");archive.save(row);
            assert archive.list(200L).size()==2;
            assert archive.list(200L).get(0).get("archiveDate").equals("2026-11-25");
            assert archive.content(200L,"2026-11-24").equals("latest");
            assert archive.content(201L,"2026-11-25").equals("other department");
            assert archive.content(201L,"2026-11-24")==null;
            try(var insert=session.getConnection().prepareStatement("INSERT INTO crm_mojiadi (responsible_user_id,service_manager,before_customer_name) VALUES (2,'人员2','样本')")) {
                for(int i=0;i<8192;i++) insert.addBatch();
                insert.executeBatch();
            }
            var dashboard=session.getMapper(CrmDashboardMapper.class);
            var query=new HashMap<String,Object>(Map.of("moduleType","mojiadi","metricKey","mojiadi_total","includeTotal","true","reportComplete",true,"userIds",List.of(2L),"names",List.of("人员2")));
            var rows=dashboard.selectDashboardDetailRows(query);
            assert rows.size()==8192 : "完整路径不能在5000截断";
            assert ((Number)rows.get(0).get("reportTotal")).intValue()==8192;
            query.put("reportComplete",false);assert dashboard.selectDashboardDetailRows(query).size()==5000;
            checkForecastPeriods(session.getConnection(), dashboard);
            checkContractCards(session.getConnection(), dashboard);
            session.rollback();
        }
    }

    /** 仅写会话临时表，验证真实 MySQL/MyBatis 查询；不会更改生产业务数据。 */
    private static void checkForecastPeriods(java.sql.Connection connection, CrmDashboardMapper mapper) throws Exception
    {
        try (var sql = connection.createStatement()) {
            for (String table : List.of("crm_invoice", "crm_payment", "crm_invoice_anomaly", "crm_payment_anomaly", "crm_invoice_change", "crm_payment_change", "crm_business_promotion")) {
                String ddl;
                try (var definition = sql.executeQuery("SHOW CREATE TABLE " + table)) { definition.next(); ddl = definition.getString(2); }
                sql.execute(ddl.replaceFirst("CREATE TABLE", "CREATE TEMPORARY TABLE"));
            }
            for (String module : List.of("invoice", "payment")) {
                String field = "expected_" + module + "_time";
                sql.execute("INSERT INTO crm_" + module + " (responsible_user_id, customer_name, payment_round, amount, need_change, focus, " + module + "_due_date, " + field + ") VALUES "
                    + "(2,'甲','R1',10,'否','已超期','2030-01-01','2026-11-20'),"
                    + "(2,'甲','R2',20,'是','未激活','2030-01-01','2026-11-26'),"
                    + "(2,'乙','R3',30,'否','已完成','2030-01-01','2026-11-27'),"
                    + "(2,'乙','R4',40,'否','2周','2030-01-01','2026-11-01'),"
                    + "(2,'跨月','R5',50,'否','2周','2030-01-01','2026-12-01'),"
                    + "(2,'空日期','R6',60,'否','2周','2026-11-20',NULL),"
                    + "(9,'无权','R7',999,'否','2周','2026-11-20','2026-11-20')");
                var query = new HashMap<String,Object>(Map.of("moduleType",module,"asOf",LocalDate.of(2026,11,20),"userIds",List.of(2L),"names",List.of("人员2")));
                var rows = mapper.selectCashPeriodForecast(query);
                assert metric(rows,"无需变更","下周","amount") == 10;
                assert metric(rows,"需要变更","下周","amount") == 20;
                assert metric(rows,"无需变更","本月","amount") == 80;
                assert metric(rows,"合计","合计","amount") == 100 : "周月重叠不能重复计算";
                assert metric(rows,"合计","合计","customerCount") == 2 : "客户跨变更分类仍须去重";
                query.put("metricKey",module + "_period_forecast"); query.put("includeTotal","true");
                for (String period : List.of("nextWeek","month")) {
                    query.put("period",period);
                    var detail = mapper.selectDashboardDetailRows(query);
                    assert detail.size() == (period.equals("nextWeek") ? 2 : 4);
                    assert detail.stream().allMatch(row -> row.get(module.equals("invoice") ? "expectedInvoiceTime" : "expectedPaymentTime") != null);
                    assert detail.stream().mapToDouble(row -> ((Number)row.get("amount")).doubleValue()).sum() == (period.equals("nextWeek") ? 30 : 100);
                }
                query.remove("period");
                assert mapper.selectDashboardDetailRows(query).size() == 4;
                query.put("asOf",LocalDate.of(2026,11,26));
                assert metric(mapper.selectCashPeriodForecast(query),"合计","合计","amount") == 100 : "周四沿用最近周五";
                query.put("asOf",LocalDate.of(2026,11,27));
                assert metric(mapper.selectCashPeriodForecast(query),"无需变更","下周","amount") == 80 : "周五更新窗口并覆盖跨月";
                query.put("metricKey",module + "_next_week");
                assert mapper.selectDashboardDetailRows(query).size() == 2;
                query.put("asOf",LocalDate.of(2026,12,1)); query.put("metricKey",module + "_period_forecast"); query.put("period","month");
                assert mapper.selectDashboardDetailRows(query).size() == 1 : "本月随自然月切换";
                query.put("userIds",List.of(-1L)); query.put("names",List.of("无匹配"));
                assert mapper.selectDashboardDetailRows(query).isEmpty();
            }
            sql.execute("INSERT INTO crm_business_promotion (responsible_user_id, promotion_type, publication_name, customer_name, product_name, notification_date, follow_status, deal_price) VALUES "
                + "(2,'制度升级','发文甲','甲','产品','2026-11-13','客服跟进',10),"
                + "(2,'制度升级','发文甲','甲','另一个产品','2026-11-19','已签署合同',20),"
                + "(2,'制度升级','发文甲','乙','产品','2026-11-20','已签署预售',30),"
                + "(2,'制度升级','发文甲','丙','产品','2026-11-12','停止跟进',40),"
                + "(2,'制度升级','发文甲','丁','产品','2026-01-01','商务跟进',50),"
                + "(2,'制度升级','发文甲','戊','产品','2025-12-31','已签署合同',60),"
                + "(2,'制度升级','空通知','己','产品',NULL,'已签署合同',70),"
                + "(9,'制度升级','发文甲','越权','产品','2026-11-13','已签署合同',999),"
                + "(2,'市场推广','发文甲','市场','产品','2026-11-13','已签署合同',80),"
                + "(2,'制度升级','跨年','新年','产品','2027-01-01','已签署合同',90),"
                + "(2,'制度升级','闰年','闰日','产品','2028-02-29','已签署合同',100)");
            var query = new HashMap<String,Object>(Map.of("asOf",LocalDate.of(2026,11,20),"promotionType","制度升级","userIds",List.of(2L),"names",List.of("人员2")));
            var rows = mapper.selectBusinessPromotionPeriodStats(query);
            var week = rows.stream().filter(row -> "week".equals(row.get("period"))).findFirst().orElseThrow();
            assert ((Number)week.get("customerCount")).intValue() == 1;
            assert ((Number)week.get("dealPrice")).intValue() == 30;
            assert ((Number)week.get("completedCustomerCount")).intValue() == 1;
            assert ((Number)week.get("completedDealPrice")).intValue() == 20;
            var year = rows.stream().filter(row -> "year".equals(row.get("period"))).findFirst().orElseThrow();
            assert ((Number)year.get("dealPrice")).intValue() == 150;
            query.put("moduleType","business_promotion"); query.put("metricKey","business_promotion_period"); query.put("period","week");
            assert mapper.selectDashboardDetailRows(query).size() == 2;
            query.put("completed","true"); assert mapper.selectDashboardDetailRows(query).size() == 1;
            query.put("promotionType","市场推广");
            assert ((Number)mapper.selectBusinessPromotionPeriodStats(query).get(0).get("dealPrice")).intValue() == 80;
            query.put("promotionType","制度升级"); query.put("asOf",LocalDate.of(2027,1,1));
            assert mapper.selectBusinessPromotionPeriodStats(query).stream().allMatch(row -> "跨年".equals(row.get("publicationName")));
            query.put("asOf",LocalDate.of(2028,2,29));
            assert mapper.selectBusinessPromotionPeriodStats(query).stream().anyMatch(row -> "month".equals(row.get("period")) && ((Number)row.get("dealPrice")).intValue() == 100);
        }
        System.out.println("Forecast/promotion Friday, month/year, leap-day, union, scope and drill-down checks passed");
    }

    private static void checkContractCards(java.sql.Connection connection, CrmDashboardMapper mapper) throws Exception
    {
        try (var sql = connection.createStatement()) {
            for (String table : List.of("crm_contract", "crm_contract_anomaly")) {
                String ddl;
                try (var definition = sql.executeQuery("SHOW CREATE TABLE " + table)) { definition.next(); ddl = definition.getString(2); }
                sql.execute(ddl.replaceFirst("CREATE TABLE", "CREATE TEMPORARY TABLE"));
            }
            sql.execute("INSERT INTO crm_contract (id,responsible_user_id,customer_name,actual_amount,focus,sign_date) VALUES "
                + "(1,2,'甲',10,'已超期','2026-11-30'),(2,2,'甲',20,'已超期','2026-12-06'),"
                + "(3,2,'乙',30,'已超期','2026-11-01'),(4,2,'完成',40,'已完成','2026-11-30'),"
                + "(5,2,'空日期',50,'已超期',NULL),(6,9,'无权',999,'已超期','2026-11-30'),"
                + "(7,2,'下下周',70,'已超期','2026-12-07'),(8,2,'甲',80,'已超期','2026-11-29')");
            var query = new HashMap<String,Object>(Map.of("asOf",LocalDate.of(2026,11,23),"userIds",List.of(2L)));
            var forecast = mapper.selectContractPeriodForecast(query);
            assert contractMetric(forecast,"下周","estimatedAmount") == 30;
            assert contractMetric(forecast,"本月","estimatedAmount") == 120;
            assert contractMetric(forecast,"合计","estimatedAmount") == 140 : "周月重叠金额不重复";
            assert contractMetric(forecast,"合计","customerCount") == 2 : "跨期客户不重复";
            assert contractMetric(forecast,"合计","productCount") == 4;
            query.put("moduleType","contract"); query.put("metricKey","contract_period_forecast");
            for (String period : List.of("nextWeek","month","")) {
                query.put("period",period);
                var details = mapper.selectDashboardDetailRows(query);
                String label = period.equals("nextWeek") ? "下周" : period.equals("month") ? "本月" : "合计";
                assert details.stream().mapToDouble(row -> ((Number)row.get("actualAmount")).doubleValue()).sum()
                    == contractMetric(forecast,label,"estimatedAmount") : label + "统计和下钻相符";
                assert details.size() == contractMetric(forecast,label,"productCount");
            }
            query.put("asOf",LocalDate.of(2026,11,29));
            assert contractMetric(mapper.selectContractPeriodForecast(query),"下周","estimatedAmount") == 30 : "周日不提前换周";
            query.put("asOf",LocalDate.of(2026,11,30));
            assert contractMetric(mapper.selectContractPeriodForecast(query),"下周","estimatedAmount") == 70 : "周一滚动，周末边界不含下周一";
            query.put("userIds",List.of(-1L));
            assert mapper.selectContractPeriodForecast(query).isEmpty() : "无权范围保持空";
            query.put("userIds",List.of(2L));
            sql.execute("UPDATE crm_contract SET maintain_start=CURDATE(),estimated_amount=actual_amount WHERE id IN (1,2,3,4,6,8)");
            sql.execute("INSERT INTO crm_contract_anomaly (contract_id,anomaly_category,anomaly_detail) VALUES "
                + "(1,'一类','不能应签尽签'),(2,'一类','不能应签尽签'),(3,'二类','已超期但未超过2个月'),"
                + "(8,'二类','已超期但未超过2个月'),(6,'一类','不能应签尽签'),(4,'一类','不能应签尽签')");
            var anomalies = mapper.selectContractAnomalyDetailStats(query);
            assert anomalies.size() == 3;
            var categories = anomalies.stream().filter(row -> ((Number)row.get("isSummary")).intValue() == 0).toList();
            assert categories.stream().mapToInt(row -> ((Number)row.get("productCount")).intValue()).sum() == 4;
            assert categories.stream().mapToInt(row -> ((Number)row.get("customerCount")).intValue()).sum() == 3;
            assert anomalies.stream().filter(row -> ((Number)row.get("isSummary")).intValue() == 1)
                .allMatch(row -> ((Number)row.get("customerCount")).intValue() == 2) : "异常汇总跨分类去重";
        }
        System.out.println("PASS: contract card periods, union totals, scope, drill-down and anomaly customer counts");
    }

    private static int contractMetric(List<Map<String,Object>> rows, String focus, String field)
    {
        return rows.stream().filter(row -> focus.equals(row.get("focus")))
            .mapToInt(row -> ((Number)row.get(field)).intValue()).findFirst().orElseThrow();
    }

    private static int metric(List<Map<String,Object>> rows, String change, String focus, String field)
    {
        return rows.stream().filter(row -> change.equals(row.get("needChange")) && focus.equals(row.get("focus")))
            .mapToInt(row -> ((Number)row.get(field)).intValue()).findFirst().orElseThrow();
    }

    private interface Checked { void run() throws Exception; }
    private static void rejected(Checked action) throws Exception { try { action.run(); throw new AssertionError("应拒绝"); } catch(ServiceException expected) {} }
    private static void set(Object target,String name,Object value) throws Exception {Field f=target.getClass().getDeclaredField(name);f.setAccessible(true);f.set(target,value);}
    @SuppressWarnings("unchecked") private static <T> T proxy(Class<T> type,InvocationHandler handler) {return (T)Proxy.newProxyInstance(type.getClassLoader(),new Class<?>[]{type},handler);}
    private static class MemoryRedis extends RedisCache {
        final Map<String,Object> values=new HashMap<>(); final Map<String,Map<String,Object>> maps=new HashMap<>();
        @Override public <T> void setCacheObject(String key,T value,Integer timeout,TimeUnit unit){values.put(key,value);}
        @SuppressWarnings("unchecked") @Override public <T> T getCacheObject(String key){return (T)values.get(key);}
        @Override public <T> void setCacheMapValue(String key,String field,T value){maps.computeIfAbsent(key,k->new HashMap<>()).put(field,value);}
        @SuppressWarnings("unchecked") @Override public <T> T getCacheMapValue(String key,String field){return (T)maps.getOrDefault(key,Map.of()).get(field);}
        @SuppressWarnings("unchecked") @Override public <T> Map<String,T> getCacheMap(String key){return (Map<String,T>)(Map<?,?>)maps.getOrDefault(key,Map.of());}
        @Override public boolean expire(String key,long seconds){return true;}
    }
}
