package com.ruoyi.system.controller;

import com.ruoyi.system.domain.CrmCompletedData;
import com.ruoyi.system.mapper.CrmDashboardMapper;
import com.ruoyi.system.service.impl.CrmDashboardDetailServiceImpl;
import com.ruoyi.system.service.impl.CrmDashboardServiceImpl;
import com.ruoyi.system.utils.CrmCompletedCategoryUtils;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.*;
import org.apache.ibatis.builder.xml.XMLMapperBuilder;
import org.apache.ibatis.datasource.unpooled.UnpooledDataSource;
import org.apache.ibatis.mapping.Environment;
import org.apache.ibatis.session.*;
import org.apache.ibatis.transaction.jdbc.JdbcTransactionFactory;

/** Run with scripts/check-dashboard-batch1.ps1. All SQL writes use connection-local temporary tables. */
public class CrmDashboardBatchOneCheck
{
    public static void main(String[] args) throws Exception
    {
        if (args.length > 2 && "anomalyCustomers".equals(args[2])) {
            checkDatabase(args[0], args[1], true);
            return;
        }
        check(CrmCompletedCategoryUtils.normalize("文件交换"), "文件交换");
        check(CrmCompletedCategoryUtils.normalize("商务款"), null);
        check(CrmCompletedCategoryUtils.displayCategory(" 文件交换 "), "标准维护");
        check(CrmCompletedCategoryUtils.displayCategory("商务款项"), "商务款");
        check(CrmCompletedCategoryUtils.displayCategory(null), "异常分类：未填写");
        check(CrmCompletedCategoryUtils.displayCategory("旧分类"), "异常分类：旧分类");
        check(CrmDashboardServiceImpl.contractForecastFocusRanges(null).size(), 6);
        check(CrmDashboardServiceImpl.contractForecastFocusRanges("").size(), 6);
        check(CrmDashboardServiceImpl.contractForecastFocusRanges(" 2周,2周 "), List.of("2周"));
        for (String invalid : List.of("大于90天", "无需关注", "2周,", "2周,未知"))
        {
            try { CrmDashboardServiceImpl.contractForecastFocusRanges(invalid); throw new AssertionError(invalid); }
            catch (com.ruoyi.common.exception.ServiceException expected) { }
        }
        var details = new CrmDashboardDetailServiceImpl();
        for (String module : List.of("invoice", "payment"))
        {
            String due = module + "DueDate";
            String expected = "invoice".equals(module) ? "expectedInvoiceTime" : "expectedPaymentTime";
            for (String group : List.of("无需变更", "需要变更", ""))
            {
                var columns = new ArrayList<>(details.getDetailColumns(module, module + "_forecast", Map.of("needChange", group)).keySet());
                var tail = columns.subList(columns.indexOf(due) + 1, columns.size());
                check(tail, "无需变更".equals(group) ? List.of(expected) : "需要变更".equals(group)
                    ? List.of("expectedChangeTime", "changeReason", "changeCount")
                    : List.of(expected, "expectedChangeTime", "changeReason", "changeCount"));
            }
        }
        checkCompleted();
        checkExport();
        if (args.length > 0) checkDatabase(args[0], args[1], false);
        System.out.println("PASS: batch 1 ranges, categories, customer/record counts, forecast columns and SQL parity");
    }

