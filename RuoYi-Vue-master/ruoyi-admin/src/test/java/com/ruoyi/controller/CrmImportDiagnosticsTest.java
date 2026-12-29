package com.ruoyi.system.controller;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.lang.reflect.Proxy;
import java.sql.SQLException;
import java.util.List;
import java.util.Map;
import java.util.Set;
import jakarta.servlet.ServletOutputStream;
import jakarta.servlet.WriteListener;
import jakarta.servlet.http.HttpServletResponse;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.springframework.beans.factory.support.DefaultListableBeanFactory;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.multipart.MultipartFile;
import com.ruoyi.common.core.domain.entity.SysUser;
import com.ruoyi.common.core.domain.model.LoginUser;
import com.ruoyi.common.exception.ServiceException;
import com.ruoyi.common.utils.poi.CrmFieldWorkbookHook;
import com.ruoyi.common.utils.spring.SpringUtils;
import com.ruoyi.system.mapper.CrmCustomerMapper;
import com.ruoyi.system.mapper.SysUserMapper;
import com.ruoyi.system.service.ICrmContractService;
import com.ruoyi.system.service.ICrmPatchService;
import com.ruoyi.system.utils.CrmCustomerNames;

/** 内存 Excel → 真实 Controller → 客户校验；不连接数据库。 */
public class CrmImportDiagnosticsTest
{
    public static void main(String[] args) throws Exception
    {
        var admin = new SysUser(1L); admin.setUserName("admin"); admin.setNickName("admin"); admin.setRoles(List.of());
        var beans = new DefaultListableBeanFactory();
        beans.registerSingleton("users", proxy(SysUserMapper.class, (p, m, a) -> admin));
        beans.registerSingleton("customers", proxy(CrmCustomerMapper.class, (p, m, a) ->
            "已登记客户".equals(a[0]) ? List.of(a[0]) : List.of()));
        new SpringUtils().postProcessBeanFactory(beans);
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(
            new LoginUser(1L, 100L, admin, Set.of()), null));
        try {
            controller(false);
            controller(true);
            friendlyErrors();
        } finally {
            SecurityContextHolder.clearContext();
            new CrmFieldWorkbookHook().setApplicationContext(null);
        }
        System.out.println("PASS: contract/patch actual import rows, missing customers, wrapped validation, partial success, header rejection and database diagnostics.");
    }

    private static void controller(boolean patch) throws Exception
    {
        Object controller = patch ? new CrmPatchController() : new CrmContractController();
        Class<?> serviceType = patch ? ICrmPatchService.class : ICrmContractService.class;
        Object service = proxy(serviceType, (p, m, a) -> {
            Object row = a[0];
            String customer = (String)row.getClass().getMethod("getCustomerName").invoke(row);
            if (customer.equals("包装异常客户")) throw new RuntimeException("调用失败", new ServiceException("「产品模块」不能为空"));
            CrmCustomerNames.require(customer);
            return 1;
        });
        var field = controller.getClass().getDeclaredField(patch ? "crmPatchService" : "crmContractService");
        field.setAccessible(true); field.set(controller, service);
        if (patch) {
            var contracts = controller.getClass().getDeclaredField("crmContractService");
            contracts.setAccessible(true); contracts.set(controller, proxy(ICrmContractService.class, (p, m, a) -> List.of()));
        }
        var bytes = new ByteArrayOutputStream();
        var stream = new ServletOutputStream() {
            public boolean isReady() { return true; }
            public void setWriteListener(WriteListener listener) {}
            public void write(int value) { bytes.write(value); }
        };
        HttpServletResponse response = proxy(HttpServletResponse.class, (p, m, a) -> m.getName().equals("getOutputStream") ? stream : null);
        controller.getClass().getMethod("importTemplate", HttpServletResponse.class).invoke(controller, response);
        try (var wb = WorkbookFactory.create(new ByteArrayInputStream(bytes.toByteArray()))) {
            var sheet = wb.getSheetAt(0); var header = sheet.getRow(0);
            String[] customers = {"已登记客户", "未登记客户甲", "包装异常客户", "已登记客户"};
            int customerColumn = -1;
            for (int i = 0; i < customers.length; i++) {
                var row = sheet.createRow(i + 43);
                for (int c = 0; c < header.getLastCellNum(); c++) {
                    String name = header.getCell(c).getStringCellValue();
                    if (name.equals("客户名称")) customerColumn = c;
                    row.createCell(c).setCellValue(switch (name) {
                        case "客户名称" -> customers[i];
                        case "推送状态" -> "待推送";
                        case "补丁版本编号" -> "PATCH-" + i;
                        default -> "";
                    });
                }
            }
            Map<?, ?> result = importWorkbook(controller, wb);
            Map<?, ?> data = (Map<?, ?>)result.get("data");
            equal(2, data.get("successCount")); equal(2, data.get("failCount"));
            List<?> failures = (List<?>)data.get("failDetails");
            equal(45, ((Map<?, ?>)failures.get(0)).get("row"));
            equal("客户名称或简称未在客户管理中登记：未登记客户甲", ((Map<?, ?>)failures.get(0)).get("msg"));
            equal(46, ((Map<?, ?>)failures.get(1)).get("row"));
            equal("「产品模块」不能为空", ((Map<?, ?>)failures.get(1)).get("msg"));
            header.getCell(customerColumn).setCellValue("错误表头");
            equal(500, importWorkbook(controller, wb).get("code"));
        }
    }

    private static void friendlyErrors()
    {
        expect(new ServiceException("客户名称或简称匹配到多个客户，请在客户管理中修正：简称"), "匹配到多个客户");
        expect(new IllegalArgumentException("「关注标识」只能填写：已完成、已超期"), "只能填写");
        expect(new RuntimeException("外层", new SQLException("Data too long for column 'customer_name' at row 1")), "「客户名称」内容过长");
        expect(new SQLException("Column 'product_module' cannot be null"), "「产品模块」不能为空");
        expect(new SQLException("Field 'contract_no' doesn't have a default value"), "「合同编号」不能为空");
        expect(new SQLException("Incorrect decimal value: 'abc' for column 'estimated_amount' at row 1"), "「预测维护金额」", "abc", "数字");
        expect(new SQLException("Incorrect datetime value: '2026-02-30' for column 'maintain_start' at row 1"), "2026-02-30", "有效日期");
        expect(new SQLException("Incorrect string value: '非法字符' for column 'customer_name' at row 1"), "「客户名称」", "不支持的字符");
        expect(new SQLException("Out of range value for column 'estimated_amount' at row 1"), "「预测维护金额」", "数值超出");
        expect(new NumberFormatException("For input string: abc"), "数字格式不正确");
        expect(new SQLException("Duplicate entry '客户A' for key 'uk_business'"), "重复", "业务主键");
        expect(new RuntimeException("内部错误，select secret from private_table"), "系统处理异常", "管理员");
        String unknown = CrmImportUtils.toFriendlyImportMsg(new RuntimeException("select secret from private_table"));
        if (unknown.contains("模板") || unknown.contains("secret")) throw new AssertionError(unknown);
    }

    private static void expect(Exception error, String... parts) {
        String message = CrmImportUtils.toFriendlyImportMsg(error);
        for (String part : parts) if (!message.contains(part)) throw new AssertionError("Missing " + part + ": " + message);
    }
    private static Map<?, ?> importWorkbook(Object controller, org.apache.poi.ss.usermodel.Workbook wb) throws Exception {
        var out = new ByteArrayOutputStream(); wb.write(out);
        MultipartFile file = proxy(MultipartFile.class, (p, m, a) -> new ByteArrayInputStream(out.toByteArray()));
        return (Map<?, ?>)controller.getClass().getMethod("importData", MultipartFile.class).invoke(controller, file);
    }
    private static void equal(Object expected, Object actual) {
        if (!java.util.Objects.equals(expected, actual)) throw new AssertionError("Expected " + expected + ", got " + actual);
    }
    @SuppressWarnings("unchecked") private static <T> T proxy(Class<T> type, java.lang.reflect.InvocationHandler handler) {
        return (T)Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{type}, handler);
    }
}
