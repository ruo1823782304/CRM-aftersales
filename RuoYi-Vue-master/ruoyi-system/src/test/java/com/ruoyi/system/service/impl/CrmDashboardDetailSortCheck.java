package com.ruoyi.system.service.impl;

import com.ruoyi.common.core.domain.entity.SysUser;
import com.ruoyi.common.core.domain.model.LoginUser;
import com.ruoyi.system.domain.CrmCompletedData;
import com.ruoyi.system.domain.CrmCompletedUpload;
import com.ruoyi.system.mapper.SysUserMapper;
import com.ruoyi.system.service.ICrmCompletedService;
import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.apache.ibatis.builder.xml.XMLMapperBuilder;
import org.apache.ibatis.session.Configuration;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

/** Run: pwsh -NoProfile -File scripts/check-dashboard-detail-sort.ps1; optional read-only SQL checks with CRM_DASHBOARD_CHECK_PASSWORD. */
public class CrmDashboardDetailSortCheck
{
    public static void main(String[] args) throws Exception
    {
        var config = new Configuration();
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
        for (String metric : List.of("within90", "overdue", "next_week", "forecast", "anomaly", "forecast_dimension"))
            checkSql(config, "contract", metric, Map.of(), "c.sign_date", "ASC");
        for (String status : List.of("待完成", "超期待完成", "正常待完成", "不能完成", "已完成"))
            checkSql(config, "contract", "forecast_dimension", Map.of("forecastStatus", status), "c.sign_date",
                "已完成".equals(status) ? "DESC" : "ASC");
        checkSql(config, "contract", "growth", Map.of(), "c.sign_date", "DESC");
        checkSql(config, "contract", "forecast_dimension", Map.of("focus", "已完成"), "c.sign_date", "DESC");
        for (String module : List.of("invoice", "payment"))
        {
            String date = "invoice".equals(module) ? "i.expected_invoice_time" : "p.expected_payment_time";
            for (String metric : List.of("forecast", "forecast_246", "overdue", "need_change", "period_forecast", "next_week", "anomaly", "pending_approval"))
                checkSql(config, module, metric, Map.of("period", "thisMonth"), date, "ASC");
            checkSql(config, module, "dimension", Map.of("focus", "已完成"),
                "invoice".equals(module) ? "i.invoice_due_date" : "p.payment_due_date", "DESC");
        }
        var service = new CrmDashboardDetailServiceImpl();
        for (String module : List.of("contract", "invoice", "payment"))
        {
            String field = switch (module) {
                case "contract" -> "expectedSignDate";
                case "invoice" -> "expectedInvoiceTime";
                default -> "expectedPaymentTime";
            };
            for (String metric : List.of("forecast", "overdue", "next_week", "anomaly", "pending_approval"))
            {
                if ("contract".equals(module) && "pending_approval".equals(metric)) continue;
                var columns = service.getDetailColumns(module, module + "_" + metric, Map.of("needChange", "需要变更"));
                if (!columns.containsKey(field)) throw new AssertionError(module + " missing " + field + ": " + columns);
            }
        }
        checkCompleted();
        System.out.println("PASS: actual completion newest first; pending uses visible expected dates, overdue first, null dates last");
    }

