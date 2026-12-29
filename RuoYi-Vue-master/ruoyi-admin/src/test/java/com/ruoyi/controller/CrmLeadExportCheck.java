package com.ruoyi.system.controller;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.ArrayList;
import java.util.Map;
import java.util.LinkedHashMap;
import java.util.regex.Pattern;
import com.ruoyi.common.annotation.Excel;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.util.AreaReference;
import org.apache.poi.ss.SpreadsheetVersion;
import jakarta.servlet.ServletOutputStream;
import jakarta.servlet.WriteListener;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.beans.factory.support.DefaultListableBeanFactory;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import com.ruoyi.common.core.domain.entity.SysUser;
import com.ruoyi.common.core.domain.model.LoginUser;
import com.ruoyi.common.exception.UtilException;
import com.ruoyi.common.utils.poi.ExcelUtil;
import com.ruoyi.common.utils.poi.CrmFieldWorkbookHook;
import com.ruoyi.system.domain.vo.CrmFieldMaintenance;
import com.ruoyi.system.utils.CrmFieldWorkbookRules;
import com.ruoyi.common.utils.spring.SpringUtils;
import com.ruoyi.system.domain.CrmBusinessLead;
import com.ruoyi.system.mapper.SysUserMapper;
import com.ruoyi.system.service.ICrmBusinessLeadService;

