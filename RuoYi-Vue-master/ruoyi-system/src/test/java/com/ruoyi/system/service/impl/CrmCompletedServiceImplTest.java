package com.ruoyi.system.service.impl;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.util.List;
import java.util.Map;
import com.ruoyi.system.domain.CrmCompletedData;
import com.ruoyi.system.utils.CrmCompletedTemplateConfig;
import com.ruoyi.system.mapper.SysUserMapper;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.web.multipart.MultipartFile;

/** 无测试框架依赖的已完成模板解析回归测试。 */
public class CrmCompletedServiceImplTest
{
    public static void main(String[] args) throws Exception
    {
        // 客户匹配已有独立检查；本自检仅为解析提供与输入同名的客户主数据。
        var beans = new org.springframework.beans.factory.support.DefaultListableBeanFactory();
        beans.registerSingleton("crmCustomerMapper", Proxy.newProxyInstance(
            com.ruoyi.system.mapper.CrmCustomerMapper.class.getClassLoader(),
            new Class<?>[]{com.ruoyi.system.mapper.CrmCustomerMapper.class},
            (proxy, method, values) -> "selectNamesByNameOrShortName".equals(method.getName()) ? List.of(values[0]) : null));
        new com.ruoyi.common.utils.spring.SpringUtils().postProcessBeanFactory(beans);
        if (args.length > 0 && !"--history".equals(args[0])) sourceTemplateOptionRowsAreNotImported(args[0]);
        recognizableDateIsNormalized();
        invalidDateIsRejected();
        emptyInvoiceCategoryIsRejected();
        emptyPaymentCategoryIsRejected();
        fileExchangeCategoryIsAccepted();
        nonResponsibleBusinessCustomerIsAcceptedForProductSheet();
        responsibleBusinessCustomerIsRejectedForProductSheet();
        nonResponsibleBusinessCustomerIsAcceptedForCommerceSheet();
        historicalProductTemplateIsMapped();
        workOrderNatureAndPhaseAreImported();
        unifiedSigningKeysAreValidated();
        if (args.length > 1) historicalSourceTemplateIsAccepted(args[1]);
    }

    private static void unifiedSigningKeysAreValidated() throws Exception
    {
        for (String type : List.of("xinqian_standard", "xinqian_work_order", "xinqian_product", "xinqian_commerce"))
        try (var workbook = new XSSFWorkbook())
        {
            var sheet = workbook.createSheet(CrmCompletedTemplateConfig.sheetName(type));
            var header = sheet.createRow(0); String[] headers = CrmCompletedTemplateConfig.headers(type);
            for (int i = 0; i < headers.length; i++) header.createCell(i).setCellValue(headers[i]);
            int codeColumn = java.util.Arrays.asList(headers).indexOf("产品编码");
            for (int r = 1; r <= 2; r++)
            {
                var row = sheet.createRow(r);
                for (int i = 0; i < headers.length; i++) row.createCell(i).setCellValue(switch (headers[i]) {
                    case "客户名称" -> "客户A";
                    case "产品编码" -> "012" + r;
                    case "产品名称" -> "相同产品";
                    case "合同编号" -> "HT-SAME";
                    default -> "";
                });
            }
            if (rowsBySheet(parse(bytes(workbook))).get(type).size() != 2) throw new AssertionError("不同产品编码必须可分别导入：" + type);
            sheet.getRow(2).getCell(codeColumn).setCellValue("0121");
            try { parse(bytes(workbook)); throw new AssertionError("同一四字段主键必须拒绝重复：" + type); }
            catch (InvocationTargetException error) { if (!error.getCause().getMessage().contains("业务主键】在本次导入中重复")) throw error; }
            sheet.getRow(2).getCell(codeColumn).setCellValue("");
            try { parse(bytes(workbook)); throw new AssertionError("产品编码必须填写：" + type); }
            catch (InvocationTargetException error) { if (!error.getCause().getMessage().contains("产品编码") || !error.getCause().getMessage().contains("主键字段均不能为空")) throw error; }
        }
    }

