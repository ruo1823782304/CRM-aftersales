package com.ruoyi.system.utils;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.sql.ResultSet;
import org.apache.poi.ss.usermodel.DataValidation;
import org.apache.poi.ss.util.CellRangeAddressList;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.apache.poi.xssf.streaming.SXSSFWorkbook;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowCallbackHandler;
import com.ruoyi.common.exception.ServiceException;
import com.ruoyi.common.exception.CrmFieldValidationException;
import com.ruoyi.system.domain.vo.CrmFieldMaintenance.*;

/** 无服务、无数据库、无测试框架依赖；直接运行 main，失败会抛 AssertionError。 */
public class CrmFieldMaintenanceTest
{
    public static void main(String[] args) throws Exception
    {
        rules();
        writes();
        workbook();
        streamingWorkbook();
        var marked = new CrmFieldValidationException("字段规则已变化", 409);
        check(CrmFieldValidationException.find(new RuntimeException("mapper wrapper", marked)) == marked, "新规则错误必须穿透mapper包装");
        check(CrmFieldValidationException.find(new RuntimeException("原异常")) == null, "原异常必须沿用原处理");
        System.out.println("Field maintenance checks passed: rules, disabled bypass, partial updates, batch insert, JSON, Excel isolation and streaming.");
    }

    private static void rules()
    {
        Field field = field("title", "TEXT");
        Rule rule = enumeration("甲", "乙");
        check(CrmFieldRuleValidator.definition(field, rule) == null, "合法枚举定义");
        check(CrmFieldRuleValidator.validate(field, rule, "甲") == null, "允许的内容");
        check(CrmFieldRuleValidator.validate(field, rule, "丙") != null, "非法枚举");
        check(CrmFieldRuleValidator.validate(field, rule, null) == null, "非必填留空");
        rule.required = true;
        check(CrmFieldRuleValidator.validate(field, rule, " ") != null, "必填空白");
        field.editable = false;
        check(CrmFieldRuleValidator.definition(field, rule) != null, "受保护字段不能启用");
        field.editable = true;
        rule.options.add(new Option("duplicate", "甲"));
        check(CrmFieldRuleValidator.definition(field, rule) != null, "重复选项");
        field = field("date", "TEXT");
        rule = new Rule(); rule.type = "DATE";
        check(CrmFieldRuleValidator.validate(field, rule, "2024-02-29") == null, "闰年日期");
        check(CrmFieldRuleValidator.validate(field, rule, "2025-02-29") != null, "无效日期");
        check(CrmFieldRuleValidator.validate(field, rule, "2026-10-26额外文字") != null, "不能接受日期尾随文字");
        check(CrmFieldRuleValidator.validate(field, rule, "2026.10.26 14:35") == null, "启用日期规则仍允许常见分隔符和时分");
        check(CrmFieldRuleValidator.validate(field, rule, "2026/10/26 14:35:15.123") == null, "日期规则允许时分秒和毫秒");
        check(CrmFieldRuleValidator.validate(field, rule, "2026-10-26 25:35") != null, "时分必须真实有效");
        field.storage = "DATE";
        check(CrmFieldRuleValidator.validate(field, rule, java.sql.Timestamp.valueOf("2026-10-26 12:30:15.123")) == null,
            "不能因JDBC日期毫秒显示改变原日期字段的写入行为");
        field = field("amount", "AMOUNT"); field.precision = 5; field.scale = 2;
        rule.type = "AMOUNT";
        check(CrmFieldRuleValidator.definition(field, rule) == null, "金额定义不产生重复Set异常");
        check(CrmFieldRuleValidator.validate(field, rule, "999.99") == null, "金额边界");
        check(CrmFieldRuleValidator.validate(field, rule, "1000") != null, "金额整数位越界");
        check(CrmFieldRuleValidator.validate(field, rule, "1.001") != null, "金额精度");
        check(CrmFieldRuleValidator.validate(field, rule, "1.2300") == null, "小数末尾零不改变精度");
        check(CrmFieldRuleValidator.validate(field, rule, "1e3") != null, "金额不接受科学计数法文本");
        rule.type = "DATE";
        check(CrmFieldRuleValidator.definition(field, rule) != null, "数据库类型兼容性");
    }

