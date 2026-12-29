package com.ruoyi.system.controller;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import jakarta.servlet.ServletOutputStream;
import jakarta.servlet.WriteListener;
import jakarta.servlet.http.HttpServletResponse;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.springframework.beans.factory.support.DefaultListableBeanFactory;
import org.springframework.context.support.StaticApplicationContext;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.multipart.MultipartFile;
import com.ruoyi.common.core.domain.entity.SysUser;
import com.ruoyi.common.core.domain.model.LoginUser;
import com.ruoyi.common.utils.poi.CrmFieldWorkbookHook;
import com.ruoyi.common.utils.spring.SpringUtils;
import com.ruoyi.system.domain.CrmPatch;
import com.ruoyi.system.domain.vo.CrmFieldMaintenance;
import com.ruoyi.system.mapper.SysUserMapper;
import com.ruoyi.system.service.ICrmContractService;
import com.ruoyi.system.service.ICrmPatchService;
import com.ruoyi.system.utils.CrmFieldWorkbookRules;

/** Real download -> edit -> import, without a server or database writes. */
public class CrmPatchExcelHeaderCheck
{
    public static void main(String[] args) throws Exception
    {
        var beans = new DefaultListableBeanFactory();
        beans.registerSingleton("userMapper", Proxy.newProxyInstance(SysUserMapper.class.getClassLoader(),
            new Class<?>[]{SysUserMapper.class}, (p, m, a) -> null));
        new SpringUtils().postProcessBeanFactory(beans);
        var user = new SysUser(); user.setUserId(1L); user.setUserName("admin"); user.setStatus("0"); user.setDelFlag("0");
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(new LoginUser(1L, 100L, user, Set.of()), null));
        var catalog = com.alibaba.fastjson2.JSON.parseArray(Files.readString(Path.of(
            "RuoYi-Vue-master/ruoyi-system/src/main/resources/crm/field-maintenance-catalog.json")), CrmFieldMaintenance.Table.class);
        var fields = catalog.stream().filter(table -> table.key.equals("patch")).findFirst().orElseThrow().fields;
        new CrmFieldWorkbookHook().setApplicationContext(new StaticApplicationContext() {
            @Override public void publishEvent(Object event) {
                if (event instanceof CrmFieldWorkbookHook.Export export) CrmFieldWorkbookRules.apply(export.workbook(), fields, export.sheet());
                if (event instanceof CrmFieldWorkbookHook.Import input) CrmFieldWorkbookRules.normalizeImport(input.workbook(), fields);
            }
        });
        var source = new CrmPatch(); source.setCustomerName("表头自检客户"); source.setPatchVersion("HEADER-CHECK");
        source.setServiceManager("自检经理"); source.setPushStatusLabel(CrmPatch.NOT_PUSHED); source.setRemark("导出原值");
        var imported = new ArrayList<CrmPatch>();
        var controller = new CrmPatchController();
        inject(controller, "crmPatchService", Proxy.newProxyInstance(ICrmPatchService.class.getClassLoader(), new Class<?>[]{ICrmPatchService.class}, (p, m, a) -> {
            if (m.getName().equals("selectCrmPatchByIds")) return List.of(source);
            if (m.getName().equals("upsertCrmPatch")) { imported.add((CrmPatch) a[0]); return 1; }
            throw new AssertionError(m.getName());
        }));
        inject(controller, "crmContractService", Proxy.newProxyInstance(ICrmContractService.class.getClassLoader(), new Class<?>[]{ICrmContractService.class},
            (p, m, a) -> List.of()));
        var page = Files.readString(Path.of("frontend/src/pages/Patch/List.tsx"));
        var matcher = Pattern.compile("title: '([^']+)', dataIndex: '([^']+)'").matcher(page);
        var pageHeaders = new ArrayList<String>();
        while (matcher.find()) pageHeaders.add(matcher.group(1));
        if (pageHeaders.size() != 15) throw new AssertionError("Page header extraction changed: " + pageHeaders);
        try
        {
            for (boolean renamed : new boolean[]{false, true}) {
                if (renamed) for (var field : fields) field.label = "自检_" + field.label;
                List<String> expected = pageHeaders.stream().map(label -> fields.stream()
                    .filter(field -> field.excelLabels.contains(label)).map(field -> field.label).findFirst().orElse(label)).toList();
                for (boolean template : new boolean[]{false, true}) {
                    var bytes = new ByteArrayOutputStream();
                    if (template) controller.importTemplate(response(bytes));
                    else controller.export(response(bytes), new CrmPatch(), "1");
                    try (var workbook = WorkbookFactory.create(new ByteArrayInputStream(bytes.toByteArray()))) {
                        var sheet = workbook.getSheetAt(0);
                        var actual = new ArrayList<String>();
                        for (var cell : sheet.getRow(0)) actual.add(cell.getStringCellValue());
                        var row = template ? sheet.createRow(1) : sheet.getRow(1);
                        for (int col = 0; col < actual.size(); col++) {
                            String label = actual.get(col).replace("自检_", "");
                            String value = switch (label) {
                                case "客户名称" -> "表头自检客户";
                                case "补丁版本编号" -> "HEADER-CHECK";
                                case "推送状态" -> CrmPatch.NOT_PUSHED;
                                case "备注" -> "补填后的备注";
                                default -> null;
                            };
                            if (value != null) {
                                var cell = row.getCell(col);
                                if (cell == null) cell = row.createCell(col);
                                cell.setBlank(); cell.setCellValue(value);
                            }
                        }
                        var edited = new ByteArrayOutputStream(); workbook.write(edited);
                        var result = controller.importData(file(edited.toByteArray()));
                        if (!result.isSuccess()) throw new AssertionError("Round-trip rejected " + actual + ": " + result);
                        var summary = (Map<?, ?>) result.get("data");
                        equal(1, summary.get("successCount")); equal(0, summary.get("failCount"));
                        var saved = imported.get(imported.size() - 1);
                        equal("HEADER-CHECK", saved.getPatchVersion()); equal("补填后的备注", saved.getRemark());
                        System.out.println((template ? "Template" : "Export") + " round-trip passed; renamed=" + renamed);
                        equal(expected, actual);
                        // Keep the existing pre-push-status template compatibility.
                        for (String optional : List.of("推送状态", "不推送原因"))
                            sheet.getRow(0).removeCell(sheet.getRow(0).getCell(actual.indexOf(optional)));
                        edited.reset(); workbook.write(edited);
                        var legacy = controller.importData(file(edited.toByteArray()));
                        if (!legacy.isSuccess()) throw new AssertionError(legacy);
                        equal(1, ((Map<?, ?>) legacy.get("data")).get("successCount"));
                        // A genuinely missing header must still fail before any write.
                        sheet.getRow(0).removeCell(sheet.getRow(0).getCell(0));
                        edited.reset(); workbook.write(edited);
                        int count = imported.size();
                        var rejected = controller.importData(file(edited.toByteArray()));
                        if (rejected.isSuccess()) throw new AssertionError("Missing header accepted");
                        if (!rejected.get("msg").toString().contains("客服经理")) throw new AssertionError(rejected);
                        equal(count, imported.size());
                    }
                }
            }
        }
        finally { SecurityContextHolder.clearContext(); new CrmFieldWorkbookHook().setApplicationContext(null); }
        System.out.println("Patch Excel headers passed: page/export/template order, edited re-import, renamed headers, missing-header rejection.");
    }

    private static void equal(Object expected, Object actual) {
        if (!java.util.Objects.equals(expected, actual)) throw new AssertionError("Expected " + expected + ", got " + actual);
    }

    private static void inject(Object target, String name, Object value) throws Exception {
        var field = target.getClass().getDeclaredField(name); field.setAccessible(true); field.set(target, value);
    }

    private static MultipartFile file(byte[] bytes) {
        return (MultipartFile) Proxy.newProxyInstance(MultipartFile.class.getClassLoader(), new Class<?>[]{MultipartFile.class},
            (p, m, a) -> { if (m.getName().equals("getInputStream")) return new ByteArrayInputStream(bytes); throw new AssertionError(m.getName()); });
    }

    private static HttpServletResponse response(ByteArrayOutputStream bytes) {
        var stream = new ServletOutputStream() {
            @Override public boolean isReady() { return true; }
            @Override public void setWriteListener(WriteListener listener) {}
            @Override public void write(int value) { bytes.write(value); }
        };
        return (HttpServletResponse) Proxy.newProxyInstance(HttpServletResponse.class.getClassLoader(), new Class<?>[]{HttpServletResponse.class},
            (p, m, a) -> m.getName().equals("getOutputStream") ? stream : null);
    }
}
