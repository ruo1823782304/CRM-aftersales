package com.ruoyi.system.controller;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.lang.reflect.Field;
import java.lang.reflect.Proxy;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import jakarta.servlet.ServletOutputStream;
import jakarta.servlet.WriteListener;
import jakarta.servlet.http.HttpServletResponse;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.DataFormat;
import org.apache.poi.ss.usermodel.DataValidation;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import com.ruoyi.common.annotation.Excel;
import com.ruoyi.common.annotation.Excel.Type;
import com.ruoyi.common.utils.poi.ExcelUtil;
import com.ruoyi.system.domain.CrmBusinessLead;

/** 无测试框架依赖的线索跟进模板与逐行解析测试。 */
public class CrmBusinessLeadControllerTest
{
    public static void main(String[] args) throws Exception
    {
        deletesOnlyForLeaders();
        if (args.length == 1 && "delete".equals(args[0])) {
            System.out.println("PASS: lead deletion allows leaders/admins, rejects staff/unknown/disabled roles and retains menu permission");
            return;
        }
        readsLegacySnapshotWithoutRetiredFields();
        validatesExactHeaders();
        parsesCurrentOutcomeTemplate();
        parsesPreviousOutcomeTemplates();
        matchesPageColumnsAndOptions();
        exportsDisplayedSigningDays();
        exportsOnlyRequestedFields();
        exportsDropdownsForEveryLimitedField();
        appliesDropdownsToAllExportedRows();
        parsesDatesAmountsAndIntegers();
        importsLeadNumbersAsPlainText();
        parsesCommonDateRepresentations();
        rejectsInvalidCellWithoutAffectingOtherRows();
        calculatesSigningDatesFromImportedDates();
        preservesImportFailureReasons();
        System.out.println("Business lead checks passed: page/export/template fields, dropdowns, round-trip and legacy imports.");
    }

    private static void deletesOnlyForLeaders() throws Exception
    {
        var user = new com.ruoyi.common.core.domain.entity.SysUser(20L);
        user.setUserName("lead-delete-check"); user.setStatus("0"); user.setDelFlag("0");
        var role = new com.ruoyi.common.core.domain.entity.SysRole(); role.setStatus("0"); user.setRoles(List.of(role));
        var beans = new org.springframework.beans.factory.support.DefaultListableBeanFactory();
        beans.registerSingleton("sysUserMapper", Proxy.newProxyInstance(CrmBusinessLeadControllerTest.class.getClassLoader(),
            new Class<?>[]{com.ruoyi.system.mapper.SysUserMapper.class}, (proxy, method, values) -> user));
        new com.ruoyi.common.utils.spring.SpringUtils().postProcessBeanFactory(beans);
        var controller = new CrmBusinessLeadController();
        int[] deleted = {0};
        Field service = CrmBusinessLeadController.class.getDeclaredField("service"); service.setAccessible(true);
        service.set(controller, Proxy.newProxyInstance(CrmBusinessLeadControllerTest.class.getClassLoader(),
            new Class<?>[]{com.ruoyi.system.service.ICrmBusinessLeadService.class}, (proxy, method, values) -> {
                if (!method.getName().equals("deleteByIds")) throw new AssertionError(method.getName());
                assertEquals(List.of(7L, 8L), List.of((Long[]) values[0]), "批量删除ID原样传递");
                deleted[0]++; return 2;
            }));
        try {
            var login = new com.ruoyi.common.core.domain.model.LoginUser(20L, null, user, java.util.Set.of());
            org.springframework.security.core.context.SecurityContextHolder.getContext().setAuthentication(
                new org.springframework.security.authentication.UsernamePasswordAuthenticationToken(login, null, List.of()));
            for (String key : List.of("admin", "sysadmin", "data_entry", "director", "manager", "team_lead", "staff", "unknown")) {
                role.setRoleKey(key);
                boolean allowed = !List.of("staff", "unknown").contains(key);
                int before = deleted[0];
                assertEquals(allowed, controller.remove(new Long[]{7L, 8L}).isSuccess(), key + "删除权限");
                assertEquals(before + (allowed ? 1 : 0), deleted[0], key + "拒绝时不触及删除服务");
            }
            role.setRoleKey("team_lead"); role.setStatus("1");
            assertEquals(false, controller.remove(new Long[]{7L, 8L}).isSuccess(), "停用组长角色不能删除");
            assertEquals(true, CrmBusinessLeadController.class.getMethod("remove", Long[].class)
                .getAnnotation(org.springframework.security.access.prepost.PreAuthorize.class).value()
                .contains("system:businessLead:remove"), "保留菜单删除授权");
        } finally { org.springframework.security.core.context.SecurityContextHolder.clearContext(); }
    }