    private static void workOrderNatureAndPhaseAreImported() throws Exception
    {
        String type = CrmCompletedTemplateConfig.XINQIAN_WORK_ORDER;
        for (String phase : List.of("1AA-新建-纯产品销售", "12-技术支持", "不存在的状态"))
        {
            try (var workbook = new XSSFWorkbook(); var output = new ByteArrayOutputStream())
            {
                var sheet = workbook.createSheet(CrmCompletedTemplateConfig.sheetName(type));
                var header = sheet.createRow(0); var headers = CrmCompletedTemplateConfig.headers(type);
                for (int c = 0; c < headers.length; c++) header.createCell(c).setCellValue(headers[c]);
                var row = sheet.createRow(1);
                row.createCell(2).setCellValue("客户A"); row.createCell(4).setCellValue("0123"); row.createCell(5).setCellValue("工单产品"); row.createCell(7).setCellValue("HT-WORK");
                row.createCell(11).setCellValue("新客户"); row.createCell(12).setCellValue(phase);
                workbook.write(output);
                try
                {
                    var parsed = parse(new BytesMultipartFile("work.xlsx", output.toByteArray()));
                    if (phase.equals("不存在的状态")) throw new AssertionError("无效前后期状态应拒绝");
                    var values = new ObjectMapper().readValue(rowsBySheet(parsed).get(type).get(0).getDataJson(), Map.class);
                    if (!phase.equals(values.get("前后期状态")) || !"新客户".equals(values.get("客户性质"))) throw new AssertionError("新增列映射错误");
                }
                catch (InvocationTargetException error)
                {
                    if (!phase.equals("不存在的状态") || !error.getCause().getMessage().contains("【前后期状态】只能填写")) throw error;
                }
            }
        }
    }

    private static void sourceTemplateOptionRowsAreNotImported(String sourcePath) throws Exception
    {
        byte[] bytes = Files.readAllBytes(new File(sourcePath).toPath());
        Object parsed = parse(new BytesMultipartFile("completed.xlsx", bytes));
        for (List<CrmCompletedData> rows : rowsBySheet(parsed).values())
        {
            if (!rows.isEmpty()) throw new AssertionError("模板选项示例行不应作为业务数据导入");
        }
    }

    private static void recognizableDateIsNormalized() throws Exception
    {
        Object parsed = parse(standardWorkbook("2026年8月9日"));
        CrmCompletedData row = rowsBySheet(parsed).get(CrmCompletedTemplateConfig.XINQIAN_STANDARD).get(0);
        if (!row.getDataJson().contains("\"签署时间\":\"2026-08-09\""))
        {
            throw new AssertionError("可识别日期应规范化为 yyyy-MM-dd，实际：" + row.getDataJson());
        }
    }

    private static void invalidDateIsRejected() throws Exception
    {
        try
        {
            parse(standardWorkbook("2026-02-30"));
            throw new AssertionError("无效日期必须拒绝导入");
        }
        catch (InvocationTargetException e)
        {
            String message = e.getCause() == null ? "" : e.getCause().getMessage();
            if (!message.contains("日期不存在")) throw e;
        }
    }

    private static void emptyInvoiceCategoryIsRejected() throws Exception
    {
        assertCategoryRequired(CrmCompletedTemplateConfig.KAIPIAO, "开票大类");
    }

    private static void emptyPaymentCategoryIsRejected() throws Exception
    {
        assertCategoryRequired(CrmCompletedTemplateConfig.HUIKUAN, "回款大类");
    }

    private static void assertCategoryRequired(String sheetType, String field) throws Exception
    {
        try
        {
            parse(invoicePaymentWorkbook(sheetType, ""));
            throw new AssertionError(field + "为空时必须拒绝导入");
        }
        catch (InvocationTargetException e)
        {
            String message = e.getCause() == null ? "" : e.getCause().getMessage();
            if (!message.contains("【" + field + "】不能为空")) throw e;
        }
    }

    private static void fileExchangeCategoryIsAccepted() throws Exception
    {
        Object invoice = parse(invoicePaymentWorkbook(CrmCompletedTemplateConfig.KAIPIAO, "文件交换"));
        Object payment = parse(invoicePaymentWorkbook(CrmCompletedTemplateConfig.HUIKUAN, "文件交换"));
        if (rowsBySheet(invoice).get(CrmCompletedTemplateConfig.KAIPIAO).size() != 1)
        {
            throw new AssertionError("开票大类“文件交换”应允许导入");
        }
        if (rowsBySheet(payment).get(CrmCompletedTemplateConfig.HUIKUAN).size() != 1)
        {
            throw new AssertionError("回款大类“文件交换”应允许导入");
        }
    }

