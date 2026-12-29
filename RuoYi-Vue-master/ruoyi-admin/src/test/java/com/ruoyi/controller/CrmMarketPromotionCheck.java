package com.ruoyi.system.controller;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.lang.reflect.Proxy;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import org.apache.poi.ss.usermodel.*;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import com.ruoyi.common.core.domain.entity.SysUser;
import com.ruoyi.common.core.domain.model.LoginUser;
import com.ruoyi.common.utils.poi.CrmExcelDates;
import com.ruoyi.common.utils.spring.SpringUtils;
import com.ruoyi.system.domain.CrmMarketPromotion;
import com.ruoyi.system.mapper.CrmMarketPromotionMapper;
import com.ruoyi.system.mapper.SysUserMapper;
import com.ruoyi.system.service.CrmMarketPromotionService;

/** Run scripts/check-market-promotion.ps1; database writes use a connection-local temporary table. */
public class CrmMarketPromotionCheck
{
    public static void main(String[] args) throws Exception
    {
        var service = new CrmMarketPromotionService();
        try (var original = WorkbookFactory.create(Files.newInputStream(Path.of("需求文档/1202需求/市场推广模版.xlsx"))))
        {
            var sheet = original.getSheetAt(0);
            fails(() -> CrmMarketPromotionController.headers(sheet), "是否产生线索");
            sheet.getRow(0).createCell(CrmMarketPromotion.FIELDS.length - 1).setCellValue("是否产生线索");
            var headers = CrmMarketPromotionController.headers(sheet);
            for (int i = 0; i < CrmMarketPromotion.FIELDS.length; i++) equal(i, headers.get(CrmMarketPromotion.FIELDS[i]));
            for (String key : List.of("hasContact", "hasSystem", "customerIntention"))
            {
                int c = headers.get(key);
                String[] options = CrmMarketPromotionService.column(key).combo();
                for (int i = 0; i < options.length; i++) equal(options[i], sheet.getRow(i + 1).getCell(c).getStringCellValue());
            }
        }
        var multi = row();
        multi.setFollowDates("2026/11/1\n2026/11/25 9:10:11.123\n2026/12/2");
        multi.setFollowProgress("首次联系\n演示产品\n确认需求");
        multi.setHeadPhone("013800000000");
        multi.setLeadNumber("  XS-0007  ");
        multi.setCustomerIntention("有意向"); service.validate(multi);
        equal("XS-0007", multi.getLeadNumber());
        equal("2026-11-01 00:00:00.000\n2026-11-25 09:10:11.123\n2026-12-02 00:00:00.000", multi.getFollowDates());
        try (var built = CrmMarketPromotionController.workbook(List.of(multi), false))
        {
            var bytes = new ByteArrayOutputStream(); built.write(bytes);
            try (var wb = new XSSFWorkbook(new ByteArrayInputStream(bytes.toByteArray())))
            {
                var sheet = wb.getSheetAt(0); var columns = CrmMarketPromotionController.headers(sheet);
                equal(CrmMarketPromotion.FIELDS.length, columns.size()); equal(3, sheet.getDataValidations().size());
                equal("leadNumber", CrmMarketPromotion.FIELDS[columns.size()-1]);
                equal(CellType.STRING, sheet.getRow(1).getCell(10).getCellType());
                var imported = CrmMarketPromotionController.readRow(sheet.getRow(1), columns); service.validate(imported);
                equal(multi.getFollowDates(), imported.getFollowDates()); equal(multi.getFollowProgress(), imported.getFollowProgress());
                equal("013800000000", imported.getHeadPhone());
                equal("XS-0007", imported.getLeadNumber());
            }
        }
        try (var wb = CrmMarketPromotionController.workbook(List.of(), true))
        {
            var sheet = wb.getSheetAt(0); var columns = CrmMarketPromotionController.headers(sheet);
            equal("yyyy-mm-dd", sheet.getColumnStyle(10).getDataFormatString());
            equal("yyyy-mm-dd", sheet.getRow(1000).getCell(10).getCellStyle().getDataFormatString());
            var record = sheet.getRow(1);
            record.getCell(0).setCellValue("产品"); record.getCell(1).setCellValue("机构");
            for (String date : List.of("2024/2/29 9:10:11.456", "2026.12.2", "20261202", "2026年12月2日"))
            {
                record.getCell(10).setCellValue(date);
                var imported = CrmMarketPromotionController.readRow(record, columns); service.validate(imported);
                if (date.contains("456")) equal("2024-02-29 09:10:11.456", imported.getFollowDates());
            }
            record.getCell(10).setCellFormula("DATE(2024,2,29)+TIME(9,10,11)");
            var formula = CrmMarketPromotionController.readRow(record, columns); service.validate(formula);
            equal("2024-02-29 09:10:11.000", formula.getFollowDates());
            record.getCell(10).removeFormula();
            CrmExcelDates.write(record.getCell(10), CrmExcelDates.parse("2026-12-2 15:30", "跟进时间"));
            var numeric = CrmMarketPromotionController.readRow(record, columns); service.validate(numeric);
            equal("2026-12-02 15:30:00.000", numeric.getFollowDates());
            // Export a previously blank date, fill it, save, and import the actual exported bytes again.
            try (var exported = CrmMarketPromotionController.workbook(List.of(numeric), false))
            {
                equal(CellType.NUMERIC, exported.getSheetAt(0).getRow(1).getCell(10).getCellType());
                var roundTrip = CrmMarketPromotionController.readRow(exported.getSheetAt(0).getRow(1), columns); service.validate(roundTrip);
                equal(numeric.getFollowDates(), roundTrip.getFollowDates());
            }
            record.getCell(10).setBlank(); record.getCell(11).setCellValue("");
            var blank = CrmMarketPromotionController.readRow(record, columns); service.validate(blank); equal(null, blank.getFollowDates());
            record.getCell(10).setCellValue("2026/2/29");
            fails(() -> CrmMarketPromotionController.readRow(record, columns), "第2行");
            record.getCell(10).setCellValue("2024/2/29\n2026/11/31"); record.getCell(11).setCellValue("第一项\n第二项");
            fails(() -> service.validate(CrmMarketPromotionController.readRow(record, columns)), "第2项");
            record.getCell(10).setCellValue("2026/12/1\n2026/12/2"); record.getCell(11).setCellValue("一条进度");
            fails(() -> service.validate(CrmMarketPromotionController.readRow(record, columns)), "跟进时间有2行");
            record.getCell(10).setBlank();
            fails(() -> service.validate(CrmMarketPromotionController.readRow(record, columns)), "对应的跟进时间");
            record.getCell(17).setCellValue(1.5);
            fails(() -> CrmMarketPromotionController.readRow(record, columns), "沟通次数");
            sheet.getRow(0).getCell(0).setCellValue("错误模板");
            fails(() -> CrmMarketPromotionController.headers(sheet), "推广产品");
        }
        var invalid = row(); invalid.setCustomerIntention("无效选项"); fails(() -> service.validate(invalid), "客户意向");
        var optional = row(); optional.setLeadNumber("   "); service.validate(optional); equal(null, optional.getLeadNumber());
        optional.setLeadNumber("x".repeat(101)); fails(() -> service.validate(optional), "是否产生线索");
        invalid.setCustomerIntention(null); invalid.setCommunicationCount(BigDecimal.valueOf(-1)); fails(() -> service.validate(invalid), "沟通次数");
        var json = tools.jackson.databind.json.JsonMapper.builder().build();
        var fractional = json.readValue("{\"promotionProduct\":\"产品\",\"institutionName\":\"机构\",\"communicationCount\":1.5}", CrmMarketPromotion.class);
        fails(() -> service.validate(fractional), "沟通次数");
        var response = json.writeValueAsString(com.ruoyi.common.core.domain.AjaxResult.success(List.of(multi)));
        if (!response.contains("确认需求") || !response.contains("followDates")) throw new AssertionError("HTTP response lost paired follow-up fields");
        var tables = com.alibaba.fastjson2.JSON.parseArray(Files.readString(Path.of("RuoYi-Vue-master/ruoyi-system/src/main/resources/crm/field-maintenance-catalog.json")),
            com.ruoyi.system.domain.vo.CrmFieldMaintenance.Table.class);
        var fields = tables.stream().filter(table -> table.key.equals("marketPromotion")).findFirst().orElseThrow().fields;
        for (int i = 0; i < fields.size(); i++) equal(CrmMarketPromotionService.column(CrmMarketPromotion.FIELDS[i]).name(), fields.get(i).label);
        fields.get(0).label = "产品自定义表头";
        try (var wb = CrmMarketPromotionController.workbook(List.of(multi), false))
        {
            com.ruoyi.system.utils.CrmFieldWorkbookRules.apply(wb, fields);
            equal("产品自定义表头", wb.getSheetAt(0).getRow(0).getCell(0).getStringCellValue());
            com.ruoyi.system.utils.CrmFieldWorkbookRules.normalizeImport(wb, fields);
            equal(CrmMarketPromotion.FIELDS.length, CrmMarketPromotionController.headers(wb.getSheetAt(0)).size());
        }
        if (args.length > 0) database(args[0], multi);
        System.out.println("PASS: current template headers/options; optional lead number; paired follow-ups; workbook round trip; text/numeric/formula/blank/leap/invalid dates; preserved timestamps/phones; validation" + (args.length > 0 ? "; temporary-table CRUD/upsert/scope/unique key." : "."));
    }