    private static void writes()
    {
        RecordingJdbc jdbc = new RecordingJdbc();
        CrmFieldWriteValidator.validate(jdbc, "not even valid SQL", List.of(), List.of());
        check(jdbc.calls.isEmpty(), "未配置必须完全旁路解析与字段查询");
        Field field = field("title", "TEXT");
        Rule rule = enumeration("甲", "乙");
        Target target = new Target(); target.table = "crm_issue"; target.column = "title"; target.label = "问题清单";
        var checks = List.of(new CrmFieldWriteValidator.Check(field, rule, target));
        jdbc.current.put("checked_0", "乙");
        CrmFieldWriteValidator.validate(jdbc, "update crm_issue set submit_status=?, title=? where id=? and is_starred=?",
            List.of("待提交", "乙", 17L, 1), checks);
        check(jdbc.calls.get(0).parameters.equals(List.of("乙", 17L, 1)), "UPDATE重组后必须保留原参数位置");
        check(jdbc.calls.get(0).sql.endsWith("for update"), "部分更新必须使用当前锁定读");
        jdbc.calls.clear();
        CrmFieldWriteValidator.validate(jdbc, "update crm_issue set submit_status=? where id=?", List.of("已提交", 17L), checks);
        check(jdbc.calls.get(0).parameters.equals(List.of(17L)), "不能把未提交的字段当成空值");
        check(jdbc.calls.get(0).sql.contains("`title` as checked_0"), "部分更新合并原字段");
        int[] versionChecks = {0};
        CrmFieldWriteValidator.validate(jdbc, "update crm_issue set submit_status=? where id=?", List.of("已提交", 17L), checks, () -> versionChecks[0]++);
        check(versionChecks[0] == 0, "未修改配置字段时，不能拦截原操作的版本");
        CrmFieldWriteValidator.validate(jdbc, "update crm_issue set title=? where id=?", List.of("乙", 17L), checks, () -> versionChecks[0]++);
        check(versionChecks[0] == 1, "只校验实际写入配置字段的版本");
        jdbc.calls.clear();
        CrmFieldWriteValidator.validate(jdbc, "insert into crm_issue(title,submit_status) values (?,?),(?,?)",
            List.of("甲", "待提交", "乙", "待提交"), checks);
        check(jdbc.calls.size() == 2 && jdbc.calls.get(0).parameters.equals(List.of("甲"))
            && jdbc.calls.get(1).parameters.equals(List.of("乙")), "批量插入逐行绑定与检查");
        boolean rejected = false;
        try { CrmFieldWriteValidator.validate(jdbc, "insert into crm_issue(title) values (?)", List.of("丙"), checks); }
        catch (CrmFieldValidationException expected) { rejected = true; }
        check(rejected, "非法内容在执行业务DML前被拒绝");
        jdbc.calls.clear();
        CrmFieldWriteValidator.validate(jdbc, "delete from crm_issue where id=?", List.of(17L), checks);
        check(jdbc.calls.isEmpty(), "删除不增加内容约束");

        target = new Target(); target.table = "crm_forecast_data"; target.column = "data_json";
        target.jsonKey = "目前进度"; target.sheetType = "xinqian"; target.label = "当前预测";
        checks = List.of(new CrmFieldWriteValidator.Check(field, rule, target));
        jdbc.calls.clear();
        CrmFieldWriteValidator.validate(jdbc, "insert into crm_forecast_data(sheet_type,data_json) values (?,?)",
            List.of("xinqian", "{\"目前进度\":\"乙\"}"), checks);
        check(jdbc.calls.get(0).parameters.equals(List.of("{\"目前进度\":\"乙\"}", "xinqian")), "JSON按已登记键和表类型验证");
        CrmFieldWriteValidator.validate(jdbc, "insert into crm_forecast_data(sheet_type,data_json) values (?,?)",
            List.of("huikuan_stock", "{\"目前进度\":\"丙\"}"), checks);
        // 关联子表的现有 upsert 使用 values(column)，必须保留该路径。
        target = new Target(); target.table = "crm_invoice_change"; target.column = "title"; target.label = "变更";
        CrmFieldWriteValidator.validate(jdbc, "insert into crm_invoice_change(title) values (?) on duplicate key update title=values(title)",
            List.of("甲"), List.of(new CrmFieldWriteValidator.Check(field, rule, target)));
    }

    private static void workbook() throws Exception
    {
        try (XSSFWorkbook workbook = new XSSFWorkbook())
        {
            var sheet = workbook.createSheet("业务数据");
            var header = sheet.createRow(0);
            header.createCell(0).setCellValue("标题"); header.createCell(1).setCellValue("未配置列");
            sheet.createRow(1).createCell(0).setCellValue("已有业务内容");
            var helper = sheet.getDataValidationHelper();
            DataValidation original = helper.createValidation(helper.createExplicitListConstraint(new String[]{"原值"}),
                new CellRangeAddressList(1, 1000, 0, 1));
            sheet.addValidationData(original);
            String before = sheet.getCTWorksheet().xmlText();
            CrmFieldWorkbookRules.apply(workbook, List.of());
            check(before.equals(sheet.getCTWorksheet().xmlText()) && workbook.getNumberOfSheets() == 1, "零配置不能改变工作簿结构");
            Field field = field("title", "TEXT"); field.label = "标题";
            field.configured = new Rule(); field.configured.type = "ENUM";
            for (int i = 0; i < 30; i++) field.configured.options.add(new Option("o_" + i, "长选项,保留逗号内容-" + i));
            CrmFieldWorkbookRules.apply(workbook, List.of(field));
            check(sheet.getRow(1).getCell(0).getStringCellValue().equals("已有业务内容"), "不能重写导出数据");
            check(sheet.getRow(0).getCell(1).getStringCellValue().equals("未配置列"), "不能改表头列序");
            check(sheet.getDataValidations().stream().anyMatch(validation ->
                validation.getRegions().getCellRangeAddresses()[0].formatAsString().equals("B2:B1001")), "拆分跨列验证时必须保留未配置列");
            check(workbook.getNumberOfSheets() == 2 && workbook.isSheetHidden(1), "长枚举使用隐藏工作表");
            check(workbook.getSheetAt(1).getRow(0).getCell(0).getStringCellValue().equals("长选项,保留逗号内容-0"), "选项逗号不能拆分");
        }
    }