    private static void nonResponsibleBusinessCustomerIsAcceptedForProductSheet() throws Exception
    {
        Object parsed = parse(productWorkbook("非责任商务客户"));
        if (rowsBySheet(parsed).get(CrmCompletedTemplateConfig.XINQIAN_PRODUCT).size() != 1)
        {
            throw new AssertionError("新签制度包的客户性质“非责任商务客户”应允许导入");
        }
    }

    private static void responsibleBusinessCustomerIsRejectedForProductSheet() throws Exception
    {
        try
        {
            parse(productWorkbook("责任商务客户"));
            throw new AssertionError("新签制度包的客户性质“责任商务客户”必须拒绝导入");
        }
        catch (InvocationTargetException e)
        {
            String message = e.getCause() == null ? "" : e.getCause().getMessage();
            if (!message.contains("【客户性质】只能填写：非责任商务客户、无商务认领客户")) throw e;
        }
    }

    private static void nonResponsibleBusinessCustomerIsAcceptedForCommerceSheet() throws Exception
    {
        Object parsed = parse(commerceWorkbook("非责任商务客户"));
        if (rowsBySheet(parsed).get(CrmCompletedTemplateConfig.XINQIAN_COMMERCE).size() != 1)
        {
            throw new AssertionError("新签商务明细表的客户性质“非责任商务客户”应允许导入");
        }
    }

    private static MultipartFile standardWorkbook(String date) throws IOException
    {
        try (XSSFWorkbook workbook = new XSSFWorkbook(); ByteArrayOutputStream output = new ByteArrayOutputStream())
        {
            Sheet sheet = workbook.createSheet(CrmCompletedTemplateConfig.sheetName(CrmCompletedTemplateConfig.XINQIAN_STANDARD));
            Row header = sheet.createRow(0);
            String[] headers = CrmCompletedTemplateConfig.headers(CrmCompletedTemplateConfig.XINQIAN_STANDARD);
            for (int c = 0; c < headers.length; c++) header.createCell(c).setCellValue(headers[c]);
            Row row = sheet.createRow(1);
            row.createCell(0).setCellValue("本周签署");
            row.createCell(2).setCellValue("客户A");
            row.createCell(4).setCellValue("0123");
            row.createCell(5).setCellValue("产品B");
            row.createCell(6).setCellValue("其他");
            row.createCell(7).setCellValue("HT-001");
            row.createCell(9).setCellValue(date);
            workbook.write(output);
            return new BytesMultipartFile("completed.xlsx", output.toByteArray());
        }
    }

