package com.ruoyi.system.service.impl;

import com.ruoyi.system.domain.CrmCompletedData;
import java.math.BigDecimal;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.xpath.XPathFactory;

/** Run via scripts/check-biweek.ps1. Optional read-only MySQL check with CRM_DASHBOARD_CHECK_PASSWORD. */
public class CrmBiWeekCheck
{
    public static void main(String[] args) throws Exception
    {
        var dashboard = new CrmDashboardServiceImpl();
        var detail = new CrmDashboardDetailServiceImpl();
        var contains = CrmDashboardServiceImpl.class.getDeclaredMethod("isInBiWeek", LocalDate.class, LocalDate.class);
        contains.setAccessible(true);
        var matches = CrmDashboardDetailServiceImpl.class.getDeclaredMethod("matchesPeriod",
            String.class, String.class, Map.class, LocalDate.class, LocalDate.class);
        matches.setAccessible(true);
        var build = CrmDashboardServiceImpl.class.getDeclaredMethod("buildCompletedSection",
            List.class, List.class, List.class, LocalDate.class, String[].class, boolean.class);
        build.setAccessible(true);
        var factory = DocumentBuilderFactory.newInstance();
        factory.setFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd", false);
        var document = factory.newDocumentBuilder().parse(Path.of(
            "RuoYi-Vue-master/ruoyi-system/src/main/resources/mapper/system/CrmDashboardMapper.xml").toFile());
        String sql = XPathFactory.newInstance().newXPath().evaluate("/mapper/sql[@id='mojiadiAdjustmentRows']", document);
        var expression = java.util.regex.Pattern.compile("\\((changedAt[^)]*)\\) AS biWeek").matcher(sql);
        if (!expression.find()) throw new AssertionError("Missing shared mojiadi biweek SQL");
        String biWeekSql = expression.group(1);
        for (String[] range : new String[][] {
            {"2026-12-07", "2026-11-20", "2026-12-03"},
            {"2026-12-14", "2026-11-27", "2026-12-10"},
            {"2026-12-16", "2026-11-27", "2026-12-10"},
            {"2026-12-17", "2026-11-27", "2026-12-10"},
            {"2026-12-18", "2026-12-04", "2026-12-17"},
            {"2026-12-20", "2026-12-04", "2026-12-17"},
            {"2026-12-21", "2026-12-04", "2026-12-17"},
            {"2027-01-01", "2026-12-18", "2026-12-31"},
            {"2027-01-11", "2026-12-25", "2027-01-07"},
            {"2024-03-01", "2024-02-16", "2024-02-29"},
            {"2024-03-04", "2024-02-16", "2024-02-29"},
        })
        {
            var now = LocalDate.parse(range[0]);
            var start = LocalDate.parse(range[1]);
            var end = LocalDate.parse(range[2]);
            var dates = List.of(start.minusDays(1), start, end, end.plusDays(1));
            for (int i = 0; i < dates.size(); i++)
            {
                boolean expected = i == 1 || i == 2;
                if (!Boolean.valueOf(expected).equals(contains.invoke(dashboard, dates.get(i), now))
                    || !Boolean.valueOf(expected).equals(matches.invoke(detail, "biWeek", "kaipiao", Map.of(), dates.get(i), now)))
                    throw new AssertionError("Summary/detail boundary: " + now + ", " + dates.get(i));
            }
            for (String sheet : List.of("xinqian_standard", "xinqian_product", "xinqian_work_order", "xinqian_commerce", "kaipiao", "huikuan"))
            {
                String field = switch (sheet) {
                    case "xinqian_product", "xinqian_commerce" -> "合同签署时间";
                    case "kaipiao" -> "实开票时间";
                    case "huikuan" -> "实回款时间";
                    default -> "签署时间";
                };
                var rows = new ArrayList<CrmCompletedData>();
                for (int i = 0; i < dates.size(); i++)
                {
                    var row = new CrmCompletedData();
                    row.setSheetType(sheet);
                    row.setDataJson("{\"%s\":\"%s\",\"维护金额\":%d,\"售卖金额\":%d,\"开票金额\":%d,\"回款金额\":%d,\"开票大类\":\"标准维护\",\"回款大类\":\"标准维护\"}"
                        .formatted(field, dates.get(i), 1 << i, 1 << i, 1 << i, 1 << i));
                    rows.add(row);
                }
                var total = (Map<?, ?>) build.invoke(dashboard, rows, List.of(), List.of(), now, new String[]{sheet}, false);
                if (((BigDecimal) total.get("totalBiWeek")).compareTo(BigDecimal.valueOf(6)) != 0)
                    throw new AssertionError(now + ": " + sheet + " " + total);
            }
            if (System.getenv("CRM_DASHBOARD_CHECK_PASSWORD") != null)
                try (var connection = java.sql.DriverManager.getConnection(
                    "jdbc:mysql://localhost:3306/crm_db?useSSL=false&serverTimezone=Asia/Shanghai&allowPublicKeyRetrieval=true",
                    "root", System.getenv("CRM_DASHBOARD_CHECK_PASSWORD")))
                {
                    connection.setReadOnly(true);
                    try (var statement = connection.prepareStatement("SELECT (" + biWeekSql + ") FROM "
                        + "(SELECT CAST(? AS DATETIME(3)) changedAt, DATE_SUB(CAST(? AS DATE), INTERVAL MOD(WEEKDAY(CAST(? AS DATE)) + 3, 7) DAY) friday) sample"))
                    {
                        var timestamps = List.of(start.minusDays(1) + " 23:59:59.999", start + " 00:00:00",
                            end + " 23:59:59.999", end.plusDays(1) + " 00:00:00");
                        for (int i = 0; i < timestamps.size(); i++)
                        {
                            statement.setString(1, timestamps.get(i));
                            statement.setString(2, now.toString());
                            statement.setString(3, now.toString());
                            try (var result = statement.executeQuery())
                            {
                                result.next();
                                if (result.getBoolean(1) != (i == 1 || i == 2)) throw new AssertionError("SQL boundary: " + timestamps.get(i));
                            }
                        }
                    }
                }
        }
        System.out.println("PASS: dashboard totals and completed drilldowns; 14 days preceding the latest Friday, December 14 example, week/month/year/leap boundaries");
        System.out.println(System.getenv("CRM_DASHBOARD_CHECK_PASSWORD") != null
            ? "PASS: mojiadi shared SQL timestamp boundaries (read-only MySQL)"
            : "SKIP: mojiadi SQL execution (CRM_DASHBOARD_CHECK_PASSWORD not set)");
    }
}