/** Exercise the controller's real download bytes and exception propagation, without starting a server. */
public class CrmLeadExportCheck
{
    public static void main(String[] args) throws Exception
    {
        var beans = new DefaultListableBeanFactory();
        beans.registerSingleton("userMapper", Proxy.newProxyInstance(SysUserMapper.class.getClassLoader(), new Class<?>[]{SysUserMapper.class}, (p, m, a) -> null));
        new SpringUtils().postProcessBeanFactory(beans);
        var user = new SysUser(); user.setUserId(1L); user.setUserName("admin"); user.setStatus("0"); user.setDelFlag("0");
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(new LoginUser(1L, 100L, user, Set.of()), null));
        var request = (HttpServletRequest) Proxy.newProxyInstance(HttpServletRequest.class.getClassLoader(), new Class<?>[]{HttpServletRequest.class},
            (p, m, a) -> m.getName().equals("getParameter") ? null : m.getName().equals("getParameterMap") ? java.util.Map.of() : null);
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));
        var catalog = com.alibaba.fastjson2.JSON.parseArray(Files.readString(Path.of(
            "RuoYi-Vue-master/ruoyi-system/src/main/resources/crm/field-maintenance-catalog.json")), CrmFieldMaintenance.Table.class);
        var fields = catalog.stream().filter(table -> table.key.equals("businessLead")).findFirst().orElseThrow().fields;
        for (var item : fields) if ("ENUM".equals(item.type)) {
            item.configured = new CrmFieldMaintenance.Rule(); item.configured.type = item.type;
            item.configured.options = item.options; item.configured.required = item.required;
        }
        new CrmFieldWorkbookHook().setApplicationContext(new org.springframework.context.support.StaticApplicationContext() {
            @Override public void publishEvent(Object event) {
                if (event instanceof CrmFieldWorkbookHook.Export export)
                    CrmFieldWorkbookRules.apply(export.workbook(), fields, export.sheet());
            }
        });
        try
        {
            var row = new CrmBusinessLead(); row.setLeadNumber("EXPORT-CHECK"); row.setStageDeadline("2026-11-26");
            row.setOutputAmount(new java.math.BigDecimal("3.50"));
            row.setStageRemainingDays(-5); row.setRegistrationDate(java.sql.Date.valueOf("2026-11-01"));
            List<CrmBusinessLead> rows = new ArrayList<>(List.of(row));
            for (int i = 1; i < 150; i++) rows.add(new CrmBusinessLead());
            if (args.length > 0) rows = databaseRows(args[0]);
            int exportedRows = rows.size();
            List<CrmBusinessLead> source = rows;
            var controller = new CrmBusinessLeadController();
            var field = CrmBusinessLeadController.class.getDeclaredField("service"); field.setAccessible(true);
            field.set(controller, Proxy.newProxyInstance(ICrmBusinessLeadService.class.getClassLoader(), new Class<?>[]{ICrmBusinessLeadService.class},
                (p, m, a) -> {
                    if (!m.getName().equals("selectList")) throw new AssertionError(m.getName());
                    Object ids = ((CrmBusinessLead) a[0]).getParams().get("ids");
                    if (ids != null) equal(List.of(7L, 8L), ids);
                    return source;
                }));
            var bytes = new ByteArrayOutputStream();
            controller.export(response(bytes), new CrmBusinessLead(), null);
            try (var workbook = new XSSFWorkbook(new ByteArrayInputStream(bytes.toByteArray())))
            {
                if (workbook.getSheetAt(0).getLastRowNum() < rows.size()) throw new AssertionError("Export lost rows");
                checkColumnsAndDropdowns(workbook, fields, rows.size());
                checkDataRowStyling(workbook);
                checkOutputRoundTrip(controller, workbook);
                var sheet = workbook.getSheetAt(0);
                var formatter = new DataFormatter();
                for (var cell : sheet.getRow(0)) {
                    if ("截止时间".equals(cell.getStringCellValue()) && args.length == 0)
                        equal("2026-11-26", formatter.formatCellValue(sheet.getRow(1).getCell(cell.getColumnIndex())));
                    if ("剩余时间".equals(cell.getStringCellValue()) && args.length == 0)
                        equal("超期 5 天", formatter.formatCellValue(sheet.getRow(1).getCell(cell.getColumnIndex())));
                }
            }
            var template = new ByteArrayOutputStream();
            controller.importTemplate(response(template));
            try (var workbook = new XSSFWorkbook(new ByteArrayInputStream(template.toByteArray()))) {
                checkColumnsAndDropdowns(workbook, fields, 1000);
                controller.validateHeaderRow(workbook.getSheetAt(0).getRow(0), new DataFormatter());
                checkOutputRoundTrip(controller, workbook);
            }
            rows.clear();
            var empty = new ByteArrayOutputStream();
            controller.export(response(empty), new CrmBusinessLead(), "7,8");
            try (var workbook = new XSSFWorkbook(new ByteArrayInputStream(empty.toByteArray()))) {
                checkColumnsAndDropdowns(workbook, fields, 0);
                checkDataRowStyling(workbook);
            }
            var status = fields.stream().filter(item -> item.key.equals("statusCategory")).findFirst().orElseThrow();
            status.configured.options = List.of(new CrmFieldMaintenance.Option("check", "自检状态,保留逗号"));
            var configured = new ByteArrayOutputStream();
            controller.export(response(configured), new CrmBusinessLead(), null);
            try (var workbook = new XSSFWorkbook(new ByteArrayInputStream(configured.toByteArray()))) {
                checkColumnsAndDropdowns(workbook, fields, 0);
            }
            Files.createDirectories(Path.of("tmp/lead-export-check"));
            Files.write(Path.of("tmp/lead-export-check/valid.xlsx"), bytes.toByteArray());
            var broken = new ExcelUtil<CrmBusinessLead>(CrmBusinessLead.class) {
                @Override public void writeSheet() { throw new IllegalStateException("export regression check"); }
            };
            try
            {
                broken.exportExcel(response(new ByteArrayOutputStream()), List.of(), "线索跟进");
                throw new AssertionError("Export exceptions must not become successful empty downloads");
            }
            catch (UtilException expected)
            {
                if (!(expected.getCause() instanceof IllegalStateException)) throw expected;
            }
            var legacy = "{\"leadNumber\":\"OLD\",\"expectedOutputAmount\":99,\"outputAmount\":3.5}";
            var json = tools.jackson.databind.json.JsonMapper.builder().build();
            var restored = json.readValue(legacy, CrmBusinessLead.class);
            equal(0, new java.math.BigDecimal("3.5").compareTo(restored.getOutputAmount()));
            var http = new org.springframework.http.converter.json.JacksonJsonHttpMessageConverter(json);
            var responseBytes = new ByteArrayOutputStream();
            var responseHeaders = new org.springframework.http.HttpHeaders();
            http.write(com.ruoyi.common.core.domain.AjaxResult.success(restored), org.springframework.http.MediaType.APPLICATION_JSON,
                new org.springframework.http.HttpOutputMessage() {
                    @Override public java.io.OutputStream getBody() { return responseBytes; }
                    @Override public org.springframework.http.HttpHeaders getHeaders() { return responseHeaders; }
                });
            var data = json.readTree(responseBytes.toByteArray()).path("data");
            equal(false, data.has("expectedOutputAmount"));
            equal(3.5, data.path("outputAmount").asDouble());
            var snapshot = new com.fasterxml.jackson.databind.ObjectMapper().readValue(legacy, CrmBusinessLead.class);
            equal(false, new com.fasterxml.jackson.databind.ObjectMapper().convertValue(snapshot, Map.class).containsKey("expectedOutputAmount"));
            System.out.println("Lead export checks passed: " + exportedRows + " rows, page fields/order, 13 dropdowns, configured overrides, empty enums, template and empty export.");
        }
        finally { SecurityContextHolder.clearContext(); RequestContextHolder.resetRequestAttributes(); com.github.pagehelper.PageHelper.clearPage(); }
    }

    private static void checkColumnsAndDropdowns(XSSFWorkbook workbook, List<CrmFieldMaintenance.Field> fields, int rowCount) throws Exception
    {
        String page = Files.readString(Path.of("frontend/src/pages/BusinessLead/List.tsx"));
        String definition = page.substring(page.indexOf("const FIELD_COLUMNS:"), page.indexOf("const selectOptions"));
        String api = Files.readString(Path.of("frontend/src/api/businessLead.ts"));
        var stakes = Pattern.compile("key: '([^']+)', label: '([^']+)'").matcher(api);
        StringBuilder expanded = new StringBuilder();
        while (stakes.find()) expanded.append("key: '").append(stakes.group(1)).append("', title: '").append(stakes.group(2)).append("打桩日期',\n");
        definition = definition.replaceAll("(?m)^\\s*\\.\\.\\.BUSINESS_LEAD_STAKES[^\\r\\n]*", java.util.regex.Matcher.quoteReplacement(expanded.toString()));
        Map<String, String> columns = new LinkedHashMap<>();
        equal(false, fields.stream().anyMatch(field -> "expectedOutputAmount".equals(field.key)));
        var matcher = Pattern.compile("key: '([^']+)', title: '([^']+)'").matcher(definition);
        while (matcher.find()) columns.put(matcher.group(1), matcher.group(2));
        var changes = new LinkedHashMap<String, String>();
        for (String key : List.of("needChange", "changeType", "generateChange")) changes.put(key, columns.remove(key));
        matcher = Pattern.compile("title: '([^']+)', dataIndex: '([^']+)'").matcher(page);
        while (matcher.find()) columns.put(matcher.group(2), matcher.group(1));
        columns.putAll(changes);
        var sheet = workbook.getSheetAt(0);
        equal(columns.size(), (int) sheet.getRow(0).getLastCellNum());
        Map<Integer, List<String>> expected = new LinkedHashMap<>();
        int column = 0;
        for (var entry : columns.entrySet()) {
            equal(entry.getValue(), sheet.getRow(0).getCell(column).getStringCellValue());
            var annotation = CrmBusinessLead.class.getDeclaredField(entry.getKey()).getAnnotation(Excel.class);
            equal(entry.getValue(), annotation.name());
            List<String> options = List.of(annotation.combo());
            for (var field : fields) if (field.key.equals(entry.getKey()) && field.configured != null
                && "ENUM".equals(field.configured.type) && !field.configured.options.isEmpty())
                options = field.configured.options.stream().map(option -> option.value).toList();
            if (!options.isEmpty()) expected.put(column, options);
            if (!annotation.dateFormat().isEmpty() && rowCount > 0) {
                equal("yyyy-mm-dd", sheet.getRow(1).getCell(column).getCellStyle().getDataFormatString().toLowerCase());
                equal("yyyy-mm-dd", sheet.getRow(rowCount).getCell(column).getCellStyle().getDataFormatString().toLowerCase());
            }
            column++;
        }
        equal(13, expected.size());
        equal(expected.size(), sheet.getDataValidations().size());
        for (var validation : sheet.getDataValidations()) {
            var region = validation.getRegions().getCellRangeAddresses()[0];
            equal(1, region.getFirstRow());
            if (region.getLastRow() < rowCount) throw new AssertionError("Dropdown does not cover all rows");
            var constraint = validation.getValidationConstraint();
            List<String> actual;
            if (constraint.getExplicitListValues() != null) actual = List.of(constraint.getExplicitListValues());
            else {
                var range = new AreaReference(workbook.getName(constraint.getFormula1()).getRefersToFormula(), SpreadsheetVersion.EXCEL2007);
                actual = new ArrayList<>();
                for (var ref : range.getAllReferencedCells()) actual.add(workbook.getSheet(ref.getSheetName()).getRow(ref.getRow()).getCell(ref.getCol()).getStringCellValue());
            }
            equal(expected.remove(region.getFirstColumn()), actual);
        }
        equal(Map.of(), expected);
    }

    private static void checkOutputRoundTrip(CrmBusinessLeadController controller, XSSFWorkbook workbook) throws Exception
    {
        var sheet = workbook.getSheetAt(0);
        var formatter = new DataFormatter();
        controller.validateHeaderRow(sheet.getRow(0), formatter);
        int amount = -1, contract = -1, number = -1;
        for (var cell : sheet.getRow(0)) {
            String title = cell.getStringCellValue();
            if (title.contains("预计产出")) throw new AssertionError("Retired field exported");
            if (title.equals("产出（金额：万元）")) amount = cell.getColumnIndex();
            if (title.equals("合同编号")) contract = cell.getColumnIndex();
            if (title.equals("线索编号")) number = cell.getColumnIndex();
        }
        if (amount < 0 || contract < 0 || number < 0) throw new AssertionError("Missing current columns");
        var row = sheet.getRow(1);
        row.createCell(amount).setCellValue(3.5);
        row.createCell(contract).setCellValue("HT-001");
        row.createCell(number).setCellValue("L-001");
        var bytes = new ByteArrayOutputStream(); workbook.write(bytes);
        try (var saved = new XSSFWorkbook(new ByteArrayInputStream(bytes.toByteArray()))) {
            var parsed = controller.parseRow(saved.getSheetAt(0).getRow(1), formatter);
            equal(0, new java.math.BigDecimal("3.5").compareTo(parsed.getOutputAmount()));
            equal("HT-001", parsed.getContractNo());
            equal("L-001", parsed.getLeadNumber());
        }
        sheet.getRow(0).createCell(sheet.getRow(0).getLastCellNum()).setCellValue("预计产出（金额：万元）");
        try { controller.validateHeaderRow(sheet.getRow(0), formatter); throw new AssertionError("Old header must be rejected"); }
        catch (IllegalArgumentException expected) { equal(true, expected.getMessage().contains("模板已更新")); }
        sheet.getRow(0).removeCell(sheet.getRow(0).getCell(sheet.getRow(0).getLastCellNum() - 1));
    }

    private static void equal(Object expected, Object actual) {
        if (!java.util.Objects.equals(expected, actual)) throw new AssertionError("Expected " + expected + ", got " + actual);
    }

    private static List<CrmBusinessLead> databaseRows(String url) throws Exception
    {
        var config = new org.apache.ibatis.session.Configuration();
        String resource = "RuoYi-Vue-master/ruoyi-system/src/main/resources/mapper/system/CrmBusinessLeadMapper.xml";
        try (var input = Files.newInputStream(Path.of(resource)))
        {
            new org.apache.ibatis.builder.xml.XMLMapperBuilder(input, config, resource, config.getSqlFragments()).parse();
        }
        config.setEnvironment(new org.apache.ibatis.mapping.Environment("check", new org.apache.ibatis.transaction.jdbc.JdbcTransactionFactory(),
            new org.apache.ibatis.datasource.unpooled.UnpooledDataSource("com.mysql.cj.jdbc.Driver", url, "root", System.getenv("MYSQL_PWD"))));
        try (var session = new org.apache.ibatis.session.SqlSessionFactoryBuilder().build(config).openSession())
        {
            session.getConnection().setReadOnly(true);
            var rows = session.getMapper(com.ruoyi.system.mapper.CrmBusinessLeadMapper.class).selectList(new CrmBusinessLead());
            var warning = com.ruoyi.system.service.impl.CrmBusinessLeadServiceImpl.class.getDeclaredMethod("applySigningWarning", CrmBusinessLead.class, java.time.LocalDate.class);
            warning.setAccessible(true);
            for (var row : rows) warning.invoke(null, row, java.time.LocalDate.of(2026, 11, 26));
            return rows;
        }
    }

    private static void checkDataRowStyling(XSSFWorkbook workbook)
    {
        var sheet = workbook.getSheetAt(0);
        int columns = sheet.getRow(0).getLastCellNum();
        boolean bordered = false;
        var formatting = sheet.getSheetConditionalFormatting();
        for (int i = 0; i < formatting.getNumConditionalFormattings(); i++)
        {
            var entry = formatting.getConditionalFormattingAt(i);
            for (int j = 0; j < entry.getNumberOfRules(); j++)
            {
                var rule = entry.getRule(j);
                if (rule.getBorderFormatting() != null)
                {
                    var range = entry.getFormattingRanges()[0];
                    if (range.getFirstColumn() != 0 || range.getLastColumn() != columns - 1
                        || !rule.getFormula1().startsWith("COUNTA(")) throw new AssertionError("Data borders must cover complete nonempty rows");
                    bordered = true;
                }
                if (rule.getPatternFormatting() != null && !rule.getFormula1().startsWith("COUNTA("))
                    throw new AssertionError("Readonly gray must depend on record contents");
            }
        }
        if (!bordered) throw new AssertionError("Exported data rows need borders");
        for (int column = 0; column < columns; column++)
        {
            var style = sheet.getColumnStyle(column);
            if (style == null || !org.apache.poi.ss.usermodel.DateUtil.isADateFormat(style.getDataFormat(), style.getDataFormatString())) continue;
            if (style.getFillPattern() != org.apache.poi.ss.usermodel.FillPatternType.NO_FILL
                || style.getBorderTop() != org.apache.poi.ss.usermodel.BorderStyle.NONE
                || style.getBorderBottom() != org.apache.poi.ss.usermodel.BorderStyle.NONE
                || style.getBorderLeft() != org.apache.poi.ss.usermodel.BorderStyle.NONE
                || style.getBorderRight() != org.apache.poi.ss.usermodel.BorderStyle.NONE)
                throw new AssertionError("Default date column must preserve format without painting the empty worksheet");
        }
    }

    private static HttpServletResponse response(ByteArrayOutputStream bytes)
    {
        var stream = new ServletOutputStream() {
            @Override public boolean isReady() { return true; }
            @Override public void setWriteListener(WriteListener listener) {}
            @Override public void write(int value) { bytes.write(value); }
        };
        return (HttpServletResponse) Proxy.newProxyInstance(HttpServletResponse.class.getClassLoader(), new Class<?>[]{HttpServletResponse.class},
            (p, m, a) -> m.getName().equals("getOutputStream") ? stream : null);
    }
}