    private static void historicalProductTemplateIsMapped() throws Exception
    {
        String[] headers = { "合同编号", "合同名称", "实际客户名称", "客户名称", "一级编码", "一级名称", "产品编码",
            "产品名称", "前后期状态", "维护期类型", "产品模块", "产品方案金额", "开始日期", "结束日期", "匹配财务表",
            "匹配财务-市场部门", "匹配财务-责任人", "匹配财务-大客户组", "加工后部门", "合同大类", "签署时间" };
        try (XSSFWorkbook workbook = new XSSFWorkbook())
        {
            Sheet sheet = workbook.createSheet("Sheet1");
            Row header = sheet.createRow(0);
            for (int c = 0; c < headers.length; c++) header.createCell(c).setCellValue(headers[c]);
            String[] categories = { "标准维护", "商务新签", "制度包" };
            for (int i = 0; i < categories.length; i++)
            {
                Row row = sheet.createRow(i + 1);
                row.createCell(0).setCellValue("HT-" + i);
                row.createCell(2).setCellValue("实际客户");
                row.createCell(3).setCellValue("客户简称");
                row.createCell(6).setCellValue("P-" + i);
                row.createCell(7).setCellValue("产品");
                row.createCell(11).setCellValue(i == 0 ? "100.25" : i == 1 ? "2,000.50" : "0");
                row.createCell(19).setCellValue(categories[i]);
                row.createCell(20).setCellValue("2025/11/01 15:16:17");
            }
            sheet.getRow(2).getCell(20).setCellValue(45962.5); // 2025-11-01 12:00:00，未设置日期样式
            sheet.getRow(3).getCell(20).setCellFormula("DATE(2025,11,3)+TIME(10,11,12)");
            workbook.getCreationHelper().createFormulaEvaluator().evaluateAll();
            var mapped = rowsBySheet(parseHistory(bytes(workbook)));
            for (int i = 0; i < 3; i++)
            {
                String type = new String[]{"xinqian_standard", "xinqian_commerce", "xinqian_product"}[i];
                Map<?, ?> values = new ObjectMapper().readValue(mapped.get(type).get(0).getDataJson(), Map.class);
                if (!"实际客户".equals(values.get("客户名称"))) throw new AssertionError("应使用实际客户名称");
                String key = i == 0 ? "维护金额" : "售卖金额";
                if (new java.math.BigDecimal(values.get(key).toString()).compareTo(
                    new java.math.BigDecimal(new String[]{"100.25", "2000.50", "0"}[i])) != 0)
                    throw new AssertionError("实际金额必须来自产品方案金额");
                if (!values.get("签署时间").toString().contains(new String[]{"15:16:17", "12:00:00", "10:11:12"}[i]))
                    throw new AssertionError("日期应保留时分秒：" + values.get("签署时间"));
                if (!"".equals(values.get("维护开始日期"))) throw new AssertionError("空白日期不能变成默认日期");
            }
            sheet.getRow(1).createCell(12).setCellValue("2024-02-29 08:30:00");
            parseHistory(bytes(workbook)); // 原本空白的日期补填后可再导入
            for (String[] invalid : new String[][]{{"合同大类", "未知", "合同大类"},
                {"产品方案金额", "金额有误", "产品方案金额"}, {"开始日期", "2025-02-29", "日期不存在"},
                {"签署时间", "2024-11-01", "2025年"}})
            {
                int column = java.util.Arrays.asList(headers).indexOf(invalid[0]);
                var cell = sheet.getRow(1).getCell(column);
                String original = cell.getStringCellValue();
                cell.setCellValue(invalid[1]);
                try { parseHistory(bytes(workbook)); throw new AssertionError("应拒绝：" + invalid[0]); }
                catch (InvocationTargetException error) {
                    String message = error.getCause().getMessage();
                    if (!message.contains("Sheet1") || !message.contains("2") || !message.contains(invalid[2])) throw error;
                }
                cell.setCellValue(original);
            }
            header.getCell(11).setCellValue("错误表头");
            try { parseHistory(bytes(workbook)); throw new AssertionError("必须先校验表头"); }
            catch (InvocationTargetException error) {
                if (!error.getCause().getMessage().contains("缺少必需表头")) throw error;
            }
        }
    }

    private static void historicalSourceTemplateIsAccepted(String path) throws Exception
    {
        var rows = rowsBySheet(parseHistory(new BytesMultipartFile("history.xlsx", Files.readAllBytes(new File(path).toPath()))));
        if (rows.values().stream().mapToInt(List::size).sum() != 5) throw new AssertionError("桌面样例应解析出5条数据，忽略空行");
        for (CrmCompletedData row : rows.get("xinqian_product"))
        {
            Map<?, ?> values = new ObjectMapper().readValue(row.getDataJson(), Map.class);
            if (!row.getResponsible().equals(values.get("匹配财务-责任人"))
                || new java.math.BigDecimal(values.get("售卖金额").toString()).compareTo(
                    new java.math.BigDecimal(values.get("产品方案金额").toString())) != 0)
                throw new AssertionError("原文件的责任人和金额映射有误");
        }
    }

    private static MultipartFile bytes(XSSFWorkbook workbook) throws IOException
    {
        try (ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            workbook.write(output); return new BytesMultipartFile("history.xlsx", output.toByteArray());
        }
    }

    private static Object parseHistory(MultipartFile file) throws Exception
    {
        CrmCompletedServiceImpl service = new CrmCompletedServiceImpl();
        Field owner = CrmCompletedServiceImpl.class.getDeclaredField("userMapper");
        owner.setAccessible(true);
        owner.set(service, Proxy.newProxyInstance(SysUserMapper.class.getClassLoader(), new Class<?>[]{SysUserMapper.class},
            (proxy, method, args) -> null));
        Method parse = CrmCompletedServiceImpl.class.getDeclaredMethod("parseWorkbook", MultipartFile.class, Integer.class);
        parse.setAccessible(true);
        return parse.invoke(service, file, 2025);
    }

