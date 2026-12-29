package com.ruoyi.system.utils;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.DataValidation;
import org.apache.poi.ss.usermodel.DataValidationConstraint;
import org.apache.poi.ss.usermodel.DataValidationHelper;
import org.apache.poi.ss.usermodel.Name;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.util.CellRangeAddressList;

/** “已完成”模板/导出工作簿处理工具。 */
public final class CrmCompletedWorkbookUtils
{
    public static final int DROPDOWN_LAST_ROW = 10000;
    private static final String LOOKUP_SHEET = "已完成下拉选项";

    private CrmCompletedWorkbookUtils()
    {
    }

    /**
     * 清空模板中的示例/选项行并保留每列首个数据样式，供导出写入时复用。
     */
    public static Map<String, CellStyle[]> clearDataRows(Workbook workbook)
    {
        Map<String, CellStyle[]> styles = new LinkedHashMap<>();
        for (String sheetType : CrmCompletedTemplateConfig.sheetTypes())
        {
            Sheet sheet = findOrCreateCanonicalSheet(workbook, sheetType);
            String[] headers = CrmCompletedTemplateConfig.headers(sheetType);
            CellStyle[] columnStyles = new CellStyle[headers.length];
            for (int r = 1; r <= sheet.getLastRowNum(); r++)
            {
                Row row = sheet.getRow(r);
                if (row == null) continue;
                for (int c = 0; c < headers.length; c++)
                {
                    Cell cell = row.getCell(c);
                    if (cell != null && columnStyles[c] == null)
                    {
                        columnStyles[c] = cell.getCellStyle();
                    }
                }
            }
            for (int r = sheet.getLastRowNum(); r >= 1; r--)
            {
                Row row = sheet.getRow(r);
                if (row != null) sheet.removeRow(row);
            }
            styles.put(sheetType, columnStyles);
        }
        int lookupIndex = workbook.getSheetIndex(LOOKUP_SHEET);
        if (lookupIndex >= 0) workbook.removeSheetAt(lookupIndex);
        return styles;
    }

    /** 在六个业务工作表的受限列上添加真正的 Excel 下拉框。 */
    public static void applyDropdowns(Workbook workbook)
    {
        int oldLookupIndex = workbook.getSheetIndex(LOOKUP_SHEET);
        if (oldLookupIndex >= 0) workbook.removeSheetAt(oldLookupIndex);
        Sheet lookup = workbook.createSheet(LOOKUP_SHEET);
        int lookupColumn = 0;
        int nameIndex = 1;

        for (String sheetType : CrmCompletedTemplateConfig.sheetTypes())
        {
            Sheet sheet = findOrCreateCanonicalSheet(workbook, sheetType);
            String[] headers = CrmCompletedTemplateConfig.headers(sheetType);
            Map<String, Integer> columnByHeader = new LinkedHashMap<>();
            for (int c = 0; c < headers.length; c++) {
                columnByHeader.put(headers[c], c);
                if (CrmCompletedTemplateConfig.isDateField(sheetType, headers[c]))
                    com.ruoyi.common.utils.poi.CrmExcelDates.styleColumn(sheet, c, 0);
                else if (CrmCompletedTemplateConfig.isNumberField(sheetType, headers[c]))
                    com.ruoyi.common.utils.poi.ExcelUtil.styleColumn(sheet, c, 0, headers[c].equals("应付比例")
                        ? "0.00%" : com.ruoyi.common.utils.poi.ExcelUtil.numberFormat(headers[c]));
                else
                    com.ruoyi.common.utils.poi.ExcelUtil.styleTextColumn(sheet, c, 0);
            }

            for (Map.Entry<String, List<String>> entry : CrmCompletedTemplateConfig.options(sheetType).entrySet())
            {
                List<String> options = entry.getValue();
                if (options.isEmpty()) continue;
                for (int r = 0; r < options.size(); r++)
                {
                    Row row = lookup.getRow(r);
                    if (row == null) row = lookup.createRow(r);
                    row.createCell(lookupColumn).setCellValue(options.get(r));
                }

                String rangeName = "COMPLETED_DV_" + nameIndex++;
                Name name = workbook.createName();
                name.setNameName(rangeName);
                String columnLetter = org.apache.poi.ss.util.CellReference.convertNumToColString(lookupColumn);
                name.setRefersToFormula("'" + LOOKUP_SHEET + "'!$" + columnLetter + "$1:$" + columnLetter + "$" + options.size());

                Integer targetColumn = columnByHeader.get(entry.getKey());
                if (targetColumn != null)
                {
                    DataValidationHelper helper = sheet.getDataValidationHelper();
                    DataValidationConstraint constraint = helper.createFormulaListConstraint(rangeName);
                    CellRangeAddressList regions = new CellRangeAddressList(1, DROPDOWN_LAST_ROW, targetColumn, targetColumn);
                    DataValidation validation = helper.createValidation(constraint, regions);
                    validation.setEmptyCellAllowed(!CrmCompletedTemplateConfig.isRequiredField(sheetType, entry.getKey()));
                    validation.setShowErrorBox(true);
                    validation.createErrorBox("填写内容不正确", "请从下拉列表中选择允许的内容");
                    // XSSF/OOXML 的 showDropDown 语义与方法名相反；设为 true 才会显示单元格下拉箭头。
                    validation.setSuppressDropDownArrow(true);
                    sheet.addValidationData(validation);
                }
                lookupColumn++;
            }
        }
        workbook.setSheetHidden(workbook.getSheetIndex(lookup), true);
    }

    private static Sheet findOrCreateCanonicalSheet(Workbook workbook, String sheetType)
    {
        String canonicalName = CrmCompletedTemplateConfig.sheetName(sheetType);
        Sheet sheet = workbook.getSheet(canonicalName);
        if (sheet == null && CrmCompletedTemplateConfig.XINQIAN_COMMERCE.equals(sheetType))
        {
            sheet = workbook.getSheet("新签-商务");
            if (sheet != null) workbook.setSheetName(workbook.getSheetIndex(sheet), canonicalName);
        }
        if (sheet == null)
        {
            sheet = workbook.createSheet(canonicalName);
        }
        Row header = sheet.getRow(0);
        if (header == null) header = sheet.createRow(0);
        String[] headers = CrmCompletedTemplateConfig.headers(sheetType);
        for (int c = 0; c < headers.length; c++)
        {
            Cell cell = header.getCell(c);
            if (cell == null)
            {
                cell = header.createCell(c);
                if (header.getCell(0) != null) cell.setCellStyle(header.getCell(0).getCellStyle());
                sheet.setColumnWidth(c, Math.max(sheet.getColumnWidth(c), 18 * 256));
            }
            cell.setCellValue(headers[c]);
        }
        return sheet;
    }
}
