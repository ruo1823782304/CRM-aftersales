package com.ruoyi.system.controller;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import com.ruoyi.common.core.domain.entity.SysUser;
import com.ruoyi.common.core.domain.model.LoginUser;
import com.ruoyi.common.utils.spring.SpringUtils;
import com.ruoyi.system.domain.CrmCustomerServiceDone;
import com.ruoyi.system.mapper.SysUserMapper;
import com.ruoyi.system.service.ICrmCustomerServiceDoneService;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.beans.factory.support.DefaultListableBeanFactory;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

/** 客户服务四工作表导出、整簿校验与导入回归。 */
public class CrmCustomerServiceDoneControllerTest
{
    private static final List<String> TYPES = List.of("回访", "巡检", "服务报告", "问题追踪记录表");

    public static void main(String[] args) throws Exception
    {
        String page = java.nio.file.Files.readString(java.nio.file.Path.of("frontend/src/pages/CustomerCare/ServiceDone.tsx"));
        equal(false, page.contains("visitDate"));
        equal(false, page.contains("回访日期"));
        equal(false, page.contains("回访邮件反馈时间"));
        equal(true, page.contains("label=\"回访录音上传时间\""));
        try {
            com.ruoyi.system.utils.CrmRecordSort.orderBy("customerServiceDone", "visitDate", "asc");
            throw new AssertionError("已删除字段不能继续用于排序");
        } catch (com.ruoyi.common.exception.ServiceException expected) {
            equal(true, expected.getMessage().contains("排序字段"));
        }
        var controller = new CrmCustomerServiceDoneController();
        List<CrmCustomerServiceDone> imported = new ArrayList<>();
        var service = CrmCustomerServiceDoneController.class.getDeclaredField("doneService");
        service.setAccessible(true);
        service.set(controller, Proxy.newProxyInstance(ICrmCustomerServiceDoneService.class.getClassLoader(),
            new Class<?>[]{ICrmCustomerServiceDoneService.class}, (proxy, method, arguments) -> {
                imported.add((CrmCustomerServiceDone) arguments[0]);
                return 1;
            }));

        SysUser admin = new SysUser(1L);
        admin.setUserName("admin");
        admin.setStatus("0");
        admin.setDelFlag("0");
        var beans = new DefaultListableBeanFactory();
        beans.registerSingleton("sysUserMapper", Proxy.newProxyInstance(SysUserMapper.class.getClassLoader(),
            new Class<?>[]{SysUserMapper.class}, (proxy, method, arguments) -> admin));
        new SpringUtils().postProcessBeanFactory(beans);
        var login = new LoginUser(1L, null, admin, Set.of());
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(login, null, List.of()));
        try (Workbook template = workbook(controller, List.of(), true)) {
            for (int i = 0; i < TYPES.size(); i++) {
                var sheet = template.getSheetAt(i);
                equal(TYPES.get(i), sheet.getSheetName());
                equal(0, sheet.getLastRowNum());
                equal(i == 0, columns(template, TYPES.get(i)).containsKey("级别"));
                equal(i == 0, columns(template, TYPES.get(i)).containsKey("部门"));
                equal(i == 0, columns(template, TYPES.get(i)).containsKey("回访录音上传时间"));
                equal(false, columns(template, TYPES.get(i)).containsKey("回访邮件反馈时间"));
                equal(false, columns(template, TYPES.get(i)).containsKey("回访日期"));
                equal(true, columns(template, TYPES.get(i)).containsKey("完成方式"));
                equal(true, sheet.getDataValidations().stream().anyMatch(validation -> {
                    String[] options = validation.getValidationConstraint().getExplicitListValues();
                    return options != null && List.of(options).contains("预计下月完成");
                }));
            }
            equal(4, template.getNumberOfSheets());
            template.setSheetName(3, "错误页名");
            equal(500, controller.importWorkbook(template).get("code"));
            template.setSheetName(3, TYPES.get(3));

            var first = template.getSheetAt(0).createRow(1);
            var firstColumns = columns(template, TYPES.get(0));
            Map.of("客户名称", "第一张表有数据", "客户经理", "原客户经理", "关注标识", "历史完成", "完成时间", "2026-11-01",
                "客户对接人", "原对接人", "计划年份", "2026", "服务次数", "1")
                .forEach((header, value) -> first.createCell(firstColumns.get(header)).setCellValue(value));
            var last = template.getSheetAt(3).getRow(0);
            int sequenceColumn = columns(template, TYPES.get(3)).get("服务次数");
            last.removeCell(last.getCell(sequenceColumn));
            equal(500, controller.importWorkbook(template).get("code"));
            equal(0, imported.size());
            last.createCell(sequenceColumn).setCellValue("服务次数");
            equal(200, controller.importWorkbook(template).get("code"));
            equal(1, imported.size());
            equal(null, imported.get(0).getCompletionMethod());
            equal(false, imported.get(0).isVisitEmailFeedbackTimeSpecified());
            var visitHeader = template.getSheetAt(0).getRow(0);
            visitHeader.removeCell(visitHeader.getCell(firstColumns.get("完成方式")));
            visitHeader.removeCell(visitHeader.getCell(firstColumns.get("回访录音上传时间")));
            equal(200, controller.importWorkbook(template).get("code"));
            equal(2, imported.size());
            imported.clear();

            List<CrmCustomerServiceDone> rows = TYPES.stream().map(CrmCustomerServiceDoneControllerTest::record).toList();
            rows.get(0).setVisitEmailFeedbackTime(null);
            try (Workbook exported = workbook(controller, rows, false)) {
                for (String type : TYPES) {
                    var sheet = exported.getSheet(type);
                    equal(1, sheet.getLastRowNum());
                    var cols = columns(exported, type);
                    equal(false, cols.containsKey("回访日期"));
                    List<String> expectedHeaders = new ArrayList<>(List.of("关注标识", "客户经理", "客户名称", "计划年份",
                        "预计完成时间", "服务次数", "下发日期", "截止日期", "任务状态", "完成方式", "完成时间", "客户对接人"));
                    if ("回访".equals(type)) expectedHeaders.addAll(List.of("回访录音上传时间", "接触人员", "级别", "部门", "接触形式", "回访内容"));
                    expectedHeaders.add("遗留事项");
                    String pageColumns = page.substring(page.indexOf("const columns:"), page.indexOf("const totalWidth"));
                    if (!"回访".equals(type)) pageColumns = pageColumns.replaceAll("(?s)\\.\\.\\.\\(isVisit \\? \\[.*?] : \\[\\]\\),", "");
                    var columnMatcher = java.util.regex.Pattern.compile("col\\('[^']+', '([^']+)'").matcher(pageColumns);
                    List<String> pageHeaders = new ArrayList<>();
                    while (columnMatcher.find()) pageHeaders.add(columnMatcher.group(1));
                    equal(pageHeaders, expectedHeaders);
                    equal(expectedHeaders, cols.entrySet().stream().sorted(Map.Entry.comparingByValue()).map(Map.Entry::getKey).toList());
                    equal(type + "客户", sheet.getRow(1).getCell(cols.get("客户名称")).getStringCellValue());
                    equal(CellType.NUMERIC, sheet.getRow(1).getCell(cols.get("完成时间")).getCellType());
                    for (String header : List.of("预计完成时间", "完成时间", "下发日期", "截止日期", "回访录音上传时间")) {
                        Integer column = cols.get(header);
                        if (column == null) continue;
                        var style = sheet.getColumnStyle(column);
                        equal("yyyy-mm-dd", style == null ? null : style.getDataFormatString());
                        var cell = sheet.getRow(1).getCell(column);
                        if (cell != null) equal(true, org.apache.poi.ss.usermodel.DateUtil.isCellDateFormatted(cell));
                    }
                }
                var exportImport = controller.importWorkbook(exported);
                equal(200, exportImport.get("code"));
                equal(List.of(), ((Map<?, ?>) exportImport.get("data")).get("failDetails"));
                equal(TYPES, imported.stream().map(CrmCustomerServiceDone::getServiceType).toList());
                equal("历史回访内容", imported.get(0).getVisitEmailContent());
                equal("现场", imported.get(0).getCompletionMethod());
                equal(rows.get(0).getVisitEmailFeedbackTime(), imported.get(0).getVisitEmailFeedbackTime());
                equal(rows.get(0).getCompletionTime(), imported.get(0).getCompletionTime());
                equal(rows.get(0).getExpectedCompletionTime(), imported.get(0).getExpectedCompletionTime());

                // 补填原本为空的日期并保存后再导入；旧导出中的废弃列不再读取或校验。
                var visitSheet = exported.getSheet("回访");
                var visitColumns = columns(exported, "回访");
                visitSheet.getRow(1).createCell(visitColumns.get("下发日期")).setCellValue("2026/10/28 09:30:00");
                visitSheet.getRow(1).getCell(visitColumns.get("完成时间")).setCellValue("2026-11-01 14:35:00");
                String expectedCompletion = java.time.LocalDate.now(java.time.ZoneId.of("Asia/Shanghai")).toString().replace('-', '/') + " 14:35:00";
                visitSheet.getRow(1).getCell(visitColumns.get("预计完成时间")).setCellValue(expectedCompletion);
                visitSheet.getRow(1).createCell(visitColumns.get("回访录音上传时间")).setCellValue("2026/12/18 09:30:00");
                int obsoleteColumn = visitSheet.getRow(0).getLastCellNum();
                visitSheet.getRow(0).createCell(obsoleteColumn).setCellValue("回访日期");
                visitSheet.getRow(1).createCell(obsoleteColumn).setCellValue("已废弃日期无需解析");
                var saved = new ByteArrayOutputStream();
                exported.write(saved);
                imported.clear();
                try (Workbook reloaded = WorkbookFactory.create(new ByteArrayInputStream(saved.toByteArray()))) {
                    equal(200, controller.importWorkbook(reloaded).get("code"));
                    equal(4, imported.size());
                    equal(com.ruoyi.common.utils.poi.CrmExcelDates.parse("2026/10/28 09:30:00", "下发日期"), imported.get(0).getDispatchDate());
                    equal(com.ruoyi.common.utils.poi.CrmExcelDates.parse("2026-11-01 14:35:00", "完成时间"), imported.get(0).getCompletionTime());
                    equal(com.ruoyi.common.utils.poi.CrmExcelDates.parse(expectedCompletion, "预计完成时间"), imported.get(0).getExpectedCompletionTime());
                    equal(com.ruoyi.common.utils.poi.CrmExcelDates.parse("2026/12/18 09:30:00", "回访录音上传时间"), imported.get(0).getVisitEmailFeedbackTime());
                }
                visitSheet.getRow(0).getCell(visitColumns.get("回访录音上传时间")).setCellValue("回访邮件反馈时间");
                imported.clear();
                equal(200, controller.importWorkbook(exported).get("code"));
                equal(com.ruoyi.common.utils.poi.CrmExcelDates.parse("2026/12/18 09:30:00", "回访录音上传时间"), imported.get(0).getVisitEmailFeedbackTime());
                equal(false, java.util.Arrays.stream(CrmCustomerServiceDone.class.getMethods()).anyMatch(method ->
                    method.getName().equals("getVisitDate") || method.getName().equals("setVisitDate")));

                var invalid = exported.getSheet(TYPES.get(3)).createRow(2);
                invalid.createCell(columns(exported, TYPES.get(3)).get("客户名称")).setCellValue("缺少客户经理");
                var data = (Map<?, ?>) controller.importWorkbook(exported).get("data");
                equal(4, data.get("successCount"));
                equal(1, data.get("failCount"));
                var failure = (Map<?, ?>) ((List<?>) data.get("failDetails")).get(0);
                equal(3, failure.get("row"));
                equal(true, failure.get("msg").toString().contains("问题追踪记录表"));
            }

            try (Workbook legacy = new XSSFWorkbook()) {
                var sheet = legacy.createSheet("客户服务已完成导入");
                var header = sheet.createRow(0);
                var row = sheet.createRow(1);
                var names = List.of("关注标识", "客户经理", "客户名称", "服务类型", "完成方式", "完成时间", "客户对接人",
                    "遗留事项", "计划年份", "服务次数", "回访邮件内容");
                var values = List.of("历史完成", "原客户经理", "原客户", "回访", "现场", "2026-11-01", "原对接人",
                    "", "2026", "1", "旧版回访内容");
                for (int i = 0; i < names.size(); i++) {
                    header.createCell(i).setCellValue(names.get(i));
                    row.createCell(i).setCellValue(values.get(i));
                }
                equal(200, controller.importWorkbook(legacy).get("code"));
                equal("旧版回访内容", imported.get(imported.size() - 1).getVisitEmailContent());
            }
            acceptsDatesAndReportsExactCell(controller, imported);
        } finally {
            SecurityContextHolder.clearContext();
        }
        System.out.println("Customer service import checks passed: four sheets, flexible dates and exact row/field/value errors.");
    }

    private static void acceptsDatesAndReportsExactCell(CrmCustomerServiceDoneController controller,
                                                       List<CrmCustomerServiceDone> imported) throws Exception
    {
        imported.clear();
        try (Workbook workbook = workbook(controller, TYPES.stream().map(CrmCustomerServiceDoneControllerTest::record).toList(), false)) {
            var expected = java.sql.Date.valueOf("2026-10-28");
            for (int i = 0; i < TYPES.size(); i++) {
                var sheet = workbook.getSheet(TYPES.get(i));
                var cols = columns(workbook, TYPES.get(i));
                var date = sheet.getRow(1).getCell(cols.get("完成时间"));
                date.setCellStyle(workbook.getCellStyleAt(0));
                if (i == 0) date.setCellValue(org.apache.poi.ss.usermodel.DateUtil.getExcelDate(expected));
                else if (i == 1) date.setCellValue("2026-10-28");
                else if (i == 2) date.setCellValue("2026．10．28");
                else {
                    date.setCellFormula("DATE(2026,10,28)");
                    workbook.getCreationHelper().createFormulaEvaluator().evaluateFormulaCell(date);
                }
                sheet.getRow(1).createCell(cols.get("下发日期")).setCellValue("2026.10.28");
                sheet.getRow(1).createCell(cols.get("截止日期")).setCellValue("2026-12-31");
            }
            var data = (Map<?, ?>) controller.importWorkbook(workbook).get("data");
            equal(4, data.get("successCount"));
            equal(0, data.get("failCount"));
            for (var row : imported) {
                equal(expected.getTime(), row.getCompletionTime().getTime());
                equal(java.sql.Date.valueOf("2026-12-31").getTime(), row.getDeadlineDate().getTime());
            }
            var recording = workbook.getSheet("回访").getRow(1).getCell(columns(workbook, "回访").get("回访录音上传时间"));
            for (String value : List.of("2026/10/28 09:30:00", "2024-02-29", "number", "formula")) {
                recording.setBlank();
                if ("number".equals(value)) recording.setCellValue(org.apache.poi.ss.usermodel.DateUtil.getExcelDate(expected));
                else if ("formula".equals(value)) {
                    recording.setCellFormula("DATE(2026,10,28)");
                    workbook.getCreationHelper().createFormulaEvaluator().evaluateFormulaCell(recording);
                } else recording.setCellValue(value);
                imported.clear();
                equal(200, controller.importWorkbook(workbook).get("code"));
                equal(4, imported.size());
                equal(value.equals("number") || value.equals("formula") ? expected
                    : com.ruoyi.common.utils.poi.CrmExcelDates.parse(value, "回访录音上传时间"), imported.get(0).getVisitEmailFeedbackTime());
            }
            recording.setBlank();
            recording.setCellValue("2026-02-29");
            data = (Map<?, ?>) controller.importWorkbook(workbook).get("data");
            equal(1, data.get("failCount"));
            equal(true, data.get("failDetails").toString().contains("回访录音上传时间"));
            recording.setBlank();
            workbook.getSheet("巡检").getRow(1).getCell(columns(workbook, "巡检").get("完成时间")).setCellValue("2026.11.31");
            data = (Map<?, ?>) controller.importWorkbook(workbook).get("data");
            equal(3, data.get("successCount"));
            equal(1, data.get("failCount"));
            var failure = (Map<?, ?>) ((List<?>) data.get("failDetails")).get(0);
            equal(2, failure.get("row"));
            String message = failure.get("msg").toString();
            for (String detail : List.of("巡检", "第2行", "完成时间", "2026.11.31", "只有30天"))
                equal(true, message.contains(detail));
        }
    }

    private static Workbook workbook(CrmCustomerServiceDoneController controller, List<CrmCustomerServiceDone> rows,
                                     boolean template) throws Exception
    {
        var output = new ByteArrayOutputStream();
        controller.writeWorkbook(output, rows, template);
        return WorkbookFactory.create(new ByteArrayInputStream(output.toByteArray()));
    }

    private static Map<String, Integer> columns(Workbook workbook, String sheet)
    {
        Map<String, Integer> result = new HashMap<>();
        workbook.getSheet(sheet).getRow(0).forEach(cell -> result.put(cell.getStringCellValue(), cell.getColumnIndex()));
        return result;
    }

    private static CrmCustomerServiceDone record(String type)
    {
        var row = new CrmCustomerServiceDone();
        row.setServiceType(type);
        row.setCustomerName(type + "客户");
        row.setResponsible("客户经理");
        row.setFocus("历史完成");
        row.setCompletionMethod("现场");
        row.setCompletionTime(java.sql.Date.valueOf("2026-11-01"));
        row.setContact("客户对接人");
        row.setPlanYear(2026);
        row.setPlanSequence(1);
        row.setExpectedCompletionTime(java.sql.Date.valueOf(java.time.LocalDate.now(java.time.ZoneId.of("Asia/Shanghai"))));
        row.setVisitEmailContent("历史回访内容");
        row.setVisitEmailFeedbackTime(java.sql.Date.valueOf("2026-11-02"));
        return row;
    }

    private static void equal(Object expected, Object actual)
    {
        if (!Objects.equals(expected, actual)) throw new AssertionError("预期 " + expected + "，实际 " + actual);
    }
}
