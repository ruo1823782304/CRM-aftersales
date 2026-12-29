package com.ruoyi.system.controller;

import java.math.BigDecimal;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.springframework.beans.factory.support.DefaultListableBeanFactory;
import org.springframework.context.support.StaticApplicationContext;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.multipart.MultipartFile;
import jakarta.servlet.ServletOutputStream;
import jakarta.servlet.WriteListener;
import jakarta.servlet.http.HttpServletResponse;
import com.ruoyi.common.core.domain.entity.SysUser;
import com.ruoyi.common.core.domain.model.LoginUser;
import com.ruoyi.common.utils.poi.CrmFieldWorkbookHook;
import com.ruoyi.common.utils.spring.SpringUtils;
import com.ruoyi.system.domain.CrmContract;
import com.ruoyi.system.domain.vo.CrmFieldMaintenance;
import com.ruoyi.system.mapper.SysUserMapper;
import com.ruoyi.system.service.ICrmContractService;
import com.ruoyi.system.utils.CrmFieldWorkbookRules;

/** 无测试框架依赖的新签页面修改规则回归测试。 */
public class CrmContractControllerTest
{
    public static void main(String[] args) throws Exception
    {
        nonAdminCannotChangeEstimatedAmountAndCanClearSignDate();
        adminCanChangeEstimatedAmount();
        annualInvoiceExcelRoundTrip();
        if (args.length > 0 && "--database".equals(args[0])) annualInvoiceMapperRoundTrip();
    }

    private static void nonAdminCannotChangeEstimatedAmountAndCanClearSignDate()
    {
        CrmContract current = contract("100");
        CrmContract incoming = contract("999");
        incoming.setSignDate(null);
        incoming.markFieldCleared("signDate");

        CrmContractController.applyEditFieldRules(incoming, current, false);

        assertEquals(new BigDecimal("100"), incoming.getEstimatedAmount(), "非管理员预测维护金额");
        assertEquals(true, incoming.isFieldCleared("signDate"), "预计签署时间清空标识");
    }

    private static void adminCanChangeEstimatedAmount()
    {
        CrmContract current = contract("100");
        CrmContract incoming = contract("999");

        CrmContractController.applyEditFieldRules(incoming, current, true);

        assertEquals(new BigDecimal("999"), incoming.getEstimatedAmount(), "管理员预测维护金额");
        assertEquals(false, incoming.isFieldCleared("signDate"), "未提交预计签署时间不应自动清空");
    }

    private static CrmContract contract(String estimatedAmount)
    {
        CrmContract value = new CrmContract();
        value.setEstimatedAmount(new BigDecimal(estimatedAmount));
        return value;
    }

