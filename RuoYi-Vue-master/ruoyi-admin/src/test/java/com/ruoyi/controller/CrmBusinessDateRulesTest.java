package com.ruoyi.system.controller;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.lang.reflect.Method;
import java.time.LocalDateTime;
import java.util.Date;
import java.util.List;
import java.util.Map;
import org.apache.poi.ss.usermodel.*;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import com.ruoyi.common.annotation.Excel;
import com.ruoyi.common.utils.poi.CrmExcelDates;
import com.ruoyi.common.utils.poi.ExcelUtil;

/** 直接运行 main；业务日期共用入口及导出→修改→回读回归，不连接数据库。 */
public class CrmBusinessDateRulesTest
{
    public static class Sample
    {
        @Excel(name = "业务日期", dateFormat = "yyyy-MM-dd")
        private Date date;
        @Excel(name = "字符串日期", dateFormat = "yyyy-MM-dd")
        private String textDate;
        public Date getDate() { return date; }
        public void setDate(Date value) { date = value; }
        public String getTextDate() { return textDate; }
        public void setTextDate(String value) { textDate = value; }
    }

    public static void main(String[] args) throws Exception
    {
        Date expected = Date.from(LocalDateTime.of(2026, 10, 28, 14, 35).atZone(CrmExcelDates.ZONE).toInstant());
        for (String text : List.of("2026-10-28 14:35", "2026/10/28 14:35", "2026.10.28 14:35:00",
            "2026年10月28日 14:35", "２０２６－１０－２８ １４：３５", "2026-10-28T14:35:00"))
        {
            equal(expected.getTime(), CrmExcelDates.parse(text, "业务日期").getTime());
            equal("2026-10-28", CrmExcelDates.format(CrmExcelDates.parse(text, "业务日期")));
        }
        equal(expected.getTime() + 100, CrmExcelDates.parse("2026-10-28 14:35:00.1", "业务日期").getTime());
        equal(expected.getTime() + 123, CrmExcelDates.parse("2026-10-28 14:35:00.123456", "业务日期").getTime());
        checksControllerEntrypoints();
        Sample populated = new Sample(); populated.setDate(expected); populated.setTextDate("2026.10.28 14:35");
        ExcelUtil<Sample> util = new ExcelUtil<>(Sample.class);
        util.init(List.of(populated, new Sample()), "日期回归", "", Excel.Type.EXPORT);
        util.writeSheet();
        var field = ExcelUtil.class.getDeclaredField("wb"); field.setAccessible(true);
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (Workbook workbook = (Workbook) field.get(util)) { workbook.write(bytes); }
        try (Workbook workbook = WorkbookFactory.create(new ByteArrayInputStream(bytes.toByteArray())))
        {
            Sheet sheet = workbook.getSheetAt(0);
            equal("yyyy-MM-dd", sheet.getColumnStyle(0).getDataFormatString());
            for (int row = 1; row <= 2; row++)
                equal("yyyy-MM-dd", sheet.getRow(row).getCell(0).getCellStyle().getDataFormatString());
            equal("2026-10-28", new DataFormatter().formatCellValue(sheet.getRow(1).getCell(0)));
            equal(CellType.NUMERIC, sheet.getRow(1).getCell(1).getCellType());
            equal("2026-10-28", new DataFormatter().formatCellValue(sheet.getRow(1).getCell(1)));
            // 原来为空的格子改为文本+时分，且用户粘贴时将样式改成常规，仍须能回读。
            Cell edited = sheet.getRow(2).getCell(0);
            edited.setCellStyle(workbook.getCellStyleAt(0));
            edited.setCellValue("2026.10.28 14:35");
            bytes.reset(); workbook.write(bytes);
        }
        List<Sample> imported = new ExcelUtil<>(Sample.class).importExcel(new ByteArrayInputStream(bytes.toByteArray()));
        equal(2, imported.size());
        for (Sample row : imported) equal(expected.getTime(), row.getDate().getTime());
        equal("2026-10-28", imported.get(0).getTextDate());
        try (Workbook workbook = new XSSFWorkbook())
        {
            Sheet sheet = workbook.createSheet("日期");
            sheet.createRow(0).createCell(0).setCellValue("业务日期");
            sheet.getRow(0).createCell(1).setCellValue("金额");
            sheet.createRow(1).createCell(0).setCellValue("2026/10/28 14:35");
            sheet.createRow(2).createCell(0);
            CrmExcelDates.styleColumn(sheet, 0, 0);
            equal(CellType.NUMERIC, sheet.getRow(1).getCell(0).getCellType());
            equal("2026-10-28", new DataFormatter().formatCellValue(sheet.getRow(1).getCell(0)));
            equal("yyyy-mm-dd", sheet.getColumnStyle(0).getDataFormatString());
            equal("yyyy-mm-dd", sheet.getRow(2).getCell(0).getCellStyle().getDataFormatString());
            equal("General", sheet.getColumnStyle(1).getDataFormatString());
        }
        System.out.println("Business date rules passed: shared controllers, time precision, native exports, blank cells and edited-file imports.");
    }

    private static void checksControllerEntrypoints() throws Exception
    {
        try (Workbook workbook = new XSSFWorkbook())
        {
            Row row = workbook.createSheet("导入").createRow(2);
            Cell cell = row.createCell(0); cell.setCellValue("2026.10.28 14:35");
            Class<?>[] common = { Row.class, int.class, String.class };
            for (String[] entry : new String[][] {
                {"CrmIssueController", "getCellDate"}, {"CrmPatchController", "getCellDate"},
                {"CrmMojiadiController", "getDateByCol"}, {"CrmBidInfoController", "optionalDate"},
                {"CrmProjectForecastController", "cellDate"} })
                invoke(entry[0], entry[1], common, row, 0, "业务日期");
            invoke("CrmBusinessLeadController", "date", new Class<?>[] { Row.class, int.class, DataFormatter.class, String.class }, row, 0, new DataFormatter(), "业务日期");
            invoke("CrmBidInfoController", "date", common, row, 0, "业务日期");
            invoke("CrmProjectHandoverController", "getDateByHeaders", new Class<?>[] { Row.class, Map.class, String[].class }, row, Map.of("业务日期", 0), new String[] { "业务日期" });
            invoke("CrmDispatchController", "getDate", new Class<?>[] { Row.class, Map.class, String.class }, row, Map.of("业务日期", 0), "业务日期");
        }
    }

    private static void invoke(String controller, String name, Class<?>[] types, Object... arguments) throws Exception
    {
        Class<?> target = Class.forName("com.ruoyi.system.controller." + controller);
        Method method = target.getDeclaredMethod(name, types); method.setAccessible(true);
        Date value = (Date) method.invoke(target.getConstructor().newInstance(), arguments);
        equal("2026-10-28", CrmExcelDates.format(value));
    }

    private static void equal(Object expected, Object actual)
    {
        if (!java.util.Objects.equals(expected, actual)) throw new AssertionError(expected + " != " + actual);
    }
}
