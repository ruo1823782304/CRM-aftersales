package com.ruoyi.system.controller;

import com.ruoyi.common.annotation.Excel;
import com.ruoyi.common.utils.poi.ExcelUtil;
import com.ruoyi.system.domain.*;
import com.ruoyi.system.mapper.*;
import com.ruoyi.system.service.impl.CrmBusinessLeadServiceImpl;
import com.ruoyi.system.utils.CrmSigningChangeRules;
import com.ruoyi.system.utils.CrmWeeklyDataValidator;
import java.io.*;
import java.lang.reflect.*;
import java.nio.file.*;
import java.time.*;
import java.util.*;
import org.apache.ibatis.builder.xml.XMLMapperBuilder;
import org.apache.ibatis.datasource.unpooled.UnpooledDataSource;
import org.apache.ibatis.mapping.Environment;
import org.apache.ibatis.session.*;
import org.apache.ibatis.transaction.jdbc.JdbcTransactionFactory;
import org.apache.poi.ss.usermodel.*;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;

/** 定向自检：规则、真实导出回填再导入、Mapper及权限统计。仅向连接临时表写入。 */
public class CrmLeadStakesCheck
{
    private static final String[] KEYS = {"decisionMakerStakeDate", "competitorStakeDate", "higherPricePlanStakeDate", "winningPlanStakeDate", "influenceDecisionMakerStakeDate"};
    private static final String[] COLUMNS = {"decision_maker_stake_date", "competitor_stake_date", "higher_price_plan_stake_date", "winning_plan_stake_date", "influence_decision_maker_stake_date"};
    private static final String[] LABELS = {"搞清核心决策人", "搞清最主要竞争对手", "谋定更高价格方案", "谋定中标方案", "拿谋定方案去影响核心决策人"};
    private static final LocalDate TODAY = LocalDate.now(ZoneId.of("Asia/Shanghai"));
    private static final Method CALCULATE;
    static {
        try { CALCULATE = CrmBusinessLeadServiceImpl.class.getDeclaredMethod("applyFridayCalculation", CrmBusinessLead.class, LocalDate.class); CALCULATE.setAccessible(true); }
        catch (Exception e) { throw new ExceptionInInitializerError(e); }
    }

    public static void main(String[] args) throws Exception
    {
        rules();
        excelRoundTrip();
        if (args.length > 0) database(args[0]);
        System.out.println("Lead stakes checks passed: cycles, 5-day boundary, required fields, dates, export/import, migration, scoped statistics and approval deadline.");
    }

    private static CrmBusinessLead lead()
    {
        CrmBusinessLead row = new CrmBusinessLead();
        row.setLeadNumber("SELF-CHECK"); row.setCustomerName("自检客户"); row.setCustomerRelationOwner("甲");
        row.setLeadConfirmationDate(java.sql.Date.valueOf(TODAY));
        row.setCurrentStage("投标"); row.setStatusCategory("采购竞争"); row.setCustomerHasBudget("是");
        row.setOurCompanyIsIntendedVendor("是"); row.setProjectHasHandshake("否");
        row.setStakeDate(java.sql.Date.valueOf(TODAY.minusDays(9)));
        return row;
    }