    private static void calculatesSigningDatesFromImportedDates() throws Exception
    {
        CrmBusinessLeadController controller = new CrmBusinessLeadController();
        java.time.LocalDate award = java.time.LocalDate.of(2026, 11, 6);
        try (Workbook workbook = new XSSFWorkbook())
        {
            Sheet sheet = workbook.createSheet("线索跟进");
            Row header = sheet.createRow(0);
            String[] columns = expectedCurrentHeaders();
            for (int i = 0; i < columns.length; i++) header.createCell(i).setCellValue(columns[i]);
            Row row = sheet.createRow(1);
            row.createCell(0).setCellValue("中标未签署合同");
            row.createCell(11).setCellValue("投果-中标");
            row.createCell(12).setCellValue("2026-11-06");
            CrmBusinessLead lead = controller.parseRow(row, new DataFormatter());
            lead.setLeadDisposition("中标");
            lead.setContractSigned("否");
            assertEquals(award.plusDays(42), com.ruoyi.system.utils.CrmSigningChangeRules.firstDeadline(lead), "导入日期计算签合截止日");
            for (java.util.Date date : List.of(java.sql.Date.valueOf(award),
                java.util.Date.from(award.atStartOfDay(java.time.ZoneId.of("Asia/Shanghai")).toInstant()),
                java.sql.Timestamp.valueOf(award.atStartOfDay())))
            {
                lead.setStakeDate(date);
                assertEquals(award.plusDays(42), com.ruoyi.system.utils.CrmSigningChangeRules.deadline(lead), "兼容Excel、页面和数据库日期");
                lead.setNeedChange("否");
                com.ruoyi.system.utils.CrmSigningChangeRules.validateDecision(lead, award.plusDays(14));
                assertEquals("否", lead.getGenerateChange(), "日期校验后正常生成变更决定");
            }
        }
    }

    private static void preservesImportFailureReasons() throws Exception
    {
        var method = CrmBusinessLeadController.class.getDeclaredMethod("rootMessage", Exception.class);
        method.setAccessible(true);
        CrmBusinessLeadController controller = new CrmBusinessLeadController();
        String reason = "签合剩余时间在28天内（含超期），是否需要变更、是否生成变更必填";
        assertEquals(reason, method.invoke(controller, new com.ruoyi.common.exception.ServiceException(reason)), "保留业务校验原因");
        assertEquals(reason, method.invoke(controller, new IllegalArgumentException(reason, new UnsupportedOperationException())), "底层无文字时保留外层原因");
        String diagnostic = (String) method.invoke(controller, new UnsupportedOperationException());
        if (!diagnostic.contains("UnsupportedOperationException") || !diagnostic.contains("后台日志"))
            throw new AssertionError("未知错误必须提供排查信息，实际：" + diagnostic);
    }

    private static void readsLegacySnapshotWithoutRetiredFields() throws Exception
    {
        ObjectMapper json = new ObjectMapper();
        CrmBusinessLead row = json.readValue("{\"id\":7,\"leadNumber\":\"KEEP-7\",\"customerName\":\"现行客户\","
            + "\"focusFlag\":\"本周新增\",\"leadStatus\":\"旧状态\",\"followUpPlan\":\"旧说明\",\"freezeDeadline\":\"2026-01-01\"}", CrmBusinessLead.class);
        assertEquals("KEEP-7", row.getLeadNumber(), "旧快照保留现行业务字段");
        assertEquals("现行客户", row.getCustomerName(), "旧快照保留客户");
        Map<?, ?> serialized = json.convertValue(row, Map.class);
        for (String retired : List.of("leadStatus", "followUpPlan", "freezeDeadline", "focusFlag"))
            assertEquals(false, serialized.containsKey(retired), "不再输出废弃字段" + retired);
    }