    private static void checkSql(Configuration config, String module, String metric, Map<String, Object> filters, String date, String direction) throws Exception
    {
        var params = new HashMap<String, Object>(filters);
        params.put("moduleType", module);
        params.put("metricKey", module + "_" + metric);
        String sql = config.getMappedStatement("com.ruoyi.system.mapper.CrmDashboardMapper.selectDashboardDetailRows")
            .getBoundSql(params).getSql().replaceAll("\\s+", " ");
        boolean paymentApproval = "payment_pending_approval".equals(params.get("metricKey"));
        if (paymentApproval) date = "d.expectedPaymentTime";
        String focus = "contract".equals(module) ? "c.focus"
            : paymentApproval ? "d.focus" : "pending_approval".equals(metric) ? "i.focus"
            : "invoice".equals(module) ? "i.effectiveFocus" : "p.effectiveFocus";
        String order = "ORDER BY " + date + " IS NULL, "
            + ("ASC".equals(direction) ? "CASE WHEN " + focus + " = '已超期' THEN 0 ELSE 1 END, " : "")
            + date + " " + direction + ",";
        if (!sql.contains(order)) throw new AssertionError(params + " expected " + order + "\n" + sql);
        if ("ASC".equals(direction) && System.getenv("CRM_DASHBOARD_CHECK_PASSWORD") != null)
        {
            // Read-only inline rows cover overdue priority even when the expected date is still in the future.
            String alias = switch (module) { case "contract" -> "c"; case "invoice" -> "i"; default -> "p"; };
            String dateField = date.substring(date.indexOf('.') + 1);
            String source = "(SELECT 1 id, CURDATE() + INTERVAL 20 DAY " + dateField + ", '已超期' focus, '已超期' effectiveFocus"
                + " UNION ALL SELECT 2, CURDATE() - INTERVAL 2 DAY, '已超期', '已超期'"
                + " UNION ALL SELECT 3, CURDATE(), '2周', '2周'"
                + " UNION ALL SELECT 4, CURDATE() + INTERVAL 3 DAY, '2周', '2周'"
                + " UNION ALL SELECT 5, CURDATE() + INTERVAL 10 DAY, '4周', '4周'"
                + " UNION ALL SELECT 6, NULL, '已超期', '已超期'"
                + (paymentApproval ? " UNION ALL SELECT 7, CURDATE() + INTERVAL 50 DAY, NULL, NULL" : "")
                + ") " + alias;
            if (paymentApproval) source = "(SELECT id, expectedPaymentTime, COALESCE(focus, '已超期') AS focus FROM " + source + ") d";
            try (var connection = java.sql.DriverManager.getConnection(
                "jdbc:mysql://localhost:3306/crm_db?useSSL=false&serverTimezone=Asia/Shanghai&allowPublicKeyRetrieval=true",
                "root", System.getenv("CRM_DASHBOARD_CHECK_PASSWORD")))
            {
                connection.setReadOnly(true);
                try (var statement = connection.createStatement(); var rows = statement.executeQuery(
                    "SELECT id, COALESCE(focus, '已超期') AS focus FROM " + source + " " + order.substring(0, order.length() - 1) + ", id DESC"))
                {
                    var actual = new java.util.ArrayList<Integer>();
                    while (rows.next()) actual.add(rows.getInt(1));
                    var expected = paymentApproval
                        ? List.of(2, 1, 7, 3, 4, 5, 6) : List.of(2, 1, 3, 4, 5, 6);
                    if (!actual.equals(expected)) throw new AssertionError(module + " sort: " + actual);
                }
            }
        }
    }

    private static void checkCompleted() throws Exception
    {
        var user = new SysUser();
        user.setUserId(1L);
        user.setUserName("admin");
        var beans = new org.springframework.beans.factory.support.DefaultListableBeanFactory();
        beans.registerSingleton("sysUserMapper", Proxy.newProxyInstance(SysUserMapper.class.getClassLoader(),
            new Class<?>[]{SysUserMapper.class}, (proxy, method, parameters) -> user));
        new com.ruoyi.common.utils.spring.SpringUtils().postProcessBeanFactory(beans);
        var login = new LoginUser();
        login.setUser(user);
        login.setUserId(1L);
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(login, null, List.of()));
        try
        {
            var upload = new CrmCompletedUpload();
            upload.setId(1L);
            var completed = Proxy.newProxyInstance(ICrmCompletedService.class.getClassLoader(), new Class<?>[]{ICrmCompletedService.class},
                (proxy, method, parameters) -> {
                    if ("getLatestUpload".equals(method.getName())) return upload;
                    String sheet = (String) parameters[1];
                    String field = switch (sheet) {
                        case "xinqian_product", "xinqian_commerce" -> "合同签署时间";
                        case "kaipiao" -> "实开票时间";
                        case "huikuan" -> "实回款时间";
                        default -> "签署时间";
                    };
                    return List.of(row(1, field, LocalDate.now().withDayOfYear(1).toString()),
                        row(2, field, LocalDate.now().withDayOfYear(2).toString()), row(3, field, ""));
                });
            var service = new CrmDashboardDetailServiceImpl();
            var field = CrmDashboardDetailServiceImpl.class.getDeclaredField("completedService");
            field.setAccessible(true);
            field.set(service, completed);
            for (String module : List.of("contract", "invoice", "payment"))
            {
                var rows = service.getDetailRows(module, module + "_completed", Map.of("period", "thisYear"));
                int sheets = "contract".equals(module) ? 4 : 1;
                var expected = new java.util.ArrayList<Long>();
                for (long id : List.of(2L, 1L, 3L)) for (int i = 0; i < sheets; i++) expected.add(id);
                if (!expected.equals(rows.stream().map(row -> row.get("id")).toList())) throw new AssertionError(module + ": " + rows);
            }
        }
        finally { SecurityContextHolder.clearContext(); }
    }

    private static CrmCompletedData row(long id, String field, String date)
    {
        var row = new CrmCompletedData();
        row.setId(id);
        row.setDataJson("{\"%s\":\"%s\",\"开票大类\":\"标准维护\",\"回款大类\":\"标准维护\"}".formatted(field, date));
        return row;
    }
}
