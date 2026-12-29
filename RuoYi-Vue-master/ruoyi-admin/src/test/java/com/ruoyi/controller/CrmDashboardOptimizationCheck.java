package com.ruoyi.system.controller;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.ZoneId;
import org.apache.ibatis.builder.xml.XMLMapperBuilder;
import org.apache.ibatis.datasource.unpooled.UnpooledDataSource;
import org.apache.ibatis.mapping.Environment;
import org.apache.ibatis.session.Configuration;
import org.apache.ibatis.session.SqlSessionFactoryBuilder;
import org.apache.ibatis.transaction.jdbc.JdbcTransactionFactory;
import com.ruoyi.system.mapper.CrmDashboardMapper;
import java.util.List;
import java.util.Map;
import com.ruoyi.system.domain.CrmCustomerServiceDone;
import com.ruoyi.system.service.impl.CrmDashboardDetailServiceImpl;

/** 首页下钻列序及统计一致性自检。 */
public class CrmDashboardOptimizationCheck
{
    public static void main(String[] args) throws Exception
    {
        CrmDashboardDetailServiceImpl dashboard = new CrmDashboardDetailServiceImpl();
        for (String metric : List.of("contract_within90", "contract_overdue", "contract_next_week", "contract_anomaly",
            "contract_forecast", "contract_forecast_dimension", "contract_growth"))
        {
            Map<String, String> columns = dashboard.getDetailColumns("contract", metric);
            check(List.of("focus", "customerName", "responsible", "productModule", "estimatedAmount",
                "maintainStart", "maintainEnd", "contract_anomaly".equals(metric) ? "anomalyDetail" : "currentStatus"),
                List.copyOf(columns.keySet()));
            check(List.of("维护开始时间", "维护结束时间"), List.copyOf(columns.values()).subList(5, 7));
        }
        check(List.of("focus", "responsible", "customerName", "paymentRound", "amount", "paymentDueDate"),
            List.copyOf(dashboard.getDetailColumns("payment", "payment_pending_approval").keySet()));
        check(List.of("anomalySituation", "cause", "followUpPlan", "primaryResponsible", "customerName", "issueNo",
            "title", "description", "currentProgress"),
            List.copyOf(dashboard.getDetailColumns("issue", "issue_classified").keySet()));

        check("实际签署日期", dashboard.getDetailColumns("contract", "contract_completed").get("date"));
        check("实开票日期", dashboard.getDetailColumns("invoice", "invoice_completed").get("date"));
        check("实回款日期", dashboard.getDetailColumns("payment", "payment_completed").get("date"));
        check("跟进情况", dashboard.getDetailColumns("business_lead", "business_lead_active_category").get("followUpStatus"));

        if (System.getenv("CRM_DASHBOARD_CHECK_JDBC") != null) checkDatabaseQueries();

    }