    private static void importsLeadNumbersAsPlainText() throws Exception
    {
        CrmBusinessLeadController controller = new CrmBusinessLeadController();
        try (XSSFWorkbook workbook = new XSSFWorkbook())
        {
            Sheet sheet = workbook.createSheet("线索跟进");
            DataFormat dataFormat = workbook.createDataFormat();
            CellStyle scientificStyle = workbook.createCellStyle();
            scientificStyle.setDataFormat(dataFormat.getFormat("0.00E+00"));

            Row numericRow = sheet.createRow(1);
            numericRow.createCell(26).setCellValue(20001392600000D);
            numericRow.getCell(26).setCellStyle(scientificStyle);
            assertEquals("2.00E+13", new DataFormatter().formatCellValue(numericRow.getCell(26)), "Excel科学计数显示");
            assertEquals("20001392600000", controller.parseRow(numericRow, new DataFormatter()).getLeadNumber(), "数字编号按文本导入");

            Row scientificTextRow = sheet.createRow(2);
            scientificTextRow.createCell(26).setCellValue("2.50E+13");
            assertEquals("25000000000000", controller.parseRow(scientificTextRow, new DataFormatter()).getLeadNumber(), "科学计数字符串展开");

            Row ordinaryTextRow = sheet.createRow(3);
            ordinaryTextRow.createCell(26).setCellValue("L-001");
            assertEquals("L-001", controller.parseRow(ordinaryTextRow, new DataFormatter()).getLeadNumber(), "普通文本编号保持不变");
        }
    }

    private static void validatesExactHeaders() throws Exception
    {
        CrmBusinessLeadController controller = new CrmBusinessLeadController();
        try (XSSFWorkbook workbook = new XSSFWorkbook())
        {
            Row row = workbook.createSheet("线索跟进").createRow(0);
            String[] headers = headers();
            String[] expected = expectedHeaders();
            assertEquals(expected.length, headers.length, "模板字段数量");
            for (int i = 0; i < expected.length; i++) assertEquals(expected[i], headers[i], "第" + (i + 1) + "列表头");
            for (int i = 0; i < headers.length; i++) row.createCell(i).setCellValue(headers[i]);
            controller.validateHeaderRow(row, new DataFormatter());
            row.getCell(4).setCellValue("错误表头");
            expectFailure(() -> controller.validateHeaderRow(row, new DataFormatter()), "第5列");
        }
    }

    private static void exportsOnlyRequestedFields()
    {
        List<Field> exported = new ArrayList<>();
        for (Field field : CrmBusinessLead.class.getDeclaredFields())
        {
            if (field.getAnnotation(Excel.class) != null) exported.add(field);
        }
        exported.sort(Comparator.comparingInt(field -> field.getAnnotation(Excel.class).sort()));
        String[] expected = expectedCurrentHeaders();
        assertEquals(expected.length, exported.size(), "导出字段数量");
        for (int i = 0; i < expected.length; i++)
            assertEquals(expected[i], exported.get(i).getAnnotation(Excel.class).name(), "第" + (i + 1) + "列导出表头");
    }

    private static void matchesPageColumnsAndOptions() throws Exception
    {
        String page = Files.readString(Path.of("frontend/src/pages/BusinessLead/List.tsx"));
        String definition = page.substring(page.indexOf("const FIELD_COLUMNS:"), page.indexOf("const selectOptions"));
        var matcher = Pattern.compile("key: '([^']+)', title: '([^']+)'").matcher(definition);
        List<String> titles = new ArrayList<>();
        while (matcher.find())
            if (!List.of("needChange", "generateChange").contains(matcher.group(1))) titles.add(matcher.group(2));
        titles.addAll(List.of("签合截止日期", "签合时间剩余", "是否需要变更", "是否生成变更"));
        assertEquals(List.of(expectedCurrentHeaders()), titles, "页面与Excel字段顺序");
        Map<String, String> constants = Map.ofEntries(
            Map.entry("followUpStatus", "LEAD_STATUSES"), Map.entry("customerNature", "CUSTOMER_NATURES"),
            Map.entry("promotionProduct", "PROMOTION_PRODUCTS"), Map.entry("cycleDays", "CYCLE_DAYS"),
            Map.entry("needChange", "YES_NO"), Map.entry("generateChange", "YES_NO"),
            Map.entry("currentStage", "STAGES"), Map.entry("stakeStatus", "STAKE_STATUSES"),
            Map.entry("groupChatReturned", "YES_NO"), Map.entry("fiveStakeExecution", "FIVE_STAKES"),
            Map.entry("customerHasBudget", "YES_NO"), Map.entry("ourCompanyIsIntendedVendor", "YES_NO"),
            Map.entry("projectHasHandshake", "YES_NO"), Map.entry("statusCategory", "STATUS_CATEGORIES"));
        for (var entry : constants.entrySet())
        {
            matcher = Pattern.compile("const " + entry.getValue() + "[^=]*= \\[([\\s\\S]*?)\\];").matcher(page);
            if (!matcher.find()) throw new AssertionError("找不到页面选项：" + entry.getValue());
            var options = Pattern.compile("'([^']+)'|([0-9]+)").matcher(matcher.group(1));
            List<String> values = new ArrayList<>();
            while (options.find()) values.add(options.group(1) == null ? options.group(2) : options.group(1));
            assertEquals(values, List.of(CrmBusinessLead.class.getDeclaredField(entry.getKey()).getAnnotation(Excel.class).combo()), entry.getKey() + "页面与Excel选项");
        }
    }

