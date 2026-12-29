package com.ruoyi.system.utils;

import java.util.ArrayList;
import java.util.List;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.BorderStyle;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.DataValidation;
import org.apache.poi.ss.usermodel.DataValidationConstraint;
import org.apache.poi.ss.usermodel.DataValidationHelper;
import org.apache.poi.ss.usermodel.Name;
import org.apache.poi.ss.usermodel.IndexedColors;
import org.apache.poi.ss.usermodel.PatternFormatting;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.ss.util.CellRangeAddressList;
import org.apache.poi.ss.util.CellReference;
import org.apache.poi.xssf.usermodel.XSSFSheet;
import org.apache.poi.xssf.streaming.SXSSFSheet;
import org.apache.poi.xssf.streaming.SXSSFWorkbook;
import com.ruoyi.system.domain.vo.CrmFieldMaintenance.Field;
import com.ruoyi.system.domain.vo.CrmFieldMaintenance.Rule;

/** 应用页面枚举和有效字段规则；按字段标识替换表头，不修改列序或业务数据单元格。 */
public final class CrmFieldWorkbookRules
{
    private CrmFieldWorkbookRules() {}

    public static void apply(Workbook workbook, List<Field> fields)
    {
        apply(workbook, fields, null);
    }

    public static void apply(Workbook workbook, List<Field> fields, Sheet onlySheet)
    {
        if (fields.isEmpty()) return;
        List<Sheet> originals = new ArrayList<>();
        for (int i = 0; i < workbook.getNumberOfSheets(); i++)
            if (!workbook.isSheetHidden(i) && !workbook.isSheetVeryHidden(i)
                && (onlySheet == null || onlySheet == workbook.getSheetAt(i))) originals.add(workbook.getSheetAt(i));
        int optionColumn = 0;
        DataFormatter formatter = new DataFormatter();
        for (Sheet sheet : originals)
        {
            if (sheet.getSheetName().contains("说明"))
            {
                updateGuide(sheet, fields, formatter);
                continue;
            }
            java.util.Set<Integer> borderedHeaders = new java.util.HashSet<>();
            for (Field field : fields)
            {
                if (!field.sheetNames.isEmpty() && field.sheetNames.stream().noneMatch(sheet.getSheetName()::contains)) continue;
                int headerRow = -1;
                int column = -1;
                for (int rowNumber = 0; rowNumber <= Math.min(10, sheet.getLastRowNum()) && column < 0; rowNumber++)
                {
                    Row row = sheet.getRow(rowNumber);
                    if (row == null) continue;
                    for (Cell cell : row)
                        if (matches(field, formatter.formatCellValue(cell)))
                        { headerRow = rowNumber; column = cell.getColumnIndex(); break; }
                }
                if (column < 0) continue;
                sheet.getRow(headerRow).getCell(column).setCellValue(field.label);
                if (borderedHeaders.add(headerRow)) borderDataRows(sheet, headerRow);
                if (field.excelReadOnly) shadeReadOnlyColumn(sheet, column, headerRow);
                if ("DATE".equals(field.storage) || "DATE".equals(field.type)
                    || field.configured != null && "DATE".equals(field.configured.type))
                    com.ruoyi.common.utils.poi.CrmExcelDates.styleColumn(sheet, column, headerRow);
                else if ("TEXT".equals(field.storage) && !"AMOUNT".equals(field.type)
                    && (field.configured == null || !"AMOUNT".equals(field.configured.type)))
                    com.ruoyi.common.utils.poi.ExcelUtil.styleColumn(sheet, column, headerRow,
                        field.excelLabels.stream().anyMatch(label -> "@".equals(com.ruoyi.common.utils.poi.ExcelUtil.textFormat(label)))
                            ? "@" : com.ruoyi.common.utils.poi.ExcelUtil.textFormat(field.label));
                else if ("AMOUNT".equals(field.storage) || "AMOUNT".equals(field.type)
                    || field.configured != null && "AMOUNT".equals(field.configured.type))
                    com.ruoyi.common.utils.poi.ExcelUtil.styleColumn(sheet, column, headerRow,
                        field.scale == 0 ? "0" : "0." + "0".repeat(field.scale));
                else if ("INTEGER".equals(field.storage) && !"ENUM".equals(field.type))
                    com.ruoyi.common.utils.poi.ExcelUtil.styleColumn(sheet, column, headerRow, "0");
                // 空枚举没有合法下拉范围；保留导出注解已有的选项。
                if (field.configured == null || "ENUM".equals(field.configured.type) && field.configured.options.isEmpty()) continue;
                removeColumnValidation(sheet, column);
                Rule rule = field.configured;
                DataValidationHelper helper = sheet.getDataValidationHelper();
                DataValidationConstraint constraint;
                String reference = CellReference.convertNumToColString(column) + (headerRow + 2);
                if ("ENUM".equals(rule.type))
                {
                    Sheet lookup;
                    {
                        String name = "_CRM_FIELD_OPTIONS";
                        int suffix = 0;
                        while (workbook.getSheet(name) != null) name = "_CRM_FIELD_OPTIONS_" + (++suffix);
                        lookup = workbook.createSheet(name);
                        workbook.setSheetHidden(workbook.getSheetIndex(lookup), true);
                    }
                    for (int i = 0; i < rule.options.size(); i++)
                    {
                        Row row = lookup.getRow(i);
                        if (row == null) row = lookup.createRow(i);
                        row.createCell(0).setCellValue(rule.options.get(i).value);
                    }
                    String rangeName = "CRM_FIELD_OPTIONS_" + optionColumn;
                    int suffix = 0;
                    while (workbook.getName(rangeName) != null) rangeName = "CRM_FIELD_OPTIONS_" + optionColumn + "_" + (++suffix);
                    Name range = workbook.createName();
                    range.setNameName(rangeName);
                    optionColumn++;
                    String letter = "A";
                    range.setRefersToFormula("'" + lookup.getSheetName() + "'!$" + letter + "$1:$" + letter + "$" + rule.options.size());
                    constraint = helper.createFormulaListConstraint(rangeName);
                }
                else
                {
                    String formula;
                    if ("AMOUNT".equals(rule.type))
                    {
                        formula = "IFERROR(AND(ISNUMBER(--" + reference + "),ROUND(--" + reference + "," + field.scale + ")=--" + reference + "),FALSE)";
                    }
                    else if ("DATE".equals(rule.type)) formula = "OR(ISNUMBER(" + reference
                        + "),AND(ISTEXT(" + reference + "),LEN(TRIM(" + reference + "))>0))";
                    else formula = "LEN(TRIM(" + reference + "))>0";
                    if (!rule.required) formula = "OR(ISBLANK(" + reference + ")," + ("NONE".equals(rule.type) ? "TRUE" : formula) + ")";
                    constraint = helper.createCustomConstraint(formula);
                }
                int lastRow = sheet instanceof XSSFSheet || sheet instanceof SXSSFSheet ? 1048575 : 65535;
                DataValidation validation = helper.createValidation(constraint, new CellRangeAddressList(headerRow + 1, lastRow, column, column));
                validation.setEmptyCellAllowed(!rule.required);
                if ("ENUM".equals(rule.type)) validation.setSuppressDropDownArrow(true);
                validation.setShowErrorBox(true);
                validation.setErrorStyle(DataValidation.ErrorStyle.STOP);
                validation.createErrorBox("字段填写要求", truncate(description(field), 240));
                validation.setShowPromptBox(true);
                validation.createPromptBox("字段填写要求", truncate(description(field), 240));
                sheet.addValidationData(validation);
                if ("DATE".equals(rule.type) || "AMOUNT".equals(rule.type))
                {
                    CellStyle style = workbook.createCellStyle();
                    style.cloneStyleFrom(sheet.getColumnStyle(column) == null ? workbook.getCellStyleAt(0) : sheet.getColumnStyle(column));
                    style.setDataFormat(workbook.createDataFormat().getFormat("DATE".equals(rule.type)
                        ? com.ruoyi.common.utils.poi.CrmExcelDates.EXCEL_FORMAT : field.scale == 0 ? "0" : "0." + "0".repeat(field.scale)));
                    sheet.setDefaultColumnStyle(column, style);
                }
            }
        }
    }

