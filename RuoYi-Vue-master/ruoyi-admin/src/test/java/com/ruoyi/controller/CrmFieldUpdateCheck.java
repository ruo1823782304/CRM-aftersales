package com.ruoyi.system.controller;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.lang.reflect.Field;
import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;
import org.apache.poi.ss.usermodel.*;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.scheduling.annotation.Scheduled;
import com.ruoyi.common.annotation.Excel;
import com.ruoyi.system.domain.CrmBusinessLead;
import com.ruoyi.system.mapper.CrmBusinessLeadMapper;
import com.ruoyi.system.service.ICrmWeeklyReportService;
import com.ruoyi.system.service.impl.CrmBusinessLeadServiceImpl;
import com.ruoyi.system.service.impl.CrmForecastServiceImpl;
import com.ruoyi.system.utils.CrmCompletedTemplateConfig;
import com.ruoyi.system.utils.CrmCompletedWorkbookUtils;
import com.ruoyi.system.utils.CrmWeeklyDataValidator;

/** Run scripts/check-field-update.ps1: no server, package build or business-data writes. */
public class CrmFieldUpdateCheck
{
    public static void main(String[] args) throws Exception
    {
        weeklyConditions();
        rollover();
        dates();
        products();
        System.out.println("PASS: conditional weekly dates, Thursday 09:00 rollover, Excel roundtrip and product-code matching");
    }

    private static void weeklyConditions()
    {
        for (String status : List.of("跟进中", "线索放弃", "中标未签署合同", "中标已签署合同"))
            for (String stage : List.of("投标", "报价", "投果-中标"))
            {
                var row = new CrmBusinessLead(); row.setFollowUpStatus(status); row.setCurrentStage(stage);
                String errors = CrmWeeklyDataValidator.validate("business_lead", List.of(row)).toString();
                check(errors.contains("预计签署时间") == status.equals("中标未签署合同"), errors);
                check(errors.contains("预计投果时间") == (status.equals("跟进中") && stage.equals("投标")), errors);
                row.setExpectedSignDate(new Date()); row.setExpectedBidResultDate(new Date());
                errors = CrmWeeklyDataValidator.validate("business_lead", List.of(row)).toString();
                check(!errors.contains("预计签署时间") && !errors.contains("预计投果时间"), errors);
            }
    }

    private static void rollover() throws Exception
    {
        var service = new CrmBusinessLeadServiceImpl();
        var claims = new AtomicInteger(); var cleared = new AtomicInteger(); var submissions = new AtomicInteger();
        var row = new CrmBusinessLead(); row.setResponsibleUserIds("7,8"); row.setCustomerRelationOwner("责任人");
        set(service, "mapper", Proxy.newProxyInstance(CrmBusinessLeadMapper.class.getClassLoader(), new Class<?>[]{CrmBusinessLeadMapper.class},
            (p, m, a) -> switch (m.getName()) {
                case "claimSignRollover" -> { check("2026-W49".equals(a[0]), "Reuse weekly lock"); yield claims.getAndIncrement() == 0 ? 1 : 0; }
                case "selectExpectedSignDatesForRollover" -> List.of(row);
                case "clearUnsignedFill", "clearExpectedSignDates" -> { cleared.incrementAndGet(); yield 1; }
                default -> throw new AssertionError(m.getName());
            }));
        set(service, "weeklyReportService", Proxy.newProxyInstance(ICrmWeeklyReportService.class.getClassLoader(), new Class<?>[]{ICrmWeeklyReportService.class},
            (p, m, a) -> {
                if (m.getName().equals("getCurrentWeekKey")) return "2026-W49";
                if (m.getName().equals("recordUpdate")) { check("business_lead".equals(a[2]), "Submission module"); submissions.incrementAndGet(); return null; }
                throw new AssertionError(m.getName());
            }));
        Scheduled schedule = service.getClass().getMethod("clearUnsignedEveryThursday").getAnnotation(Scheduled.class);
        check(schedule.cron().equals("0 0 9 ? * THU") && schedule.zone().equals("Asia/Shanghai"), "Thursday 09:00 Shanghai");
        service.clearUnsignedEveryThursday(); service.clearUnsignedEveryThursday();
        check(cleared.get() == 2 && submissions.get() == 2, "One weekly clear and both responsible users invalidated");
    }