    private static void exportsDisplayedSigningDays() throws Exception
    {
        List<CrmBusinessLead> rows = new ArrayList<>();
        for (Integer days : new Integer[] { -5, 0, 28, null })
        {
            CrmBusinessLead row = new CrmBusinessLead();
            row.setFollowUpStatus("中标未签署合同");
            row.setSigningRemainingDays(days);
            rows.add(row);
        }
        ExcelUtil<CrmBusinessLead> util = new ExcelUtil<>(CrmBusinessLead.class);
        util.init(rows, "线索跟进数据", "", Type.EXPORT);
        util.writeSheet();
        Field field = ExcelUtil.class.getDeclaredField("wb");
        field.setAccessible(true);
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (Workbook workbook = (Workbook) field.get(util)) { workbook.write(bytes); }
        try (Workbook workbook = new XSSFWorkbook(new ByteArrayInputStream(bytes.toByteArray())))
        {
            Sheet sheet = workbook.getSheetAt(0);
            DataFormatter formatter = new DataFormatter();
            CrmBusinessLeadController controller = new CrmBusinessLeadController();
            controller.validateHeaderRow(sheet.getRow(0), formatter);
            String[] displayed = { "超期 5 天", "0 天", "28 天", "—" };
            for (int i = 0; i < displayed.length; i++)
            {
                assertEquals(displayed[i], formatter.formatCellValue(sheet.getRow(i + 1).getCell(31)), "签合剩余显示");
                assertEquals("中标未签署合同", controller.parseRow(sheet.getRow(i + 1), formatter).getFollowUpStatus(), "导出可回读");
            }
        }
    }

    private static void parsesPreviousOutcomeTemplates() throws Exception
    {
        List<String> columns = new ArrayList<>(List.of(expectedHeaders()));
        columns.set(0, "线索状态");
        columns.addAll(4, List.of("产出（金额：万元）", "是否签署合同", "合同编号", "合同客户", "合同产品"));
        columns.add("是否生成变更");
        CrmBusinessLeadController controller = new CrmBusinessLeadController();
        try (Workbook workbook = new XSSFWorkbook())
        {
            for (int size : new int[] { columns.size(), columns.size() - 1 })
            {
                Sheet sheet = workbook.createSheet("旧模板" + size);
                Row header = sheet.createRow(0);
                for (int i = 0; i < size; i++) header.createCell(i).setCellValue(columns.get(i));
                controller.validateHeaderRow(header, new DataFormatter());
                Row row = sheet.createRow(1);
                row.createCell(0).setCellValue("中标");
                row.createCell(4).setCellValue(12.5);
                row.createCell(5).setCellValue("是");
                row.createCell(6).setCellValue("HT-001");
                row.createCell(7).setCellValue("客户甲");
                row.createCell(8).setCellValue("产品乙");
                row.createCell(31).setCellValue("L-001");
                CrmBusinessLead parsed = controller.parseRow(row, new DataFormatter());
                assertEquals("中标", parsed.getLeadDisposition(), "旧模板线索状态");
                assertEquals("是", parsed.getContractSigned(), "旧模板签署状态");
                assertEquals("HT-001", parsed.getContractNo(), "旧模板合同编号");
                assertEquals("客户甲", parsed.getContractCustomer(), "旧模板合同客户");
                assertEquals("产品乙", parsed.getContractProduct(), "旧模板合同产品");
                assertEquals("L-001", parsed.getLeadNumber(), "旧模板线索编号");
            }
        }
    }

