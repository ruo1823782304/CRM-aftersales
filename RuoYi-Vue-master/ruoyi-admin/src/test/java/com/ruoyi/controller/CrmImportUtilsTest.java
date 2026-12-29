package com.ruoyi.system.controller;

import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.FormulaEvaluator;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;

/** 无测试框架依赖的 Excel 文本读取与日期校验测试，直接运行 main。 */
public class CrmImportUtilsTest
{
    public static void main(String[] args) throws Exception
    {
        amountFormulas();
        try (XSSFWorkbook workbook = new XSSFWorkbook())
        {
            Sheet sheet = workbook.createSheet();
            Row row = sheet.createRow(0);
            row.createCell(0).setCellValue(8);
            Cell formula = row.createCell(1);
            formula.setCellFormula("A1&\"天\"");
            FormulaEvaluator evaluator = workbook.getCreationHelper().createFormulaEvaluator();

            String actual = CrmImportUtils.cellText(formula, evaluator);
            if (!"8天".equals(actual))
            {
                throw new AssertionError("公式单元格应导入计算结果，实际为: " + actual);
            }
            Cell date = row.createCell(2);
            expectDateError(date, "2026/11/31", "2026年11月只有30天");
            expectDateError(date, "2026-11-31", "2026年11月只有30天");
            expectDateError(date, "2026-11-31 12:30:00", "2026年11月只有30天");
            expectDateError(date, "2026/02/29", "2026年2月只有28天");
            expectDateError(date, "2028/02/30", "2028年2月只有29天");
            expectDateError(date, "2026/13/01", "月份应为1至12月");
            expectDateError(date, "2026/00/01", "月份应为1至12月");
            expectDateError(date, "2026/11/00", "日期应为1至30日");
            expectDateError(date, "2026.11.31", "日期不存在");
            expectDateError(date, "2026年11月31日", "日期不存在");
            expectDateError(date, "不是日期", "日期格式不正确");
            expectDateError(date, "2026-11-30乱码", "日期格式不正确");
            expectDateError(date, "2026-11-30 25:30", "日期格式不正确");
            for (String value : new String[]{"2026/11/30", "2026-11-30", "2028/2/29", "2026-11-30 12:30:00",
                    "2026/11/30 12:30", "2026.11.30", "2026年11月30日", "2026-11-30T12:30:00",
                    "2026-10-28", "2026-12-31", "20261028", "2026 10 28", "2026 / 10 / 28",
                    "２０２６－１０－２８", "2026．10．28", "2026-10-28 00:00:00.000"})
            {
                date.setCellValue(value);
                if (CrmImportUtils.cellDate(date, "签署日期") == null)
                    throw new AssertionError("有效日期不应为空: " + value);
            }
            date.setCellValue("");
            if (CrmImportUtils.cellDate(date, "签署日期") != null
                    || CrmImportUtils.cellDate(null, "签署日期") != null)
                throw new AssertionError("未填写的日期应返回 null");
            java.util.Date expected = java.sql.Date.valueOf("2026-10-28");
            date.setCellValue(org.apache.poi.ss.usermodel.DateUtil.getExcelDate(expected));
            assertDate(expected, CrmImportUtils.cellDate(date, "完成时间"));
            date.setCellValue(20261028);
            assertDate(expected, CrmImportUtils.cellDate(date, "完成时间"));
            for (String expression : new String[] { "DATE(2026,10,28)", "\"2026.10.28\"" })
            {
                date.setCellFormula(expression);
                evaluator.evaluateFormulaCell(date);
                assertDate(expected, CrmImportUtils.cellDate(date, "完成时间"));
            }
            date.setBlank();
            if (CrmImportUtils.cellDate(date, "完成时间") != null) throw new AssertionError("空单元格不能报日期错误");
            workbook.getCTWorkbook().getWorkbookPr().setDate1904(true);
            date.setCellValue(org.apache.poi.ss.usermodel.DateUtil.getExcelDate(expected, true));
            assertDate(expected, CrmImportUtils.cellDate(date, "完成时间"));
            date.setCellValue(4000000);
            try { CrmImportUtils.cellDate(date, "完成时间"); throw new AssertionError("超出Excel日期范围必须拒绝"); }
            catch (IllegalArgumentException error) {
                if (!error.getMessage().contains("第1行") || !error.getMessage().contains("完成时间") || !error.getMessage().contains("4000000"))
                    throw new AssertionError("错误应包含行号、字段及原值：" + error.getMessage());
            }
        }
        System.out.println("Import date checks passed: date text, separators, Excel serials, formulas, 1904 workbooks and precise errors.");
    }