    @SuppressWarnings("unchecked")
    private static void checkExport() throws Exception
    {
        var columns = new CrmDashboardDetailServiceImpl();
        var controller = new CrmDashboardController();
        var field = CrmDashboardController.class.getDeclaredField("dashboardDetailService"); field.setAccessible(true);
        var row = new HashMap<String, Object>();
        row.put("invoiceDueDate", java.sql.Date.valueOf("2026-11-24"));
        row.put("expectedChangeTime", java.sql.Timestamp.valueOf("2026-12-02 12:34:56"));
        row.put("changeReason", "=SUM(A1)"); row.put("changeCount", 2);
        var service = java.lang.reflect.Proxy.newProxyInstance(controller.getClass().getClassLoader(),
            new Class<?>[]{com.ruoyi.system.service.ICrmDashboardDetailService.class}, (proxy, method, args) ->
                "getDetailRows".equals(method.getName()) ? List.of(row)
                    : columns.getDetailColumns((String) args[0], (String) args[1], (Map<String, String>) args[2]));
        field.set(controller, service);
        for (String group : List.of("需要变更", "无需变更", ""))
        {
            var text = new java.io.StringWriter();
            var response = (jakarta.servlet.http.HttpServletResponse) java.lang.reflect.Proxy.newProxyInstance(
                controller.getClass().getClassLoader(), new Class<?>[]{jakarta.servlet.http.HttpServletResponse.class},
                (proxy, method, args) -> "getWriter".equals(method.getName()) ? new java.io.PrintWriter(text) : null);
            controller.exportDetail("invoice", "invoice_forecast", new HashMap<>(Map.of("needChange", group)), response);
            String csv = text.toString();
            check(csv.contains("2026-11-24"), true); check(csv.contains("12:34:56"), false);
            check(csv.contains("预计开票时间"), !"需要变更".equals(group));
            check(csv.contains("预计变更时间"), !"无需变更".equals(group));
            check(csv.contains("'=SUM(A1)"), !"无需变更".equals(group));
        }
    }

    @SuppressWarnings("unchecked")
    private static void checkCompleted() throws Exception
    {
        var build = CrmDashboardServiceImpl.class.getDeclaredMethod("buildCompletedSection",
            List.class, List.class, LocalDate.class, String[].class, boolean.class);
        build.setAccessible(true);
        for (String sheet : List.of("kaipiao", "huikuan"))
        {
            var input = new ArrayList<CrmCompletedData>();
            var categories = Arrays.asList("标准维护", "文件交换", "制度升级", "商务款项", "项目尾款", "旧分类", null);
            for (int i = 0; i < categories.size(); i++)
            {
                var row = new CrmCompletedData(); row.setId((long) i + 1); row.setSheetType(sheet);
                var data = new LinkedHashMap<String, Object>();
                data.put("客户名称", i == 1 ? "客户乙" : "客户甲");
                data.put("回款笔次", "相同笔次");
                data.put("kaipiao".equals(sheet) ? "开票大类" : "回款大类", categories.get(i));
                data.put("kaipiao".equals(sheet) ? "开票金额" : "回款金额", "10.25");
                row.setDataJson(new com.fasterxml.jackson.databind.ObjectMapper().writeValueAsString(data)); input.add(row);
            }
            var section = (Map<String, Object>) build.invoke(new CrmDashboardServiceImpl(), input, List.of(),
                LocalDate.of(2026, 11, 24), new String[]{sheet}, false);
            money(section.get("totalThisYear"), "71.75");
            check(section.get("totalCustomerCount"), 2); check(section.get("totalRecordCount"), 7);
            var rows = (List<Map<String, Object>>) section.get("classificationRows");
            var standard = rows.stream().filter(row -> "标准维护".equals(row.get("category"))).findFirst().orElseThrow();
            money(standard.get("amount"), "20.50"); check(standard.get("customerCount"), 2); check(standard.get("recordCount"), 2);
            check(rows.size(), 6); check(rows.stream().filter(row -> row.get("category").toString().startsWith("异常分类：")).count(), 2L);
        }
    }