    private static MultipartFile invoicePaymentWorkbook(String sheetType, String category) throws IOException
    {
        try (XSSFWorkbook workbook = new XSSFWorkbook(); ByteArrayOutputStream output = new ByteArrayOutputStream())
        {
            Sheet sheet = workbook.createSheet(CrmCompletedTemplateConfig.sheetName(sheetType));
            Row header = sheet.createRow(0);
            String[] headers = CrmCompletedTemplateConfig.headers(sheetType);
            for (int c = 0; c < headers.length; c++) header.createCell(c).setCellValue(headers[c]);
            Row row = sheet.createRow(1);
            row.createCell(0).setCellValue(CrmCompletedTemplateConfig.KAIPIAO.equals(sheetType) ? "本周开票" : "本周回款");
            if (!category.isEmpty()) row.createCell(1).setCellValue(category);
            row.createCell(2).setCellValue("新签文件交换");
            row.createCell(3).setCellValue("客户A");
            row.createCell(27).setCellValue("第1笔");
            row.createCell(30).setCellValue("10000");
            workbook.write(output);
            return new BytesMultipartFile("completed.xlsx", output.toByteArray());
        }
    }

    private static MultipartFile productWorkbook(String customerNature) throws IOException
    {
        try (XSSFWorkbook workbook = new XSSFWorkbook(); ByteArrayOutputStream output = new ByteArrayOutputStream())
        {
            Sheet sheet = workbook.createSheet(CrmCompletedTemplateConfig.sheetName(CrmCompletedTemplateConfig.XINQIAN_PRODUCT));
            Row header = sheet.createRow(0);
            String[] headers = CrmCompletedTemplateConfig.headers(CrmCompletedTemplateConfig.XINQIAN_PRODUCT);
            for (int c = 0; c < headers.length; c++) header.createCell(c).setCellValue(headers[c]);
            Row row = sheet.createRow(1);
            row.createCell(1).setCellValue("HT-001");
            row.createCell(3).setCellValue("客户A");
            row.createCell(4).setCellValue("CP-001");
            row.createCell(5).setCellValue("产品B");
            row.createCell(8).setCellValue(customerNature);
            workbook.write(output);
            return new BytesMultipartFile("completed.xlsx", output.toByteArray());
        }
    }

    private static MultipartFile commerceWorkbook(String customerNature) throws IOException
    {
        try (XSSFWorkbook workbook = new XSSFWorkbook(); ByteArrayOutputStream output = new ByteArrayOutputStream())
        {
            Sheet sheet = workbook.createSheet(CrmCompletedTemplateConfig.sheetName(CrmCompletedTemplateConfig.XINQIAN_COMMERCE));
            Row header = sheet.createRow(0);
            String[] headers = CrmCompletedTemplateConfig.headers(CrmCompletedTemplateConfig.XINQIAN_COMMERCE);
            for (int c = 0; c < headers.length; c++) header.createCell(c).setCellValue(headers[c]);
            Row row = sheet.createRow(1);
            row.createCell(1).setCellValue("HT-002");
            row.createCell(3).setCellValue("客户C");
            row.createCell(4).setCellValue("CP-002");
            row.createCell(5).setCellValue("产品D");
            row.createCell(8).setCellValue(customerNature);
            workbook.write(output);
            return new BytesMultipartFile("completed.xlsx", output.toByteArray());
        }
    }

    private static Object parse(MultipartFile file) throws Exception
    {
        CrmCompletedServiceImpl service = new CrmCompletedServiceImpl();
        Method method = CrmCompletedServiceImpl.class.getDeclaredMethod("parseWorkbook", MultipartFile.class);
        method.setAccessible(true);
        return method.invoke(service, file);
    }

    @SuppressWarnings("unchecked")
    private static Map<String, List<CrmCompletedData>> rowsBySheet(Object parsed) throws Exception
    {
        Field field = parsed.getClass().getDeclaredField("rowsBySheet");
        field.setAccessible(true);
        return (Map<String, List<CrmCompletedData>>) field.get(parsed);
    }

    private static class BytesMultipartFile implements MultipartFile
    {
        private final String fileName;
        private final byte[] bytes;

        private BytesMultipartFile(String fileName, byte[] bytes)
        {
            this.fileName = fileName;
            this.bytes = bytes;
        }

        @Override public String getName() { return "file"; }
        @Override public String getOriginalFilename() { return fileName; }
        @Override public String getContentType() { return "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"; }
        @Override public boolean isEmpty() { return bytes.length == 0; }
        @Override public long getSize() { return bytes.length; }
        @Override public byte[] getBytes() { return bytes.clone(); }
        @Override public InputStream getInputStream() { return new ByteArrayInputStream(bytes); }
        @Override public void transferTo(File dest) throws IOException
        {
            try (FileOutputStream output = new FileOutputStream(dest)) { output.write(bytes); }
        }
    }
}