    private static void rules() throws Exception
    {
        var row = lead();
        String[] stages = {"立项", "交流", "预算", "报价", "投标", "投果-中标", "投果-败标"};
        Integer[] cycles = {28, 28, 28, 56, 14, 42, null};
        for (int i = 0; i < stages.length; i++) {
            row.setCurrentStage(stages[i]); CALCULATE.invoke(null, row, TODAY);
            equal(cycles[i], row.getCycleDays());
            equal(cycles[i] == null ? null : TODAY.minusDays(9).plusDays(cycles[i]), CrmSigningChangeRules.completion(row));
        }
        for (int remaining : new int[] {6, 5, 0, -1}) {
            row = lead(); row.setStakeDate(java.sql.Date.valueOf(TODAY.minusDays(14L - remaining)));
            equal(remaining, CrmSigningChangeRules.remainingDays(row, TODAY));
            equal(remaining <= 5, CrmSigningChangeRules.requiresDecision(row, TODAY));
            var errors = CrmWeeklyDataValidator.validate("business_lead", List.of(row));
            equal(remaining <= 5, !errors.isEmpty());
            row.setNeedChange("否"); row.setGenerateChange("否");
            CrmSigningChangeRules.validateDecision(row, TODAY);
            equal("投标变更", row.getChangeType());
            equal(List.of(), CrmWeeklyDataValidator.validate("business_lead", List.of(row)));
        }
        row = lead(); row.setCurrentStage("投果-中标"); row.setLeadDisposition("中标");
        row.setSigningDueDate(TODAY.plusDays(20));
        equal("签合变更", CrmSigningChangeRules.changeType(row));
        equal(20, CrmSigningChangeRules.remainingDays(row, TODAY));
        row.setContractSigned("是"); equal(null, CrmSigningChangeRules.remainingDays(row, TODAY));
        row.setNeedChange("是"); row.setGenerateChange("是"); CrmSigningChangeRules.validateDecision(row, TODAY);
        equal(null, row.getGenerateChange());
        row = lead(); row.setCurrentStage(null);
        if (!CrmWeeklyDataValidator.validate("business_lead", List.of(row)).toString().contains("当前节点")) throw new AssertionError("required stage");
        row = lead(); row.setNeedChange("否"); row.setGenerateChange("否"); row.setGroupChatReturned("是");
        if (!CrmWeeklyDataValidator.validate("business_lead", List.of(row)).toString().contains("回传日期")) throw new AssertionError("required return date");
        row.setReturnDate(java.sql.Date.valueOf(TODAY)); equal(List.of(), CrmWeeklyDataValidator.validate("business_lead", List.of(row)));
        var service = new CrmBusinessLeadServiceImpl();
        Method validate = CrmBusinessLeadServiceImpl.class.getDeclaredMethod("validateImport", CrmBusinessLead.class); validate.setAccessible(true);
        validate.invoke(service, row);
        row.setStatusCategory(null);
        try { validate.invoke(service, row); throw new AssertionError("save must reject missing status"); }
        catch (InvocationTargetException e) { if (!e.getCause().getMessage().contains("状态分类")) throw e; }
    }

    private static void excelRoundTrip() throws Exception
    {
        ExcelUtil<CrmBusinessLead> util = new ExcelUtil<>(CrmBusinessLead.class);
        util.init(List.of(lead()), "线索跟进", "", Excel.Type.EXPORT); util.writeSheet();
        Field field = ExcelUtil.class.getDeclaredField("wb"); field.setAccessible(true);
        byte[] exported;
        try (Workbook wb = (Workbook) field.get(util); ByteArrayOutputStream out = new ByteArrayOutputStream()) { wb.write(out); exported = out.toByteArray(); }
        try (Workbook wb = WorkbookFactory.create(new ByteArrayInputStream(exported))) {
            Sheet sheet = wb.getSheetAt(0); Row header = sheet.getRow(0), row = sheet.getRow(1);
            Map<String, Integer> columns = new HashMap<>(); DataFormatter fmt = new DataFormatter();
            for (Cell cell : header) columns.put(fmt.formatCellValue(cell), cell.getColumnIndex());
            for (String removed : List.of("打桩情况", "五个桩子执行情况", "五个桩子打桩日期", "五个桩子review日期", "预计变更时间", "变更次数", "异常原因", "签合截止日期", "签合时间剩余"))
                if (columns.containsKey(removed)) throw new AssertionError("obsolete export: " + removed);
            if (!columns.containsKey("打桩日期") || !columns.containsKey("截止时间") || !columns.containsKey("剩余时间")) throw new AssertionError(columns);
            for (String label : LABELS) {
                Cell cell = row.getCell(columns.get(label + "打桩日期"));
                if (cell == null || !cell.getCellStyle().getDataFormatString().toLowerCase().contains("yy")) throw new AssertionError("blank date style: " + label);
            }
            row.getCell(columns.get(LABELS[0]+"打桩日期")).setCellValue("2024/2/29 15:30:00");
            Cell numeric = row.getCell(columns.get(LABELS[1]+"打桩日期")); numeric.setCellValue(45351.5);
            row.getCell(columns.get(LABELS[2]+"打桩日期")).setCellFormula(numeric.getAddress().formatAsString()+"+1");
            row.getCell(columns.get(LABELS[3]+"打桩日期")).setCellValue("2026.6.20 09:10:00");
            ByteArrayOutputStream out = new ByteArrayOutputStream(); wb.write(out);
            try (Workbook saved = WorkbookFactory.create(new ByteArrayInputStream(out.toByteArray()))) {
                var controller = new CrmBusinessLeadController();
                controller.validateHeaderRow(saved.getSheetAt(0).getRow(0), fmt);
                var parsed = controller.parseRow(saved.getSheetAt(0).getRow(1), fmt);
                equal(LocalDateTime.of(2024,2,29,15,30), local(parsed.getDecisionMakerStakeDate()));
                equal(LocalDateTime.of(2024,2,29,12,0), local(parsed.getCompetitorStakeDate()));
                equal(LocalDateTime.of(2024,3,1,12,0), local(parsed.getHigherPricePlanStakeDate()));
                equal(LocalDateTime.of(2026,6,20,9,10), local(parsed.getWinningPlanStakeDate()));
                equal(null, parsed.getInfluenceDecisionMakerStakeDate());
                saved.getSheetAt(0).getRow(1).getCell(columns.get(LABELS[0]+"打桩日期")).setCellValue("2023-02-29");
                try { controller.parseRow(saved.getSheetAt(0).getRow(1), fmt); throw new AssertionError("invalid leap day"); }
                catch (IllegalArgumentException e) { if (!e.getMessage().contains("搞清核心决策人") || !e.getMessage().contains("2023-02-29")) throw e; }
                Row invalidHeader = saved.getSheetAt(0).getRow(0);
                int invalidColumn = columns.get(LABELS[0]+"打桩日期");
                invalidHeader.removeCell(invalidHeader.getCell(invalidColumn));
                invalidHeader.createCell(invalidColumn).setCellValue("五个桩子执行情况");
                equal("五个桩子执行情况", fmt.formatCellValue(saved.getSheetAt(0).getRow(0).getCell(columns.get(LABELS[0]+"打桩日期"))));
                try { controller.validateHeaderRow(saved.getSheetAt(0).getRow(0), fmt); throw new AssertionError("legacy template accepted"); }
                catch (IllegalArgumentException expected) { }
            }
        }
    }