    /** 只读核对统计与下钻。使用部署后的数据库结构。 */
    private static void checkDatabaseQueries() throws Exception
    {
        var ds = new UnpooledDataSource("com.mysql.cj.jdbc.Driver", System.getenv("CRM_DASHBOARD_CHECK_JDBC"),
            System.getenv("CRM_DASHBOARD_CHECK_USER"), System.getenv("CRM_DASHBOARD_CHECK_PASSWORD"));
        var config = new Configuration(new Environment("verify", new JdbcTransactionFactory(), ds));
        Path system = Path.of("RuoYi-Vue-master/ruoyi-system/src/main");
        try (var files = Files.list(system.resolve("java/com/ruoyi/system/domain")))
        {
            for (var file : files.filter(path -> path.toString().endsWith(".java")).toList())
            {
                String name = file.getFileName().toString().replace(".java", "");
                config.getTypeAliasRegistry().registerAlias(Class.forName("com.ruoyi.system.domain." + name));
            }
        }
        config.getTypeAliasRegistry().registerAliases("com.ruoyi.common.core.domain.entity");
        for (String name : List.of("CrmBusinessLead", "CrmBusinessPromotion", "CrmContract", "CrmCustomerServiceDone",
            "CrmInvoice", "CrmPatchAnomaly", "CrmPayment", "CrmProjectHandover", "CrmBidInfo", "CrmDashboard"))
        {
            var file = system.resolve("resources/mapper/system/" + name + "Mapper.xml");
            try (var input = Files.newInputStream(file))
            {
                new XMLMapperBuilder(input, config, file.toString(), config.getSqlFragments()).parse();
            }
        }

        var update = config.getMappedStatement("com.ruoyi.system.mapper.CrmCustomerServiceDoneMapper.updateDone");
        var serviceDone = new CrmCustomerServiceDone();
        check(false, update.getBoundSql(serviceDone).getSql().contains("expected_completion_time"));
        serviceDone.setExpectedCompletionTime(null);
        check(true, update.getBoundSql(serviceDone).getSql().contains("expected_completion_time"));
        serviceDone.setExpectedCompletionTime(new java.util.Date());
        check(true, update.getBoundSql(serviceDone).getSql().contains("expected_completion_time"));
        serviceDone.setVisitContactPerson("联系人");
        serviceDone.setServiceType("巡检");
        check(false, update.getBoundSql(serviceDone).getSql().contains("visit_contact_person"));
        serviceDone.setServiceType("回访");
        check(true, update.getBoundSql(serviceDone).getSql().contains("visit_contact_person"));

        var promotionUpdate = config.getMappedStatement("com.ruoyi.system.mapper.CrmBusinessPromotionMapper.update");
        var promotion = new com.ruoyi.system.domain.CrmBusinessPromotion();
        check(false, promotionUpdate.getBoundSql(promotion).getSql().contains("next_contact_date"));
        promotion.setNextContactDate(null);
        check(true, promotionUpdate.getBoundSql(promotion).getSql().contains("next_contact_date"));

        try (var session = new SqlSessionFactoryBuilder().build(config).openSession())
        {
            session.getConnection().setReadOnly(true);
            var dashboard = session.getMapper(CrmDashboardMapper.class);
            var beforeNames = new java.util.HashMap<Long, List<String>>();
            try (var statement = session.getConnection().createStatement();
                 var rows = statement.executeQuery("SELECT id, before_customer_name, before_product_name FROM crm_mojiadi"))
            {
                while (rows.next()) beforeNames.put(rows.getLong(1),
                    java.util.Arrays.asList(rows.getString(2), rows.getString(3)));
            }
            for (String metric : List.of("mojiadi_total", "mojiadi_week_new", "mojiadi_month_changed",
                "mojiadi_year_changed", "mojiadi_adjustments"))
            {
                for (var row : dashboard.selectDashboardDetailRows(Map.of("moduleType", "mojiadi",
                    "metricKey", metric, "period", "year")))
                    check(beforeNames.get(((Number) row.get("id")).longValue()),
                        java.util.Arrays.asList(row.get("customerName"), row.get("productName")));
            }
            for (var row : dashboard.selectBusinessLeadStatusCategoryStats(Map.of()))
            {
                var detail = dashboard.selectDashboardDetailRows(Map.of("moduleType", "business_lead",
                    "metricKey", "business_lead_active_category", "statusCategory", row.get("statusCategory"), "includeTotal", "true"));
                check(((Number) row.get("count")).longValue(), ((Number) detail.get(0).get("reportTotal")).longValue());
                for (var lead : detail)
                {
                    if (!List.of("跟进中", "中标未签署合同").contains(lead.get("followUpStatus")))
                        throw new AssertionError("分类卡片含已结束线索");
                }
            }
            var today = LocalDate.now(ZoneId.of("Asia/Shanghai"));
            for (var row : dashboard.selectBidWarningStats(Map.of("asOf", today)))
            {
                var detail = dashboard.selectDashboardDetailRows(Map.of("moduleType", "bid_warning",
                    "metricKey", "bid_signing_warning", "bucket", row.get("bucket"), "asOf", today, "includeTotal", "true"));
                check(((Number) row.get("count")).longValue(), ((Number) detail.get(0).get("reportTotal")).longValue());
            }
            for (var row : dashboard.selectBusinessLeadDimensionStats(Map.of()))
            {
                var detail = dashboard.selectDashboardDetailRows(Map.of("moduleType", "business_lead",
                    "metricKey", "business_lead_dimension", "leadDimension", row.get("dimension"),
                    "dimensionValue", row.get("dimensionValue"), "includeTotal", "true"));
                check(((Number) row.get("count")).longValue(), ((Number) detail.get(0).get("reportTotal")).longValue());
            }
            dashboard.selectBusinessPromotionSummary(Map.of("byPublication", true));
            var actions = dashboard.selectDashboardDetailRows(Map.of("moduleType", "business_promotion",
                "metricKey", "business_promotion_weekly_actions", "reportDate", today.toString(), "includeTotal", "true"));
            LocalDate monday = today.with(java.time.temporal.TemporalAdjusters.previousOrSame(java.time.DayOfWeek.MONDAY));
            for (var action : actions)
            {
                LocalDate date = LocalDate.parse(action.get("lastActionDate").toString());
                check(true, !date.isBefore(monday) && !date.isAfter(today));
            }
            var contacts = dashboard.selectDashboardDetailRows(Map.of("moduleType", "business_promotion",
                "metricKey", "business_promotion_followup", "includeTotal", "true"));
            for (var contact : contacts)
                check(true, List.of("商务跟进", "客服跟进").contains(contact.get("followStatus")));
            session.getMapper(com.ruoyi.system.mapper.CrmBusinessLeadMapper.class).selectList(new com.ruoyi.system.domain.CrmBusinessLead());
            var patches = dashboard.selectPatchOverallStats(Map.of());
            var pending = dashboard.selectDashboardDetailRows(Map.of("moduleType", "patch", "metricKey", "patch_not_pushed"));
            check(Math.min(5000L, ((Number) patches.getOrDefault("notPushedCustomerCount", 0)).longValue()), (long) pending.size());
        }
    }

    private static void check(Object expected, Object actual)
    {
        if (!expected.equals(actual)) throw new AssertionError("expected=" + expected + ", actual=" + actual);
    }
}