    private static void exportsDropdownsForEveryLimitedField() throws Exception
    {
        Map<String, String> expected = Map.ofEntries(
            Map.entry("followUpStatus", "线索放弃|中标未签署合同|中标已签署合同|跟进中"),
            Map.entry("customerNature", "无商务客户|责任商务客户|新客户|非责任商务客户"),
            Map.entry("promotionProduct", "版本升级类|新品推广-S金数|新品推广-财务公司EAST|新品推广-数据治理|新品推广-统一监管报送|新品推广-一表通|新品推广-征信|功能改造类|接口改造类"),
            Map.entry("cycleDays", "14|28|42|56"),
            Map.entry("needChange", "是|否"),
            Map.entry("generateChange", "是|否"),
            Map.entry("currentStage", "立项|交流|预算|报价|投标|投果-中标|投果-败标"),
            Map.entry("stakeStatus", "预算获取|A价登记|正式报价|方案交流|日常跟进|投标结果登记|投标"),
            Map.entry("groupChatReturned", "是|否"),
            Map.entry("fiveStakeExecution", "搞清核心决策人|搞清最主要竞争对手|谋定更高价格方案|谋定中标方案|拿谋定方案去影响核心决策人"),
            Map.entry("customerHasBudget", "是|否"),
            Map.entry("ourCompanyIsIntendedVendor", "是|否"),
            Map.entry("projectHasHandshake", "是|否"),
            Map.entry("statusCategory", "意向沟通|方案交流|关系建联|需求确认|采购竞争|价格磋商|预售沟通|合同签署")
        );
        for (Map.Entry<String, String> entry : expected.entrySet())
        {
            Excel excel = CrmBusinessLead.class.getDeclaredField(entry.getKey()).getAnnotation(Excel.class);
            assertEquals(entry.getValue(), String.join("|", excel.combo()), entry.getKey() + "导出下拉选项");
        }
    }

    private static void appliesDropdownsToAllExportedRows() throws Exception
    {
        List<CrmBusinessLead> rows = new ArrayList<>();
        for (int index = 0; index < 150; index++) rows.add(new CrmBusinessLead());
        ExcelUtil<CrmBusinessLead> util = new ExcelUtil<>(CrmBusinessLead.class);
        util.init(rows, "线索跟进数据", "", Type.EXPORT);
        util.writeSheet();
        Field workbookField = ExcelUtil.class.getDeclaredField("wb");
        workbookField.setAccessible(true);
        try (Workbook workbook = (Workbook) workbookField.get(util))
        {
            List<? extends DataValidation> validations = workbook.getSheetAt(0).getDataValidations();
            assertEquals(14, validations.size(), "导出受限字段下拉框数量");
            for (DataValidation validation : validations)
            {
                int lastRow = validation.getRegions().getCellRangeAddresses()[0].getLastRow();
                if (lastRow < rows.size()) throw new AssertionError("导出下拉框未覆盖全部数据行，末行=" + lastRow);
            }
        }
    }

    private static void parsesDatesAmountsAndIntegers() throws Exception
    {
        CrmBusinessLeadController controller = new CrmBusinessLeadController();
        try (XSSFWorkbook workbook = new XSSFWorkbook())
        {
            Sheet sheet = workbook.createSheet("线索跟进");
            Row header = sheet.createRow(0);
            String[] columns = expectedHeaders();
            for (int i = 0; i < columns.length; i++) header.createCell(i).setCellValue(columns[i]);
            controller.validateHeaderRow(header, new DataFormatter());
            Row row = sheet.createRow(1);
            row.createCell(0).setCellValue("旧关注值直接忽略");
            row.createCell(3).setCellValue(123.45);
            row.createCell(4).setCellValue("2026/08/07");
            row.createCell(5).setCellValue("28");
            row.createCell(23).setCellValue("客户A");
            row.createCell(26).setCellValue("L-001");
            row.createCell(27).setCellValue("张三、李四");
            row.createCell(28).setCellValue("王五");
            CrmBusinessLead value = controller.parseRow(row, new DataFormatter());
            assertEquals(null, value.getOutputAmount(), "旧预计产出列忽略，不写入产出");
            assertEquals(28, value.getCycleDays(), "时间周期");
            assertEquals("2026-08-07", com.ruoyi.common.utils.poi.CrmExcelDates.format(value.getExpectedCompletionDate()), "应完成时间");
            assertEquals("张三、李四", value.getCustomerRelationOwner(), "多人客户关系负责人");
            assertEquals("王五", value.getBusinessOwner(), "业务负责人");
        }
    }