    private static void amountFormulas() throws Exception
    {
        for (org.apache.poi.ss.usermodel.Workbook workbook : java.util.List.of(new XSSFWorkbook(), new org.apache.poi.hssf.usermodel.HSSFWorkbook())) try (workbook) {
            Row row = workbook.createSheet().createRow(0);
            row.createCell(0).setCellValue(100.10);
            Cell cell = row.createCell(1);
            var style = workbook.createCellStyle();
            style.setDataFormat(workbook.createDataFormat().getFormat("#,##0"));
            cell.setCellStyle(style);
            for (String expression : new String[]{"A1+0.20", "SUM(A1,0.20)", "IF(A1>0,100.30,0)", "\"100.30\"", "\"1,000.30\"", "\"\""}) {
                cell.setCellFormula(expression);
                java.math.BigDecimal actual = CrmImportUtils.cellDecimal(cell, "金额");
                java.math.BigDecimal expected = expression.equals("\"\"") ? null
                    : new java.math.BigDecimal(expression.equals("\"1,000.30\"") ? "1000.30" : "100.30");
                if (expected == null ? actual != null : actual == null || expected.compareTo(actual) != 0)
                    throw new AssertionError(expression + " 公式金额读取错误：" + actual);
                if (cell.getCellType() != org.apache.poi.ss.usermodel.CellType.FORMULA)
                    throw new AssertionError("读取不能移除原公式");
            }
            cell.setCellFormula("A1");
            workbook.getCreationHelper().createFormulaEvaluator().evaluateFormulaCell(cell);
            row.getCell(0).setCellValue(200.30);
            if (CrmImportUtils.cellDecimal(cell, "金额").compareTo(new java.math.BigDecimal("200.30")) != 0)
                throw new AssertionError("不能读取过期公式缓存");
            for (String expression : new String[]{"1/0", "TRUE()", "\"非数字\""}) {
                cell.setCellFormula(expression);
                try { CrmImportUtils.cellDecimal(cell, "金额"); }
                catch (IllegalArgumentException e) {
                    if (!e.getMessage().contains("金额")) throw new AssertionError(e);
                    continue;
                }
                throw new AssertionError("无效金额公式必须拒绝：" + expression);
            }
        }
        System.out.println("PASS: XLS/XLSX amount formulas, numeric/text/blank results, full precision, stale cache and invalid results");
    }

    private static void assertDate(java.util.Date expected, java.util.Date actual)
    {
        java.time.ZoneId zone = java.time.ZoneId.of("Asia/Shanghai");
        if (!java.time.Instant.ofEpochMilli(expected.getTime()).atZone(zone).toLocalDate()
            .equals(java.time.Instant.ofEpochMilli(actual.getTime()).atZone(zone).toLocalDate()))
            throw new AssertionError("日期识别错误：" + actual);
    }

    private static void expectDateError(Cell cell, String value, String expected)
    {
        cell.setCellValue(value);
        try
        {
            CrmImportUtils.cellDate(cell, "签署日期");
        }
        catch (IllegalArgumentException e)
        {
            String message = CrmImportUtils.toFriendlyImportMsg(e);
            if (message.contains("第1行") && message.contains("签署日期") && message.contains(value) && message.contains(expected)) return;
            throw new AssertionError("日期错误提示不正确: " + message);
        }
        throw new AssertionError("无效日期应拒绝导入: " + value);
    }
}
