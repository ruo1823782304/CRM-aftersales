package com.ruoyi.system.service.impl;

import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.DriverManager;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.apache.ibatis.builder.xml.XMLMapperBuilder;
import org.apache.ibatis.session.Configuration;
import org.apache.poi.ss.usermodel.Workbook;
import com.ruoyi.common.annotation.Excel;
import com.ruoyi.common.utils.poi.ExcelUtil;
import com.ruoyi.system.domain.CrmCustomerService;

/** main 自检：只执行 SELECT，CTE 隔离样例数据；无需构建或修改业务表。 */
public class CrmCustomerServiceDispatchSummaryTest
{
    private static final String[] TYPES = {"回访", "巡检", "问题追踪记录表", "服务报告"};

    public static void main(String[] args) throws Exception
    {
        Configuration config = new Configuration();
        for (String name : List.of("CrmCustomerServiceDoneMapper", "CrmCustomerServiceMapper"))
        {
            Path file = Path.of("RuoYi-Vue-master/ruoyi-system/src/main/resources/mapper/system/" + name + ".xml");
            try (var input = Files.newInputStream(file))
            { new XMLMapperBuilder(input, config, file.toString(), config.getSqlFragments()).parse(); }
        }
        String namespace = "com.ruoyi.system.mapper.CrmCustomerServiceMapper.";
        check(config.getResultMap(namespace + "ServiceResult").getResultMappings().stream()
            .anyMatch(m -> "taskDispatchSummary".equals(m.getProperty())), "统计字段须映射到返回对象");
        try (var connection = DriverManager.getConnection(
            System.getenv().getOrDefault("CRM_DISPATCH_TEST_URL", "jdbc:mysql://127.0.0.1:3306/crm_db?useSSL=false&allowPublicKeyRetrieval=true"),
            System.getenv().getOrDefault("CRM_DISPATCH_TEST_USER", "root"), System.getenv("CRM_DISPATCH_TEST_PASSWORD")))
        {
            for (String method : List.of("selectById", "selectList", "selectByIds"))
            {
                Object parameter = method.equals("selectList") ? new CrmCustomerService()
                    : method.equals("selectByIds") ? Map.of("array", new Long[]{1L}) : 1L;
                String sql = config.getMappedStatement(namespace + method).getBoundSql(parameter).getSql();
                for (int month : new int[]{2, 8, 11})
                {
                    int issued = month == 2 ? 1 : month == 8 ? 3 : 4;
                    String result = query(connection, sql, month, 4, false, false);
                    check(result.equals(summary(issued, 4 - issued)), method + " / " + month + "月: " + result);
                    verifyExcel(result);
                }
                check(query(connection, sql, 8, 4, true, false).equals(summary(0, 4)), "未正式生成不能按月份虚算下发");
                check(query(connection, sql, 2, 4, false, true).equals(summary(3, 1)), "提前激活和提前完成均已下发");
                check(query(connection, sql, 11, 2, false, false).equals(summary(4, 0)), "频次下调保留实际数且待下发不为负");
                check(query(connection, sql, 8, null, true, false).equals(summary(0, 0)), "空频次且未生成");
            }
        }
        System.out.println("PASS: dispatch summary SQL, February/August/November, four services, list/selected export, Excel export-only");
    }

    private static String query(java.sql.Connection connection, String sql, int month, Integer frequency,
                                boolean empty, boolean early) throws Exception
    {
        List<String> rows = new ArrayList<>();
        // 即使没有对应任务，也放入其他要求和其他年度的记录，防止串计。
        rows.add("select 2 service_requirement_id, 2026 plan_year, '回访' service_type, null activated_at, null dispatch_date, '' focus");
        rows.add("select 1, 2025, '巡检', null, null, '历史完成'");
        if (!empty) for (String type : TYPES) for (int plannedMonth : new int[]{1, 4, 7, 10})
        {
            String activated = early && plannedMonth == 4 ? "'2026-02-01'" : "null";
            String focus = early && plannedMonth == 7 ? "历史完成" : "预计本季完成";
            rows.add("select 1, 2026, '" + type + "', " + activated + ", '2026-" + plannedMonth + "-01', '" + focus + "'");
        }
        String cte = "with crm_customer_service as (select 1 id, '' responsible, null responsible_user_id, '' customer_name, '' customer_grade, "
            + frequency + " visit_freq, " + frequency + " inspection_freq, " + frequency + " issue_tracking_freq, " + frequency + " service_report_freq, "
            + "'' remark, 2026 service_year, 0 task_confirmed, null task_confirmed_time, null task_confirmed_by, '' task_confirmed_name, null create_time, null update_time), "
            + "crm_customer_service_done as (" + String.join(" union all ", rows) + ") ";
        // 仅替换查询时钟，让同一条生产 SQL 可重放不同月份。
        sql = sql.replace("date(utc_timestamp() + interval 8 hour)", "date('2026-" + month + "-15')");
        try (var statement = connection.prepareStatement(cte + sql))
        {
            if (sql.contains("?")) statement.setLong(1, 1);
            try (var result = statement.executeQuery())
            {
                check(result.next(), "须返回测试要求");
                return result.getString("task_dispatch_summary");
            }
        }
    }

    private static String summary(int issued, int pending)
    {
        return String.join("\n", java.util.Arrays.stream(TYPES)
            .map(type -> type + "已下发" + issued + "条，待下发" + pending + "条").toList());
    }

    private static void verifyExcel(String summary) throws Exception
    {
        var field = CrmCustomerService.class.getDeclaredField("taskDispatchSummary");
        check(field.getAnnotation(Excel.class).type() == Excel.Type.EXPORT, "统计字段仅导出");
        var row = new CrmCustomerService(); row.setTaskDispatchSummary(summary);
        var util = new ExcelUtil<>(CrmCustomerService.class);
        util.init(List.of(row), "客户服务", "", Excel.Type.EXPORT); util.writeSheet();
        var workbookField = ExcelUtil.class.getDeclaredField("wb"); workbookField.setAccessible(true);
        try (Workbook workbook = (Workbook) workbookField.get(util))
        {
            var sheet = workbook.getSheetAt(0);
            int column = -1;
            for (var cell : sheet.getRow(0)) if ("任务下发情况".equals(cell.getStringCellValue())) column = cell.getColumnIndex();
            check(column >= 0, "导出表头");
            var cell = sheet.getRow(1).getCell(column);
            check(summary.equals(cell.getStringCellValue()), "导出完整四行");
            check(cell.getCellStyle().getWrapText(), "导出允许换行");
        }
    }

    private static void check(boolean condition, String message)
    {
        if (!condition) throw new AssertionError(message);
    }
}
