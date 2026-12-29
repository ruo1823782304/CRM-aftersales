package com.ruoyi.system.controller;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import com.ruoyi.common.core.domain.AjaxResult;
import com.ruoyi.common.exception.ServiceException;
import com.ruoyi.common.utils.spring.SpringUtils;
import com.ruoyi.system.domain.CrmCustomer;
import com.ruoyi.system.domain.CrmMojiadi;
import com.ruoyi.system.mapper.CrmCustomerMapper;
import com.ruoyi.system.mapper.CrmMojiadiMapper;
import com.ruoyi.system.utils.CrmCustomerNames;
import org.apache.ibatis.builder.xml.XMLMapperBuilder;
import org.apache.ibatis.datasource.unpooled.UnpooledDataSource;
import org.apache.ibatis.mapping.Environment;
import org.apache.ibatis.session.Configuration;
import org.apache.ibatis.session.SqlSessionFactoryBuilder;
import org.apache.ibatis.transaction.jdbc.JdbcTransactionFactory;
import org.springframework.beans.factory.support.DefaultListableBeanFactory;

/** scripts/check-customer-defaults.ps1; all database writes use connection-local temporary tables. */
public class CrmCustomerDefaultsCheck
{
    public static void main(String[] args) throws Exception
    {
        var source = new UnpooledDataSource("com.mysql.cj.jdbc.Driver",
            "jdbc:mysql://localhost:3306/crm_db?useSSL=false&serverTimezone=Asia/Shanghai&allowPublicKeyRetrieval=true",
            "root", System.getenv("MYSQL_PWD"));
        var config = new Configuration(new Environment("customer-defaults", new JdbcTransactionFactory(), source));
        config.getTypeAliasRegistry().registerAlias("CrmCustomer", CrmCustomer.class);
        config.getTypeAliasRegistry().registerAlias("CrmMojiadi", CrmMojiadi.class);
        for (String name : List.of("CrmCustomer", "CrmMojiadi"))
        {
            Path file = Path.of("RuoYi-Vue-master/ruoyi-system/src/main/resources/mapper/system/" + name + "Mapper.xml");
            try (var input = Files.newInputStream(file))
            {
                new XMLMapperBuilder(input, config, file.toString(), config.getSqlFragments()).parse();
            }
        }
        try (var session = new SqlSessionFactoryBuilder().build(config).openSession())
        {
            try (var sql = session.getConnection().createStatement())
            {
                for (String table : List.of("crm_customer", "crm_mojiadi"))
                {
                    String ddl;
                    try (var definition = sql.executeQuery("SHOW CREATE TABLE " + table)) { definition.next(); ddl = definition.getString(2); }
                    sql.execute(ddl.replaceFirst("CREATE TABLE", "CREATE TEMPORARY TABLE"));
                }
                sql.execute("CREATE TEMPORARY TABLE sys_user (user_id BIGINT, nick_name VARCHAR(50), del_flag CHAR(1))");
                sql.execute("INSERT INTO sys_user VALUES (10,'甲','0'),(20,'乙','0'),(30,'同名','0'),(40,'同名','0')");
                sql.execute("INSERT INTO crm_mojiadi (focus_type,service_manager,responsible_user_id) VALUES "
                    + "('本周新增','甲',10),('本周新增','甲',NULL),('本周新增','乙',20),"
                    + "('本周新增','同名',NULL),('历史完成','甲',10),('本周新增','错误旧名',10)");
            }
            var customers = session.getMapper(CrmCustomerMapper.class);
            var beans = new DefaultListableBeanFactory();
            beans.registerSingleton("customerMapper", customers);
            new SpringUtils().postProcessBeanFactory(beans);
            CrmCustomer first = customer("客户甲全称", "甲简称", "模块一");
            customers.insertCrmCustomer(first);
            customers.batchInsertCrmCustomer(List.of(customer("客户甲全称", "甲简称", "模块二")));
            customers.batchUpsertCrmCustomer(List.of(customer("客户乙全称", "乙简称", "模块一")));
            equal("客户甲全称", CrmCustomerNames.require(" 甲简称 "));
            equal("客户甲全称", CrmCustomerNames.require("客户甲全称"));
            equal("客户乙全称", CrmCustomerNames.require("乙简称"));
            denied(() -> CrmCustomerNames.require("不存在"));
            denied(() -> CrmCustomerNames.require("客户甲"));
            denied(() -> CrmCustomerNames.require(" "));
            first.setCustomerShortName("新简称");
            customers.updateCrmCustomer(first);
            equal("新简称", customers.selectCrmCustomerById(first.getId()).getCustomerShortName());
            customers.batchUpsertCrmCustomer(List.of(customer("客户乙全称", "新乙简称", "模块一")));
            equal("客户乙全称", CrmCustomerNames.require("新乙简称"));
            customers.insertCrmCustomer(customer("另一客户", "新乙简称", "模块一"));
            denied(() -> CrmCustomerNames.require("新乙简称"));
            var json = tools.jackson.databind.json.JsonMapper.builder().build();
            var body = json.readTree(json.writeValueAsString(AjaxResult.success(customers.selectCrmCustomerById(first.getId()))));
            equal("新简称", body.path("data").path("customerShortName").asString());
            var mojiadi = session.getMapper(CrmMojiadiMapper.class);
            CrmMojiadi department = new CrmMojiadi();
            department.getParams().put("responsibleUserIdScope", List.of(10L));
            equal(3, mojiadi.completeScopedNewRecords(department));
            equal(0, mojiadi.completeScopedNewRecords(department));
            equal(2, mojiadi.selectList(new CrmMojiadi()).stream().filter(row -> "本周新增".equals(row.getFocusType())).count());
            equal(2, mojiadi.completeScopedNewRecords(new CrmMojiadi()));
            equal(0, mojiadi.completeScopedNewRecords(new CrmMojiadi()));
        }
        checkWorkbook();
        for (String method : List.of("resolvesChangshuCustomerAlias", "rejectsCustomersMissingFromCustomerManagement"))
        {
            var check = com.ruoyi.system.controller.CrmBidInfoControllerTest.class.getDeclaredMethod(method);
            check.setAccessible(true); check.invoke(null);
        }
        System.out.println("PASS: full/short customer names, ambiguity rejection, CRUD/import persistence, HTTP JSON, scoped/idempotent bulk completion");
    }

