package com.ruoyi.system.utils;

import java.util.*;
import java.util.regex.Pattern;
import org.apache.poi.ss.SpreadsheetVersion;
import org.apache.poi.ss.usermodel.*;
import org.apache.poi.ss.util.AreaReference;
import org.apache.poi.ss.util.CellRangeAddressList;
import org.apache.poi.ss.util.CellReference;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import com.ruoyi.common.exception.ServiceException;
import com.ruoyi.common.utils.poi.ExcelUtil;
import com.ruoyi.common.utils.poi.CrmExcelDates;
import com.ruoyi.system.domain.CrmMarketResearch.*;
import com.ruoyi.system.domain.CrmMarketResearch.Record;

/** 仅从Excel有效性读取枚举，不从样本值猜测规则。 */
public final class CrmMarketResearchExcel
{
    public static final Map<String, String> KEYS = Map.of("任务名称", "taskName", "客户经理", "serviceManager", "机构名称", "institutionName");
    private static final Pattern OPTIONAL = Pattern.compile("[（(]非必填[）)]$");
    private CrmMarketResearchExcel() { }

    public static Preview parse(Workbook wb, List<Field> fixed)
    {
        return parse(wb, fixed, false);
    }

    public static Preview parse(Workbook wb, List<Field> fixed, boolean append)
    {
        Preview result = new Preview();
        List<Sheet> candidates = new ArrayList<>();
        for (Sheet sheet : wb)
        {
            Set<String> labels = new HashSet<>();
            if (sheet.getRow(0) != null) for (Cell cell : sheet.getRow(0)) labels.add(clean(ExcelUtil.cellText(cell)));
            if (labels.containsAll(KEYS.keySet())) candidates.add(sheet);
        }
        if (candidates.size() != 1) throw new ServiceException("文件必须恰有一张首行包含任务名称、客户经理、机构名称的业务工作表");
        Sheet sheet = candidates.get(0); result.sheet = sheet.getSheetName();
        Row header = sheet.getRow(0);
        Set<String> labels = new HashSet<>();
        for (int c = 0; c < header.getLastCellNum(); c++)
        {
            String raw = ExcelUtil.cellText(header.getCell(c)), label = clean(raw);
            if (label.isBlank() || !labels.add(label)) throw new ServiceException(result.sheet + " 第1行：空白或重复表头“" + label + "”");
            if (label.length() > 200) throw new ServiceException("表头长度不能超过200字");
            boolean optional = OPTIONAL.matcher(raw).find();
            if (KEYS.containsKey(label) && optional) throw new ServiceException("主键字段不能标记非必填：" + label);
            Field field = new Field(); field.id = KEYS.getOrDefault(label, "f" + c); field.label = label; field.required = !optional;
            if (fixed != null)
            {
                if (optional && !append || c >= fixed.size() || !fixed.get(c).label.equals(append ? label : raw)) throw new ServiceException("表样不一致，请下载当前任务模板；不能修改表头或添加非必填标记");
                field = fixed.get(c);
            }
            else
            {
                List<String> options = null;
                for (DataValidation validation : sheet.getDataValidations())
                {
                    boolean applies = Arrays.stream(validation.getRegions().getCellRangeAddresses())
                        .anyMatch(range -> range.getLastRow() >= 1
                            && range.getFirstColumn() <= fieldColumn(header, label) && range.getLastColumn() >= fieldColumn(header, label));
                    if (!applies) continue;
                    if (validation.getValidationConstraint().getValidationType() != DataValidationConstraint.ValidationType.LIST)
                        throw new ServiceException(result.sheet + " 第1行 “" + label + "”：仅支持普通填写或枚举下拉，请修正复杂有效性规则");
                    List<String> resolved;
                    try { resolved = options(wb, sheet, validation.getValidationConstraint()); }
                    catch (RuntimeException error) { throw new ServiceException(result.sheet + " 第1行 “" + label + "”：" + error.getMessage()); }
                    if (options != null && !options.equals(resolved)) throw new ServiceException(result.sheet + " 第1行 “" + label + "”：同列枚举规则冲突");
                    options = resolved;
                }
                if (options != null) field.options = options;
            }
            result.fields.add(field);
        }
        if (fixed != null && fixed.size() != result.fields.size()) throw new ServiceException("表样不一致，缺少任务字段");
        for (int r = 1; r <= sheet.getLastRowNum(); r++)
        {
            Row source = sheet.getRow(r); if (source == null) continue;
            List<String> cells = new ArrayList<>();
            for (int c = 0; c < result.fields.size(); c++) cells.add(text(source.getCell(c)));
            if (cells.stream().allMatch(String::isBlank)) continue;
            Record record = new Record(); record.excelRow = r + 1;
            for (int c = 0; c < result.fields.size(); c++)
            {
                Field field = result.fields.get(c); String value = cells.get(c);
                Cell input = source.getCell(c);
                if (input != null && (input.getCellType() == CellType.ERROR || input.getCellType() == CellType.FORMULA && input.getCachedFormulaResultType() == CellType.ERROR))
                    result.errors.add(result.sheet + " 第" + (r + 1) + "行 “" + field.label + "”：公式或单元格错误，不能按空值导入");
                if ("date".equals(field.type) && !value.isBlank())
                    try { value = CrmExcelDates.read(source.getCell(c), field.label).toInstant().atZone(CrmExcelDates.ZONE).toLocalDateTime().toString(); }
                    catch (RuntimeException error) { result.errors.add(result.sheet + " 第" + (r + 1) + "行 “" + field.label + "”：“" + value + "” " + error.getMessage()); }
                switch (field.id)
                {
                    case "taskName" -> record.taskName = value.trim();
                    case "serviceManager" -> record.serviceManager = value.trim();
                    case "institutionName" -> record.institutionName = value.trim();
                    default -> record.values.put(field.id, value);
                }
            }
            if (result.taskName == null) result.taskName = record.taskName;
            if (!Objects.equals(result.taskName, record.taskName)) result.errors.add(result.sheet + " 第" + (r + 1) + "行：任务名称必须在全文件一致");
            result.rows.add(record);
        }
        if (result.rows.isEmpty()) result.errors.add(result.sheet + "：没有可下发或导入的记录");
        return result;
    }