    private static Field field(String key, String storage)
    {
        Field field = new Field(); field.key = key; field.label = key; field.storage = storage;
        field.editable = true; field.length = 200; field.scale = 2; field.precision = 18;
        return field;
    }

    private static void streamingWorkbook() throws Exception
    {
        SXSSFWorkbook stream = new SXSSFWorkbook(2);
        try
        {
            var sheet = stream.createSheet("流式导出");
            var header = sheet.createRow(0); header.createCell(0).setCellValue("标题"); header.createCell(1).setCellValue("另一字段");
            Field first = field("title", "TEXT"); first.label = "标题"; first.configured = new Rule(); first.configured.type = "ENUM";
            first.excelLabels = List.of("原始标题", "标题");
            for (int i = 0; i < 500; i++) first.configured.options.add(new Option("o_" + i, "枚举" + i));
            Field second = field("other", "TEXT"); second.label = "另一字段"; second.configured = first.configured;
            CrmFieldWorkbookRules.apply(stream, List.of(first, second), sheet);
            for (int i = 1; i <= 300; i++) sheet.createRow(i).createCell(0).setCellValue("原数据" + i);
            ByteArrayOutputStream output = new ByteArrayOutputStream(); stream.write(output);
            try (XSSFWorkbook read = new XSSFWorkbook(new ByteArrayInputStream(output.toByteArray())))
            {
                check(read.getNumberOfSheets() == 3, "流式隐藏选项不能复用已刷新的行");
                check(read.getSheetAt(0).getRow(300).getCell(0).getStringCellValue().equals("原数据300"), "保留流式导出数据");
                check(read.getSheetAt(1).getRow(499).getCell(0).getStringCellValue().equals("枚举499"), "完整保留长枚举");
                check(read.getSheetAt(0).getDataValidations().size() == 2, "流式导出两列限制生效");
                CrmFieldWorkbookRules.normalizeImport(read, List.of(first, second));
                check(read.getSheetAt(0).getRow(0).getCell(0).getStringCellValue().equals("原始标题"), "流式导出的内联表头必须还原标准名称");
                check(read.getSheetAt(0).getRow(300).getCell(0).getStringCellValue().equals("原数据300"), "还原表头不能修改业务内容");
            }
        }
        finally { stream.dispose(); stream.close(); }
    }

    private static Rule enumeration(String... values)
    {
        Rule rule = new Rule(); rule.type = "ENUM";
        for (int i = 0; i < values.length; i++) rule.options.add(new Option("original_" + i, values[i]));
        return rule;
    }

    private static void check(boolean condition, String message)
    {
        if (!condition) throw new AssertionError(message);
    }

    private record Call(String sql, List<Object> parameters) {}
    private static class RecordingJdbc extends JdbcTemplate
    {
        final List<Call> calls = new ArrayList<>();
        final Map<String, Object> current = new LinkedHashMap<>();

        @Override public Map<String, Object> queryForMap(String sql, Object... args)
        {
            calls.add(new Call(sql, List.of(args)));
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("checked_0", args[0]);
            if (sql.contains("record_sheet")) row.put("record_sheet", args[args.length - 1]);
            return row;
        }

        @Override public void query(String sql, RowCallbackHandler handler, Object... args)
        {
            calls.add(new Call(sql, List.of(args)));
            ResultSet rs = (ResultSet) Proxy.newProxyInstance(getClass().getClassLoader(), new Class<?>[]{ResultSet.class},
                (proxy, method, parameters) -> switch (method.getName())
                {
                    case "getObject" -> current.get(String.valueOf(parameters[0]));
                    case "getLong" -> 17L;
                    case "getString" -> String.valueOf(current.get(String.valueOf(parameters[0])));
                    default -> throw new UnsupportedOperationException(method.getName());
                });
            try { handler.processRow(rs); }
            catch (java.sql.SQLException e) { throw new IllegalStateException(e); }
        }
    }
}