    private static void database(String jdbc) throws Exception
    {
        var config = new Configuration(new Environment("lead-stakes", new JdbcTransactionFactory(),
            new UnpooledDataSource("com.mysql.cj.jdbc.Driver", jdbc, "root", System.getenv("MYSQL_PWD"))));
        try (var files = Files.list(Path.of("RuoYi-Vue-master/ruoyi-system/src/main/java/com/ruoyi/system/domain"))) {
            for (var file : files.filter(p -> p.toString().endsWith(".java")).toList())
                config.getTypeAliasRegistry().registerAlias(Class.forName("com.ruoyi.system.domain." + file.getFileName().toString().replace(".java", "")));
        }
        config.getTypeAliasRegistry().registerAliases("com.ruoyi.common.core.domain.entity");
        for (String name : List.of("CrmBusinessLead", "CrmSigningChange", "CrmBusinessPromotion", "CrmContract", "CrmCustomerServiceDone",
            "CrmInvoice", "CrmPatchAnomaly", "CrmPayment", "CrmProjectHandover", "CrmBidInfo", "CrmDashboard")) {
            var path = Path.of("RuoYi-Vue-master/ruoyi-system/src/main/resources/mapper/system/" + name + "Mapper.xml");
            try (var in = Files.newInputStream(path)) { new XMLMapperBuilder(in, config, path.toString(), config.getSqlFragments()).parse(); }
        }
        try (var session = new SqlSessionFactoryBuilder().build(config).openSession()) {
            var sql = session.getConnection().createStatement();
            for (String table : List.of("crm_business_lead", "crm_signing_change")) {
                try (var definition = sql.executeQuery("SHOW CREATE TABLE " + table)) {
                    definition.next();
                    String ddl = definition.getString(2).replaceFirst("CREATE TABLE", "CREATE TEMPORARY TABLE");
                    definition.close(); sql.execute(ddl);
                }
            }
            var leads = session.getMapper(CrmBusinessLeadMapper.class);
            var changes = session.getMapper(CrmSigningChangeMapper.class);
            for (int i = 0; i < 3; i++) {
                var row = lead(); row.setLeadNumber("check-"+i); row.setResponsibleUserId(i == 2 ? 2L : 1L); row.setResponsibleUserIds(i == 2 ? "2" : "1");
                row.setCustomerRelationOwner(i == 2 ? "乙" : "甲"); row.setDecisionMakerStakeDate(java.sql.Timestamp.valueOf("2026-06-20 15:30:00"));
                if (i == 0) row.setWinningPlanStakeDate(java.sql.Timestamp.valueOf("2026-06-21 08:00:00"));
                leads.insert(row);
                var saved = leads.selectById(row.getId()); equal(local(row.getDecisionMakerStakeDate()), local(saved.getDecisionMakerStakeDate()));
                if (i == 0) {
                    saved.setInfluenceDecisionMakerStakeDate(java.sql.Timestamp.valueOf("2026-06-22 09:00:00")); leads.updateEditable(saved);
                    saved = leads.selectById(row.getId()); equal(LocalDateTime.of(2026,6,22,9,0),local(saved.getInfluenceDecisionMakerStakeDate()));
                    equal(1, changes.applyApprovedDeadline(saved.getId(), java.sql.Date.valueOf(TODAY.plusDays(30))));
                    equal(TODAY.plusDays(30), leads.selectById(saved.getId()).getSigningDueDate());
                    CrmSigningChange change = new CrmSigningChange(); change.setLeadId(saved.getId()); change.setLeadNumber(saved.getLeadNumber()); change.setChangeType("投标变更"); change.setChangeCount(1); change.setStatus("待提交");
                    changes.insertChange(change); equal("投标变更",changes.selectChangeById(change.getId()).getChangeType());
                    changes.deleteAbandoned(saved.getId());
                    saved = leads.selectById(saved.getId()); saved.setNeedChange("是"); saved.setGenerateChange("是"); leads.updateEditable(saved);
                    var service = new com.ruoyi.system.service.impl.CrmSigningChangeServiceImpl();
                    for (var dependency : Map.of("leadMapper", leads, "changeMapper", changes).entrySet()) {
                        Field target = service.getClass().getDeclaredField(dependency.getKey()); target.setAccessible(true); target.set(service, dependency.getValue());
                    }
                    equal(1, service.triggerChange(saved.getId()));
                    var generated = changes.selectOpenByLeadNumber(saved.getLeadNumber());
                    equal("投标变更", generated.getChangeType());
                    equal(TODAY.plusDays(30), local(generated.getCurrentTime()).toLocalDate());
                    equal(0, service.triggerChange(saved.getId()));
                }
            }
            var dashboard = session.getMapper(CrmDashboardMapper.class);
            var scope = new HashMap<String,Object>(); scope.put("userIds",List.of(1L)); scope.put("names",List.of("甲"));
            var stats = dashboard.selectBusinessLeadConditionStats(scope);
            for (String key : KEYS) {
                long total = stats.stream().filter(r -> key.equals(r.get("conditionKey"))).mapToLong(r -> ((Number)r.get("count")).longValue()).sum(); equal(2L,total);
                for (var stat : stats.stream().filter(r -> key.equals(r.get("conditionKey"))).toList()) {
                    var params = new HashMap<String,Object>(scope); params.putAll(stat); params.put("moduleType","business_lead"); params.put("metricKey","business_lead_condition");
                    equal(((Number)stat.get("count")).intValue(),dashboard.selectDashboardDetailRows(params).size());
                }
            }
            // Exercise the exact migration UPDATE statements against a temporary shadow table.
            sql.execute("DELETE FROM crm_business_lead");
            String schema = Files.readString(Path.of("02_crm_schema.sql"));
            for (int i = 0; i < KEYS.length; i++) {
                sql.execute("INSERT INTO crm_business_lead (lead_number,five_stake_execution,five_stake_date) VALUES ('migration-"+i+"','"+LABELS[i]+"','2026-06-20')");
                String start = "UPDATE crm_business_lead SET " + COLUMNS[i] + " = five_stake_date";
                int from = schema.indexOf(start), to = schema.indexOf("', 'SELECT 1'",from);
                sql.execute(schema.substring(from,to).replace("''", "'"));
            }
            try (var rs = sql.executeQuery("SELECT * FROM crm_business_lead ORDER BY id")) {
                int i = 0; while (rs.next()) { for (int j=0;j<5;j++) equal(i == j,rs.getTimestamp(COLUMNS[j]) != null); i++; } equal(5,i);
            }
            session.rollback();
        }
    }

    private static LocalDateTime local(java.util.Date date) { return date == null ? null : Instant.ofEpochMilli(date.getTime()).atZone(ZoneId.of("Asia/Shanghai")).toLocalDateTime(); }
    private static void equal(Object expected,Object actual) { if (!Objects.equals(expected,actual)) throw new AssertionError("expected="+expected+", actual="+actual); }
}