    private static int fieldColumn(Row header, String label)
    {
        for (Cell cell : header) if (clean(ExcelUtil.cellText(cell)).equals(label)) return cell.getColumnIndex();
        return -1;
    }

    private static String clean(String label) { return OPTIONAL.matcher(label).replaceFirst("").trim(); }

    private static List<String> options(Workbook wb, Sheet context, DataValidationConstraint constraint)
    {
        if (constraint.getExplicitListValues() != null) return checked(Arrays.asList(constraint.getExplicitListValues()));
        String formula = Objects.toString(constraint.getFormula1(), "").replaceFirst("^=", "");
        Set<String> seen = new HashSet<>();
        while (true)
        {
            if (formula.contains("[") || formula.contains("]") || !seen.add(formula)) throw new ServiceException("不支持外部或循环枚举引用：" + formula);
            String reference = formula;
            Name name = wb.getAllNames().stream().filter(n -> n.getNameName().equalsIgnoreCase(reference)
                && (n.getSheetIndex() == -1 || n.getSheetIndex() == wb.getSheetIndex(context)))
                .sorted(Comparator.comparingInt(n -> n.getSheetIndex() == -1 ? 1 : 0)).findFirst().orElse(null);
            if (name == null) break;
            formula = name.getRefersToFormula().replaceFirst("^=", "");
        }
        try
        {
            if (!formula.matches("(?:(?:'[^']+'|[^'!,():]+)!)?\\$?[A-Za-z]{1,3}\\$?[1-9][0-9]*(?::\\$?[A-Za-z]{1,3}\\$?[1-9][0-9]*)?")) throw new IllegalArgumentException();
            AreaReference area = new AreaReference(formula, SpreadsheetVersion.EXCEL2007);
            CellReference first = area.getFirstCell(), last = area.getLastCell();
            if (first.getRow() != last.getRow() && first.getCol() != last.getCol()) throw new IllegalArgumentException();
            if ((long)last.getRow() - first.getRow() + last.getCol() - first.getCol() > 10000) throw new IllegalArgumentException();
            Sheet sheet = first.getSheetName() == null ? context : wb.getSheet(first.getSheetName());
            if (sheet == null) throw new IllegalArgumentException();
            List<String> values = new ArrayList<>();
            for (CellReference ref : area.getAllReferencedCells())
                values.add(text(sheet.getRow(ref.getRow()) == null ? null : sheet.getRow(ref.getRow()).getCell(ref.getCol())));
            return checked(values);
        }
        catch (RuntimeException error) { throw new ServiceException("无法解析枚举区域“" + formula + "”，请改为直接列表或同工作簿单行/单列区域"); }
    }