    private static void checkDatabase(String jdbc, String user, boolean anomalyCustomersOnly) throws Exception
    {
        var ds = new UnpooledDataSource("com.mysql.cj.jdbc.Driver", jdbc, user, System.getenv("MYSQL_PWD"));
        var config = new Configuration(new Environment("batch1", new JdbcTransactionFactory(), ds));
        try (var files = Files.list(Path.of("RuoYi-Vue-master/ruoyi-system/src/main/java/com/ruoyi/system/domain")))
        {
            for (var file : files.filter(path -> path.toString().endsWith(".java")).toList())
                config.getTypeAliasRegistry().registerAlias(Class.forName("com.ruoyi.system.domain." + file.getFileName().toString().replace(".java", "")));
        }
        config.getTypeAliasRegistry().registerAliases("com.ruoyi.common.core.domain.entity");
        var dir = Path.of("RuoYi-Vue-master/ruoyi-system/src/main/resources/mapper/system");
        for (String name : List.of("CrmBusinessLead", "CrmBusinessPromotion", "CrmContract", "CrmCustomerServiceDone",
            "CrmInvoice", "CrmPatchAnomaly", "CrmPayment", "CrmProjectHandover", "CrmBidInfo", "CrmDashboard"))
        {
            var file = dir.resolve(name + "Mapper.xml");
            try (var input = Files.newInputStream(file))
            { new XMLMapperBuilder(input, config, file.toString(), config.getSqlFragments()).parse(); }
        }
        try (var session = new SqlSessionFactoryBuilder().build(config).openSession())
        {
            checkAnomalyCustomers(session);
            if (anomalyCustomersOnly) return;
            try (var sql = session.getConnection().createStatement())
            {
                sql.execute("""
                    CREATE TEMPORARY TABLE crm_contract (id BIGINT, customer_name VARCHAR(200), focus VARCHAR(20),
                    estimated_amount DECIMAL(15,2), responsible_user_id BIGINT, responsible VARCHAR(200), product_mode VARCHAR(200),
                    contract_no VARCHAR(100), sign_date DATETIME, actual_amount DECIMAL(15,2), diff_amount DECIMAL(15,2),
                    maintain_start DATETIME, maintain_end DATETIME, current_status VARCHAR(200), can_sign VARCHAR(10), amount_change_direction VARCHAR(50))
                    """);
                for (String module : List.of("invoice", "payment"))
                {
                    sql.execute("CREATE TEMPORARY TABLE crm_" + module + " (id BIGINT, customer_name VARCHAR(200), focus VARCHAR(20),"
                        + "amount DECIMAL(15,2), need_change VARCHAR(10), responsible_user_id BIGINT, responsible VARCHAR(200),"
                        + "contract_no VARCHAR(100), contract_name VARCHAR(200), payment_round VARCHAR(100), expected_" + module
                        + "_time DATETIME, " + module + "_due_date DATETIME, expected_change_time DATETIME, change_reason VARCHAR(200), change_count INT)");
                    sql.execute("CREATE TEMPORARY TABLE crm_" + module + "_anomaly (" + module + "_id BIGINT, anomaly_category VARCHAR(100), anomaly_detail VARCHAR(200))");
                }
                int id = 0;
                for (String focus : List.of("2周", "4周", "6周", "已超期", "60天内", "90天内", "大于90天", "无需关注"))
                {
                    id++;
                    sql.execute("INSERT INTO crm_contract (id,customer_name,focus,estimated_amount,responsible_user_id) VALUES ("
                        + id + ",'客户甲','" + focus + "',10.25,10)");
                }
                sql.execute("INSERT INTO crm_contract (id,customer_name,focus,estimated_amount,responsible_user_id) VALUES (99,'客户乙','2周',20,11)");
                for (String module : List.of("invoice", "payment"))
                {
                    sql.execute("INSERT INTO crm_" + module + " (id,customer_name,focus,amount,need_change,expected_" + module
                        + "_time,expected_change_time,change_reason,change_count,responsible_user_id) VALUES "
                        + "(1,'客户甲','2周',10.25,'否','2026-11-24 13:14:15','2026-12-01','旧原因',9,10),"
                        + "(2,'客户甲','4周',20.75,'是','2026-11-25','2026-12-02 12:34:56','变更原因',2,10),"
                        + "(3,'客户乙','2周',30,'否',NULL,NULL,NULL,NULL,11)");
                }
            }
            var mapper = session.getMapper(CrmDashboardMapper.class);
            for (String raw : Arrays.asList(null, "2周,4周,6周,已超期", "2周", "4周,60天内", ""))
            {
                for (boolean restricted : List.of(false, true))
                {
                    var params = new HashMap<String, Object>();
                    params.put("focusRanges", CrmDashboardServiceImpl.contractForecastFocusRanges(raw));
                    if (restricted) params.put("userIds", List.of(10L));
                    var summary = forecastBranches(session, params).stream().filter(row -> "合计".equals(row.get("focus"))).findFirst().orElseThrow();
                    params.put("moduleType", "contract"); params.put("metricKey", "contract_forecast");
                    var rows = mapper.selectDashboardDetailRows(params);
                    money(summary.get("estimatedAmount"), rows.stream().map(row -> new BigDecimal(row.get("estimatedAmount").toString()))
                        .reduce(BigDecimal.ZERO, BigDecimal::add).toPlainString());
                    check(((Number) summary.get("customerCount")).longValue(), rows.stream().map(row -> row.get("customerName")).distinct().count());
                    check(((Number) summary.get("productCount")).intValue(), rows.size());
                    check(rows.size(), CrmDashboardServiceImpl.contractForecastFocusRanges(raw).size() + (restricted || raw != null && !raw.isBlank() && !raw.contains("2周") ? 0 : 1));
                    if (restricted) check(rows.stream().map(row -> row.get("customerName")).distinct().toList(), List.of("客户甲"));
                }
            }
            for (String module : List.of("invoice", "payment"))
            {
                var params = new HashMap<String, Object>(); params.put("moduleType", module);
                params.put("metricKey", module + "_forecast"); params.put("userIds", List.of(10L));
                var rows = mapper.selectDashboardDetailRows(params); check(rows.size(), 2);
                for (var row : rows)
                {
                    String expected = "invoice".equals(module) ? "expectedInvoiceTime" : "expectedPaymentTime";
                    if ("需要变更".equals(row.get("needChange")))
                    {
                        check(row.get(expected), null); check(row.get("changeReason"), "变更原因"); check(row.get("changeCount"), 2);
                        check(row.get("expectedChangeTime") != null, true);
                    }
                    else
                    {
                        check(row.get(expected) != null, true); check(row.get("expectedChangeTime"), null);
                        check(row.get("changeReason"), null); check(row.get("changeCount"), null);
                    }
                }
                params.put("needChange", "需要变更"); check(mapper.selectDashboardDetailRows(params).size(), 1);
                params.put("needChange", "无需变更"); check(mapper.selectDashboardDetailRows(params).size(), 1);
            }
            session.rollback();
        }
    }

