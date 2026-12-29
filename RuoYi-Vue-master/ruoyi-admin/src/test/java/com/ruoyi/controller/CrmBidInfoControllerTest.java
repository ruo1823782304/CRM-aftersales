package com.ruoyi.system.controller;

import java.sql.Date;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.time.LocalDate;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import com.ruoyi.common.annotation.Excel;
import com.ruoyi.common.core.domain.entity.SysUser;
import com.ruoyi.common.core.domain.model.LoginUser;
import com.ruoyi.common.exception.ServiceException;
import com.ruoyi.common.utils.poi.ExcelUtil;
import com.ruoyi.system.domain.CrmBidInfo;
import com.ruoyi.system.service.ICrmBidInfoService;
import com.ruoyi.system.service.impl.CrmBidInfoServiceImpl;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.DataFormat;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.aop.framework.ProxyFactory;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.authorization.method.AuthorizationManagerBeforeMethodInterceptor;
import org.springframework.security.core.context.SecurityContextHolder;

/** 无测试框架依赖的中标信息日期解析与年度导入边界回归测试。 */
public class CrmBidInfoControllerTest
{
    public static void main(String[] args) throws Exception
    {
        restrictsReconciliationToBuiltInAdmin();
        parsesExcelDatesRegardlessOfDisplayFormat();
        parsesCommonTextDates();
        acceptsOnlyPreviousYearForHistory();
        rejectsCurrentYearForHistory();
        currentTemplateUsesPageFields();
        acceptsExportAndCurrentTemplateHeaders();
        historyTemplateHasLeadNumberKey();
        contractFieldsKeepTheirOrderAndValidation();
        importsContractFieldsFromHistoryTemplates();
        resolvesChangshuCustomerAlias();
        rejectsCustomersMissingFromCustomerManagement();
        rejectsInvalidDateText();
    }

    private static void restrictsReconciliationToBuiltInAdmin() throws Exception
    {
        var target = new CrmBidInfoController();
        var service = CrmBidInfoController.class.getDeclaredField("service");
        service.setAccessible(true);
        service.set(target, Proxy.newProxyInstance(ICrmBidInfoService.class.getClassLoader(),
            new Class<?>[]{ICrmBidInfoService.class}, (proxy, method, args) -> List.of()));
        var factory = new ProxyFactory(target);
        factory.setProxyTargetClass(true);
        factory.addAdvisor(AuthorizationManagerBeforeMethodInterceptor.preAuthorize());
        var controller = (CrmBidInfoController) factory.getProxy();
        try
        {
            loginForReconciliation(1L, Set.of());
            assertEquals(List.of(), controller.reconciliation().get("data"), "admin 可核对线索和中标");
            assertEquals(List.of(), controller.signedReconciliation().get("data"), "admin 可执行签署对账");

            loginForReconciliation(115L, Set.of("*:*:*"));
            for (Runnable reconcile : List.<Runnable>of(controller::reconciliation, controller::signedReconciliation))
            {
                try { reconcile.run(); throw new AssertionError("非内置 admin 不可执行对账"); }
                catch (AccessDeniedException expected) { }
            }
        }
        finally { SecurityContextHolder.clearContext(); }
    }