    /** 仅记录所在行的只读单元格铺灰；空白区域不着色，兼容尚未写入的流式行。 */
    public static void shadeReadOnlyColumn(Sheet sheet, int column, int headerRow)
    {
        var formatting = sheet.getSheetConditionalFormatting();
        var rule = formatting.createConditionalFormattingRule(dataRowFormula(sheet, headerRow));
        var fill = rule.createPatternFormatting();
        fill.setFillForegroundColor(IndexedColors.GREY_25_PERCENT.getIndex());
        fill.setFillBackgroundColor(IndexedColors.GREY_25_PERCENT.getIndex());
        fill.setFillPattern(PatternFormatting.SOLID_FOREGROUND);
        int lastRow = sheet.getWorkbook().getSpreadsheetVersion().getLastRowIndex();
        formatting.addConditionalFormatting(new CellRangeAddress[] {
            new CellRangeAddress(headerRow + 1, lastRow, column, column)
        }, rule);
    }

    /** 有内容的记录行统一补齐细框线，包含该行暂未填写的单元格。 */
    public static void borderDataRows(Sheet sheet, int headerRow)
    {
        var formatting = sheet.getSheetConditionalFormatting();
        var rule = formatting.createConditionalFormattingRule(dataRowFormula(sheet, headerRow));
        var border = rule.createBorderFormatting();
        border.setBorderTop(BorderStyle.THIN);
        border.setBorderBottom(BorderStyle.THIN);
        border.setBorderLeft(BorderStyle.THIN);
        border.setBorderRight(BorderStyle.THIN);
        border.setTopBorderColor(IndexedColors.GREY_50_PERCENT.getIndex());
        border.setBottomBorderColor(IndexedColors.GREY_50_PERCENT.getIndex());
        border.setLeftBorderColor(IndexedColors.GREY_50_PERCENT.getIndex());
        border.setRightBorderColor(IndexedColors.GREY_50_PERCENT.getIndex());
        Row header = sheet.getRow(headerRow);
        formatting.addConditionalFormatting(new CellRangeAddress[] {
            new CellRangeAddress(headerRow + 1, sheet.getWorkbook().getSpreadsheetVersion().getLastRowIndex(),
                header.getFirstCellNum(), header.getLastCellNum() - 1)
        }, rule);
    }