    // CTE fixtures shadow the business tables: execute the real mapped SELECT without reading/writing business rows.
    private static void checkAnomalyCustomers(SqlSession session) throws Exception
    {
        for (String module : List.of("invoice", "payment"))
        {
            String fixtures = "WITH crm_" + module + " AS ("
                + "SELECT 1 AS id,' 客户甲 ' AS customer_name,10 AS amount,10 AS responsible_user_id,"
                + "'否' AS need_change,3 AS change_count,'2周' AS focus,DATE_ADD(CURDATE(),INTERVAL 1 DAY) AS " + module + "_due_date "
                + "UNION ALL SELECT 2,'客户甲',20,10,'否',3,'2周',DATE_ADD(CURDATE(),INTERVAL 1 DAY) "
                + "UNION ALL SELECT 3,'客户甲',30,10,'否',3,'2周',DATE_ADD(CURDATE(),INTERVAL 1 DAY) "
                + "UNION ALL SELECT 4,'客户乙',40,10,'否',3,'2周',DATE_ADD(CURDATE(),INTERVAL 1 DAY) "
                + "UNION ALL SELECT 5,' ',50,10,'否',3,'2周',DATE_ADD(CURDATE(),INTERVAL 1 DAY) "
                + "UNION ALL SELECT 6,NULL,60,10,'否',3,'2周',DATE_ADD(CURDATE(),INTERVAL 1 DAY) "
                + "UNION ALL SELECT 7,'客户丙',70,11,'否',3,'2周',DATE_ADD(CURDATE(),INTERVAL 1 DAY) "
                + "UNION ALL SELECT 8,'日期范围外',80,10,'否',3,'2周',DATE_ADD(CURDATE(),INTERVAL 60 DAY) "
                + "UNION ALL SELECT 9,'不触发异常',90,10,'否',0,'2周',DATE_ADD(CURDATE(),INTERVAL 20 DAY) "
                + "UNION ALL SELECT 10,'无日期',100,10,'否',3,'2周',NULL),"
                + "crm_" + module + "_anomaly AS (SELECT id AS " + module + "_id,"
                + "IF(id IN (3,4,6),'二类','一类') AS anomaly_category,'自检分类' AS anomaly_detail FROM crm_" + module + "),";
            for (int scope : List.of(0, 10, 99))
            {
                var params = new HashMap<String, Object>();
                if (scope != 0) params.put("userIds", List.of((long) scope));
                String query = "select" + (module.equals("invoice") ? "Invoice" : "Payment") + "AnomalyDetailStats";
                var bound = session.getConfiguration().getMappedStatement(CrmDashboardMapper.class.getName() + "." + query).getBoundSql(params);
                try (var statement = session.getConnection().prepareStatement(fixtures + bound.getSql().trim().replaceFirst("^WITH\\s+", "")))
                {
                    for (int i = 0; i < bound.getParameterMappings().size(); i++) {
                        String key = bound.getParameterMappings().get(i).getProperty();
                        statement.setObject(i + 1, bound.hasAdditionalParameter(key) ? bound.getAdditionalParameter(key) : params.get(key));
                    }
                    try (var rows = statement.executeQuery()) {
                        int groups = 0;
                        while (rows.next()) {
                            groups++;
                            boolean first = rows.getString("category").equals("一类");
                            check(rows.getLong("customerCount"), first ? (scope == 0 ? 2L : 1L) : 2L);
                            check(rows.getLong("totalCustomerCount"), scope == 0 ? 3L : 2L);
                            check(rows.getLong("count"), first ? (scope == 0 ? 4L : 3L) : 3L);
                            money(rows.getBigDecimal("amount"), first ? (scope == 0 ? "150" : "80") : "130");
                        }
                        check(groups, scope == 99 ? 0 : 2);
                    }
                }
            }
        }
        System.out.println("PASS: invoice/payment anomaly customers deduplicate across rows/categories, ignore blanks and respect dates, triggers and scope");
    }

