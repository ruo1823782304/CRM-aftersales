package com.ruoyi.system.utils;

import java.io.FileOutputStream;
import java.io.FileInputStream;
import java.util.LinkedHashMap;
import java.util.Map;
import org.apache.poi.ss.usermodel.DataValidation;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;

/** 无测试框架依赖的“已完成”模板配置和下拉框回归测试。 */
public class CrmCompletedWorkbookUtilsTest
{
    public static void main(String[] args) throws Exception
    {
        verifyBusinessKeys();
        if (java.util.Arrays.asList(args).contains("--keys-only")) return;
        verifyCompletedCategoryMapping();
        verifyTemplateHeadersAndDropdowns(args.length == 0 ? null : args[0]);
        if (args.length >= 3) verifyExistingTemplate(args[1], args[2]);
    }

    private static void verifyExistingTemplate(String sourcePath, String outputPath) throws Exception
    {
        try (FileInputStream input = new FileInputStream(sourcePath);
             XSSFWorkbook workbook = new XSSFWorkbook(input))
        {
            CrmCompletedWorkbookUtils.clearDataRows(workbook);
            CrmCompletedWorkbookUtils.applyDropdowns(workbook);
            for (String sheetType : CrmCompletedTemplateConfig.sheetTypes())
            {
                Sheet sheet = workbook.getSheet(CrmCompletedTemplateConfig.sheetName(sheetType));
                assertEquals(0, sheet.getLastRowNum());
                if (sheet.getDataValidations().isEmpty())
                {
                    throw new AssertionError(sheet.getSheetName() + " 缺少下拉框");
                }
            }
            try (FileOutputStream output = new FileOutputStream(outputPath))
            {
                workbook.write(output);
            }
        }
    }

    private static void verifyBusinessKeys()
    {
        Map<String, Object> maintenance = new LinkedHashMap<>();
        maintenance.put("客户名称", "客户A");
        maintenance.put("产品编码", "0123");
        maintenance.put("产品名称", "产品B");
        maintenance.put("合同编号", "HT-001");
        for (String type : new String[]{CrmCompletedTemplateConfig.XINQIAN_STANDARD, CrmCompletedTemplateConfig.XINQIAN_WORK_ORDER,
                CrmCompletedTemplateConfig.XINQIAN_PRODUCT, CrmCompletedTemplateConfig.XINQIAN_COMMERCE})
        {
            assertEquals(java.util.List.of("客户名称", "产品编码", "产品名称", "合同编号"),
                    java.util.Arrays.asList(CrmCompletedTemplateConfig.primaryKeyFields(type)));
            String key = CrmCompletedTemplateConfig.businessKey(type, maintenance);
            assertEquals("客户A\u001F0123\u001F0123-产品B\u001FHT-001", key);
            for (String field : CrmCompletedTemplateConfig.primaryKeyFields(type))
            {
                Map<String, Object> changed = new LinkedHashMap<>(maintenance);
                changed.put(field, ""); assertEquals("", CrmCompletedTemplateConfig.businessKey(type, changed));
                changed.put(field, "其他值");
                if (key.equals(CrmCompletedTemplateConfig.businessKey(type, changed))) throw new AssertionError(field + "必须参与判重");
            }
            Map<String, Object> changed = new LinkedHashMap<>(maintenance);
            changed.put("客服专员", "另一人"); changed.put("维护金额", "100"); changed.put("签署时间", "2026-12-10");
            assertEquals(key, CrmCompletedTemplateConfig.businessKey(type, changed));
        }

        Map<String, Object> invoice = new LinkedHashMap<>();
        invoice.put("客户名称", "客户A");
        invoice.put("开票大类", "标准维护");
        invoice.put("开票类型", "存量维护");
        invoice.put("回款笔次", "第1笔");
        assertEquals("标准维护\u001F存量维护\u001F第1笔",
                CrmCompletedTemplateConfig.businessKey(CrmCompletedTemplateConfig.KAIPIAO, invoice));

        Map<String, Object> payment = new LinkedHashMap<>();
        payment.put("客户名称", "客户B");
        payment.put("回款大类", "标准维护");
        payment.put("回款类型", "存量维护");
        payment.put("回款笔次", "第2笔");
        assertEquals("标准维护\u001F存量维护\u001F第2笔",
                CrmCompletedTemplateConfig.businessKey(CrmCompletedTemplateConfig.HUIKUAN, payment));

        payment.remove("回款大类");
        assertEquals("", CrmCompletedTemplateConfig.businessKey(CrmCompletedTemplateConfig.HUIKUAN, payment));
        payment.put("回款大类", "标准维护");
        payment.remove("回款类型");
        assertEquals("", CrmCompletedTemplateConfig.businessKey(CrmCompletedTemplateConfig.HUIKUAN, payment));
    }

