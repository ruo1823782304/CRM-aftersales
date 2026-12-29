package com.ruoyi.system.controller;

import java.math.BigDecimal;
import java.util.Date;
import java.util.HashMap;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.FormulaEvaluator;
import org.apache.poi.xssf.usermodel.XSSFCell;
import com.ruoyi.common.exception.CrmFieldValidationException;

/**
 * CRM 各模块 Excel 导入的公共工具：
 *  - 解析日期/金额单元格时，遇到非空但格式不正确的内容直接抛出“对用户友好”的中文提示
 *    （字段名 + 当前填写值 + 期望格式），而不是让原始数据库异常外泄。
 *  - toFriendlyImportMsg 把行解析/入库异常统一翻译成中文提示。
 */
public final class CrmImportUtils
{
    private CrmImportUtils() {}

    private static final Pattern TOO_LONG = Pattern.compile("Data too long for column '([^']+)'");
    private static final Pattern REQUIRED = Pattern.compile("(?:Column '([^']+)' cannot be null|Field '([^']+)' doesn't have a default value)");
    private static final Pattern INVALID_VALUE = Pattern.compile("Incorrect (decimal|integer|double|float|date|datetime|time|string) value: '(.*?)' for column '([^']+)'", Pattern.DOTALL);
    private static final Pattern OUT_OF_RANGE = Pattern.compile("Out of range value for column '([^']+)'");
    private static final org.slf4j.Logger log = org.slf4j.LoggerFactory.getLogger(CrmImportUtils.class);
    /** 读取公式计算后的显示值，供包含公式的文本列导入。 */
    public static String cellText(Cell cell, FormulaEvaluator evaluator)
    {
        if (cell == null) return null;
        String value = evaluator == null ? com.ruoyi.common.utils.poi.ExcelUtil.cellText(cell)
            : new DataFormatter().formatCellValue(cell, evaluator).trim();
        return value.isEmpty() ? null : value;
    }

    /** 数据库列名 → 中文字段名（跨模块通用；同名列含义一致） */
    private static final Map<String, String> COLUMN_CN = new HashMap<>();
    static {
        COLUMN_CN.put("customer_name", "客户名称");
        COLUMN_CN.put("customer_manager", "客户经理");
        COLUMN_CN.put("customer_type", "客户机构类型");
        COLUMN_CN.put("customer_level", "客户级别");
        COLUMN_CN.put("customer_area", "客户地区");
        COLUMN_CN.put("product_module", "产品模块");
        COLUMN_CN.put("product_mode", "产品模块");
        COLUMN_CN.put("product_solution", "产品解决方案");
        COLUMN_CN.put("contract_no", "合同编号");
        COLUMN_CN.put("contract_name", "合同名称");
        COLUMN_CN.put("responsible", "负责人");
        COLUMN_CN.put("service_manager", "客服经理");
        COLUMN_CN.put("version", "版本");
        COLUMN_CN.put("patch_version", "补丁版本编号");
        COLUMN_CN.put("receiver", "接收人");
        COLUMN_CN.put("current_status", "目前进度");
        COLUMN_CN.put("focus", "关注标识");
        COLUMN_CN.put("can_sign", "是否能正常签署");
        COLUMN_CN.put("amount_change_reason", "签署金额变更原因");
        COLUMN_CN.put("estimated_amount", "预测维护金额");
        COLUMN_CN.put("actual_amount", "预计/实际签署金额");
        COLUMN_CN.put("annual_invoice_amount", "本年预计开票金额");
        COLUMN_CN.put("diff_amount", "差异金额");
        COLUMN_CN.put("invoice_no", "发票号码");
        COLUMN_CN.put("invoice_type", "发票类型");
        COLUMN_CN.put("payment_round", "回款笔次");
        COLUMN_CN.put("issue_no", "问题编号");
        COLUMN_CN.put("title", "标题");
        COLUMN_CN.put("primary_responsible", "首要责任人");
        COLUMN_CN.put("assigner", "分配人");
        COLUMN_CN.put("submitter", "提出人");
        COLUMN_CN.put("remark", "备注");
    }

    public static Date cellDate(Cell cell, String fieldName)
    {
        Date value = com.ruoyi.common.utils.poi.CrmExcelDates.read(cell, fieldName);
        if (fieldName.startsWith("预计"))
        {
            try { com.ruoyi.common.utils.poi.CrmExcelDates.requireNotPast(value, fieldName); }
            catch (IllegalArgumentException error) {
                throw new IllegalArgumentException("工作表“" + cell.getSheet().getSheetName() + "”第" + (cell.getRowIndex() + 1)
                    + "行，原值“" + new DataFormatter().formatCellValue(cell) + "”：" + error.getMessage(), error);
            }
        }
        return value;
    }

