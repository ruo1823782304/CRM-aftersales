package com.ruoyi.system.controller;

import java.lang.reflect.Field;
import java.math.BigDecimal;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import com.ruoyi.system.domain.CrmBusinessLead;

/** 无测试框架依赖的线索跟进模板与逐行解析测试。 */
public class CrmBusinessLeadControllerTest
{
    public static void main(String[] args) throws Exception
    {
        validatesExactHeaders();
        parsesDatesAmountsAndIntegers();
        parsesCommonDateRepresentations();
        rejectsInvalidCellWithoutAffectingOtherRows();
    }

    private static void validatesExactHeaders() throws Exception
    {
        CrmBusinessLeadController controller = new CrmBusinessLeadController();
        try (XSSFWorkbook workbook = new XSSFWorkbook())
        {
            Row row = workbook.createSheet("线索跟进").createRow(0);
            String[] headers = headers();
            for (int i = 0; i < headers.length; i++) row.createCell(i).setCellValue(headers[i]);
            controller.validateHeaderRow(row, new DataFormatter());
            row.getCell(3).setCellValue("错误表头");
            expectFailure(() -> controller.validateHeaderRow(row, new DataFormatter()), "第4列");
        }
    }

    private static void parsesDatesAmountsAndIntegers() throws Exception
    {
        CrmBusinessLeadController controller = new CrmBusinessLeadController();
        try (XSSFWorkbook workbook = new XSSFWorkbook())
        {
            Sheet sheet = workbook.createSheet("线索跟进");
            Row row = sheet.createRow(1);
            row.createCell(2).setCellValue(123.45);
            row.createCell(3).setCellValue("2026/08/07");
            row.createCell(4).setCellValue("28");
            row.createCell(22).setCellValue("客户A");
            row.createCell(41).setCellValue("张三、李四");
            row.createCell(44).setCellValue("L-001");
            CrmBusinessLead value = controller.parseRow(row, new DataFormatter());
            assertEquals(new BigDecimal("123.45"), value.getExpectedOutputAmount(), "预计产出");
            assertEquals(28, value.getCycleDays(), "时间周期");
            assertEquals("2026-08-07", value.getExpectedCompletionDate().toString(), "应完成时间");
            assertEquals("张三、李四", value.getCustomerRelationOwner(), "多人客户关系负责人");
        }
    }

    private static void parsesCommonDateRepresentations() throws Exception
    {
        CrmBusinessLeadController controller = new CrmBusinessLeadController();
        try (XSSFWorkbook workbook = new XSSFWorkbook())
        {
            Row row = workbook.createSheet("线索跟进").createRow(1);
            row.createCell(3).setCellValue("2026/8/7");
            row.createCell(6).setCellValue("2026-8-08");
            row.createCell(10).setCellValue("2026.08.09");
            row.createCell(13).setCellValue("2026年8月10日");
            row.createCell(15).setCellValue(java.sql.Date.valueOf("2026-08-11"));
            row.createCell(16).setCellValue("20260812");
            row.createCell(29).setCellValue("2026/08/13 09:30:00");
            CrmBusinessLead value = controller.parseRow(row, new DataFormatter());
            assertEquals("2026-08-07", value.getExpectedCompletionDate().toString(), "斜杠日期");
            assertEquals("2026-08-08", value.getExpectedChangeDate().toString(), "短月份日期");
            assertEquals("2026-08-09", value.getStakeDate().toString(), "点分隔日期");
            assertEquals("2026-08-10", value.getReturnDate().toString(), "中文日期");
            assertEquals("2026-08-11", value.getFiveStakeDate().toString(), "Excel原生日期");
            assertEquals("2026-08-12", value.getFiveStakeReviewDate().toString(), "紧凑日期");
            assertEquals("2026-08-13", value.getRegistrationDate().toString(), "带时间日期");
        }
    }

    private static void rejectsInvalidCellWithoutAffectingOtherRows() throws Exception
    {
        CrmBusinessLeadController controller = new CrmBusinessLeadController();
        try (XSSFWorkbook workbook = new XSSFWorkbook())
        {
            Sheet sheet = workbook.createSheet("线索跟进");
            Row bad = sheet.createRow(1);
            bad.createCell(3).setCellValue("不是日期");
            Row good = sheet.createRow(2);
            good.createCell(3).setCellValue("2026-08-08");
            expectFailure(() -> controller.parseRow(bad, new DataFormatter()), "有效日期");
            CrmBusinessLead parsed = controller.parseRow(good, new DataFormatter());
            assertEquals("2026-08-08", parsed.getExpectedCompletionDate().toString(), "后续正确行仍可解析");
        }
    }

    private static String[] headers() throws Exception
    {
        Field field = CrmBusinessLeadController.class.getDeclaredField("HEADERS");
        field.setAccessible(true);
        return ((String[]) field.get(null)).clone();
    }

    private static void expectFailure(Runnable action, String message)
    {
        try
        {
            action.run();
            throw new AssertionError("预期失败：" + message);
        }
        catch (IllegalArgumentException e)
        {
            if (e.getMessage() == null || !e.getMessage().contains(message))
                throw new AssertionError("预期包含“" + message + "”，实际为：" + e.getMessage());
        }
    }

    private static void assertEquals(Object expected, Object actual, String label)
    {
        if (expected == null ? actual != null : !expected.equals(actual))
            throw new AssertionError(label + "预期=" + expected + "，实际=" + actual);
    }
}