    private static void parsesCommonDateRepresentations() throws Exception
    {
        CrmBusinessLeadController controller = new CrmBusinessLeadController();
        try (XSSFWorkbook workbook = new XSSFWorkbook())
        {
            Row row = workbook.createSheet("线索跟进").createRow(1);
            row.createCell(4).setCellValue("2026/8/7");
            row.createCell(7).setCellValue("2026-8-08");
            row.createCell(11).setCellValue("2026.08.09");
            row.createCell(14).setCellValue("2026年8月10日");
            row.createCell(16).setCellValue(java.sql.Date.valueOf("2026-08-11"));
            row.createCell(17).setCellValue("20260812");
            row.createCell(25).setCellValue("2026/08/13 09:30:00");
            CrmBusinessLead value = controller.parseRow(row, new DataFormatter());
            assertEquals("2026-08-07", com.ruoyi.common.utils.poi.CrmExcelDates.format(value.getExpectedCompletionDate()), "斜杠日期");
            assertEquals("2026-08-08", com.ruoyi.common.utils.poi.CrmExcelDates.format(value.getExpectedChangeDate()), "短月份日期");
            assertEquals("2026-08-09", com.ruoyi.common.utils.poi.CrmExcelDates.format(value.getStakeDate()), "点分隔日期");
            assertEquals("2026-08-10", com.ruoyi.common.utils.poi.CrmExcelDates.format(value.getReturnDate()), "中文日期");
            assertEquals("2026-08-11", com.ruoyi.common.utils.poi.CrmExcelDates.format(value.getFiveStakeDate()), "Excel原生日期");
            assertEquals("2026-08-12", com.ruoyi.common.utils.poi.CrmExcelDates.format(value.getFiveStakeReviewDate()), "紧凑日期");
            assertEquals("2026-08-13", com.ruoyi.common.utils.poi.CrmExcelDates.format(value.getLeadConfirmationDate()), "带时间日期");
        }
    }

    private static void rejectsInvalidCellWithoutAffectingOtherRows() throws Exception
    {
        CrmBusinessLeadController controller = new CrmBusinessLeadController();
        try (XSSFWorkbook workbook = new XSSFWorkbook())
        {
            Sheet sheet = workbook.createSheet("线索跟进");
            Row bad = sheet.createRow(1);
            bad.createCell(4).setCellValue("不是日期");
            Row good = sheet.createRow(2);
            good.createCell(4).setCellValue("2026-08-08");
            expectFailure(() -> controller.parseRow(bad, new DataFormatter()), "日期格式不正确");
            CrmBusinessLead parsed = controller.parseRow(good, new DataFormatter());
            assertEquals("2026-08-08", com.ruoyi.common.utils.poi.CrmExcelDates.format(parsed.getExpectedCompletionDate()), "后续正确行仍可解析");
        }
    }

    private static String[] headers() throws Exception
    {
        Field field = CrmBusinessLeadController.class.getDeclaredField("LEGACY_HEADERS");
        field.setAccessible(true);
        return ((String[]) field.get(null)).clone();
    }