    private static void annualInvoiceExcelRoundTrip() throws Exception
    {
        var beans = new DefaultListableBeanFactory();
        beans.registerSingleton("userMapper", Proxy.newProxyInstance(SysUserMapper.class.getClassLoader(),
            new Class<?>[]{SysUserMapper.class}, (p, m, a) -> null));
        new SpringUtils().postProcessBeanFactory(beans);
        var user = new SysUser(); user.setUserId(1L); user.setUserName("admin");
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(new LoginUser(1L, 100L, user, Set.of()), null));
        var catalog = com.alibaba.fastjson2.JSON.parseArray(Files.readString(Path.of(
            "RuoYi-Vue-master/ruoyi-system/src/main/resources/crm/field-maintenance-catalog.json")), CrmFieldMaintenance.Table.class);
        var fields = catalog.stream().filter(table -> table.key.equals("contract")).findFirst().orElseThrow().fields;
        new CrmFieldWorkbookHook().setApplicationContext(new StaticApplicationContext() {
            @Override public void publishEvent(Object event) {
                if (event instanceof CrmFieldWorkbookHook.Export export) CrmFieldWorkbookRules.apply(export.workbook(), fields, export.sheet());
                if (event instanceof CrmFieldWorkbookHook.Import input) CrmFieldWorkbookRules.normalizeImport(input.workbook(), fields);
            }
        });
        var imported = new ArrayList<CrmContract>();
        var controller = new CrmContractController();
        var service = Proxy.newProxyInstance(ICrmContractService.class.getClassLoader(), new Class<?>[]{ICrmContractService.class}, (p, m, a) -> {
            if (m.getName().equals("selectCrmContractByIds")) {
                var row = contract("100"); row.setCustomerName("新签往返自检");
                return List.of(row);
            }
            if (m.getName().equals("upsertCrmContract")) { imported.add((CrmContract) a[0]); return null; }
            throw new AssertionError(m.getName());
        });
        var serviceField = CrmContractController.class.getDeclaredField("crmContractService");
        serviceField.setAccessible(true); serviceField.set(controller, service);
        var page = Files.readString(Path.of("frontend/src/pages/Contract/List.tsx"));
        var matcher = java.util.regex.Pattern.compile("col\\('([^']+)', '([^']+)'").matcher(page);
        var pageHeaders = new ArrayList<String>();
        Set<String> exported = java.util.Arrays.stream(CrmContract.class.getDeclaredFields())
            .filter(field -> field.isAnnotationPresent(com.ruoyi.common.annotation.Excel.class))
            .map(java.lang.reflect.Field::getName).collect(java.util.stream.Collectors.toSet());
        while (matcher.find()) if (exported.contains(matcher.group(1))) pageHeaders.add(matcher.group(2));
        assertEquals(20, pageHeaders.size(), "页面导出列数");
        try {
            for (boolean renamed : new boolean[]{false, true}) {
                if (renamed) fields.stream().filter(field -> field.key.equals("annualInvoiceAmount")).findFirst().orElseThrow().label = "自检开票金额";
                var expected = pageHeaders.stream().map(label -> fields.stream()
                    .filter(field -> field.excelLabels.contains(label)).map(field -> field.label).findFirst().orElse(label)).toList();
                for (boolean template : new boolean[]{false, true}) {
                    var bytes = new ByteArrayOutputStream();
                    if (template) controller.importTemplate(response(bytes));
                    else controller.export(response(bytes), new CrmContract(), "1");
                    try (var workbook = WorkbookFactory.create(new ByteArrayInputStream(bytes.toByteArray()))) {
                        var sheet = workbook.getSheetAt(0);
                        var actual = new ArrayList<String>();
                        for (var cell : sheet.getRow(0)) actual.add(cell.getStringCellValue());
                        assertEquals(expected, actual, "页面/模板/导出表头顺序");
                        int column = actual.indexOf(renamed ? "自检开票金额" : "本年预计开票金额");
                        assertEquals(actual.indexOf("差异金额") + 1, column, "新增字段顺序");
                        var row = sheet.getRow(1); if (row == null) row = sheet.createRow(1);
                        row.createCell(actual.indexOf("客户名称")).setCellValue("新签往返自检");
                        for (String amount : new String[]{"1234.56", "0", null}) {
                            var cell = row.createCell(column);
                            if (amount == null) cell.setBlank(); else cell.setCellValue(new BigDecimal(amount).doubleValue());
                            bytes.reset(); workbook.write(bytes);
                            var result = controller.importData(file(bytes.toByteArray()));
                            assertEquals(1, ((Map<?, ?>) result.get("data")).get("successCount"), "导入成功行数");
                            var saved = imported.get(imported.size() - 1);
                            assertEquals(amount == null ? null : new BigDecimal(amount).stripTrailingZeros(),
                                saved.getAnnualInvoiceAmount() == null ? null : saved.getAnnualInvoiceAmount().stripTrailingZeros(), "导入金额");
                            assertEquals(amount == null, saved.isFieldCleared("annualInvoiceAmount"), "导入空白清空标识");
                        }
                        sheet.getRow(0).removeCell(sheet.getRow(0).getCell(column));
                        bytes.reset(); workbook.write(bytes);
                        int before = imported.size();
                        assertEquals(false, controller.importData(file(bytes.toByteArray())).isSuccess(), "缺少新字段表头拒绝");
                        assertEquals(before, imported.size(), "缺表头不得写入");
                    }
                }
            }
        } finally { SecurityContextHolder.clearContext(); new CrmFieldWorkbookHook().setApplicationContext(null); }
        System.out.println("Contract Excel passed: page/template/export order, amount/zero/blank round-trip, renamed/missing headers.");
    }

    private static void annualInvoiceMapperRoundTrip() throws Exception
    {
        var config = new org.apache.ibatis.session.Configuration();
        config.getTypeAliasRegistry().registerAlias("CrmContract", CrmContract.class);
        var path = Path.of("RuoYi-Vue-master/ruoyi-system/src/main/resources/mapper/system/CrmContractMapper.xml");
        try (var input = Files.newInputStream(path)) {
            new org.apache.ibatis.builder.xml.XMLMapperBuilder(input, config, path.toString(), config.getSqlFragments()).parse();
        }
        try (var connection = java.sql.DriverManager.getConnection(
            "jdbc:mysql://localhost:3306/crm_db?useSSL=false&serverTimezone=Asia/Shanghai&allowPublicKeyRetrieval=true", "root", System.getenv("MYSQL_PWD"));
            var sql = connection.createStatement()) {
            String ddl;
            try (var result = sql.executeQuery("SHOW CREATE TABLE crm_contract")) { result.next(); ddl = result.getString(2); }
            sql.execute(ddl.replaceFirst("CREATE TABLE", "CREATE TEMPORARY TABLE"));
            try (var session = new org.apache.ibatis.session.SqlSessionFactoryBuilder().build(config).openSession(connection)) {
                var mapper = session.getMapper(com.ruoyi.system.mapper.CrmContractMapper.class);
                var row = contract("100"); row.setCustomerName("开票金额临时表自检"); row.setActualAmount(BigDecimal.TEN);
                row.setAnnualInvoiceAmount(new BigDecimal("1234.56"));
                mapper.insertCrmContract(row);
                assertEquals(new BigDecimal("1234.56"), mapper.selectCrmContractById(row.getId()).getAnnualInvoiceAmount(), "新增并读取金额");
                row.setAnnualInvoiceAmount(BigDecimal.ZERO); mapper.updateCrmContract(row);
                assertEquals(0, mapper.selectCrmContractById(row.getId()).getAnnualInvoiceAmount().signum(), "保存0金额");
                row.setAnnualInvoiceAmount(null); row.markFieldCleared("annualInvoiceAmount"); mapper.updateCrmContract(row);
                var saved = mapper.selectCrmContractById(row.getId());
                assertEquals(null, saved.getAnnualInvoiceAmount(), "清空金额保存为NULL");
                assertEquals(0, saved.getActualAmount().compareTo(BigDecimal.TEN), "签署金额保持");
            }
        }
        System.out.println("Contract mapper amount/zero/null passed using a temporary table.");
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

    private static void assertEquals(Object expected, Object actual, String label)
    {
        if (expected == null ? actual != null : !expected.equals(actual))
        {
            throw new AssertionError(label + "预期=" + expected + "，实际=" + actual);
        }
    }
}
