package com.ruoyi.system.controller;

import java.math.BigDecimal;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.HashMap;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.DateUtil;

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
        COLUMN_CN.put("ops_patch_version", "运维补丁版本号");
        COLUMN_CN.put("receiver", "接收人");
        COLUMN_CN.put("current_status", "目前进度");
        COLUMN_CN.put("focus", "关注标识");
        COLUMN_CN.put("can_sign", "是否能正常签署");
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

    /**
     * 解析日期单元格；非空但格式不正确时抛出明确提示。空单元格返回 null。
     */
    public static Date cellDate(Cell cell, String fieldName)
    {
        if (cell == null) return null;
        // 列存在但留空时 POI 读出 BLANK/_NONE（非 null），按“未填写”处理，返回 null 而非报错
        if (cell.getCellType() == CellType.BLANK || cell.getCellType() == CellType._NONE) return null;
        if (cell.getCellType() == CellType.NUMERIC && DateUtil.isCellDateFormatted(cell)) {
            return cell.getDateCellValue();
        }
        if (cell.getCellType() == CellType.STRING) {
            String s = cell.getStringCellValue().trim();
            if (s.isEmpty()) return null;
            String[] patterns = { "yyyy-MM-dd HH:mm:ss", "yyyy-MM-dd", "yyyy/MM/dd" };
            for (String p : patterns) {
                try {
                    SimpleDateFormat f = new SimpleDateFormat(p);
                    f.setLenient(false);
                    return f.parse(s);
                } catch (Exception ignored) {}
            }
            throw new IllegalArgumentException("「" + fieldName + "」日期格式不正确：当前填写“" + s
                    + "”，请使用 yyyy-MM-dd（例：2025-08-15），不要混入文字、时间或其他符号");
        }
        throw new IllegalArgumentException("「" + fieldName + "」日期格式不正确，请填写形如 2025-08-15 的日期");
    }

    /**
     * 解析金额/数字单元格；非空但不是数字时抛出明确提示。空单元格返回 null。
     */
    public static BigDecimal cellDecimal(Cell cell, String fieldName)
    {
        if (cell == null) return null;
        // 列存在但留空时 POI 读出 BLANK/_NONE（非 null），按“未填写”处理，返回 null 而非报错
        if (cell.getCellType() == CellType.BLANK || cell.getCellType() == CellType._NONE) return null;
        if (cell.getCellType() == CellType.NUMERIC) {
            return BigDecimal.valueOf(cell.getNumericCellValue());
        }
        if (cell.getCellType() == CellType.STRING) {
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
        // 我们自己抛出的解析异常已是中文友好提示，直接透传
        if (e instanceof IllegalArgumentException && e.getMessage() != null) {
            return e.getMessage();
        }
        String m = e.getMessage() == null ? "" : e.getMessage();
        Matcher tooLong = TOO_LONG.matcher(m);
        if (tooLong.find()) {
            return "「" + cn(tooLong.group(1)) + "」内容过长，超出系统长度限制，请缩短后重试";
        }
        if (m.contains("Incorrect") && (m.contains("value") || m.contains("date") || m.contains("decimal"))) {
            return "该行存在格式不正确的字段，请检查日期、金额等是否按要求填写";
        }
        if (m.contains("cannot be null") || m.contains("doesn't have a default value")) {
            return "该行有必填字段为空，请补全后重试";
        }
        return "该行数据有误，请检查内容是否符合模板格式要求";
    }

    private static String cn(String col)
    {
        return COLUMN_CN.getOrDefault(col, col);
    }
}