    private static void dates() throws Exception
    {
        var fields = Arrays.stream(CrmBusinessLead.class.getDeclaredFields()).filter(f -> f.isAnnotationPresent(Excel.class))
            .sorted(Comparator.comparingInt(f -> f.getAnnotation(Excel.class).sort())).toList();
        var headers = fields.stream().map(f -> f.getAnnotation(Excel.class).name()).toList();
        int sign = headers.indexOf("预计签署时间"), bid = headers.indexOf("预计投果时间");
        check(sign + 1 == bid && bid + 1 == headers.indexOf("截止时间"), "Adjacent date columns before deadline");
        var controller = new CrmBusinessLeadController();
        try (var wb = new XSSFWorkbook())
        {
            var sheet = wb.createSheet("线索跟进"); var header = sheet.createRow(0);
            for (int c = 0; c < headers.size(); c++) header.createCell(c).setCellValue(headers.get(c));
            var row = sheet.createRow(1);
            // Export an empty date cell, fill it after re-opening, save, then parse the real import row.
            com.ruoyi.common.utils.poi.CrmExcelDates.styleColumn(sheet, sign, 0);
            com.ruoyi.common.utils.poi.CrmExcelDates.styleColumn(sheet, bid, 0);
            row.createCell(sign).setCellStyle(sheet.getColumnStyle(sign));
            row.createCell(bid).setCellStyle(sheet.getColumnStyle(bid));
            var bytes = new ByteArrayOutputStream(); wb.write(bytes);
            try (var reopened = new XSSFWorkbook(new ByteArrayInputStream(bytes.toByteArray())))
            {
                var data = reopened.getSheetAt(0).getRow(1);
                for (int c : List.of(sign, bid)) check(data.getCell(c).getCellStyle().getDataFormatString().equals("yyyy-mm-dd"), "Blank date style");
                data.getCell(sign).setCellValue("2028/2/29 14:35:00");
                data.getCell(bid).setCellFormula("DATE(2028,2,29)+TIME(16,20,0)");
                reopened.getCreationHelper().createFormulaEvaluator().evaluateAll();
                bytes.reset(); reopened.write(bytes);
            }
            try (var saved = new XSSFWorkbook(new ByteArrayInputStream(bytes.toByteArray())))
            {
                var data = saved.getSheetAt(0).getRow(1); var parsed = controller.parseRow(data, new DataFormatter());
                var format = new java.text.SimpleDateFormat("yyyy-MM-dd HH:mm"); format.setTimeZone(TimeZone.getTimeZone("Asia/Shanghai"));
                check(format.format(parsed.getExpectedSignDate()).equals("2028-02-29 14:35"), "Text date/time preserved");
                check(format.format(parsed.getExpectedBidResultDate()).equals("2028-02-29 16:20"), "Formula date/time preserved");
                data.getCell(bid).setCellValue(DateUtil.getExcelDate(parsed.getExpectedBidResultDate()));
                check(controller.parseRow(data, new DataFormatter()).getExpectedBidResultDate() != null, "Numeric date");
                data.getCell(sign).setBlank();
                check(controller.parseRow(data, new DataFormatter()).getExpectedSignDate() == null, "Blank date");
                data.getCell(sign).setCellValue("2027-02-29");
                try { controller.parseRow(data, new DataFormatter()); throw new AssertionError("Invalid date accepted"); }
                catch (IllegalArgumentException expected) { check(expected.getMessage().contains("预计签署时间"), "Named date error"); }
            }
        }
    }

    @SuppressWarnings("unchecked")
    private static void products() throws Exception
    {
        for (String sheet : List.of("xinqian_standard", "xinqian_product", "xinqian_work_order", "xinqian_commerce"))
        {
            var headers = List.of(CrmCompletedTemplateConfig.headers(sheet));
            check(headers.contains("客户名称") && !headers.contains("实际客户名称"), "Canonical customer header");
            check(headers.indexOf("产品编码") + 1 == headers.indexOf("产品名称"), "Product-code column");
        }
        var old = Map.of("实际客户名称", "旧客户", "合同编号", "HT", "产品编码", "123", "产品名称", "同名产品");
        var current = Map.of("客户名称", "旧客户", "合同编号", "HT", "产品编码", "123", "产品名称", "同名产品");
        check(CrmCompletedTemplateConfig.businessKey("xinqian_product", old).equals(CrmCompletedTemplateConfig.businessKey("xinqian_product", current)), "Old JSON key remains readable");
        check(CrmCompletedTemplateConfig.product(current).equals("0123-同名产品"), "Numeric code convention");
        check(CrmCompletedTemplateConfig.product(Map.of("产品名称", "0123-同名产品")).equals("0123-同名产品"), "Legacy combined product");
        var keys = CrmForecastServiceImpl.class.getDeclaredMethod("xinqianMatchKeys", String.class, String.class, String.class, String.class); keys.setAccessible(true);
        var service = new CrmForecastServiceImpl();
        for (String category : List.of("维护", "制度包", "商务"))
        {
            var left = (List<String>) keys.invoke(service, "HT", "客户", "0123-同名产品", category);
            var right = (List<String>) keys.invoke(service, "HT", "客户", "0456-同名产品", category);
            check(Collections.disjoint(left, right), "Different code must not match by name/contract/customer");
        }
        Path template = Path.of("RuoYi-Vue-master/ruoyi-admin/src/main/resources/templates/completed_template.xlsx");
        try (var wb = Files.exists(template) ? new XSSFWorkbook(Files.newInputStream(template)) : new XSSFWorkbook())
        {
            CrmCompletedWorkbookUtils.clearDataRows(wb); CrmCompletedWorkbookUtils.applyDropdowns(wb);
            for (String type : CrmCompletedTemplateConfig.sheetTypes())
            {
                var sheet = wb.getSheet(CrmCompletedTemplateConfig.sheetName(type)); var headers = CrmCompletedTemplateConfig.headers(type);
                for (int c = 0; c < headers.length; c++) check(sheet.getRow(0).getCell(c).getStringCellValue().equals(headers[c]), "Bundled template header updated");
            }
        }
    }

    private static void set(Object target, String name, Object value) throws Exception
    {
        Field field = target.getClass().getDeclaredField(name); field.setAccessible(true); field.set(target, value);
    }
    private static void check(boolean condition, String label) { if (!condition) throw new AssertionError(label); }
}