    private static void verifyCompletedCategoryMapping()
    {
        assertEquals("文件交换", CrmCompletedCategoryUtils.normalize("文件交换"));
        assertEquals("商务类", CrmCompletedCategoryUtils.majorCategory("文件交换"));
        assertEquals("商务类", CrmCompletedCategoryUtils.majorCategory("商务款项"));
        assertEquals(null, CrmCompletedCategoryUtils.normalize(""));
        assertEquals(null, CrmCompletedCategoryUtils.normalize("其他"));
    }

    private static void verifyTemplateHeadersAndDropdowns(String outputPath) throws Exception
    {
        try (XSSFWorkbook workbook = new XSSFWorkbook())
        {
            for (String sheetType : CrmCompletedTemplateConfig.sheetTypes())
            {
                Sheet sheet = workbook.createSheet(CrmCompletedTemplateConfig.sheetName(sheetType));
                Row header = sheet.createRow(0);
                String[] headers = CrmCompletedTemplateConfig.headers(sheetType);
                for (int c = 0; c < headers.length; c++) header.createCell(c).setCellValue(headers[c]);
            }
            CrmCompletedWorkbookUtils.applyDropdowns(workbook);

            int validationCount = 0;
            for (String sheetType : CrmCompletedTemplateConfig.sheetTypes())
            {
                Sheet sheet = workbook.getSheet(CrmCompletedTemplateConfig.sheetName(sheetType));
                validationCount += sheet.getDataValidations().size();
            }
            assertEquals(14, validationCount);
            assertRequiredDropdown(workbook, CrmCompletedTemplateConfig.KAIPIAO, 1);
            assertRequiredDropdown(workbook, CrmCompletedTemplateConfig.HUIKUAN, 1);
            assertEquals("回款类别", CrmCompletedTemplateConfig.headers(CrmCompletedTemplateConfig.HUIKUAN)[51]);
            int lookupIndex = workbook.getSheetIndex("已完成下拉选项");
            if (lookupIndex < 0 || !workbook.isSheetHidden(lookupIndex))
            {
                throw new AssertionError("下拉选项工作表必须存在且隐藏");
            }
            if (outputPath != null)
            {
                try (FileOutputStream output = new FileOutputStream(outputPath))
                {
                    workbook.write(output);
                }
            }
        }
    }

    private static void assertRequiredDropdown(XSSFWorkbook workbook, String sheetType, int column)
    {
        Sheet sheet = workbook.getSheet(CrmCompletedTemplateConfig.sheetName(sheetType));
        for (DataValidation validation : sheet.getDataValidations())
        {
            boolean coversColumn = java.util.Arrays.stream(validation.getRegions().getCellRangeAddresses())
                    .anyMatch(region -> region.getFirstColumn() == column && region.getLastColumn() == column);
            if (coversColumn)
            {
                if (validation.getEmptyCellAllowed())
                {
                    throw new AssertionError(sheet.getSheetName() + "大类下拉框不允许为空");
                }
                return;
            }
        }
        throw new AssertionError(sheet.getSheetName() + "缺少大类必填下拉框");
    }

    private static void assertEquals(Object expected, Object actual)
    {
        if (!java.util.Objects.equals(expected, actual))
        {
            throw new AssertionError("期望 " + expected + "，实际 " + actual);
        }
    }
}