    private static void parsesCurrentOutcomeTemplate() throws Exception
    {
        CrmBusinessLeadController controller = new CrmBusinessLeadController();
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        ServletOutputStream output = new ServletOutputStream()
        {
            @Override public void write(int value) { bytes.write(value); }
            @Override public boolean isReady() { return true; }
            @Override public void setWriteListener(WriteListener listener) {}
        };
        HttpServletResponse response = (HttpServletResponse) Proxy.newProxyInstance(
            HttpServletResponse.class.getClassLoader(), new Class<?>[] { HttpServletResponse.class },
            (proxy, method, args) -> "getOutputStream".equals(method.getName()) ? output : null);
        controller.importTemplate(response);
        try (XSSFWorkbook workbook = new XSSFWorkbook(new ByteArrayInputStream(bytes.toByteArray())))
        {
            Sheet sheet = workbook.getSheetAt(0);
            Row header = sheet.getRow(0);
            DataFormatter formatter = new DataFormatter();
            controller.validateHeaderRow(header, formatter);
            String[] columns = expectedCurrentHeaders();
            assertEquals(columns.length, (int) header.getLastCellNum(), "下载模板列数");
            for (int i = 0; i < columns.length; i++)
            {
                assertEquals(columns[i], formatter.formatCellValue(header.getCell(i)), "下载模板表头");
                assertEquals(columns[i], workbook.getSheet("填写说明").getRow(i + 1).getCell(0).getStringCellValue(), "填写说明字段");
            }
            for (DataValidation validation : sheet.getDataValidations())
            {
                int column = validation.getRegions().getCellRangeAddresses()[0].getFirstColumn();
                var annotation = java.util.Arrays.stream(CrmBusinessLead.class.getDeclaredFields())
                    .map(f -> f.getAnnotation(Excel.class)).filter(e -> e != null && e.sort() == column).findFirst().orElseThrow();
                assertEquals(List.of(annotation.combo()), List.of(validation.getValidationConstraint().getExplicitListValues()), "模板与导出选项" + column);
            }
            assertEquals(14, sheet.getDataValidations().size(), "模板下拉数量");
            Row row = sheet.getRow(1);
            row.createCell(0).setCellValue("中标已签署合同");
            row.createCell(4).setCellValue("12.50");
            row.createCell(5).setCellValue("2E+13");
            row.createCell(27).setCellValue("L-001");
            CrmBusinessLead parsed = controller.parseRow(row, formatter);
            assertEquals("中标已签署合同", parsed.getFollowUpStatus(), "跟进情况");
            assertEquals(new BigDecimal("12.50"), parsed.getOutputAmount(), "产出金额");
            assertEquals("2E+13", parsed.getContractNo(), "手填合同编号保留原文本");
            assertEquals("L-001", parsed.getLeadNumber(), "新增列后线索编号");
            assertEquals(null, parsed.getSigningDeadline(), "系统计算列不导入");
            for (String status : List.of("线索放弃", "中标未签署合同", "中标已签署合同", "跟进中"))
            {
                row.getCell(0).setCellValue(status);
                assertEquals(status, controller.parseRow(row, formatter).getFollowUpStatus(), "四项跟进情况可导入");
            }
        }
    }

    private static String[] expectedCurrentHeaders()
    {
        return new String[] {
            "跟进情况", "客户性质", "推广产品", "预计产出（金额：万元）", "产出（金额：万元）", "合同编号",
            "应完成时间", "时间周期", "预计变更时间", "变更次数", "异常原因", "当前节点", "打桩日期", "打桩情况",
            "交流群是否回传", "回传日期", "五个桩子执行情况", "五个桩子打桩日期", "五个桩子review日期",
            "客户是否有预算", "我司是否是意向厂商", "工程是否握手", "状态分类", "跟进情况说明", "客户名称", "线索名称",
            "确认线索日期", "线索编号", "客户关系负责人", "业务负责人", "签合截止日期", "签合时间剩余", "是否需要变更", "是否生成变更"
        };
    }

    private static String[] expectedHeaders()
    {
        return new String[] {
            "关注标识", "客户性质", "推广产品", "预计产出（金额：万元）", "应完成时间", "时间周期", "是否需要变更",
            "预计变更时间", "变更次数", "异常原因", "当前节点", "打桩日期", "打桩情况", "交流群是否回传",
            "回传日期", "五个桩子执行情况", "五个桩子打桩日期", "五个桩子review日期", "客户是否有预算",
            "我司是否是意向厂商", "工程是否握手", "状态分类", "跟进情况说明", "客户名称", "线索名称",
            "确认线索日期", "线索编号", "客户关系负责人", "业务负责人"
        };
    }

    private static void expectFailure(Runnable action, String message)
    {
        try
        {
            action.run();
            throw new AssertionError("预期失败：" + message);
        }
        catch (IllegalArgumentException e)
        {
            if (e.getMessage() == null || !e.getMessage().contains(message))
                throw new AssertionError("预期包含“" + message + "”，实际为：" + e.getMessage());
        }
    }

    private static void assertEquals(Object expected, Object actual, String label)
    {
        if (expected == null ? actual != null : !expected.equals(actual))
            throw new AssertionError(label + "预期=" + expected + "，实际=" + actual);
    }
}
