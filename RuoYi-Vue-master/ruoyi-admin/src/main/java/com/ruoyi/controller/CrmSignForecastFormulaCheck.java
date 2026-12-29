package com.ruoyi.system.controller;

import com.ruoyi.common.exception.ServiceException;
import com.ruoyi.system.service.CrmSignForecastRules.Field;
import org.apache.poi.hssf.usermodel.HSSFEvaluationWorkbook;
import org.apache.poi.hssf.usermodel.HSSFWorkbook;
import org.apache.poi.xssf.usermodel.XSSFEvaluationWorkbook;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.apache.poi.ss.formula.*;
import org.apache.poi.ss.formula.ptg.*;
import org.apache.poi.ss.usermodel.*;
import java.util.*;

/** 用POI解析引用，包含命名区域、跨表和间接依赖；不从公式文本猜测单元格。 */
final class CrmSignForecastFormulaCheck
{
    private final Workbook workbook;
    private final FormulaParsingWorkbook parsing;
    private final EvaluationWorkbook evaluation;
    private final FormulaEvaluator evaluator;
    private final Set<Integer> businessSheets = new HashSet<>();
    private final Set<String> visiting = new HashSet<>();
    private int budget;

    CrmSignForecastFormulaCheck(Workbook workbook, List<Field> fields, FormulaEvaluator evaluator)
    {
        this.workbook = workbook; this.evaluator = evaluator;
        if (workbook instanceof XSSFWorkbook xssf) {
            var adapter = XSSFEvaluationWorkbook.create(xssf); parsing = adapter; evaluation = adapter;
        } else if (workbook instanceof HSSFWorkbook hssf) {
            var adapter = HSSFEvaluationWorkbook.create(hssf); parsing = adapter; evaluation = adapter;
        } else throw new ServiceException("无法解析此Excel格式的公式");
        businessSheets.add(0);
        for (int s = 1; s < workbook.getNumberOfSheets(); s++) {
            Row header = workbook.getSheetAt(s).getRow(0);
            if (header != null && java.util.stream.IntStream.range(0, 3).allMatch(c -> fields.get(c).label().equals(CrmImportUtils.cellText(header.getCell(c), evaluator)))) businessSheets.add(s);
        }
    }

    void check(Row row)
    {
        for (Cell cell : row) check(cell);
    }
    void check(Cell cell)
    {
        if (cell != null && cell.getCellType() == CellType.FORMULA) {
            visiting.clear(); budget = 10000;
            try {
                formula(cell, cell.getRowIndex());
                CellValue value = evaluator.evaluate(cell);
                if (value != null && value.getCellType() == CellType.ERROR) throw new IllegalArgumentException("公式计算错误：" + FormulaError.forInt(value.getErrorValue()).getString());
            } catch (RuntimeException e) {
                throw new ServiceException("工作表“" + cell.getSheet().getSheetName() + "”第" + (cell.getRowIndex() + 1) + "行，单元格" + cell.getAddress().formatAsString() + "，原公式=" + cell.getCellFormula() + "：" + Objects.toString(e.getMessage(), "公式无法解析"));
            }
        }
    }

    private void formula(Cell cell, int businessRow)
    {
        if (visiting.size() >= 100) throw new IllegalArgumentException("公式依赖超过100层，请简化公式");
        String key = cell.getSheet().getSheetName() + "!" + cell.getAddress();
        if (!visiting.add(key)) throw new IllegalArgumentException("公式存在循环引用");
        try { tokens(FormulaParser.parse(cell.getCellFormula(), parsing, FormulaType.CELL, workbook.getSheetIndex(cell.getSheet()), cell.getRowIndex()), workbook.getSheetIndex(cell.getSheet()), businessRow); }
        finally { visiting.remove(key); }
    }