    // MySQL cannot reopen a temporary table in UNION; execute the two unmodified bound branches on the same fixtures.
    private static List<Map<String, Object>> forecastBranches(SqlSession session, Map<String, Object> params) throws Exception
    {
        var bound = session.getConfiguration().getMappedStatement(CrmDashboardMapper.class.getName() + ".selectContractForecast").getBoundSql(params);
        var result = new ArrayList<Map<String, Object>>();
        int offset = 0;
        for (String branch : bound.getSql().split("UNION ALL"))
        {
            try (var statement = session.getConnection().prepareStatement(branch))
            {
                int count = (int) branch.chars().filter(c -> c == '?').count();
                for (int i = 1; i <= count; i++)
                {
                    String key = bound.getParameterMappings().get(offset++).getProperty();
                    statement.setObject(i, bound.hasAdditionalParameter(key) ? bound.getAdditionalParameter(key) : params.get(key));
                }
                try (var rows = statement.executeQuery())
                {
                    while (rows.next())
                    {
                        var row = new LinkedHashMap<String, Object>();
                        for (int i = 1; i <= rows.getMetaData().getColumnCount(); i++) row.put(rows.getMetaData().getColumnLabel(i), rows.getObject(i));
                        result.add(row);
                    }
                }
            }
        }
        return result;
    }

    private static void money(Object actual, String expected)
    {
        if (actual == null || new BigDecimal(actual.toString()).compareTo(new BigDecimal(expected)) != 0)
            throw new AssertionError(actual + " != " + expected);
    }
    private static void check(Object actual, Object expected)
    {
        if (!Objects.equals(actual, expected)) throw new AssertionError(actual + " != " + expected);
    }
}