    private static List<String> checked(List<String> values)
    {
        List<String> result = values.stream().filter(Objects::nonNull).filter(value -> !value.isEmpty()).distinct().toList();
        if (result.isEmpty()) throw new ServiceException("枚举选项为空，请修正模板");
        return result;
    }

    private static String text(Cell cell)
    {
        if (cell == null) return "";
        CellType type = cell.getCellType() == CellType.FORMULA ? cell.getCachedFormulaResultType() : cell.getCellType();
        return type == CellType.STRING ? cell.getStringCellValue() : ExcelUtil.cellText(cell);
    }

    public static String value(Record row, Field field)
    {
        return Objects.toString(switch (field.id) {
            case "taskName" -> row.taskName; case "serviceManager" -> row.serviceManager;
            case "institutionName" -> row.institutionName; default -> row.values.get(field.id);
        }, "");
    }

    public static List<String> validate(List<Field> fields, Record row, boolean weekly)
    {
        List<String> errors = new ArrayList<>();
        for (Field field : fields)
        {
            String value = value(row, field);
            if ((KEYS.containsValue(field.id) || weekly && field.required) && value.isBlank()) errors.add(field.label + "不能为空");
            if (!value.isBlank() && !field.options.isEmpty() && !field.options.contains(value)) errors.add(field.label + "：“" + value + "”不在枚举中");
            if (!value.isBlank() && "number".equals(field.type))
                try { new java.math.BigDecimal(value); }
                catch (NumberFormatException error) { errors.add(field.label + "：“" + value + "”不是有效数值"); }
            if (!value.isBlank() && "date".equals(field.type))
                try { CrmExcelDates.parse(value, field.label); }
                catch (RuntimeException error) { errors.add(field.label + "：“" + value + "” " + error.getMessage()); }
            if (value.length() > (KEYS.containsValue(field.id) ? 200 : 32767)) errors.add(field.label + "内容过长");
        }
        return errors;
    }

    public static XSSFWorkbook workbook(Task task, List<Record> records)
    {
        XSSFWorkbook wb = new XSSFWorkbook(); Sheet sheet = wb.createSheet("市场调研推广");
        Row header = sheet.createRow(0); Sheet enums = wb.createSheet("枚举选项");
        for (int c = 0; c < task.fields.size(); c++)
        {
            Field field = task.fields.get(c); header.createCell(c).setCellValue(field.label); sheet.setColumnWidth(c, 24 * 256);
            if (!field.options.isEmpty())
            {
                for (int r = 0; r < field.options.size(); r++)
                { Row row = enums.getRow(r); if (row == null) row = enums.createRow(r); row.createCell(c).setCellValue(field.options.get(r)); }
                Name name = wb.createName(); name.setNameName("enum_" + c);
                String column = CellReference.convertNumToColString(c);
                name.setRefersToFormula("'枚举选项'!$" + column + "$1:$" + column + "$" + field.options.size());
                var helper = sheet.getDataValidationHelper();
                var validation = helper.createValidation(helper.createFormulaListConstraint(name.getNameName()), new CellRangeAddressList(1, 1048575, c, c));
                validation.setShowErrorBox(true); validation.createErrorBox("填写错误", "请从任务选项中选择"); sheet.addValidationData(validation);
            }
        }
        for (int r = 0; r < Math.max(1, records.size()); r++)
        {
            Row target = sheet.createRow(r + 1);
            for (int c = 0; c < task.fields.size(); c++)
            {
                Field field = task.fields.get(c); Cell cell = target.createCell(c);
                String value = r < records.size() ? value(records.get(r), field) : "taskName".equals(field.id) ? task.name : "";
                if (value.isEmpty()) continue;
                if ("number".equals(field.type)) cell.setCellValue(new java.math.BigDecimal(value).doubleValue());
                else if ("date".equals(field.type)) CrmExcelDates.write(cell, CrmExcelDates.parse(value, field.label));
                else cell.setCellValue(value);
            }
        }
        for (int c = 0; c < task.fields.size(); c++)
        {
            Field field = task.fields.get(c);
            ExcelUtil.styleColumn(sheet, c, 0, "date".equals(field.type) ? "yyyy-mm-dd" : "number".equals(field.type) ? ExcelUtil.numberFormat(field.label) : ExcelUtil.textFormat(field.label));
        }
        wb.setSheetHidden(1, true); sheet.createFreezePane(0, 1); return wb;
    }
}