    private static void database(String url, CrmMarketPromotion multi) throws Exception
    {
        var config = new org.apache.ibatis.session.Configuration();
        String resource = "RuoYi-Vue-master/ruoyi-system/src/main/resources/mapper/system/CrmMarketPromotionMapper.xml";
        try (var input = Files.newInputStream(Path.of(resource)))
        { new org.apache.ibatis.builder.xml.XMLMapperBuilder(input, config, resource, config.getSqlFragments()).parse(); }
        config.setEnvironment(new org.apache.ibatis.mapping.Environment("check", new org.apache.ibatis.transaction.jdbc.JdbcTransactionFactory(),
            new org.apache.ibatis.datasource.unpooled.UnpooledDataSource("com.mysql.cj.jdbc.Driver", url, "root", System.getenv("MYSQL_PWD"))));
        var user = new SysUser(); user.setUserId(1L); user.setUserName("admin"); user.setNickName("管理员"); user.setStatus("0"); user.setDelFlag("0");
        var beans = new org.springframework.beans.factory.support.DefaultListableBeanFactory();
        beans.registerSingleton("userMapper", Proxy.newProxyInstance(SysUserMapper.class.getClassLoader(), new Class<?>[]{SysUserMapper.class},
            (p, m, a) -> List.of("selectUserByUserName", "selectRetainedUserByNickName").contains(m.getName()) ? user
                : m.getName().equals("selectUserIdsByDeptIdAndChildren") ? List.of(2L) : null));
        beans.registerSingleton("deptMapper", Proxy.newProxyInstance(com.ruoyi.system.mapper.SysDeptMapper.class.getClassLoader(),
            new Class<?>[]{com.ruoyi.system.mapper.SysDeptMapper.class}, (p, m, a) -> null));
        new SpringUtils().postProcessBeanFactory(beans);
        org.springframework.security.core.context.SecurityContextHolder.getContext().setAuthentication(
            new org.springframework.security.authentication.UsernamePasswordAuthenticationToken(new LoginUser(1L, 100L, user, Set.of()), null));
        try (var session = new org.apache.ibatis.session.SqlSessionFactoryBuilder().build(config).openSession())
        {
            try (var sql = session.getConnection().createStatement())
            {
                String create;
                try (var ddl = sql.executeQuery("SHOW CREATE TABLE crm_market_promotion")) { ddl.next(); create = ddl.getString(2); }
                sql.execute(create.replaceFirst("CREATE TABLE", "CREATE TEMPORARY TABLE"));
            }
            var mapper = session.getMapper(CrmMarketPromotionMapper.class);
            var service = new CrmMarketPromotionService();
            var field = CrmMarketPromotionService.class.getDeclaredField("mapper"); field.setAccessible(true); field.set(service, mapper);
            var changes = new java.util.ArrayList<Object[]>();
            var weekly = CrmMarketPromotionService.class.getDeclaredField("weeklyReportService"); weekly.setAccessible(true);
            weekly.set(service, Proxy.newProxyInstance(com.ruoyi.system.service.ICrmWeeklyReportService.class.getClassLoader(),
                new Class<?>[]{com.ruoyi.system.service.ICrmWeeklyReportService.class}, (p,m,a) -> { changes.add(a); return null; }));
            equal(1, service.importUpsert(multi));
            var update = row(); update.setContactDepartment("新部门"); update.setContactPerson("新联系人"); update.setCommunicationCount(BigDecimal.valueOf(3));
            update.setLeadNumber("XS-0008");
            equal(1, service.importUpsert(update));
            equal(multi.getId(), update.getId()); equal(1, mapper.selectList(new CrmMarketPromotion()).size());
            equal("新联系人", mapper.selectById(update.getId()).getContactPerson());
            equal("XS-0008", mapper.selectById(update.getId()).getLeadNumber());
            update.setLeadNumber(null); service.save(update);
            equal(null, mapper.selectById(update.getId()).getLeadNumber());
            equal(3, changes.size());
            equal("business_promotion", changes.get(2)[2]);
            var another = row(); another.setPromotionProduct("另一产品"); service.save(another);
            equal(2, mapper.selectList(new CrmMarketPromotion()).size());
            var scope = new CrmMarketPromotion(); scope.getParams().put("responsibleUserIdScope", List.of(99L));
            equal(0, mapper.selectList(scope).size());
            scope.getParams().put("responsibleUserIdScope", List.of(1L)); equal(2, mapper.selectList(scope).size());
            scope.getParams().put("ids", List.of(update.getId())); equal(1, mapper.selectList(scope).size());
            scope.getParams().put("submissionLock", true); equal(1, mapper.selectList(scope).size());
            user.setUserId(2L); user.setDeptId(201L);
            var foreign = row(); foreign.setContactPerson("不得覆盖");
            fails(() -> service.importUpsert(foreign), "无权操作");
            equal("新联系人", mapper.selectById(update.getId()).getContactPerson());
            fails(() -> service.delete(new Long[]{update.getId()}), "仅admin");
            user.setUserId(1L); user.setDeptId(100L);
            // Raw MyBatis has no Spring exception translator; check the actual unique constraint here.
            fails(() -> mapper.insert(row()), "Duplicate entry");
            equal(1, service.delete(new Long[]{update.getId()})); equal(1, mapper.selectList(new CrmMarketPromotion()).size());
            equal("business_promotion", changes.get(changes.size()-1)[2]);
            session.rollback();
        }
        finally { org.springframework.security.core.context.SecurityContextHolder.clearContext(); }
    }

    private static CrmMarketPromotion row()
    {
        var row = new CrmMarketPromotion(); row.setPromotionProduct("测试产品"); row.setInstitutionName("测试机构"); return row;
    }
    private static void equal(Object expected, Object actual)
    { if (!java.util.Objects.equals(expected, actual)) throw new AssertionError("Expected " + expected + ", got " + actual); }
    private static void fails(Runnable action, String message)
    {
        try { action.run(); throw new AssertionError("Expected error: " + message); }
        catch (RuntimeException e) { if (!String.valueOf(e.getMessage()).contains(message)) throw new AssertionError("Expected " + message + ", got " + e.getMessage(), e); }
    }
}
