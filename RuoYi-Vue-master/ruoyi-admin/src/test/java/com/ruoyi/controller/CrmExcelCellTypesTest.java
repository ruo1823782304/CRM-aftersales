package com.ruoyi.system.controller;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.lang.reflect.Proxy;
import java.math.BigDecimal;
import java.util.List;
import java.util.ArrayList;
import java.util.Arrays;
import jakarta.servlet.ServletOutputStream;
import jakarta.servlet.WriteListener;
import jakarta.servlet.http.HttpServletResponse;
import org.apache.poi.ss.usermodel.*;
import com.ruoyi.common.annotation.Excel;
import com.ruoyi.common.utils.poi.ExcelUtil;

/** Real xlsx write/read; no server or database. */
public class CrmExcelCellTypesTest
{
    public static class Record
    {
        @Excel(name = "收入") private BigDecimal income = new BigDecimal("12345.67");
        @Excel(name = "差值") private BigDecimal difference = new BigDecimal("-0.01");
        @Excel(name = "次数") private Integer count = 0;
        @Excel(name = "编号") private String code = "0123";
        @Excel(name = "文本") private String text = "0123.0";
        @Excel(name = "日期", dateFormat = "yyyy-MM-dd") private java.util.Date date = java.sql.Date.valueOf("2026-12-14");
        @Excel(name = "大数", cellType = Excel.ColumnType.NUMERIC) private Long large = 3000000000L;
        @Excel(name = "公式外观文本") private String formulaText = "=1+1";
        @Excel(name = "产品编码") private String productCode = "0241853851";
        @Excel(name = "金额文本", cellType = Excel.ColumnType.NUMERIC) private String numericText = "123.45";
        @Excel(name = "备注") private String remark;
        public BigDecimal getIncome() { return income; }
        public BigDecimal getDifference() { return difference; }
        public Integer getCount() { return count; }
        public String getCode() { return code; }
        public String getText() { return text; }
        public java.util.Date getDate() { return date; }
        public Long getLarge() { return large; }
        public String getFormulaText() { return formulaText; }
        public String getProductCode() { return productCode; }
        public String getNumericText() { return numericText; }
        public String getRemark() { return remark; }
    }