    private static void loginForReconciliation(Long userId, Set<String> permissions)
    {
        var user = new SysUser();
        user.setUserId(userId);
        var login = new LoginUser(userId, null, user, permissions);
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(login, null, List.of()));
    }

    private static void parsesExcelDatesRegardlessOfDisplayFormat() throws Exception
    {
        CrmBidInfoController controller = new CrmBidInfoController();
        try (XSSFWorkbook workbook = new XSSFWorkbook())
        {
            Sheet sheet = workbook.createSheet("中标信息");
            Row row = sheet.createRow(1);
            DataFormat format = workbook.createDataFormat();
            CellStyle chineseStyle = workbook.createCellStyle();
            chineseStyle.setDataFormat(format.getFormat("yyyy年m月d日"));
            row.createCell(4).setCellValue(Date.valueOf("2024-03-09"));
            row.getCell(4).setCellStyle(chineseStyle);
            assertEquals("2024-03-09", com.ruoyi.common.utils.poi.CrmExcelDates.format(controller.date(row, 4, "合同签署日期")), "Excel原生日期");
        }
    }

    private static void parsesCommonTextDates() throws Exception
    {
        CrmBidInfoController controller = new CrmBidInfoController();
        try (XSSFWorkbook workbook = new XSSFWorkbook())
        {
            Row row = workbook.createSheet("中标信息").createRow(1);
            row.createCell(0).setCellValue("2023/7/1");
            row.createCell(1).setCellValue("2023-07-02 09:30:00");
            row.createCell(2).setCellValue("2023.7.3");
            row.createCell(3).setCellValue("2023年7月4日");
            row.createCell(4).setCellValue("20230705");
            assertEquals("2023-07-01", com.ruoyi.common.utils.poi.CrmExcelDates.format(controller.date(row, 0, "日期")), "斜杠日期");
            assertEquals("2023-07-02", com.ruoyi.common.utils.poi.CrmExcelDates.format(controller.date(row, 1, "日期")), "带时间日期");
            assertEquals("2023-07-03", com.ruoyi.common.utils.poi.CrmExcelDates.format(controller.date(row, 2, "日期")), "点分隔日期");
            assertEquals("2023-07-04", com.ruoyi.common.utils.poi.CrmExcelDates.format(controller.date(row, 3, "日期")), "中文日期");
            assertEquals("2023-07-05", com.ruoyi.common.utils.poi.CrmExcelDates.format(controller.date(row, 4, "日期")), "紧凑日期");
        }
    }

    private static void acceptsOnlyPreviousYearForHistory()
    {
        CrmBidInfoController controller = new CrmBidInfoController();
        int previousYear = LocalDate.now().getYear() - 1;
        assertEquals(previousYear, controller.resolveHistoryYear(null), "默认历史年份");
        assertEquals(previousYear, controller.resolveHistoryYear(previousYear), "指定上一年");
    }

    private static void rejectsCurrentYearForHistory()
    {
        CrmBidInfoController controller = new CrmBidInfoController();
        try
        {
            controller.resolveHistoryYear(LocalDate.now().getYear());
            throw new AssertionError("历史导入不应接受本年");
        }
        catch (IllegalArgumentException e)
        {
            if (!e.getMessage().contains("只允许导入")) throw e;
        }
    }

    private static void currentTemplateUsesPageFields()
    {
        assertEquals("中标时间", CrmBidInfoController.CURRENT_HEADERS[0], "本年模板首列");
        assertEquals("线索编号", CrmBidInfoController.CURRENT_HEADERS[3], "本年模板业务主键");
        assertEquals("中标金额（元）", CrmBidInfoController.CURRENT_HEADERS[6], "本年模板金额列");
    }

    private static void historyTemplateHasLeadNumberKey()
    {
        assertEquals("线索编号", CrmBidInfoController.HISTORY_HEADERS[1], "历史模板业务主键");
    }

    private static void contractFieldsKeepTheirOrderAndValidation() throws Exception
    {
        var excel = new ExcelUtil<>(CrmBidInfo.class);
        excel.init(List.of(), "中标信息", "", Excel.Type.EXPORT);
        var columns = excel.getFields().stream().map(item -> ((Excel) item[1]).name()).toList();
        var contractHeaders = List.of("合同是否已签署", "合同编号", "合同签署日期");
        assertEquals(contractHeaders, columns.subList(7, 10), "导出合同列");
        assertEquals(List.of("产品名称", "前后期状态"), columns.subList(10, columns.size()), "只读分类列放在最后");
        assertEquals(contractHeaders, List.of(CrmBidInfoController.CURRENT_HEADERS).subList(7, 10), "本年模板合同列");
        assertEquals(contractHeaders, List.of(CrmBidInfoController.HISTORY_HEADERS).subList(5, 8), "历史模板合同列");

        var validate = CrmBidInfoServiceImpl.class.getDeclaredMethod("validateContract", CrmBidInfo.class);
        validate.setAccessible(true);
        var row = new CrmBidInfo();
        row.setContractSigned("是");
        row.setContractNo(" ");
        expectContractError(validate, row, "合同编号不能为空");
        row.setContractNo("HT-001");
        expectContractError(validate, row, "合同签署日期不能为空");
        row.setContractSignDate(Date.valueOf("2025-09-01"));
        validate.invoke(null, row);
        row.setContractSigned("否");
        row.setContractNo(null);
        row.setContractSignDate(null);
        validate.invoke(null, row);
    }

    private static void expectContractError(java.lang.reflect.Method validate, CrmBidInfo row, String expected) throws Exception
    {
        try
        {
            validate.invoke(null, row);
            throw new AssertionError(expected);
        }
        catch (InvocationTargetException e)
        {
            if (!(e.getCause() instanceof ServiceException error)) throw e;
            assertEquals(expected, error.getMessage(), "签署校验");
        }
    }

    private static void importsContractFieldsFromHistoryTemplates() throws Exception
    {
        var controller = new CrmBidInfoController();
        try (var book = new XSSFWorkbook())
        {
            for (boolean legacy : List.of(false, true))
            {
                Row header = book.createSheet().createRow(1);
                String[] names = CrmBidInfoController.HISTORY_HEADERS;
                for (int i = 0; i < 4; i++) header.createCell(i).setCellValue(names[i]);
                String[] tail = legacy ? new String[]{"合同编号", "合同签署日期", "合同是否已签署", "业绩归属"}
                    : new String[]{"客户关系责任人", "合同是否已签署", "合同编号", "合同签署日期"};
                for (int i = 0; i < tail.length; i++) header.createCell(4 + i).setCellValue(tail[i]);
                var columns = controller.validateHistoryHeaders(header);
                Row data = header.getSheet().createRow(2);
                data.createCell(2).setCellValue("2025-08-01");
                data.createCell(3).setCellValue("12.34");
                data.createCell(columns.get(legacy ? "业绩归属" : "客户关系责任人")).setCellValue("责任人甲");
                data.createCell(columns.get("合同是否已签署")).setCellValue("是");
                data.createCell(columns.get("合同编号")).setCellValue("HT-001");
                data.createCell(columns.get("合同签署日期")).setCellValue("2025-09-01");
                var row = controller.historyRow(data, columns);
                assertEquals("责任人甲", row.getCustomerRelationOwner(), "历史责任人");
                assertEquals("是", row.getContractSigned(), "历史签署状态");
                assertEquals("HT-001", row.getContractNo(), "历史合同编号");
                assertEquals(Date.valueOf("2025-09-01"), row.getContractSignDate(), "历史签署日期");
            }
        }
    }

    private static void acceptsExportAndCurrentTemplateHeaders() throws Exception
    {
        CrmBidInfoController controller = new CrmBidInfoController();
        try (XSSFWorkbook workbook = new XSSFWorkbook())
        {
            Sheet export = workbook.createSheet("中标信息");
            Sheet template = workbook.createSheet("本年中标模板");
            template.createRow(0).createCell(0).setCellValue("本年中标信息导入数据");
            Row exportHeader = export.createRow(0);
            Row templateHeader = template.createRow(1);
            String[] headers = CrmBidInfoController.CURRENT_HEADERS;
            for (int i = 0; i < headers.length; i++)
            {
                exportHeader.createCell(i).setCellValue(headers[i]);
                templateHeader.createCell(i).setCellValue(headers[i]);
            }
            exportHeader.createCell(7).setCellValue("合同编号");
            assertEquals(0, controller.validateCurrentHeaders(export), "导出文件首行表头");
            exportHeader.getCell(6).setCellValue("中标金额");
            assertEquals(0, controller.validateCurrentHeaders(export), "标准化后的导出表头");
            assertEquals(1, controller.validateCurrentHeaders(template), "模板第二行表头");
            exportHeader.getCell(6).setCellValue("合同金额");
            try
            {
                controller.validateCurrentHeaders(export);
                throw new AssertionError("应拒绝缺少中标金额的文件");
            }
            catch (IllegalArgumentException e)
            {
                if (!e.getMessage().contains("第7列")) throw e;
            }
        }
    }

    private static void resolvesChangshuCustomerAlias()
    {
        CrmBidInfoController controller = new CrmBidInfoController();
        String alias = "常熟农村商业银行股份有限公司";
        String registered = "江苏常熟农村商业银行股份有限公司";
        registerCustomerNames(java.util.Map.of(alias, registered));
        assertEquals(registered, controller.resolveManagedCustomerName(alias, Collections.singleton(registered)), "常熟客户别名");
        assertEquals(alias, controller.resolveManagedCustomerName(alias, java.util.Set.of(alias, registered)), "优先匹配客户管理中的同名记录");
        assertUnmanagedCustomer(controller, alias, "其他常熟农村商业银行股份有限公司");
    }

    private static void rejectsCustomersMissingFromCustomerManagement()
    {
        CrmBidInfoController controller = new CrmBidInfoController();
        assertEquals("客户甲", controller.resolveManagedCustomerName("客户甲", Collections.singleton("客户甲")), "已登记客户");
        assertUnmanagedCustomer(controller, "客户乙", "客户甲");
    }

    private static void assertUnmanagedCustomer(CrmBidInfoController controller, String requested, String registered)
    {
        registerCustomerNames(java.util.Map.of(registered, registered));
        try
        {
            controller.resolveManagedCustomerName(requested, Collections.singleton(registered));
            throw new AssertionError("客户管理中不存在的客户不应允许导入");
        }
        catch (ServiceException e)
        {
            if (!e.getMessage().contains("未在客户管理中")) throw e;
        }
    }

    private static void registerCustomerNames(java.util.Map<String, String> names)
    {
        var beans = new org.springframework.beans.factory.support.DefaultListableBeanFactory();
        beans.registerSingleton("customers", Proxy.newProxyInstance(com.ruoyi.system.mapper.CrmCustomerMapper.class.getClassLoader(),
            new Class<?>[]{com.ruoyi.system.mapper.CrmCustomerMapper.class}, (p,m,a) ->
                names.containsKey(a[0]) ? List.of(names.get(a[0])) : List.of()));
        new com.ruoyi.common.utils.spring.SpringUtils().postProcessBeanFactory(beans);
    }

    private static void rejectsInvalidDateText() throws Exception
    {
        CrmBidInfoController controller = new CrmBidInfoController();
        try (XSSFWorkbook workbook = new XSSFWorkbook())
        {
            Row row = workbook.createSheet("中标信息").createRow(1);
            row.createCell(0).setCellValue("不是日期");
            try
            {
                controller.date(row, 0, "合同签署日期");
                throw new AssertionError("无效日期应被拒绝");
            }
            catch (IllegalArgumentException e)
            {
                if (!e.getMessage().contains("日期")) throw e;
            }
        }
    }

    private static void assertEquals(Object expected, Object actual, String label)
    {
        if (expected == null ? actual != null : !expected.equals(actual))
            throw new AssertionError(label + "预期=" + expected + "，实际=" + actual);
    }
}
