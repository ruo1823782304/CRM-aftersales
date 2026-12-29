package com.ruoyi.system.controller;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.lang.reflect.Proxy;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.multipart.MultipartFile;
import com.ruoyi.common.core.domain.entity.SysUser;
import com.ruoyi.common.core.domain.model.LoginUser;
import com.ruoyi.system.service.ICrmIssueService;
import com.ruoyi.system.service.impl.CrmIssueServiceImpl;

/** 无测试框架依赖的售后问题创建权限及下拉字段导入校验测试。 */
public class CrmIssueControllerTest
{
    public static void main(String[] args) throws Exception
    {
        checkCreationPermission();
        checkAnomalyDropdown();
        var statuses = List.of("待分配", "待解决", "待审核", "待验证", "审核打回到分配人", "验证打回到分配人", "关闭");
        var options = CrmIssueController.class.getDeclaredField("ISSUE_STATUS_OPTIONS"); options.setAccessible(true);
        if (!statuses.equals(List.of((String[]) options.get(null)))) throw new AssertionError("Template status choices differ");
        if (!statuses.equals(List.of(com.ruoyi.system.domain.CrmIssue.class.getDeclaredField("issueStatus")
            .getAnnotation(com.ruoyi.common.annotation.Excel.class).combo()))) throw new AssertionError("Export status choices differ");
        CrmIssueController.validateOptionalChoice(null, new String[] { "问题" }, "问题类型");
        CrmIssueController.validateOptionalChoice("  ", new String[] { "问题" }, "问题类型");
        CrmIssueController.validateOptionalChoice("问题", new String[] { "问题", "需求工单" }, "问题类型");
        try
        {
            CrmIssueController.validateOptionalChoice("错误选项", new String[] { "问题", "需求工单" }, "问题类型");
            throw new AssertionError("非下拉选项不应允许导入");
        }
        catch (IllegalArgumentException expected)
        {
            if (!expected.getMessage().contains("不在模板下拉选项中")) throw expected;
        }
        try
        {
            var beans = new org.springframework.beans.factory.support.DefaultListableBeanFactory();
            beans.registerSingleton("userMapper", Proxy.newProxyInstance(com.ruoyi.system.mapper.SysUserMapper.class.getClassLoader(),
                new Class<?>[]{com.ruoyi.system.mapper.SysUserMapper.class}, (proxy, method, values) -> null));
            new com.ruoyi.common.utils.spring.SpringUtils().postProcessBeanFactory(beans);
            for (String name : List.of("admin", "2admin", "new-department-admin"))
            {
                var user = new SysUser(); user.setUserId(name.equals("admin") ? 1L : 999L); user.setUserName(name);
                user.setStatus("0"); user.setDelFlag("0");
                var role = new com.ruoyi.common.core.domain.entity.SysRole(); role.setRoleKey("data_entry"); role.setStatus("0"); user.setRoles(List.of(role));
                SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(
                    new LoginUser(user.getUserId(), 201L, user, Set.of()), null));
                int[] imported = {0};
                var controller = new CrmIssueController();
                var service = Proxy.newProxyInstance(ICrmIssueService.class.getClassLoader(), new Class<?>[]{ICrmIssueService.class},
                    (proxy, method, values) -> {
                        if (method.getName().equals("isFullImportUser")) return new CrmIssueServiceImpl().isFullImportUser();
                        if (!method.getName().equals("importIssues")) throw new AssertionError(method.getName());
                        imported[0]++;
                        int count = ((List<?>) values[0]).size();
                        for (Object item : (List<?>) values[0]) {
                            var issue = (com.ruoyi.system.domain.CrmIssue) item;
                            if (!"产品".equals(issue.getFollowResponsibility())) throw new AssertionError("Import must read manual responsibility");
                            if (!statuses.contains(issue.getIssueStatus())) throw new AssertionError("Import must read the new status choices");
                        }
                        if (count != 2) throw new AssertionError("Full import must not filter unresolved owners");
                        return Map.of("inserted", count, "skipped", List.of());
                    });
                var field = CrmIssueController.class.getDeclaredField("issueService"); field.setAccessible(true); field.set(controller, service);
                var result = controller.importData(workbook(false, false));
                if (!result.isSuccess() || imported[0] != 1) throw new AssertionError(name + " must import all rows: " + result);
                for (boolean missingHeader : new boolean[]{false, true})
                {
                    result = controller.importData(workbook(true, missingHeader));
                    if (result.isSuccess() || imported[0] != 1) throw new AssertionError("Invalid full imports must not call the write service");
                    if (!missingHeader && !result.get("msg").toString().contains("未清空历史数据")) throw new AssertionError(result);
                }
            }
        }
        finally { SecurityContextHolder.clearContext(); }
        System.out.println("Issue controller checks passed: admin/2admin import all owners; invalid rows and headers never replace data.");
    }

    private static void checkCreationPermission() throws Exception
    {
        var method = CrmIssueController.class.getMethod("add", com.ruoyi.system.domain.CrmIssue.class);
        String rule = method.getAnnotation(org.springframework.security.access.prepost.PreAuthorize.class).value();
        var expression = new org.springframework.expression.spel.standard.SpelExpressionParser().parseExpression(rule);
        var anonymous = new org.springframework.security.authentication.AnonymousAuthenticationToken("test", "anonymous",
                List.of(new org.springframework.security.core.authority.SimpleGrantedAuthority("ROLE_ANONYMOUS")));
        if (expression.getValue(new org.springframework.security.access.expression.SecurityExpressionRoot(anonymous) {}, Boolean.class))
            throw new AssertionError("Anonymous users must not create issues");
        for (String roleKey : List.of("admin", "sysadmin", "data_entry", "director", "manager", "team_lead", "staff", "custom-role"))
        {
            var user = new SysUser(); user.setUserId(99L);
            var role = new com.ruoyi.common.core.domain.entity.SysRole(); role.setRoleKey(roleKey); user.setRoles(List.of(role));
            var authentication = UsernamePasswordAuthenticationToken.authenticated(new LoginUser(99L, 201L, user, Set.of()), null, List.of());
            if (!expression.getValue(new org.springframework.security.access.expression.SecurityExpressionRoot(authentication) {}, Boolean.class))
                throw new AssertionError(roleKey + " must be able to create without a role-specific permission");
        }
        System.out.println("Issue creation permission checks passed: all authenticated roles and anonymous rejection.");
    }

    private static void checkAnomalyDropdown() throws Exception
    {
        String frontend = java.nio.file.Files.readString(java.nio.file.Path.of("frontend/src/pages/Issue/anomalyOptions.ts"));
        var expected = new java.util.HashSet<String>();
        var values = java.util.regex.Pattern.compile("'([^']+)'").matcher(frontend.substring(0, frontend.indexOf("] as const")));
        while (values.find()) expected.add(values.group(1));
        expected.add("无问题");
        var tables = com.alibaba.fastjson2.JSON.parseArray(java.nio.file.Files.readString(java.nio.file.Path.of(
            "RuoYi-Vue-master/ruoyi-system/src/main/resources/crm/field-maintenance-catalog.json")),
            com.ruoyi.system.domain.vo.CrmFieldMaintenance.Table.class);
        for (String key : List.of("issue", "issueAnomaly"))
        {
            var field = tables.stream().filter(table -> key.equals(table.key)).findFirst().orElseThrow().fields.stream()
                .filter(item -> "anomalySituation".equals(item.key)).findFirst().orElseThrow();
            if (!expected.equals(new java.util.HashSet<>(field.options.stream().map(option -> option.value).toList())))
                throw new AssertionError(key + " anomaly options differ from the page (including 客诉风险预警)");
            field.configured = new com.ruoyi.system.domain.vo.CrmFieldMaintenance.Rule();
            field.configured.type = "ENUM"; field.configured.options = field.options;
            var publisher = com.ruoyi.common.utils.poi.CrmFieldWorkbookHook.class.getDeclaredField("publisher");
            publisher.setAccessible(true);
            Object previous = publisher.get(null);
            try
            {
                publisher.set(null, (org.springframework.context.ApplicationEventPublisher) event -> {
                    if (event instanceof com.ruoyi.common.utils.poi.CrmFieldWorkbookHook.Export export)
                        com.ruoyi.system.utils.CrmFieldWorkbookRules.apply(export.workbook(), List.of(field));
                });
                for (boolean template : new boolean[]{false, true})
                {
                    var bytes = new ByteArrayOutputStream();
                    var output = new jakarta.servlet.ServletOutputStream() {
                        public void write(int value) { bytes.write(value); }
                        public boolean isReady() { return true; }
                        public void setWriteListener(jakarta.servlet.WriteListener listener) {}
                    };
                    var response = (jakarta.servlet.http.HttpServletResponse) Proxy.newProxyInstance(CrmIssueControllerTest.class.getClassLoader(),
                        new Class<?>[]{jakarta.servlet.http.HttpServletResponse.class},
                        (proxy, method, args) -> "getOutputStream".equals(method.getName()) ? output : null);
                    if (template) new CrmIssueController().importTemplate(response);
                    else new com.ruoyi.common.utils.poi.ExcelUtil<>(com.ruoyi.system.domain.CrmIssue.class)
                        .exportExcel(response, List.of(), "售后问题");
                    try (var workbook = new XSSFWorkbook(new ByteArrayInputStream(bytes.toByteArray())))
                    {
                        var validation = workbook.getSheetAt(0).getDataValidations().stream()
                            .filter(item -> item.getRegions().getCellRangeAddresses()[0].getFirstColumn() == 0).findFirst().orElseThrow();
                        var area = new org.apache.poi.ss.util.AreaReference(workbook.getName(validation.getValidationConstraint().getFormula1())
                            .getRefersToFormula(), org.apache.poi.ss.SpreadsheetVersion.EXCEL2007);
                        var actual = new java.util.HashSet<String>();
                        for (var cell : area.getAllReferencedCells())
                            actual.add(workbook.getSheet(cell.getSheetName()).getRow(cell.getRow()).getCell(cell.getCol()).getStringCellValue());
                        if (!expected.equals(actual)) throw new AssertionError("Generated Excel anomaly dropdown differs: " + key + "/" + template);
                    }
                }
            }
            finally { publisher.set(null, previous); }
        }
    }


    private static MultipartFile workbook(boolean invalidRow, boolean missingHeader) throws Exception
    {
        var field = CrmIssueController.class.getDeclaredField("IMPORT_HEADERS"); field.setAccessible(true);
        var headers = (String[]) field.get(null);
        byte[] bytes;
        try (var wb = new XSSFWorkbook(); var output = new ByteArrayOutputStream())
        {
            var sheet = wb.createSheet("售后问题"); var header = sheet.createRow(0);
            for (int col = 0; col < headers.length; col++)
            {
                if (!missingHeader || col != 0) header.createCell(col).setCellValue(headers[col]);
            }
            for (int index = 1; index <= 2; index++)
            {
                var row = sheet.createRow(index);
                for (int col = 0; col < headers.length; col++)
                {
                    switch (headers[col])
                    {
                        case "问题编号": row.createCell(col).setCellValue("TEST-" + index); break;
                        case "首要责任人": row.createCell(col).setCellValue("未绑定责任人"); break;
                        case "跟进责任": row.createCell(col).setCellValue("产品"); break;
                        case "问题状态": row.createCell(col).setCellValue(index == 1 ? "审核打回到分配人" : "验证打回到分配人"); break;
                        case "问题类型": if (invalidRow && index == 2) row.createCell(col).setCellValue("无效类型"); break;
                    }
                }
            }
            wb.write(output); bytes = output.toByteArray();
        }
        return (MultipartFile) Proxy.newProxyInstance(MultipartFile.class.getClassLoader(), new Class<?>[]{MultipartFile.class},
            (proxy, method, values) -> {
                if (method.getName().equals("getInputStream")) return new ByteArrayInputStream(bytes);
                throw new AssertionError(method.getName());
            });
    }
}