    public static void main(String[] args) throws Exception
    {
        var bytes = new ByteArrayOutputStream();
        new ExcelUtil<>(Record.class).exportExcel(response(bytes), List.of(new Record()), "类型检查");
        try (var workbook = WorkbookFactory.create(new ByteArrayInputStream(bytes.toByteArray())))
        {
            Row row = workbook.getSheetAt(0).getRow(1);
            check(row.getCell(0).getCellType() == CellType.NUMERIC, "Income must be numeric");
            check(row.getCell(1).getNumericCellValue() == -0.01, "Negative difference must be numeric");
            check(row.getCell(2).getCellType() == CellType.NUMERIC && row.getCell(2).getNumericCellValue() == 0, "Zero count must be numeric");
            check(row.getCell(3).getStringCellValue().equals("0123"), "Leading zero retained");
            check(DateUtil.isCellDateFormatted(row.getCell(5)), "Native Excel date");
            check(row.getCell(6).getNumericCellValue() == 3000000000D, "Numeric export must not overflow int");
            check(row.getCell(7).getCellType() == CellType.STRING && row.getCell(7).getStringCellValue().equals("=1+1"), "Safe literal formula-looking text stays exact");
            check(row.getCell(4).getCellStyle().getDataFormatString().equals("General"), "Ordinary text must allow later formula entry");
            check(row.getCell(10).getCellStyle().getDataFormatString().equals("General"), "Empty remarks must allow formula entry");
            check(workbook.getSheetAt(0).getColumnStyle(4).getDataFormatString().equals("General"), "Unused ordinary cells must be General");
            check(row.getCell(8).getStringCellValue().equals("0241853851") && row.getCell(8).getCellStyle().getDataFormatString().equals("@"), "Product identifiers must retain leading zero on export and later input");
            check(row.getCell(9).getCellType() == CellType.NUMERIC && !row.getCell(9).getCellStyle().getDataFormatString().equals("@"), "Explicit numeric strings must not get text formatting");
            verifyFormulas(workbook, row.getCell(10), row.getCell(8), row.getCell(9));
            var imported = new ExcelUtil<>(Record.class).importExcel(new ByteArrayInputStream(bytes.toByteArray()));
            check(imported.get(0).text.equals("0123.0"), "Text must not lose its .0 suffix during reimport");
            Cell padded = row.createCell(8); padded.setCellValue(123);
            var style = workbook.createCellStyle(); style.setDataFormat(workbook.createDataFormat().getFormat("0000")); padded.setCellStyle(style);
            for (String module : List.of("Contract", "Customer", "CustomerService", "CustomerServiceDone", "Dispatch", "Invoice", "InvoiceChange", "Payment", "PaymentChange", "Issue", "Mojiadi", "Patch", "ProjectHandover"))
            {
                Class<?> controller = Class.forName("com.ruoyi.system.controller.Crm" + module + "Controller");
                var method = controller.getDeclaredMethod("getCellStr", Row.class, module.equals("Customer") ? Integer.class : int.class);
                method.setAccessible(true);
                check("0123".equals(method.invoke(controller.getConstructor().newInstance(), row, 8)), module + " must retain padded identifiers");
            }
            padded.setCellFormula("100+23"); workbook.getCreationHelper().createFormulaEvaluator().evaluateFormulaCell(padded);
            check(ExcelUtil.cellText(padded).equals("0123"), "Cached numeric formula retains zero-padding");
            Cell phone = row.createCell(9); phone.setCellValue(138001380001D);
            check(ExcelUtil.cellText(phone).equals("138001380001"), "General numeric identifiers must not become scientific notation");
        }
        List<List<Object>> rows = new ArrayList<>();
        for (int r = 0; r < 125; r++) rows.add(Arrays.asList("0123", "12345.67", -0.01, "2026-12-14 18:30:00", null, "=1+1", "12.5%", "2026-12-14 18:30:00"));
        bytes.reset();
        new CrmDashboardController().exportTable(new CrmDashboardController.TableExport(
            List.of("编号", "收入", "差值", "日期", "空白日期", "文本", "比例", "操作时间"),
            List.of("text", "number", "auto", "date", "date", "text", "percent", "datetime"), rows), response(bytes));
        try (var workbook = WorkbookFactory.create(new ByteArrayInputStream(bytes.toByteArray())))
        {
            for (int r : new int[]{1, 125})
            {
                Row row = workbook.getSheetAt(0).getRow(r);
                check(row.getCell(0).getStringCellValue().equals("0123"), "Streamed text stays text");
                check(row.getCell(1).getNumericCellValue() == 12345.67, "String-backed numeric field becomes number");
                check(row.getCell(2).getNumericCellValue() == -0.01, "Negative raw number stays number");
                check(DateUtil.isCellDateFormatted(row.getCell(3)), "String-backed date becomes native date");
                check(row.getCell(4).getCellStyle().getDataFormatString().equals("yyyy-mm-dd"), "Blank dates have date format");
                check(row.getCell(5).getStringCellValue().equals("=1+1"), "No text mutation or formula evaluation");
                check(row.getCell(5).getCellStyle().getDataFormatString().equals("General"), "Streamed ordinary text must be General");
                check(workbook.getSheetAt(0).getColumnStyle(5).getDataFormatString().equals("General"), "Streamed ordinary column must be General");
                check(row.getCell(6).getNumericCellValue() == 0.125 && row.getCell(6).getCellStyle().getDataFormatString().equals("0.00%"), "Native percentage keeps its meaning");
                check(row.getCell(7).getCellStyle().getDataFormatString().equals("yyyy-mm-dd hh:mm:ss"), "Audit timestamp retains time format");
            }
        }
        verifyCompleted();
        verifyAnnotatedExports();
        verifyTemplates();
        System.out.println("PASS: native xlsx values, text reimport, all 13 ledger text readers, padded cached formulas and 125 streamed rows");
    }

