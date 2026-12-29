package com.ruoyi.system.utils;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import com.alibaba.fastjson2.JSON;
import com.ruoyi.system.domain.vo.CrmFieldMaintenance.Field;
import com.ruoyi.system.domain.vo.CrmFieldMaintenance.Table;
import org.apache.poi.ss.usermodel.*;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.apache.poi.xssf.streaming.SXSSFWorkbook;

/** In-memory xlsx roundtrip, including streamed rows; never connects to a database. */
public class CrmExcelReadOnlyColorTest
{
    public static void main(String[] args) throws Exception
    {
        try (var workbook = new XSSFWorkbook()) { verify(workbook); }
        var stream = new SXSSFWorkbook(1);
        try { verify(stream); } finally { stream.dispose(); stream.close(); }
        List<Table> tables = JSON.parseArray(Files.readString(Path.of(
            "RuoYi-Vue-master/ruoyi-system/src/main/resources/crm/field-maintenance-catalog.json")), Table.class);
        check(field(tables, "businessLead", "cycleDays").excelReadOnly, "Computed cycle must be gray");
        check(field(tables, "businessLead", "expectedCompletionDate").excelReadOnly, "Computed date must be gray");
        check(field(tables, "issue", "retainDays").excelReadOnly, "Issue retained days must be gray");
        check(!field(tables, "issue", "cause").excelReadOnly, "Editable issue field must stay writable-looking");
        check(field(tables, "invoice", "customerName").excelEditableRoles.contains("admin"), "Administrator exceptions retained");
        check(!field(tables, "invoice", "customerName").excelEditableRoles.contains("staff"), "Staff protected columns remain gray");
        System.out.println("PASS: populated-row borders and readonly gray in normal/streaming xlsx, clean unused rows, zero/false, retained date/import formats and role exceptions.");
    }

    private static void verify(Workbook workbook) throws Exception
    {
        Sheet sheet = workbook.createSheet("业务数据");
        Row header = sheet.createRow(0);
        header.createCell(0).setCellValue("计算日期");
        header.createCell(1).setCellValue("可填写内容");
        header.createCell(2).setCellValue("记录中的空白字段");
        CellStyle date = workbook.createCellStyle();
        date.setDataFormat(workbook.createDataFormat().getFormat("yyyy-mm-dd"));
        Field calculated = new Field();
        calculated.label = "计算日期"; calculated.type = "DATE"; calculated.storage = "DATE";
        calculated.excelReadOnly = true;
        Field editable = new Field(); editable.label = "可填写内容";
        // ExcelUtil publishes its hook after headers and before streaming data.
        if (workbook instanceof SXSSFWorkbook)
            CrmFieldWorkbookRules.apply(workbook, List.of(calculated, editable));
        Row first = sheet.createRow(1);
        first.createCell(0).setCellValue(java.sql.Date.valueOf("2026-12-04"));
        first.getCell(0).setCellStyle(date);
        first.createCell(1).setCellValue("保留原值");
        // With a one-row window, subsequent rows flush earlier data to disk.
        sheet.createRow(2).createCell(0).setCellStyle(date);
        if (!(workbook instanceof SXSSFWorkbook))
            CrmFieldWorkbookRules.apply(workbook, List.of(calculated, editable));
        sheet.createRow(3).createCell(0).setCellStyle(date);
        sheet.getRow(3).createCell(1).setCellValue(0);
        sheet.createRow(4).createCell(0).setCellStyle(date);
        sheet.getRow(4).createCell(1).setCellValue(false);
        var output = new ByteArrayOutputStream(); workbook.write(output);
        try (var read = new XSSFWorkbook(new ByteArrayInputStream(output.toByteArray())))
        {
            Sheet data = read.getSheetAt(0);
            check(formatsAt(read, 2, 0).isEmpty(), "Empty styled row must not be gray or bordered");
            check(formatsAt(read, 1000, 0).isEmpty(), "Unused worksheet area must remain unshaded");
            var cf = data.getSheetConditionalFormatting();
            check(cf.getNumConditionalFormattings() == 2, "One shared row-border rule and one readonly-column rule");
            for (int row : new int[]{1, 3, 4})
            {
                var readonlyFormats = formatsAt(read, row, 0);
                check(readonlyFormats.stream().anyMatch(rule -> rule.getPatternFormatting() != null
                    && rule.getPatternFormatting().getFillForegroundColor() == IndexedColors.GREY_25_PERCENT.getIndex()),
                    "Readonly blank cell in a populated record must be gray, including zero/false records");
                check(readonlyFormats.stream().anyMatch(CrmExcelReadOnlyColorTest::hasFullBorder), "Data row needs all four borders");
                check(formatsAt(read, row, 2).stream().anyMatch(CrmExcelReadOnlyColorTest::hasFullBorder),
                    "Empty cells within populated rows also need borders");
                check(formatsAt(read, row, 2).stream().noneMatch(rule -> rule.getPatternFormatting() != null),
                    "Editable cells must not inherit readonly gray");
            }
            check(data.getRow(0).getCell(0).getStringCellValue().equals("计算日期"), "Header must not change");
            check(data.getRow(1).getCell(0).getCellType() == CellType.NUMERIC, "Date remains native numeric");
            check(data.getRow(1).getCell(1).getStringCellValue().equals("保留原值"), "Editable value must not change");
            check(!data.getProtect(), "Advisory shading must not lock the sheet");
            for (int row : new int[]{1, 2, 3, 4})
                check("yyyy-mm-dd".equals(data.getRow(row).getCell(0).getCellStyle().getDataFormatString()), "Date format lost");
            data.getRow(2).getCell(0).setCellValue("2024/2/29 14:30");
            check(formatsAt(read, 2, 0).stream().anyMatch(rule -> rule.getPatternFormatting() != null),
                "Filling a previously empty row must activate readonly gray");
            check(com.ruoyi.common.utils.poi.CrmExcelDates.read(data.getRow(2).getCell(0), "计算日期") != null,
                "Gray blank date must still accept later fill/import");
        }
    }