    /**
     * 解析金额/数字单元格；非空但不是数字时抛出明确提示。空单元格返回 null。
     */
    public static BigDecimal cellDecimal(Cell cell, String fieldName)
    {
        return cellDecimal(cell, fieldName, null);
    }

    public static BigDecimal cellDecimal(Cell cell, String fieldName, FormulaEvaluator evaluator)
    {
        if (cell == null) return null;
        CellType type = cell.getCellType();
        if (type == CellType.FORMULA) {
            if (evaluator == null) evaluator = cell.getSheet().getWorkbook().getCreationHelper().createFormulaEvaluator();
            try { type = evaluator.evaluateFormulaCell(cell); }
            catch (RuntimeException e) {
                throw new IllegalArgumentException("「" + fieldName + "」公式无法计算：=" + cell.getCellFormula(), e);
            }
            if (type == CellType.ERROR)
                throw new IllegalArgumentException("「" + fieldName + "」公式计算错误：=" + cell.getCellFormula()
                    + "（" + org.apache.poi.ss.usermodel.FormulaError.forInt(cell.getErrorCellValue()).getString() + "）");
        }
        // 列存在但留空时 POI 读出 BLANK/_NONE（非 null），按“未填写”处理，返回 null 而非报错
        if (type == CellType.BLANK || type == CellType._NONE) return null;
        if (type == CellType.NUMERIC) {
            if (cell instanceof XSSFCell xlsx && xlsx.getRawValue() != null)
                return new BigDecimal(xlsx.getRawValue());
            return BigDecimal.valueOf(cell.getNumericCellValue());
        }
        if (type == CellType.STRING) {
            String s = cell.getStringCellValue().trim().replace(",", "");
            if (s.isEmpty()) return null;
            try {
                return new BigDecimal(s);
            } catch (Exception ignored) {
                throw new IllegalArgumentException("「" + fieldName + "」金额/数字格式不正确：当前填写“" + s
                        + "”，请填写纯数字（例：12000 或 12000.50），不要包含 / 、文字等符号");
            }
        }
        throw new IllegalArgumentException("「" + fieldName + "」金额/数字格式不正确，请填写数字");
    }

    /**
     * 把行解析/入库异常转成对用户友好的中文提示，避免直接抛出数据库报错。
     */
    public static String toFriendlyImportMsg(Exception e)
    {
        CrmFieldValidationException fieldError = CrmFieldValidationException.find(e);
        if (fieldError != null) return fieldError.getMessage();
        StringBuilder messages = new StringBuilder();
        Throwable root = e;
        java.util.Set<Throwable> seen = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());
        for (Throwable cause = e; cause != null && seen.add(cause); cause = cause.getCause()) {
            if ((cause instanceof com.ruoyi.common.exception.ServiceException || cause instanceof IllegalArgumentException)
                && !(cause instanceof NumberFormatException)
                && cause.getMessage() != null && !cause.getMessage().isBlank()) return cause.getMessage();
            if (cause.getMessage() != null) messages.append(cause.getMessage()).append('\n');
            root = cause;
        }
        log.warn("CRM导入数据处理异常", e);
        String m = messages.toString();
        Matcher tooLong = TOO_LONG.matcher(m);
        if (tooLong.find()) {
            return "「" + cn(tooLong.group(1)) + "」内容过长，超出系统长度限制，请缩短后重试";
        }
        Matcher required = REQUIRED.matcher(m);
        if (required.find()) {
            return "「" + cn(required.group(1) != null ? required.group(1) : required.group(2)) + "」不能为空，请补全后重新导入";
        }
        Matcher invalid = INVALID_VALUE.matcher(m);
        if (invalid.find()) {
            String advice = switch (invalid.group(1)) {
                case "date", "datetime", "time" -> "请填写有效日期或时间";
                case "string" -> "请检查是否含有系统不支持的字符";
                default -> "请填写有效数字";
            };
            return "「" + cn(invalid.group(3)) + "」格式不正确：当前填写“" + invalid.group(2) + "”，" + advice;
        }
        Matcher range = OUT_OF_RANGE.matcher(m);
        if (range.find()) {
            return "「" + cn(range.group(1)) + "」数值超出系统允许范围，请调整后重新导入";
        }
        if (m.contains("Duplicate entry")) return "该行数据与已有记录重复，请核对业务主键后重新导入";
        if (root instanceof NumberFormatException) return "该行数字格式不正确，请核对金额或数字字段后重新导入";
        return "系统处理异常（" + root.getClass().getSimpleName() + "），请联系管理员查看后台日志";
    }

    private static String cn(String col)
    {
        return COLUMN_CN.getOrDefault(col, col);
    }
}