    private static void verifyFormulas(Workbook workbook, Cell target, Cell code, Cell amount)
    {
        check(target.getCellStyle().getDataFormatString().equals("General"), "Formula destination must be General before entry");
        Sheet lookup = workbook.createSheet("lookup");
        lookup.createRow(0).createCell(0).setCellValue(code.getStringCellValue());
        lookup.getRow(0).createCell(1).setCellValue(amount.getNumericCellValue());
        String reference = org.apache.poi.ss.util.CellReference.convertNumToColString(code.getColumnIndex()) + (code.getRowIndex() + 1);
        target.setCellFormula("VLOOKUP(" + reference + ",lookup!A1:B1,2,FALSE)");
        var evaluator = workbook.getCreationHelper().createFormulaEvaluator();
        check(evaluator.evaluate(target).getNumberValue() == amount.getNumericCellValue(), "VLOOKUP must match text identifiers with leading zero");
        target.setCellFormula("SUM(lookup!B1:B1)*2");
        evaluator.clearAllCachedResultValues();
        check(evaluator.evaluate(target).getNumberValue() == amount.getNumericCellValue() * 2, "Numeric exports must support SUM and arithmetic");
        target.setBlank();
        workbook.removeSheetAt(workbook.getSheetIndex(lookup));
    }

    private static void verifyCompleted() throws Exception
    {
        var config = new com.ruoyi.system.service.impl.CrmCompletedServiceImpl();
        var service = Proxy.newProxyInstance(com.ruoyi.system.service.ICrmCompletedService.class.getClassLoader(),
            new Class<?>[]{com.ruoyi.system.service.ICrmCompletedService.class}, (p, method, args) -> {
                String sheet = args[args.length - 1].toString();
                if (method.getName().equals("getSheetColumns")) return config.getSheetColumns(sheet);
                if (method.getName().equals("getSheetData")) {
                    var values = new java.util.LinkedHashMap<String, Object>();
                    for (String header : com.ruoyi.system.utils.CrmCompletedTemplateConfig.headers(sheet))
                        values.put(header, com.ruoyi.system.utils.CrmCompletedTemplateConfig.isDateField(sheet, header) ? null
                            : com.ruoyi.system.utils.CrmCompletedTemplateConfig.isNumberField(sheet, header) ? "12.50" : "0123");
                    if (values.containsKey("应付比例")) values.put("应付比例", "12.5%");
                    var data = new com.ruoyi.system.domain.CrmCompletedData();
                    data.setDataJson(new com.fasterxml.jackson.databind.ObjectMapper().writeValueAsString(values));
                    return List.of(data);
                }
                throw new AssertionError(method.getName());
            });
        var controller = new CrmCompletedController();
        var field = CrmCompletedController.class.getDeclaredField("completedService"); field.setAccessible(true); field.set(controller, service);
        var bytes = new ByteArrayOutputStream(); controller.export(1L, response(bytes));
        try (var workbook = WorkbookFactory.create(new ByteArrayInputStream(bytes.toByteArray()))) {
            for (String sheet : com.ruoyi.system.utils.CrmCompletedTemplateConfig.sheetTypes()) {
                Row row = workbook.getSheet(com.ruoyi.system.utils.CrmCompletedTemplateConfig.sheetName(sheet)).getRow(1);
                String[] headers = com.ruoyi.system.utils.CrmCompletedTemplateConfig.headers(sheet);
                for (int c = 0; c < headers.length; c++) {
                    if (com.ruoyi.system.utils.CrmCompletedTemplateConfig.isDateField(sheet, headers[c]))
                        check(row.getCell(c).getCellStyle().getDataFormatString().equals("yyyy-mm-dd"), "Completed blank date format");
                    else if (com.ruoyi.system.utils.CrmCompletedTemplateConfig.isNumberField(sheet, headers[c]))
                    {
                        check(row.getCell(c).getCellType() == CellType.NUMERIC, "Completed numeric field: " + headers[c]);
                        check(!row.getCell(c).getCellStyle().getDataFormatString().equals("@"), "Completed number cannot be text formatted");
                        if (headers[c].equals("应付比例")) check(row.getCell(c).getCellStyle().getDataFormatString().equals("0.00%"), "Completed percentages retain percentage format");
                    }
                    else {
                        check(row.getCell(c).getStringCellValue().equals("0123"), "Completed text value retained: " + headers[c]);
                        check(row.getCell(c).getCellStyle().getDataFormatString().equals(ExcelUtil.textFormat(headers[c])), "Completed ordinary/identifier format: " + headers[c]);
                    }
                }
            }
        }
    }