    private static List<ConditionalFormattingRule> formatsAt(XSSFWorkbook workbook, int row, int column)
    {
        var sheet = workbook.getSheetAt(0);
        var parsing = org.apache.poi.xssf.usermodel.XSSFEvaluationWorkbook.create(workbook);
        var provider = (org.apache.poi.ss.formula.WorkbookEvaluatorProvider) workbook.getCreationHelper().createFormulaEvaluator();
        var matched = new java.util.ArrayList<ConditionalFormattingRule>();
        var formatting = sheet.getSheetConditionalFormatting();
        for (int i = 0; i < formatting.getNumConditionalFormattings(); i++)
        {
            var entry = formatting.getConditionalFormattingAt(i);
            for (var region : entry.getFormattingRanges())
            {
                if (!region.isInRange(row, column)) continue;
                for (int j = 0; j < entry.getNumberOfRules(); j++)
                {
                    var rule = entry.getRule(j);
                    // POI's CF evaluator shifts single-cell references only. Use its formula copier
                    // for Excel's relative range semantics, then evaluate the actual saved rule.
                    var tokens = org.apache.poi.ss.formula.FormulaParser.parse(rule.getFormula1(), parsing,
                        org.apache.poi.ss.formula.FormulaType.CELL, 0);
                    if (row != region.getFirstRow()) org.apache.poi.ss.formula.FormulaShifter.createForRowCopy(0, sheet.getSheetName(),
                        region.getFirstRow(), region.getFirstRow(), row - region.getFirstRow(), workbook.getSpreadsheetVersion()).adjustFormula(tokens, 0);
                    if (column != region.getFirstColumn()) org.apache.poi.ss.formula.FormulaShifter.createForColumnCopy(0, sheet.getSheetName(),
                        region.getFirstColumn(), region.getFirstColumn(), column - region.getFirstColumn(), workbook.getSpreadsheetVersion()).adjustFormula(tokens, 0);
                    String formula = org.apache.poi.ss.formula.FormulaRenderer.toFormulaString(parsing, tokens);
                    var result = provider._getWorkbookEvaluator().evaluate(formula,
                        new org.apache.poi.ss.util.CellReference(sheet.getSheetName(), row, column, false, false));
                    check(result instanceof org.apache.poi.ss.formula.eval.BoolEval, "Conditional rule must evaluate to a boolean");
                    if (((org.apache.poi.ss.formula.eval.BoolEval) result).getBooleanValue()) matched.add(rule);
                }
            }
        }
        return matched;
    }

    private static boolean hasFullBorder(ConditionalFormattingRule rule)
    {
        var border = rule.getBorderFormatting();
        return border != null && border.getBorderTop() == BorderStyle.THIN && border.getBorderBottom() == BorderStyle.THIN
            && border.getBorderLeft() == BorderStyle.THIN && border.getBorderRight() == BorderStyle.THIN;
    }

    private static Field field(List<Table> tables, String table, String key)
    {
        return tables.stream().filter(t -> t.key.equals(table)).findFirst().orElseThrow().fields.stream()
            .filter(f -> f.key.equals(key)).findFirst().orElseThrow();
    }
    private static void check(boolean value, String message) { if (!value) throw new AssertionError(message); }
}
