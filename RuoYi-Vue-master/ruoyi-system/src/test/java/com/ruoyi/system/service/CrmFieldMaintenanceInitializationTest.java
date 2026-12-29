package com.ruoyi.system.service;

import java.util.List;
import java.util.Set;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.regex.Pattern;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import com.alibaba.fastjson2.JSON;
import com.ruoyi.common.core.domain.entity.SysUser;
import com.ruoyi.common.core.domain.model.LoginUser;
import com.ruoyi.common.exception.ServiceException;
import com.ruoyi.system.domain.vo.CrmFieldMaintenance.*;
import com.ruoyi.system.utils.CrmFieldWorkbookRules;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;

/** 在全新独立 MySQL 测试库运行 main；绝不连接业务库。 */
public class CrmFieldMaintenanceInitializationTest
{
    @SuppressWarnings("unchecked")
    public static void main(String[] args) throws Exception
    {
        var ds = new DriverManagerDataSource(System.getenv("CRM_FIELD_TEST_URL"), "root", System.getenv("CRM_FIELD_TEST_PASSWORD"));
        var jdbc = new JdbcTemplate(ds);
        String database = jdbc.queryForObject("select database()", String.class);
        check(database != null && database.matches("crm_field_rules_test_[a-f0-9]+"), "禁止连接业务库");
        check(jdbc.queryForObject("select count(*) from information_schema.TABLES where TABLE_SCHEMA=database()", Integer.class) == 0, "必须使用全新测试库");
        var beans = new org.springframework.beans.factory.support.DefaultListableBeanFactory();
        beans.registerSingleton("userMapper", java.lang.reflect.Proxy.newProxyInstance(
            CrmFieldMaintenanceInitializationTest.class.getClassLoader(),
            new Class<?>[]{com.ruoyi.system.mapper.SysUserMapper.class}, (proxy, method, values) -> null));
        new com.ruoyi.common.utils.spring.SpringUtils().postProcessBeanFactory(beans);
        Path files = Files.createTempDirectory(Path.of("tmp"), "table-settings-test-");
        String schema = Files.readString(Path.of("02_crm_schema.sql"));
        Files.writeString(files.resolve("02_crm_schema.sql"), schema);
        Files.writeString(files.resolve("03_crm_init_data.sql"), "-- unrelated configuration\n");
        var deployment = new CrmFieldDeployment(files.toString());
        var match = Pattern.compile("(?is)CREATE TABLE IF NOT EXISTS `crm_customer`\\s*\\(.*?\\)\\s*ENGINE=.*?;").matcher(schema);
        check(match.find(), "客户表结构存在"); jdbc.execute(match.group());
        var service = new CrmFieldMaintenanceService(ds, new DataSourceTransactionManager(ds), deployment);
        jdbc.update("insert into crm_customer(customer_name,product_module,customer_level) values('客户甲','产品甲','VIP')");
        List<Field> fields = (List<Field>) service.effective("customer").get("fields");
        Field name = fields.stream().filter(f -> f.key.equals("customerName")).findFirst().orElseThrow();
        Field level = fields.stream().filter(f -> f.key.equals("customerLevel")).findFirst().orElseThrow();
        name.label = "客户自定义名称";
        level.options.add(new Option("custom", "自定义级别"));
        login("sysadmin");
        try { service.settings("customer", 0, fields); throw new AssertionError("非admin必须被拒绝"); }
        catch (ServiceException expected) { check(expected.getCode() == 403, "拒绝其他账号"); }
        login("admin");
        service.settings("customer", 0, fields);
        check(deployment.synchronizedWith(jdbc), "配置与迁移包同步");
        check(jdbc.queryForObject("select count(*) from crm_customer where customer_name='客户甲' and product_module='产品甲' and customer_level='VIP'", Integer.class) == 1, "配置不改业务主键或历史值");
        check(service.validateConfigured("customer", "customerLevel", "自定义级别"), "新增枚举可保存");
        try { service.settings("customer", 0, fields); throw new AssertionError("旧版本必须拒绝"); }
        catch (ServiceException expected) { check(expected.getMessage().contains("变化"), "过期配置拦截"); }
        List<Field> current = (List<Field>) service.effective("customer").get("fields");
        current.get(1).label = current.get(0).label;
        try { service.settings("customer", 1, current); throw new AssertionError("重复表头必须拒绝"); }
        catch (ServiceException expected) { check(expected.getMessage().contains("表头"), "重复表头拦截"); }
        current = (List<Field>) service.effective("customer").get("fields");
        Field configuredLevel = current.stream().filter(f -> f.key.equals("customerLevel")).findFirst().orElseThrow();
        configuredLevel.configured.options.removeIf(o -> o.value.equals("VIP"));
        try { service.settings("customer", 1, current); throw new AssertionError("已用选项必须保留"); }
        catch (ServiceException expected) { check(expected.getMessage().contains("固定选项"), "历史值冲突拦截"); }
        check(((Number)service.effective("customer").get("version")).longValue() == 1, "失败配置事务回滚");
        try (var wb = new XSSFWorkbook())
        {
            var sheet = wb.createSheet("数据"); var header = sheet.createRow(0);
            header.createCell(0).setCellValue("客户名称"); header.createCell(1).setCellValue("客户级别");
            CrmFieldWorkbookRules.apply(wb, service.workbookFields("customer"));
            check(header.getCell(0).getStringCellValue().equals("客户自定义名称"), "导出使用自定义表头");
            check(sheet.getDataValidations().size() == 1, "导出和模板都有枚举下拉");
            CrmFieldWorkbookRules.normalizeImport(wb, service.workbookFields("customer"));
            check(header.getCell(0).getStringCellValue().equals("客户名称"), "导入还原字段映射");
            header.createCell(2).setCellValue("客户自定义名称");
            try { CrmFieldWorkbookRules.normalizeImport(wb, service.workbookFields("customer")); throw new AssertionError("重复列必须拒绝"); }
            catch (IllegalArgumentException expected) { check(expected.getMessage().contains("重复"), "重复导入列拦截"); }
        }
        current = (List<Field>) service.effective("customer").get("fields");
        current.stream().filter(f -> f.key.equals("remark")).findFirst().orElseThrow().label = "自定义备注";
        service.settings("customer", 1, current);
        check(((Number)service.effective("customer").get("version")).longValue() == 2, "表头配置递增版本");
        check(((Number)service.effective("customer").get("writeVersion")).longValue() == 1, "只改表头不改变业务校验版本");
        var marketSchema = Pattern.compile("(?is)CREATE TABLE IF NOT EXISTS crm_market_promotion\\s*\\(.*?\\)\\s*ENGINE=.*?;").matcher(schema);
        check(marketSchema.find(), "市场推广表结构存在"); jdbc.execute(marketSchema.group());
        List<Field> market = (List<Field>) service.effective("marketPromotion").get("fields");
        Field plan = market.stream().filter(f -> f.key.equals("nextPlan")).findFirst().orElseThrow();
        String originalPlan = plan.label;
        check(originalPlan.contains("\n"), "复现目录中自带的多行表头");
        Field intention = market.stream().filter(f -> f.key.equals("customerIntention")).findFirst().orElseThrow();
        intention.options.add(new Option("custom_ten", "待客户确认采购预算中"));
        intention.options.add(new Option("custom_limit", "长".repeat(100)));
        service.settings("marketPromotion", 0, market);
        check(service.validateConfigured("marketPromotion", "customerIntention", "待客户确认采购预算中"), "多行表头不阻止新增十字枚举");
        check(service.validateConfigured("marketPromotion", "customerIntention", "长".repeat(100)), "枚举逐项校验，总长可超过100字");
        market = (List<Field>) service.effective("marketPromotion").get("fields");
        plan = market.stream().filter(f -> f.key.equals("nextPlan")).findFirst().orElseThrow();
        check(plan.label.equals(originalPlan), "保存保留原多行表头");
        for (String invalid : List.of(" ", "长".repeat(101), "后续\u0000计划", market.get(0).label))
        {
            plan.label = invalid;
            try { service.settings("marketPromotion", 3, market); throw new AssertionError("非法表头必须拒绝"); }
            catch (ServiceException expected) { check(expected.getMessage().contains("nextPlan"), "表头错误须定位字段"); }
        }
        plan.label = originalPlan.replace("\n", "\r\n");
        service.settings("marketPromotion", ((Number)service.effective("marketPromotion").get("version")).longValue(), market);
        try (var wb = new XSSFWorkbook())
        {
            var header = wb.createSheet("市场推广").createRow(0);
            header.createCell(0).setCellValue(originalPlan);
            CrmFieldWorkbookRules.apply(wb, service.workbookFields("marketPromotion"));
            check(header.getCell(0).getStringCellValue().equals(plan.label), "导出保留多行表头");
            CrmFieldWorkbookRules.normalizeImport(wb, service.workbookFields("marketPromotion"));
            check(header.getCell(0).getStringCellValue().equals(originalPlan), "多行表头可重新导入");
        }
        var restarted = new CrmFieldMaintenanceService(ds, new DataSourceTransactionManager(ds), deployment);
        check(((List<Field>)restarted.effective("customer").get("fields")).stream().anyMatch(f -> f.label.equals("客户自定义名称")), "重启后配置保留");
        var enabledBefore = jdbc.queryForList("select * from crm_field_rule where enabled=1 order by rule_key");
        var revisionBefore = jdbc.queryForMap("select * from crm_field_rule where rule_key='__revision__'");
        var businessBefore = jdbc.queryForList("select * from crm_customer order by id");
        jdbc.update("delete from crm_field_rule where rule_key in ('crm_business_lead:decision_maker_stake_date', '__table__:crm_contract')");
        var upgraded = new CrmFieldMaintenanceService(ds, new DataSourceTransactionManager(ds), deployment);
        check(upgraded.installed(), "有启用规则的旧库缺少新增占位仍可升级");
        check(jdbc.queryForObject("select count(*) from crm_field_rule where rule_key in ('crm_business_lead:decision_maker_stake_date', '__table__:crm_contract') and enabled=0 and version=0 and rule_json is null", Integer.class) == 2, "仅补齐禁用占位");
        check(enabledBefore.equals(jdbc.queryForList("select * from crm_field_rule where enabled=1 order by rule_key")), "升级保留有效规则及全部元数据");
        check(revisionBefore.equals(jdbc.queryForMap("select * from crm_field_rule where rule_key='__revision__'")), "升级不重置协调版本");
        check(businessBefore.equals(jdbc.queryForList("select * from crm_customer order by id")), "升级不修改业务数据");
        check(upgraded.validateConfigured("customer", "customerLevel", "自定义级别"), "升级后继续执行已有规则");
        var completeBefore = jdbc.queryForList("select * from crm_field_rule order by rule_key");
        new CrmFieldMaintenanceService(ds, new DataSourceTransactionManager(ds), deployment);
        check(completeBefore.equals(jdbc.queryForList("select * from crm_field_rule order by rule_key")), "重复启动不改写配置");
        jdbc.update("insert into crm_field_rule(rule_key,rule_json,enabled) values('unknown:field','{}',1)");
        try { new CrmFieldMaintenanceService(ds, new DataSourceTransactionManager(ds), deployment); throw new AssertionError("未知有效规则必须阻止启动"); }
        catch (ServiceException expected) { check(expected.getMessage().contains("目录不匹配"), "不绕过未知有效规则"); }
        jdbc.update("delete from crm_field_rule where rule_key='unknown:field'");
        jdbc.update("delete from crm_field_rule where rule_key='__revision__'");
        try { new CrmFieldMaintenanceService(ds, new DataSourceTransactionManager(ds), deployment); throw new AssertionError("有效配置丢失协调版本必须阻止启动"); }
        catch (ServiceException expected) { check(expected.getMessage().contains("协调版本"), "不自动重置丢失的协调版本"); }
        check(jdbc.queryForObject("select count(*) from crm_field_rule where rule_key='__revision__'", Integer.class) == 0, "损坏配置未伪造为版本零");
        SecurityContextHolder.clearContext();
        System.out.println("Table settings checks passed: admin, labels, enums, rollback, Excel, persistence, upgrade with active rules, idempotency and corruption guards.");
    }
    private static void login(String name)
    {
        SysUser user = new SysUser(); user.setUserName(name);
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(new LoginUser(1L, 1L, user, Set.of()), null));
    }
    private static void check(boolean condition, String message) { if (!condition) throw new AssertionError(message); }
}