    /** Exercise every entity used by an ExcelUtil export, including anomaly and system exports. */
    @SuppressWarnings({"rawtypes", "unchecked"})
    private static void verifyAnnotatedExports() throws Exception
    {
        var names = new java.util.TreeSet<String>();
        var pattern = java.util.regex.Pattern.compile("new ExcelUtil(?:<[^>]*>)?\\s*\\(\\s*(\\w+)\\.class");
        try (var files = java.nio.file.Files.walk(java.nio.file.Path.of("RuoYi-Vue-master/ruoyi-admin/src/main/java"))) {
            for (var file : files.filter(p -> p.toString().endsWith(".java")).toList()) {
                var matcher = pattern.matcher(java.nio.file.Files.readString(file));
                while (matcher.find()) names.add(matcher.group(1));
            }
        }
        for (String name : names) {
            Class<?> type;
            try { type = Class.forName("com.ruoyi.system.domain." + name); }
            catch (ClassNotFoundException e) { type = Class.forName("com.ruoyi.common.core.domain.entity." + name); }
            var util = new ExcelUtil(type);
            Object sample = type.getConstructor().newInstance();
            for (Object entry : util.getFields()) {
                Object[] info = (Object[]) entry;
                var field = (java.lang.reflect.Field) info[0];
                var attr = (Excel) info[1];
                field.setAccessible(true);
                if (!attr.dictType().isEmpty() || !attr.readConverterExp().isEmpty() || !attr.targetAttr().isEmpty()) continue;
                Class<?> kind = field.getType();
                if (kind == String.class) field.set(sample, !attr.dateFormat().isEmpty() ? "2026-12-18" : attr.cellType() == Excel.ColumnType.NUMERIC ? "12.50" : "0241853851");
                else if (kind == BigDecimal.class) field.set(sample, new BigDecimal("12.50"));
                else if (kind == Integer.class || kind == int.class) field.set(sample, 2);
                else if (kind == Long.class || kind == long.class) field.set(sample, 2L);
                else if (kind == Double.class || kind == double.class) field.set(sample, 12.5D);
                else if (kind == java.util.Date.class) field.set(sample, java.sql.Date.valueOf("2026-12-18"));
            }
            var bytes = new ByteArrayOutputStream();
            util.exportExcel(response(bytes), List.of(sample), name);
            try (var workbook = WorkbookFactory.create(new ByteArrayInputStream(bytes.toByteArray()))) {
                Sheet sheet = workbook.getSheetAt(0);
                for (Cell cell : sheet.getRow(1)) {
                    String header = ExcelUtil.cellText(sheet.getRow(0).getCell(cell.getColumnIndex()));
                    String format = cell.getCellStyle().getDataFormatString();
                    if (cell.getCellType() == CellType.STRING && !cell.getStringCellValue().isBlank()
                        && !List.of("—", "-").contains(cell.getStringCellValue()) && !header.isBlank() && !format.toLowerCase().contains("yy"))
                        check(format.equals(ExcelUtil.textFormat(header)), name + " ordinary/identifier format: " + header);
                    if (cell.getCellType() == CellType.NUMERIC) check(!format.equals("@"), name + " numeric value cannot have text format: " + header);
                }
            }
        }
        System.out.println("PASS: actual shared exports for " + names.size() + " entity types");
    }