    private static String dataRowFormula(Sheet sheet, int headerRow)
    {
        Row header = sheet.getRow(headerRow);
        String first = CellReference.convertNumToColString(header.getFirstCellNum());
        String last = CellReference.convertNumToColString(header.getLastCellNum() - 1);
        int row = headerRow + 2;
        return "COUNTA($" + first + row + ":$" + last + row + ")>0";
    }

    /** 先还原标准名称，再由各模块校验必需表头；不使用位置匹配。 */
    public static void normalizeImport(Workbook workbook, List<Field> fields)
    {
        DataFormatter formatter = new DataFormatter();
        java.util.Map<String, String> aliases = new java.util.HashMap<>();
        for (Field field : fields)
        {
            String canonical = field.excelLabels.isEmpty() ? field.label : field.excelLabels.get(0);
            aliases.put(field.label.replaceAll("\\s+", ""), canonical);
        }
        for (Sheet sheet : workbook)
        {
            if (workbook.isSheetHidden(workbook.getSheetIndex(sheet)) || sheet.getSheetName().contains("说明")) continue;
            Row header = sheet.getRow(0);
            if (header == null) continue;
            java.util.Set<String> seen = new java.util.HashSet<>();
            for (Cell cell : header)
            {
                String raw = formatter.formatCellValue(cell);
                String label = raw.trim();
                if (label.isEmpty()) continue;
                String canonical = aliases.getOrDefault(label.replaceAll("\\s+", ""), label);
                if (!seen.add(canonical)) throw new IllegalArgumentException("导入表头重复，请下载最新模板");
                if (!canonical.equals(raw))
                {
                    // 流式导出的 inlineStr 必须先清空，否则 POI 仍会读到原来的内联文本。
                    cell.setBlank();
                    cell.setCellValue(canonical);
                }
            }
        }
    }