    private static void checkWorkbook() throws Exception
    {
        var controller = new com.ruoyi.system.controller.CrmCustomerController();
        var bytes = new java.io.ByteArrayOutputStream();
        var output = new jakarta.servlet.ServletOutputStream() {
            public boolean isReady() { return true; }
            public void setWriteListener(jakarta.servlet.WriteListener listener) {}
            public void write(int value) { bytes.write(value); }
        };
        var response = (jakarta.servlet.http.HttpServletResponse) java.lang.reflect.Proxy.newProxyInstance(
            controller.getClass().getClassLoader(), new Class<?>[]{jakarta.servlet.http.HttpServletResponse.class},
            (p,m,a) -> "getOutputStream".equals(m.getName()) ? output : null);
        CrmCustomer row = customer("往返客户", "往返简称", "模块一");
        row.setMaintainStart(java.sql.Date.valueOf("2024-02-29"));
        var exporter = new com.ruoyi.common.utils.poi.ExcelUtil<>(CrmCustomer.class);
        exporter.setExportDateFormat(com.ruoyi.common.utils.poi.CrmExcelDates.EXCEL_FORMAT);
        exporter.exportExcel(response, List.of(row), "客户管理");
        byte[] filled;
        try (var workbook = org.apache.poi.ss.usermodel.WorkbookFactory.create(new java.io.ByteArrayInputStream(bytes.toByteArray())))
        {
            var sheet = workbook.getSheetAt(0);
            equal("客户简称", sheet.getRow(0).getCell(2).getStringCellValue());
            equal("往返简称", sheet.getRow(1).getCell(2).getStringCellValue());
            for (int column : List.of(10, 11)) equal("yyyy-mm-dd", sheet.getRow(1).getCell(column).getCellStyle().getDataFormatString());
            sheet.getRow(1).getCell(10).setCellValue("2024/2/29 15:30:00");
            sheet.getRow(1).getCell(11).setCellValue("2024.3.1 08:15:00");
            bytes.reset(); workbook.write(bytes); filled = bytes.toByteArray();
        }
        var imported = new java.util.ArrayList<CrmCustomer>();
        var field = controller.getClass().getDeclaredField("crmCustomerService"); field.setAccessible(true);
        field.set(controller, java.lang.reflect.Proxy.newProxyInstance(controller.getClass().getClassLoader(),
            new Class<?>[]{com.ruoyi.system.service.ICrmCustomerService.class}, (p,m,a) -> {
                if ("batchUpsertCrmCustomer".equals(m.getName())) { for (Object item : (List<?>)a[0]) imported.add((CrmCustomer)item); return 1; }
                throw new AssertionError(m.getName());
            }));
        var file = (org.springframework.web.multipart.MultipartFile) java.lang.reflect.Proxy.newProxyInstance(controller.getClass().getClassLoader(),
            new Class<?>[]{org.springframework.web.multipart.MultipartFile.class}, (p,m,a) ->
                "getInputStream".equals(m.getName()) ? new java.io.ByteArrayInputStream(filled) : null);
        controller.importData(file);
        equal(1, imported.size()); equal("往返简称", imported.get(0).getCustomerShortName());
        equal("2024-02-29T15:30", java.time.Instant.ofEpochMilli(imported.get(0).getMaintainStart().getTime())
            .atZone(java.time.ZoneId.of("Asia/Shanghai")).toLocalDateTime().toString());
        equal("2024-03-01T08:15", java.time.Instant.ofEpochMilli(imported.get(0).getMaintainEnd().getTime())
            .atZone(java.time.ZoneId.of("Asia/Shanghai")).toLocalDateTime().toString());
        bytes.reset(); controller.importTemplate(response);
        try (var workbook = org.apache.poi.ss.usermodel.WorkbookFactory.create(new java.io.ByteArrayInputStream(bytes.toByteArray())))
        {
            var sheet = workbook.getSheetAt(0);
            equal("客户简称", sheet.getRow(0).getCell(2).getStringCellValue());
            for (int column : List.of(10, 11)) equal("yyyy-mm-dd", sheet.getColumnStyle(column).getDataFormatString());
        }
    }

    private static CrmCustomer customer(String name, String shortName, String product)
    {
        var row = new CrmCustomer(); row.setCustomerName(name); row.setCustomerShortName(shortName);
        row.setProductModule(product); row.setStatus("0"); return row;
    }
    private static void denied(Runnable run) { try { run.run(); } catch (ServiceException expected) { return; } throw new AssertionError("Unknown/ambiguous customer accepted"); }
    private static void equal(Object expected, Object actual) { if (!String.valueOf(expected).equals(String.valueOf(actual))) throw new AssertionError(expected + " != " + actual); }
}