    private static void verifyTemplates() throws Exception
    {
        var tables = com.alibaba.fastjson2.JSON.parseArray(java.nio.file.Files.readString(java.nio.file.Path.of(
            "RuoYi-Vue-master/ruoyi-system/src/main/resources/crm/field-maintenance-catalog.json")), com.ruoyi.system.domain.vo.CrmFieldMaintenance.Table.class);
        var active = new ArrayList<com.ruoyi.system.domain.vo.CrmFieldMaintenance.Field>();
        try (var context = new org.springframework.context.support.StaticApplicationContext()) {
            var admin = new com.ruoyi.common.core.domain.entity.SysUser(); admin.setUserId(1L); admin.setUserName("admin"); admin.setStatus("0"); admin.setDelFlag("0");
            var login = new com.ruoyi.common.core.domain.model.LoginUser(1L, 100L, admin, java.util.Set.of("*:*:*"));
            org.springframework.security.core.context.SecurityContextHolder.getContext().setAuthentication(
                new org.springframework.security.authentication.UsernamePasswordAuthenticationToken(login, null, List.of()));
            context.getBeanFactory().registerSingleton("sysUserMapper", Proxy.newProxyInstance(
                com.ruoyi.system.mapper.SysUserMapper.class.getClassLoader(), new Class<?>[]{com.ruoyi.system.mapper.SysUserMapper.class},
                (proxy, method, args) -> method.getName().startsWith("selectUserBy") ? admin : null));
            new com.ruoyi.common.utils.spring.SpringUtils().postProcessBeanFactory(context.getBeanFactory());
            context.addApplicationListener((org.springframework.context.ApplicationListener<org.springframework.context.PayloadApplicationEvent<?>>) event -> {
                if (event.getPayload() instanceof com.ruoyi.common.utils.poi.CrmFieldWorkbookHook.Export export)
                    com.ruoyi.system.utils.CrmFieldWorkbookRules.apply(export.workbook(), active, export.sheet());
            });
            context.refresh();
            new com.ruoyi.common.utils.poi.CrmFieldWorkbookHook().setApplicationContext(context);
            for (String module : List.of("Contract", "Customer", "CustomerService", "CustomerServiceDone", "Invoice", "InvoiceChange", "Payment", "PaymentChange", "Issue", "Mojiadi", "Patch", "ProjectHandover", "BusinessLead", "BusinessPromotion", "MarketPromotion", "SigningChange")) {
                String key = Character.toLowerCase(module.charAt(0)) + module.substring(1);
                active.clear(); active.addAll(tables.stream().filter(table -> table.key.equals(key)).findFirst().orElseThrow().fields);
                Class<?> type = Class.forName("com.ruoyi.system.controller.Crm" + module + "Controller");
                Object controller = type.getConstructor().newInstance();
                if (module.equals("Patch")) {
                    var field = type.getDeclaredField("crmContractService"); field.setAccessible(true);
                    field.set(controller, Proxy.newProxyInstance(field.getType().getClassLoader(), new Class<?>[]{field.getType()}, (proxy, method, args) -> {
                        if (method.getName().equals("selectDistinctProductModes")) return List.of("产品");
                        throw new AssertionError(method.getName());
                    }));
                }
                var bytes = new ByteArrayOutputStream();
                type.getMethod(module.equals("SigningChange") ? "template" : "importTemplate", HttpServletResponse.class)
                    .invoke(controller, response(bytes));
                try (var workbook = WorkbookFactory.create(new ByteArrayInputStream(bytes.toByteArray()))) {
                    for (Sheet sheet : workbook) {
                        if (workbook.isSheetHidden(workbook.getSheetIndex(sheet)) || sheet.getSheetName().contains("说明")) continue;
                        for (Cell header : sheet.getRow(0)) {
                            String label = ExcelUtil.cellText(header);
                            String expected = ExcelUtil.textFormat(label);
                            var column = sheet.getColumnStyle(header.getColumnIndex());
                            if (expected.equals("@")) check(column != null && column.getDataFormatString().equals("@"), module + " identifier template column: " + label);
                            else check(column == null || !column.getDataFormatString().equals("@"), module + " ordinary template column: " + label);
                        }
                    }
                }
            }
        } finally {
            new com.ruoyi.common.utils.poi.CrmFieldWorkbookHook().setApplicationContext(null);
            org.springframework.security.core.context.SecurityContextHolder.clearContext();
        }
        for (String kind : List.of("contract", "service")) {
            var bytes = new ByteArrayOutputStream(); new CrmDispatchController().importTemplate(kind, response(bytes));
            try (var workbook = WorkbookFactory.create(new ByteArrayInputStream(bytes.toByteArray()))) {
                for (Cell header : workbook.getSheetAt(0).getRow(0)) {
                    String label = header.getStringCellValue();
                    String format = workbook.getSheetAt(0).getColumnStyle(header.getColumnIndex()).getDataFormatString();
                    if (label.equals("合同编号")) check(format.equals("@"), "Dispatch contract code must retain leading zero");
                    else check(!format.equals("@"), "Dispatch ordinary/numeric/date column: " + label);
                }
            }
        }
        System.out.println("PASS: 16 module templates with actual field-catalog hook and both dispatch templates");
    }

    private static HttpServletResponse response(ByteArrayOutputStream bytes)
    {
        return (HttpServletResponse) Proxy.newProxyInstance(HttpServletResponse.class.getClassLoader(), new Class<?>[]{HttpServletResponse.class}, (p, m, a) -> {
            if (m.getName().equals("getOutputStream")) return new ServletOutputStream() {
                public boolean isReady() { return true; }
                public void setWriteListener(WriteListener listener) {}
                public void write(int value) { bytes.write(value); }
            };
            return null;
        });
    }
    private static void check(boolean valid, String message) { if (!valid) throw new AssertionError(message); }
}