    private static boolean matches(Field field, String header)
    {
        String normalized = header.replaceAll("\\s+", "");
        if (field.label.replaceAll("\\s+", "").equals(normalized)) return true;
        return field.excelLabels.stream().anyMatch(label -> label.replaceAll("\\s+", "").equals(normalized));
    }

    private static void removeColumnValidation(Sheet sheet, int column)
    {
        XSSFSheet xssf;
        if (sheet instanceof XSSFSheet direct) xssf = direct;
        else if (sheet instanceof SXSSFSheet && sheet.getWorkbook() instanceof SXSSFWorkbook streaming)
            xssf = streaming.getXSSFWorkbook().getSheet(sheet.getSheetName());
        else throw new IllegalArgumentException("已配置字段仅支持 xlsx 工作簿");
        var validations = xssf.getCTWorksheet().getDataValidations();
        if (validations == null) return;
        var iterator = validations.getDataValidationList().iterator();
        while (iterator.hasNext())
        {
            var validation = iterator.next();
            List<String> retained = new ArrayList<>();
            for (Object raw : validation.getSqref())
                for (String address : raw.toString().split("\\s+"))
                {
                    CellRangeAddress range = CellRangeAddress.valueOf(address);
                    if (column < range.getFirstColumn() || column > range.getLastColumn()) retained.add(address);
                    else
                    {
                        if (range.getFirstColumn() < column) retained.add(new CellRangeAddress(range.getFirstRow(), range.getLastRow(), range.getFirstColumn(), column - 1).formatAsString());
                        if (range.getLastColumn() > column) retained.add(new CellRangeAddress(range.getFirstRow(), range.getLastRow(), column + 1, range.getLastColumn()).formatAsString());
                    }
                }
            if (retained.isEmpty()) iterator.remove();
            else validation.setSqref(retained);
        }
        validations.setCount(validations.sizeOfDataValidationArray());
    }

    private static void updateGuide(Sheet sheet, List<Field> fields, DataFormatter formatter)
    {
        Row header = sheet.getRow(0);
        if (header == null || header.getCell(1) == null || !formatter.formatCellValue(header.getCell(1)).equals("是否必填")) return;
        for (Row row : sheet)
            for (Field field : fields)
                if (row.getRowNum() > 0 && row.getCell(0) != null && matches(field, formatter.formatCellValue(row.getCell(0))))
                {
                    row.getCell(0).setCellValue(field.label);
                    if (field.configured == null) continue;
                    row.getCell(1, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK).setCellValue(field.configured.required ? "是" : "否（保留原条件必填规则）");
                    row.getCell(2, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK).setCellValue(description(field) + "；" + field.requirements);
                }
    }

    private static String description(Field field)
    {
        Rule rule = field.configured;
        return (rule.required ? "必填；" : "可留空；") + switch (rule.type)
        {
            case "ENUM" -> "请从固定选项中选择";
            case "AMOUNT" -> "金额最多" + field.scale + "位小数，沿用原单位及范围";
            case "DATE" -> "支持常见日期分隔符及带时分秒的日期，导入时校验真实日期；显示为yyyy-MM-dd";
            default -> "不增加内容限制，保留原业务与数据库约束";
        };
    }

    private static String truncate(String value, int length) { return value.length() <= length ? value : value.substring(0, length); }
}
