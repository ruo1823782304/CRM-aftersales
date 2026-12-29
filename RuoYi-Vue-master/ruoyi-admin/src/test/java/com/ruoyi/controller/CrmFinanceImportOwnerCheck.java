package com.ruoyi.system.controller;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import jakarta.servlet.ServletOutputStream;
import jakarta.servlet.WriteListener;
import jakarta.servlet.http.HttpServletResponse;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.springframework.beans.factory.support.DefaultListableBeanFactory;
import org.springframework.context.support.StaticApplicationContext;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.multipart.MultipartFile;
import com.ruoyi.common.core.domain.entity.SysRole;
import com.ruoyi.common.core.domain.entity.SysUser;
import com.ruoyi.common.core.domain.model.LoginUser;
import com.ruoyi.common.utils.poi.CrmFieldWorkbookHook;
import com.ruoyi.common.utils.spring.SpringUtils;
import com.ruoyi.system.domain.*;
import com.ruoyi.system.domain.vo.CrmFieldMaintenance;
import com.ruoyi.system.mapper.*;
import com.ruoyi.system.service.impl.*;
import com.ruoyi.system.utils.CrmFieldWorkbookRules;

/** Real template/export -> edit -> import -> existing/new service branches; no database writes. */
public class CrmFinanceImportOwnerCheck
{
    public static void main(String[] args) throws Exception
    {
        var admin = user(1L, "admin");
        var beans = new DefaultListableBeanFactory();
        beans.registerSingleton("users", proxy(SysUserMapper.class, (p, m, a) -> switch (m.getName()) {
            case "selectUserByUserName", "selectUserById" -> admin;
            case "selectRetainedUserByNickName" -> "新责任人".equals(a[0]) ? user(20L, "新责任人") : null;
            default -> throw new AssertionError(m.getName());
        }));
        beans.registerSingleton("customers", proxy(CrmCustomerMapper.class, (p, m, a) -> List.of(a[0])));
        new SpringUtils().postProcessBeanFactory(beans);
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(
            new LoginUser(1L, 100L, admin, Set.of()), null));
        try {
            check(true);
            check(false);
        } finally {
            SecurityContextHolder.clearContext();
            new CrmFieldWorkbookHook().setApplicationContext(null);
        }
        System.out.println("PASS: invoice/payment owners, existing/new imports, blank/missing owners, analysis ownership and template/export round trips.");
    }

    private static void check(boolean invoice) throws Exception
    {
        String kind = invoice ? "Invoice" : "Payment", label = invoice ? "开票责任人" : "回款责任人";
        Class<?> type = invoice ? CrmInvoice.class : CrmPayment.class;
        Object source = type.getConstructor().newInstance();
        type.getMethod("setId", Long.class).invoke(source, 10L);
        type.getMethod("setCustomerName", String.class).invoke(source, "自检客户");
        type.getMethod("setPaymentRound", String.class).invoke(source, "第1笔");
        type.getMethod("setResponsible", String.class).invoke(source, "旧客户经理");
        type.getMethod("setResponsibleUserId", Long.class).invoke(source, 30L);
        type.getMethod(invoice ? "setInvoiceDueDate" : "setPaymentDueDate", Date.class).invoke(source,
            Date.from(LocalDate.now(ZoneId.of("Asia/Shanghai")).atStartOfDay(ZoneId.of("Asia/Shanghai")).toInstant()));
        var saved = new ArrayList<Object>();
        Object service = invoice ? new CrmInvoiceServiceImpl() {
            @Override public int insertCrmInvoice(CrmInvoice row) { saved.add(row); return 1; }
            @Override public int updateCrmInvoice(CrmInvoice row) { saved.add(row); return 1; }
            @Override public List<CrmInvoice> selectCrmInvoiceByIds(Long[] ids) { return List.of((CrmInvoice)source); }
        } : new CrmPaymentServiceImpl() {
            @Override public int insertCrmPayment(CrmPayment row) { saved.add(row); return 1; }
            @Override public int updateCrmPayment(CrmPayment row) { saved.add(row); return 1; }
            @Override public List<CrmPayment> selectCrmPaymentByIds(Long[] ids) { return List.of((CrmPayment)source); }
        };
        boolean[] existing = {false};
        Class<?> mapperType = invoice ? CrmInvoiceMapper.class : CrmPaymentMapper.class;
        inject(service, "crm" + kind + "Mapper", proxy(mapperType, (p, m, a) -> {
            if (m.getName().equals("selectByBusinessKey")) return existing[0] ? source : null;
            throw new AssertionError(m.getName());
        }));
        Object controller = invoice ? new CrmInvoiceController() : new CrmPaymentController();
        inject(controller, "crm" + kind + "Service", service);
        var catalog = com.alibaba.fastjson2.JSON.parseArray(Files.readString(Path.of(
            "RuoYi-Vue-master/ruoyi-system/src/main/resources/crm/field-maintenance-catalog.json")), CrmFieldMaintenance.Table.class);
        var fields = catalog.stream().filter(t -> t.key.equals(invoice ? "invoice" : "payment")).findFirst().orElseThrow().fields;
        var page = Files.readString(Path.of("frontend/src/pages/" + kind + "/List.tsx"));
        if (!page.contains("title: '" + label + "', dataIndex: 'responsible'")) throw new AssertionError("Page owner header differs");
        for (boolean renamed : new boolean[]{false, true}) {
            if (renamed) fields.forEach(field -> field.label = "自检_" + field.label);
            new CrmFieldWorkbookHook().setApplicationContext(new StaticApplicationContext() {
                @Override public void publishEvent(Object event) {
                    if (event instanceof CrmFieldWorkbookHook.Export e) CrmFieldWorkbookRules.apply(e.workbook(), fields, e.sheet());
                    if (event instanceof CrmFieldWorkbookHook.Import e) CrmFieldWorkbookRules.normalizeImport(e.workbook(), fields);
                }
            });
            for (boolean template : new boolean[]{false, true}) {
                var output = new ByteArrayOutputStream();
                if (template) controller.getClass().getMethod("importTemplate", HttpServletResponse.class).invoke(controller, response(output));
                else controller.getClass().getMethod("export", HttpServletResponse.class, type, String.class)
                    .invoke(controller, response(output), type.getConstructor().newInstance(), "10");
                try (var wb = WorkbookFactory.create(new ByteArrayInputStream(output.toByteArray()))) {
                    var sheet = wb.getSheetAt(0); var header = sheet.getRow(0);
                    var row = template ? sheet.createRow(1) : sheet.getRow(1);
                    int ownerColumn = -1;
                    for (int c = 0; c < header.getLastCellNum(); c++) {
                        String name = header.getCell(c).getStringCellValue().replace("自检_", "");
                        if (name.equals(label)) ownerColumn = c;
                        String value = switch (name) {
                            case "客户名称" -> "自检客户";
                            case "回款笔次" -> "第1笔";
                            case "应开票时间", "应回款时间" -> LocalDate.now(ZoneId.of("Asia/Shanghai")).toString();
                            case "开票责任人", "回款责任人" -> "新责任人";
                            default -> "";
                        };
                        row.createCell(c).setCellValue(value);
                    }
                    if (ownerColumn < 0) throw new AssertionError("Download lacks owner column");
                    // 同一文件同时含客户经理和两种责任人，不能选到另一个字段。
                    int extra = header.getLastCellNum();
                    header.createCell(extra).setCellValue("客户经理"); row.createCell(extra).setCellValue("旧客户经理");
                    header.createCell(extra + 1).setCellValue(invoice ? "回款责任人" : "开票责任人");
                    row.createCell(extra + 1).setCellValue("错误的另一责任人");
                    for (boolean update : new boolean[]{false, true}) {
                        existing[0] = update; saved.clear();
                        Map<?, ?> result = importWorkbook(controller, wb);
                        equal(200, result.get("code")); equal(1, saved.size());
                        equal("新责任人", type.getMethod("getResponsible").invoke(saved.get(0)));
                        equal(20L, type.getMethod("getResponsibleUserId").invoke(saved.get(0)));
                        equal(update ? 10L : null, type.getMethod("getId").invoke(saved.get(0)));
                    }
                    row.getCell(ownerColumn).setCellValue(""); saved.clear();
                    equal(0, ((Map<?, ?>)importWorkbook(controller, wb).get("data")).get("successCount"));
                    equal(0, saved.size());
                    header.getCell(ownerColumn).setBlank();
                    header.getCell(ownerColumn).setCellValue("错误表头");
                    equal(500, importWorkbook(controller, wb).get("code"));
                }
            }
        }
        var person = CrmCompletedAnalysisController.class.getDeclaredMethod("personOf", String.class, Map.class);
        person.setAccessible(true);
        equal("新责任人", person.invoke(new CrmCompletedAnalysisController(), invoice ? "kaipiao" : "huikuan",
            Map.of("客户经理", "旧客户经理", label, "新责任人")));
        equal("", person.invoke(new CrmCompletedAnalysisController(), invoice ? "kaipiao" : "huikuan", Map.of("客户经理", "旧客户经理")));
    }

    private static Map<?, ?> importWorkbook(Object controller, org.apache.poi.ss.usermodel.Workbook workbook) throws Exception {
        var out = new ByteArrayOutputStream(); workbook.write(out);
        MultipartFile file = proxy(MultipartFile.class, (p, m, a) -> new ByteArrayInputStream(out.toByteArray()));
        return (Map<?, ?>)controller.getClass().getMethod("importData", MultipartFile.class).invoke(controller, file);
    }
    private static SysUser user(Long id, String name) {
        var user = new SysUser(); user.setUserId(id); user.setUserName(name); user.setNickName(name); user.setDeptId(100L);
        user.setStatus("0"); user.setDelFlag("0"); var role = new SysRole(); role.setRoleKey("admin"); role.setStatus("0"); user.setRoles(List.of(role)); return user;
    }
    private static void equal(Object expected, Object actual) {
        if (!Objects.equals(expected, actual)) throw new AssertionError("Expected " + expected + ", got " + actual);
    }
    private static void inject(Object target, String name, Object value) throws Exception {
        for (Class<?> type = target.getClass(); type != null; type = type.getSuperclass()) {
            try { var field = type.getDeclaredField(name); field.setAccessible(true); field.set(target, value); return; }
            catch (NoSuchFieldException ignored) {}
        }
        throw new NoSuchFieldException(name);
    }
    @SuppressWarnings("unchecked") private static <T> T proxy(Class<T> type, java.lang.reflect.InvocationHandler handler) {
        return (T)Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{type}, handler);
    }
    private static HttpServletResponse response(ByteArrayOutputStream bytes) {
        var stream = new ServletOutputStream() {
            @Override public boolean isReady() { return true; }
            @Override public void setWriteListener(WriteListener listener) {}
            @Override public void write(int value) { bytes.write(value); }
        };
        return proxy(HttpServletResponse.class, (p, m, a) -> m.getName().equals("getOutputStream") ? stream : null);
    }
}