    private void tokens(Ptg[] tokens, int contextSheet, int businessRow)
    {
        for (Ptg token : tokens) {
            if (--budget < 0) throw new IllegalArgumentException("公式引用过多，无法完成引用检查，请简化公式");
            if (token instanceof AbstractFunctionPtg function && (function.isExternalFunction() || Set.of("INDIRECT", "OFFSET").contains(function.getName())))
                throw new IllegalArgumentException("不支持动态或外部引用函数“" + function.getName() + "”，请改为明确的同行引用");
            if (token instanceof NamePtg name) {
                Name definition = workbook.getAllNames().get(name.getIndex());
                named(definition.getSheetIndex() < 0 ? resolveName(definition.getNameName(), contextSheet) : definition, contextSheet, businessRow);
            } else if (token instanceof NameXPxg name) {
                if (name.getExternalWorkbookNumber() >= 0) throw new IllegalArgumentException("不能引用外部工作簿");
                int sheet = name.getSheetName() == null ? contextSheet : workbook.getSheetIndex(name.getSheetName());
                named(resolveName(name.getNameName(), sheet), sheet, businessRow);
            } else if (token instanceof NameXPtg || token instanceof RefNPtg || token instanceof AreaNPtg)
                throw new IllegalArgumentException("无法确定此命名或相对引用的业务行，请使用明确的单元格引用");
            else if (token instanceof RefPtgBase ref) reference(sheet(token, contextSheet), ref.getRow(), ref.getRow(), ref.getColumn(), ref.getColumn(), businessRow);
            else if (token instanceof AreaPtgBase area) reference(sheet(token, contextSheet), area.getFirstRow(), area.getLastRow(), area.getFirstColumn(), area.getLastColumn(), businessRow);
            else if (token instanceof ErrPtg || token instanceof RefErrorPtg || token instanceof AreaErrPtg || token instanceof DeletedRef3DPtg || token instanceof DeletedArea3DPtg || token instanceof Deleted3DPxg)
                throw new IllegalArgumentException("公式包含无效或已删除的引用");
        }
    }

    private Name resolveName(String text, int sheet)
    {
        // Excel中局部名称优先于同名全局名称，不能让全局常量掩盖局部的错行引用。
        Name global = null;
        for (Name name : workbook.getAllNames()) if (name.getNameName().equalsIgnoreCase(text)) {
            if (name.getSheetIndex() == sheet) return name;
            if (name.getSheetIndex() == -1) global = name;
        }
        return global;
    }

    private void named(Name name, int contextSheet, int businessRow)
    {
        if (name == null || name.getRefersToFormula() == null) throw new IllegalArgumentException("命名引用不存在");
        if (visiting.size() >= 100) throw new IllegalArgumentException("命名依赖超过100层，请简化公式");
        String key = "name:" + name.getSheetIndex() + ":" + name.getNameName();
        if (!visiting.add(key)) throw new IllegalArgumentException("命名引用存在循环");
        int sheet = name.getSheetIndex() < 0 ? contextSheet : name.getSheetIndex();
        try { tokens(FormulaParser.parse(name.getRefersToFormula(), parsing, FormulaType.NAMEDRANGE, sheet, businessRow), sheet, businessRow); }
        finally { visiting.remove(key); }
    }

    private int sheet(Ptg token, int contextSheet)
    {
        String first = null, last = null;
        if (token instanceof Pxg3D ref) {
            if (ref.getExternalWorkbookNumber() >= 0) throw new IllegalArgumentException("不能引用外部工作簿");
            first = ref.getSheetName(); last = ref.getLastSheetName();
        } else if (token instanceof ExternSheetReferenceToken ref) {
            var external = evaluation.getExternalSheet(ref.getExternSheetIndex());
            if (external == null || external.getWorkbookName() != null) throw new IllegalArgumentException("不能引用外部工作簿");
            first = external.getSheetName();
            if (external instanceof EvaluationWorkbook.ExternalSheetRange range) last = range.getLastSheetName();
        }
        if (first == null) return contextSheet;
        if (last != null && !first.equals(last)) throw new IllegalArgumentException("不支持跨多个工作表的范围引用");
        int index = workbook.getSheetIndex(first);
        if (index < 0) throw new IllegalArgumentException("引用的工作表不存在");
        return index;
    }

    private void reference(int sheetIndex, int firstRow, int lastRow, int firstCol, int lastCol, int businessRow)
    {
        if (businessSheets.contains(sheetIndex) && lastRow >= 1 && (sheetIndex != 0 || Math.max(1, firstRow) != businessRow || lastRow != businessRow))
            throw new IllegalArgumentException("本行业务计算不能引用其他业务数据行（引用“" + workbook.getSheetName(sheetIndex) + "”第" + (firstRow + 1) + "至" + (lastRow + 1) + "行）");
        // ponytail: 每个公式最多追踪10000个单元格、100层依赖，超限拒绝；需要超大公式时再改依赖图缓存。
        if ((long)(lastRow - firstRow + 1) * (lastCol - firstCol + 1) > budget) throw new IllegalArgumentException("公式引用范围过大，请缩小范围");
        Sheet sheet = workbook.getSheetAt(sheetIndex);
        for (int r = firstRow; r <= lastRow; r++) for (int c = firstCol; c <= lastCol; c++) {
            if (--budget < 0) throw new IllegalArgumentException("公式引用过多，请简化公式");
            Row row = sheet.getRow(r); Cell cell = row == null ? null : row.getCell(c);
            if (cell != null && cell.getCellType() == CellType.FORMULA) formula(cell, businessRow);
        }
    }
}
