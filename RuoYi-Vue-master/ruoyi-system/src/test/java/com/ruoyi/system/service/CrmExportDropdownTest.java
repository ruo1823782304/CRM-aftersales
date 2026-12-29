package com.ruoyi.system.service;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import org.apache.poi.ss.SpreadsheetVersion;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.util.AreaReference;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.apache.poi.xssf.streaming.SXSSFWorkbook;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import jakarta.servlet.http.HttpServletRequest;
import com.alibaba.fastjson2.JSON;
import com.ruoyi.common.utils.poi.CrmFieldWorkbookHook;
import com.ruoyi.system.config.CrmFieldWorkbookListener;
import com.ruoyi.system.domain.vo.CrmFieldMaintenance.*;

/** Run main against a new crm_export_dropdown_test_<hex> database; never accepts a business database. */
public class CrmExportDropdownTest
{
    public static void main(String[] args) throws Exception
    {
        var ds = new DriverManagerDataSource(System.getenv("CRM_EXPORT_TEST_URL"), "root", System.getenv("CRM_EXPORT_TEST_PASSWORD"));
        var jdbc = new JdbcTemplate(ds);
        String database = jdbc.queryForObject("select database()", String.class);
        check(database != null && database.matches("crm_export_dropdown_test_[a-f0-9]+"), "Only a disposable test database is allowed");
        check(jdbc.queryForObject("select count(*) from information_schema.TABLES where TABLE_SCHEMA=database()", Integer.class) == 0, "Database must be empty");
        Path directory = Files.createTempDirectory(Path.of("tmp"), "export-dropdown-test-");
        var service = new CrmFieldMaintenanceService(ds, new DataSourceTransactionManager(ds), new CrmFieldDeployment(directory.toString()));
        var listener = new CrmFieldWorkbookListener(service);
        List<Table> tables = JSON.parseArray(Files.readString(Path.of("RuoYi-Vue-master/ruoyi-system/src/main/resources/crm/field-maintenance-catalog.json")), Table.class);
        int checked = 0;
        try
        {
            for (Table table : tables)
            {
                List<Field> enums = table.fields.stream().filter(f -> "ENUM".equals(f.type) && !f.options.isEmpty()).toList();
                check(service.workbookFields(table.key).size() == table.fields.size(), "Missing workbook fields: " + table.key);
                try (var workbook = new XSSFWorkbook()) { verify(listener, table, enums, workbook, false); }
                checked += enums.size();
            }
            Table invoice = service.table("invoice");
            List<Field> invoiceFields = service.workbookFields("invoice").stream().filter(f -> f.configured != null && "ENUM".equals(f.configured.type)).toList();
            SXSSFWorkbook stream = new SXSSFWorkbook(1);
            try { verify(listener, invoice, invoiceFields, stream, true); }
            finally { stream.dispose(); stream.close(); }

            Table lead = service.table("businessLead");
            String schema = Files.readString(Path.of("02_crm_schema.sql"));
            var sql = Pattern.compile("(?is)CREATE TABLE IF NOT EXISTS `crm_business_lead`\\s*\\(.*?\\)\\s*ENGINE=.*?;").matcher(schema);
            check(sql.find(), "Business lead schema is missing");
            jdbc.execute(sql.group());
            Field source = lead.fields.stream().filter(f -> f.editable && "ENUM".equals(f.type)).findFirst().orElseThrow();
            var rule = new Rule(); rule.fieldKey = source.key; rule.type = "ENUM";
            rule.options = List.of(new Option("a", "自定义选项,保留逗号"), new Option("b", "长选项".repeat(100)));
            jdbc.update("update crm_field_rule set enabled=1,version=1,rule_json=? where rule_key=?", JSON.toJSONString(rule), source.ruleKey);
            Field configured = service.workbookFields(lead.key).stream().filter(f -> f.key.equals(source.key)).findFirst().orElseThrow();
            check(configured.configured.options.get(0).value.equals(rule.options.get(0).value), "Custom options must replace defaults");
            Field expected = JSON.parseObject(JSON.toJSONString(source), Field.class); expected.options = rule.options;
            try (var workbook = new XSSFWorkbook()) { verify(listener, lead, List.of(expected), workbook, false); }
            check(!source.options.get(0).value.equals(rule.options.get(0).value), "Export must not mutate the catalog");
            rule.type = "NONE"; rule.options = List.of();
            jdbc.update("update crm_field_rule set rule_json=? where rule_key=?", JSON.toJSONString(rule), source.ruleKey);
            try (var workbook = new XSSFWorkbook())
            {
                var sheet = workbook.createSheet("业务数据"); sheet.createRow(0).createCell(0).setCellValue(source.label);
                customize(listener, lead, workbook);
                check(sheet.getDataValidations().get(0).getValidationConstraint().getValidationType() != 3, "Removing an enum must not restore the default dropdown");
            }
        }
        finally { RequestContextHolder.resetRequestAttributes(); }
        System.out.println("Export dropdown checks passed: " + tables.size() + " tables, " + checked + " enum fields, custom overrides, removed enum, long options and streaming rows.");
    }

    private static void verify(CrmFieldWorkbookListener listener, Table table, List<Field> fields, Workbook workbook, boolean streaming) throws Exception
    {
        var sheet = workbook.createSheet("业务数据"); var header = sheet.createRow(0);
        for (int i = 0; i < fields.size(); i++) header.createCell(i).setCellValue(fields.get(i).label);
        customize(listener, table, workbook);
        for (int row = 1; row <= (streaming ? 300 : 1); row++) sheet.createRow(row).createCell(0).setCellValue("保留原数据");
        var output = new ByteArrayOutputStream(); workbook.write(output);
        try (var read = new XSSFWorkbook(new ByteArrayInputStream(output.toByteArray())))
        {
            var validations = read.getSheetAt(0).getDataValidations();
            check(validations.size() == fields.size(), "Wrong dropdown count: " + table.key);
            check(read.getSheetAt(0).getRow(streaming ? 300 : 1).getCell(0).getStringCellValue().equals("保留原数据"), "Export changed business values");
            for (int column = 0; column < fields.size(); column++)
            {
                final int index = column;
                var validation = validations.stream().filter(v -> v.getRegions().getCellRangeAddresses()[0].getFirstColumn() == index).findFirst().orElseThrow();
                check(validation.getSuppressDropDownArrow(), "Excel dropdown arrow compatibility");
                var region = validation.getRegions().getCellRangeAddresses()[0];
                check(region.getFirstRow() == 1 && region.getLastRow() >= 300, "Validation must cover exported and new rows");
                var area = new AreaReference(read.getName(validation.getValidationConstraint().getFormula1()).getRefersToFormula(), SpreadsheetVersion.EXCEL2007);
                var options = read.getSheet(area.getFirstCell().getSheetName());
                check(read.isSheetHidden(read.getSheetIndex(options)), "Option sheet must stay hidden");
                check(area.getLastCell().getRow() + 1 == fields.get(column).options.size(), "Wrong option count");
                for (int i = 0; i < fields.get(column).options.size(); i++)
                    check(options.getRow(i).getCell(0).getStringCellValue().equals(fields.get(column).options.get(i).value), "Options differ from the page: " + table.key);
            }
        }
    }

    private static void customize(CrmFieldWorkbookListener listener, Table table, Workbook workbook)
    {
        var request = (HttpServletRequest) Proxy.newProxyInstance(CrmExportDropdownTest.class.getClassLoader(), new Class<?>[]{HttpServletRequest.class},
            (proxy, method, arguments) -> method.getName().equals("getServletPath") ? table.api + "/export" : null);
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));
        listener.customize(new CrmFieldWorkbookHook.Export(workbook, workbook.getSheetAt(0), null, Map.of()));
    }

    private static void check(boolean value, String message) { if (!value) throw new AssertionError(message); }
}
