package com.ruoyi.system.service;

import com.ruoyi.common.core.domain.AjaxResult;
import com.ruoyi.common.core.domain.entity.*;
import com.ruoyi.common.core.domain.model.LoginUser;
import com.ruoyi.common.exception.ServiceException;
import com.ruoyi.common.utils.spring.SpringUtils;
import com.ruoyi.system.controller.CrmShortGoalController;
import com.ruoyi.system.controller.CrmWeeklyReportController;
import com.ruoyi.system.domain.CrmWeeklyUpdateLog;
import com.ruoyi.system.mapper.CrmWeeklyUpdateLogMapper;
import com.ruoyi.system.service.impl.CrmWeeklyReportServiceImpl;
import com.ruoyi.system.mapper.SysDeptMapper;
import com.ruoyi.system.mapper.SysUserMapper;
import com.ruoyi.system.service.CrmShortGoalService.*;
import org.springframework.beans.factory.support.DefaultListableBeanFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.SingleConnectionDataSource;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.transaction.support.TransactionTemplate;

import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.DriverManager;
import java.time.LocalDate;
import java.util.*;

/** javac/main 自检；放在 admin 测试模块以便同时检查 Controller，数据库部分只使用临时表。 */
public class CrmShortGoalCheck
{
    private static SysUser actor;
    private static final Goal DONE = goal("已完成", true, true, false);
    private static final Goal DELAY = goal("延期\n保留全部正文😀<script>text</script>", false, true, false);
    private static final Goal NORMAL = goal("未延期", false, false, false);
    private static final Goal PLAN = goal("可提交计划", false, false, true);
    private static final Goal DRAFT = goal("未勾选可提交也结转", false, false, false);

    public static void main(String[] args) throws Exception
    {
        assert CrmShortGoalService.monday(LocalDate.of(2026,12,1)).equals(LocalDate.of(2026,11,30));
        assert CrmShortGoalService.week(LocalDate.of(2026,11,30)).label().equals("2026年12月第1周");
        assert CrmShortGoalService.week(LocalDate.of(2026,12,7)).end().equals("2026-12-13");
        assert CrmShortGoalService.week(LocalDate.of(2026,12,28)).label().equals("2026年12月第5周");
        assert CrmShortGoalService.week(LocalDate.of(2027,1,4)).label().equals("2027年1月第1周");
        List<Goal> original = List.of(DONE, DELAY, NORMAL), plans = List.of(PLAN, DRAFT);
        List<Goal> rolled = CrmShortGoalService.rolled(original, plans);
        assert rolled.size() == 3 && rolled.get(0).content().equals(DELAY.content());
        assert rolled.get(2).content().equals(DRAFT.content()) : "是否可提交不作为结转条件";
        assert rolled.stream().noneMatch(g -> g.completed() || g.delayed() || g.submittable());
        assert original.get(0).completed() && original.get(1).delayed() && plans.get(0).submittable() : "历史不得被修改";
        var delayed = new Goal("延期目标", "2026-11-30", "2026-12-06", false, true, false, "delay-1");
        var mirrored = new Goal("延期后调整内容", "2026-12-07", "2026-12-13", false, false, false, "delay-1");
        var carried = CrmShortGoalService.rolled(List.of(delayed), List.of(mirrored));
        assert carried.size() == 1 && carried.get(0).content().equals(mirrored.content()) : "已生成下周目标不得重复结转或覆盖调整内容";
        assert carried.get(0).startDate().equals("2026-12-07") && carried.get(0).endDate().equals("2026-12-13");
        assert carried.get(0).delayKey() == null : "结转后清除旧周关联";
        var legacy = CrmShortGoalService.rolled(List.of(delayed), List.of()).get(0);
        assert legacy.startDate().equals("2026-12-07") && legacy.endDate().equals("2026-12-13") : "旧数据未生成下周项时也将起止日期顺延一周";
        assert CrmShortGoalService.validate(List.of(delayed), false).get(0).delayKey().equals("delay-1");
        rejected(() -> CrmShortGoalService.validate(List.of(delayed, delayed), false));
        assert CrmShortGoalService.validate(List.of(DONE), false).get(0).delayed() == false;
        assert CrmShortGoalService.validate(List.of(goal("空日期",false,false,false)), true).get(0).startDate() == null;
        CrmShortGoalService.validate(List.of(new Goal("闰日", "2028-02-29", "2028-03-01", false,false,false)), false);
        for (String invalid : List.of("2026-02-29", "2026-12-32", "2026-1-1", "0000-01-01", "2026-12-01oops"))
            rejected(() -> CrmShortGoalService.validate(List.of(new Goal("日期",invalid,null,false,false,false)), false));
        rejected(() -> CrmShortGoalService.validate(List.of(new Goal("倒序","2026-12-02","2026-12-01",false,false,false)), false));
        rejected(() -> CrmShortGoalService.validate(List.of(goal(" \n",false,false,false)), false));
        rejected(() -> CrmShortGoalService.validate(null, false));
        assert CrmShortGoalService.validate(Collections.nCopies(200, goal("全文".repeat(5000),false,false,false)),false).size()==200;
        carryRules();
        for (var method : CrmShortGoalController.class.getDeclaredMethods())
            assert method.isAnnotationPresent(PreAuthorize.class) : "全部端点必须校验模块权限";
        var httpJson = tools.jackson.databind.json.JsonMapper.builder().build();
        var request = new SaveRequest("2026-11-30", 0L, original, plans);
        assert httpJson.readValue(httpJson.writeValueAsString(request), SaveRequest.class).next().get(0).submittable();
        exportChecks();
        if (System.getenv("MYSQL_PWD") != null) database();
        System.out.println("Short goal checks passed (weeks, dates, rollover, full text, HTTP JSON"
            + (System.getenv("MYSQL_PWD") == null ? "; database skipped)" : ", temporary-table persistence/permissions/rollback)") );
    }

    private static void exportChecks() throws Exception
    {
        var dated = new Goal("完整目标\n第二行😀", "2028-02-29", "2028-03-07", false, false, false);
        var blank = new Goal("=SUM(1,2)", null, null, false, false, false);
        var ds = new org.springframework.jdbc.datasource.DriverManagerDataSource();
        var manager = new DataSourceTransactionManager(ds);
        for (var sides : List.of(List.of(List.of(dated, blank), List.of(blank)),
                List.of(List.<Goal>of(), List.of(dated, blank)), List.of(List.<Goal>of(), List.<Goal>of())))
        {
            var service = new CrmShortGoalService(ds, null, manager) {
                @Override public Map<String, Object> read(String weekStart, Long ownerId) {
                    assert weekStart.equals("2028-02-28") && ownerId == 7L : "导出必须沿用查询人员与周次的读取权限入口";
                    return Map.of("current", sides.get(0), "next", sides.get(1));
                }
            };
            var bytes = new java.io.ByteArrayOutputStream();
            var output = new jakarta.servlet.ServletOutputStream() {
                public void write(int value) { bytes.write(value); }
                public boolean isReady() { return true; }
                public void setWriteListener(jakarta.servlet.WriteListener listener) {}
            };
            var response = (jakarta.servlet.http.HttpServletResponse) Proxy.newProxyInstance(CrmShortGoalCheck.class.getClassLoader(),
                new Class<?>[]{jakarta.servlet.http.HttpServletResponse.class}, (proxy, method, args) -> {
                    if (method.getName().equals("getOutputStream")) return output;
                    if (method.getName().equals("setContentType")) assert args[0].toString().contains("spreadsheetml");
                    return null;
                });
            new CrmShortGoalController(service).export(response, "2028-02-28", 7L);
            try (var workbook = new org.apache.poi.xssf.usermodel.XSSFWorkbook(new java.io.ByteArrayInputStream(bytes.toByteArray())))
            {
                var sheet = workbook.getSheetAt(0);
                assert sheet.getMergedRegions().stream().map(org.apache.poi.ss.util.CellRangeAddress::formatAsString).toList()
                    .equals(List.of("A1:C1", "D1:F1"));
                assert sheet.getRow(0).getCell(0).getStringCellValue().equals("短目标");
                assert sheet.getRow(0).getCell(3).getStringCellValue().equals("下周目标");
                assert sheet.getLastRowNum() == 1 + Math.max(1, Math.max(sides.get(0).size(), sides.get(1).size()));
                for (int side = 0; side < 2; side++)
                {
                    for (int col = 0; col < 3; col++) assert sheet.getRow(1).getCell(side * 3 + col).getStringCellValue()
                        .equals(new String[]{"目标内容", "开始时间", "结束时间"}[col]);
                    for (int index = 0; index < sides.get(side).size(); index++)
                    {
                        var goal = sides.get(side).get(index);
                        var row = sheet.getRow(index + 2);
                        assert row.getCell(side * 3).getStringCellValue().equals(goal.content());
                        assert row.getCell(side * 3).getCellType() == org.apache.poi.ss.usermodel.CellType.STRING : "正文不得变成公式";
                        for (int col = 1; col <= 2; col++)
                        {
                            var cell = row.getCell(side * 3 + col);
                            if (goal.startDate() != null) {
                                assert cell.getCellType() == org.apache.poi.ss.usermodel.CellType.NUMERIC;
                                assert cell.getLocalDateTimeCellValue().toLocalDate().toString().equals(col == 1 ? goal.startDate() : goal.endDate());
                            }
                        }
                    }
                }
                for (int col : new int[]{1, 2, 4, 5}) {
                    assert sheet.getColumnStyle(col).getDataFormatString().equals("yyyy-mm-dd");
                    for (int row = 2; row <= sheet.getLastRowNum(); row++)
                        assert sheet.getRow(row).getCell(col).getCellStyle().getDataFormatString().equals("yyyy-mm-dd") : "空白日期格也必须可补填";
                }
                var date = sheet.getRow(2).getCell(1);
                date.setCellValue("2028/2/29 13:45:00");
                var edited = new java.io.ByteArrayOutputStream(); workbook.write(edited);
                try (var reopened = new org.apache.poi.xssf.usermodel.XSSFWorkbook(new java.io.ByteArrayInputStream(edited.toByteArray()))) {
                    var cell = reopened.getSheetAt(0).getRow(2).getCell(1);
                    var parsed = com.ruoyi.common.utils.poi.CrmExcelDates.read(cell, "开始时间");
                    assert parsed.toInstant().atZone(java.time.ZoneId.of("Asia/Shanghai")).toLocalDateTime().equals(java.time.LocalDateTime.of(2028, 2, 29, 13, 45));
                    cell.setCellFormula("DATE(2028,2,29)");
                    assert com.ruoyi.common.utils.poi.CrmExcelDates.read(cell, "开始时间") != null;
                    cell.removeFormula();
                    cell.setCellValue("2028-02-30");
                    try { com.ruoyi.common.utils.poi.CrmExcelDates.read(cell, "开始时间"); throw new AssertionError("无效日期不能静默接受"); }
                    catch (IllegalArgumentException expected) { /* 日期解析器必须拒绝不存在日期。 */ }
                }
            }
        }
        assert CrmShortGoalController.class.getMethod("export", jakarta.servlet.http.HttpServletResponse.class, String.class, Long.class)
            .getAnnotation(PreAuthorize.class).value().equals("@ss.hasPermi('system:shortGoal:list')");
        System.out.println("Short goal export checks passed (merged headers, unequal/empty sides, full text, native/blank dates and date refill).");
    }

    private static void carryRules() throws Exception
    {
        LocalDate week = LocalDate.of(2026, 11, 30);
        var weekly = new Goal("周目标", "2026-12-04", "2026-12-11", false, true, false, "weekly");
        CrmShortGoalService.validateCarry(List.of(weekly), week);
        Goal postponed = CrmShortGoalService.rolled(List.of(weekly), List.of()).get(0);
        assert postponed.startDate().equals("2026-12-11") && postponed.endDate().equals("2026-12-18") : "延期的起止日期必须同时后移一周";
        var continuing = new Goal("短目标", "2026-12-01", "2026-12-27", false, false, false, "continue", true);
        CrmShortGoalService.validateCarry(List.of(continuing), week);
        Goal carried = CrmShortGoalService.rolled(List.of(continuing), List.of()).get(0);
        assert carried.startDate().equals(continuing.startDate()) && carried.endDate().equals(continuing.endDate());
        assert !carried.completed() && !carried.delayed() && !carried.continued() && carried.delayKey() == null;
        assert CrmShortGoalService.validate(List.of(continuing), false).get(0).continued();
        assert !CrmShortGoalService.validate(List.of(continuing), true).get(0).continued();
        var completed = new Goal("已完成", continuing.startDate(), continuing.endDate(), true, true, false, "complete", true);
        Goal normalized = CrmShortGoalService.validate(List.of(completed), false).get(0);
        assert !normalized.delayed() && !normalized.continued();
        assert CrmShortGoalService.rolled(List.of(completed), List.of()).isEmpty();
        var mirrored = new Goal("下周独立调整内容", continuing.startDate(), continuing.endDate(), false, false, true, "continue");
        assert CrmShortGoalService.rolled(List.of(continuing), List.of(mirrored)).size() == 1 : "继续完成不重复结转";
        assert CrmShortGoalService.rolled(List.of(continuing), List.of(mirrored)).get(0).content().equals(mirrored.content());
        for (String end : List.of("2026-12-11", "2026-12-27")) {
            var unnecessary = new Goal("无需延期", "2026-12-01", end, false, true, false);
            try { CrmShortGoalService.validateCarry(List.of(unnecessary), week); throw new AssertionError("不需要延期却被允许"); }
            catch (ServiceException expected) { assert expected.getMessage().contains("无需延期，请选择 短目标下周继续完成"); }
        }
        CrmShortGoalService.validateCarry(List.of(new Goal("已超出下周五", "2026-12-01", "2026-12-10", false, true, false)), week);
        for (int days : new int[]{7, 8, 28, 29}) {
            var goal = new Goal("跨度边界", "2026-12-04", LocalDate.of(2026,12,4).plusDays(days).toString(), false, false, false, "boundary", true);
            if (days == 8 || days == 28) CrmShortGoalService.validateCarry(List.of(goal), week);
            else rejected(() -> CrmShortGoalService.validateCarry(List.of(goal), week));
        }
        rejected(() -> CrmShortGoalService.validateCarry(List.of(new Goal("缺日期", null, null, false, true, false)), week));
        rejected(() -> CrmShortGoalService.validateCarry(List.of(new Goal("互斥", "2026-12-01", "2026-12-27", false, true, false, null, true)), week));
        for (var goal : List.of(
                new Goal("跨年", "2026-12-25", "2027-01-01", false, true, false),
                new Goal("闰年", "2028-02-22", "2028-02-29", false, true, false))) {
            Goal shifted = CrmShortGoalService.rolled(List.of(goal), List.of()).get(0);
            assert shifted.startDate().equals(LocalDate.parse(goal.startDate()).plusWeeks(1).toString());
            assert shifted.endDate().equals(LocalDate.parse(goal.endDate()).plusWeeks(1).toString());
        }
        var internal = new com.fasterxml.jackson.databind.ObjectMapper();
        var legacy = internal.readValue("{\"content\":\"旧目标\",\"startDate\":null,\"endDate\":null,\"completed\":false,\"delayed\":false,\"submittable\":false}", Goal.class);
        assert !Boolean.TRUE.equals(legacy.continued()) : "旧JSON无新增属性时仍能读取";
        var http = tools.jackson.databind.json.JsonMapper.builder().build();
        var saved = internal.readValue(internal.writeValueAsString(continuing), Goal.class);
        var response = http.readTree(http.writeValueAsString(Map.of("code", 200, "data", List.of(saved))));
        assert response.path("data").get(0).path("continued").asBoolean();
        assert response.path("data").get(0).path("startDate").asString().equals(continuing.startDate());
    }

    private static void database() throws Exception
    {
        try (var connection = DriverManager.getConnection("jdbc:mysql://localhost:3306/crm_db?useSSL=false&serverTimezone=Asia/Shanghai&allowPublicKeyRetrieval=true", "root", System.getenv("MYSQL_PWD")))
        {
            var ds = new SingleConnectionDataSource(connection, true);
            var jdbc = new JdbcTemplate(ds);
            String schema = Files.readString(Path.of("02_crm_schema.sql"));
            String ddl = schema.substring(schema.indexOf("CREATE TABLE IF NOT EXISTS crm_short_goal_week"), schema.indexOf("-- SHORT_GOAL_SCHEMA_END"));
            jdbc.execute(ddl.replace("CREATE TABLE IF NOT EXISTS", "CREATE TEMPORARY TABLE"));
            int logStart = schema.indexOf("CREATE TABLE IF NOT EXISTS `crm_weekly_update_log`");
            jdbc.execute(schema.substring(logStart, schema.indexOf(';', logStart)).replace("CREATE TABLE IF NOT EXISTS", "CREATE TEMPORARY TABLE"));
            jdbc.execute("create temporary table sys_user(user_id bigint primary key,status char(1),del_flag char(1)) engine=InnoDB");
            jdbc.update("insert into sys_user values(1,'0','0'),(2,'0','0'),(3,'0','0'),(4,'0','0'),(5,'0','0')");
            SysUserMapper users = (SysUserMapper) Proxy.newProxyInstance(SysUserMapper.class.getClassLoader(), new Class<?>[]{SysUserMapper.class}, (proxy, method, params) -> {
                return switch (method.getName()) {
                    case "selectUserByUserName" -> actor;
                    case "selectUserById" -> actor != null && actor.getUserId().equals(params[0]) ? actor : user(((Number) params[0]).longValue(), "staff");
                    case "selectUserBriefsByUserIds" -> ((List<?>) params[0]).stream().map(id -> Map.of("userId", id, "nickName", "检查"+id)).toList();
                    case "selectAllRetainedUserBriefs" -> List.of(Map.of("userId",1L,"nickName","管理员"),Map.of("userId",2L,"nickName","检查2"));
                    case "selectUserIdsByDeptIdAndChildren" -> Long.valueOf(201).equals(params[0]) ? List.of(5L) : List.of(2L,3L,4L);
                    case "selectRetainedUserIdsByRoleKeys" -> List.of(4L);
                    case "selectActiveUserIdsByRoleKeys" -> List.of(2L);
                    default -> throw new UnsupportedOperationException(method.getName());
                };
            });
            SysDeptMapper depts = (SysDeptMapper) Proxy.newProxyInstance(SysDeptMapper.class.getClassLoader(), new Class<?>[]{SysDeptMapper.class}, (proxy, method, params) -> {
                SysDept dept = new SysDept(); dept.setDeptId((Long) params[0]); dept.setAncestors("0,100,200"); return dept;
            });
            var beans = new DefaultListableBeanFactory();
            beans.registerSingleton("users", users); beans.registerSingleton("departments", depts);
            new SpringUtils().postProcessBeanFactory(beans);
            var manager = new DataSourceTransactionManager(ds);
            var tx = new TransactionTemplate(manager);
            var service = new CrmShortGoalService(ds,users,manager);
            var continuationWeek = LocalDate.of(2026, 11, 30);
            var continuation = new Goal("持久化继续完成", "2026-12-01", "2026-12-27", false, false, false, "keep-dates", true);
            var continuationPlan = new Goal(continuation.content(), continuation.startDate(), continuation.endDate(), false, false, false, "keep-dates");
            tx.executeWithoutResult(status -> service.saveWeek(4L, new SaveRequest(continuationWeek.toString(), 0L, List.of(continuation), List.of(continuationPlan)), continuationWeek));
            var continuationJson = tools.jackson.databind.json.JsonMapper.builder().build();
            String continuedJson = jdbc.queryForObject("select current_goals from crm_short_goal_week where owner_id=4", String.class);
            assert continuationJson.readTree(continuedJson).get(0).path("continued").asBoolean() : "保存后继续完成状态不能丢失";
            tx.executeWithoutResult(status -> service.ensureWeek(4L, continuationWeek.plusWeeks(1)));
            var continuedNext = continuationJson.readTree(jdbc.queryForObject("select current_goals from crm_short_goal_week where owner_id=4 and week_start=?", String.class, java.sql.Date.valueOf(continuationWeek.plusWeeks(1))));
            assert continuedNext.size() == 1 && continuedNext.get(0).path("startDate").asString().equals("2026-12-01");
            assert continuedNext.get(0).path("endDate").asString().equals("2026-12-27");
            var unnecessary = new Goal("错误延期", continuation.startDate(), continuation.endDate(), false, true, false);
            rejected(() -> tx.executeWithoutResult(status -> service.saveWeek(4L, new SaveRequest(continuationWeek.toString(), 1L, List.of(unnecessary), List.of()), continuationWeek)));
            assert jdbc.queryForObject("select current_goals from crm_short_goal_week where owner_id=4 and week_start=?", String.class, java.sql.Date.valueOf(continuationWeek)).equals(continuedJson) : "拒绝错误延期时保留已存数据";
            jdbc.update("delete from crm_short_goal_week where owner_id=4");
            LocalDate old = LocalDate.of(2026,11,23), following = old.plusWeeks(1);
            var source = new Goal("有日期的延期目标", "2026-11-23", "2026-11-29", false, true, false, "persisted-delay");
            var planned = new Goal("下周独立调整内容", "2026-11-30", "2026-12-06", false, false, true, "persisted-delay");
            tx.executeWithoutResult(status -> service.saveWeek(5L, new SaveRequest(old.toString(), 0L, List.of(source), List.of(planned)), old));
            var storedJson = tools.jackson.databind.json.JsonMapper.builder().build();
            var savedPlans = storedJson.readTree(jdbc.queryForObject("select next_goals from crm_short_goal_week where owner_id=5 and week_start=?", String.class, java.sql.Date.valueOf(old)));
            assert savedPlans.get(0).path("delayKey").asString().equals("persisted-delay") : "保存后延期关联不能丢失";
            tx.executeWithoutResult(status -> service.ensureWeek(5L, following));
            var carriedPlans = storedJson.readTree(jdbc.queryForObject("select current_goals from crm_short_goal_week where owner_id=5 and week_start=?", String.class, java.sql.Date.valueOf(following)));
            assert carriedPlans.size() == 1 && carriedPlans.get(0).path("content").asString().equals(planned.content());
            assert carriedPlans.get(0).path("endDate").asString().equals("2026-12-06") : "保存再结转仍保留新的延期日期";
            tx.executeWithoutResult(status -> service.saveWeek(2L,new SaveRequest(old.toString(),0L,List.of(DONE,DELAY,NORMAL),List.of(PLAN,DRAFT)),old));
            String history = jdbc.queryForObject("select concat(current_goals,next_goals) from crm_short_goal_week where owner_id=2 and week_start=?",String.class,java.sql.Date.valueOf(old));
            tx.executeWithoutResult(status -> service.ensureWeek(2L,following));
            String copied = jdbc.queryForObject("select current_goals from crm_short_goal_week where owner_id=2 and week_start=?",String.class,java.sql.Date.valueOf(following));
            assert copied.contains(DRAFT.content()) && copied.contains("延期") && !copied.contains("未延期") && !copied.contains("已完成");
            tx.executeWithoutResult(status -> service.ensureWeek(2L,following));
            assert jdbc.queryForObject("select count(*) from crm_short_goal_week where owner_id=2",Integer.class)==2 : "重复结转幂等";
            assert history.equals(jdbc.queryForObject("select concat(current_goals,next_goals) from crm_short_goal_week where owner_id=2 and week_start=?",String.class,java.sql.Date.valueOf(old)));
            tx.executeWithoutResult(status -> service.saveWeek(2L,new SaveRequest(following.toString(),0L,List.of(DELAY),List.of()),following));
            rejected(() -> tx.executeWithoutResult(status -> service.saveWeek(2L,new SaveRequest(following.toString(),0L,List.of(),List.of()),following)));
            rejected(() -> tx.executeWithoutResult(status -> service.saveWeek(2L,new SaveRequest(old.toString(),1L,List.of(),List.of()),following)));
            tx.executeWithoutResult(status -> { service.saveWeek(2L,new SaveRequest(following.toString(),1L,List.of(),List.of()),following); status.setRollbackOnly(); });
            assert jdbc.queryForObject("select revision from crm_short_goal_week where owner_id=2 and week_start=?",Long.class,java.sql.Date.valueOf(following))==1 : "失败事务不能覆盖已保存目标";
            tx.executeWithoutResult(status -> service.ensureWeek(2L,following.plusWeeks(3)));
            assert jdbc.queryForObject("select count(*) from crm_short_goal_week where owner_id=2",Integer.class)==5 : "停机跨多周逐周补齐";
            LocalDate now = CrmShortGoalService.monday(LocalDate.now(java.time.ZoneId.of("Asia/Shanghai")));
            login(2,"staff");
            var controller = new CrmShortGoalController(service);
            var own = controller.week(now.toString(),null);
            assert ((Map<?,?>) own.get("data")).get("editable").equals(true);
            rejected(() -> controller.week(now.toString(),3L));
            rejected(() -> controller.history(3L));
            var historyJson = tools.jackson.databind.json.JsonMapper.builder().build();
            jdbc.update("insert into crm_short_goal_week(owner_id,week_start,current_goals,next_goals,create_time,update_time) values(2,'2025-12-29',?,?,now(),now())",
                historyJson.writeValueAsString(List.of(new Goal("无日期历史",null,null,true,false,false),
                    new Goal("较早历史","2025-12-29","2026-01-04",false,true,false))),
                historyJson.writeValueAsString(List.of(new Goal("较新历史","2026-01-05","2026-01-11",false,false,true))));
            for (int read = 0; read < 2; read++) {
                var historyRoot = historyJson.readTree(historyJson.writeValueAsString(controller.history(null)));
                assert historyRoot.path("code").asInt() == 200;
                var weeks = historyRoot.path("data");
                assert weeks.isArray() && weeks.size() >= 2 : "一次返回跨年的全部历史，不限定所选周";
                String previous = now.toString();
                for (var row : weeks) {
                    String start = row.path("week").path("start").asString();
                    assert start.compareTo(previous) < 0 : "历史周从近到远，不包含当前及未来周";
                    previous = start;
                    assert row.path("goals").isArray() && !row.path("goals").isEmpty();
                    assert row.path("current").isMissingNode() && row.path("next").isMissingNode() : "合并为同一目标列表";
                    if (start.equals(old.toString())) assert row.path("goals").size() == 5 : "两类原始目标全部保留";
                }
                var oldest = weeks.get(weeks.size()-1).path("goals");
                assert oldest.get(0).path("content").asString().equals("较新历史") : "同周目标按开始日期降序";
                assert oldest.get(1).path("startDate").isNull() && oldest.get(1).path("completed").asBoolean();
                assert oldest.get(2).path("delayed").asBoolean() && oldest.get(0).path("submittable").asBoolean();
            }
            assert history.equals(jdbc.queryForObject("select concat(current_goals,next_goals) from crm_short_goal_week where owner_id=2 and week_start=?",String.class,java.sql.Date.valueOf(old))) : "查看历史不得更改快照";
            login(3,"staff");
            assert service.history(null).isEmpty() : "空快照不展示空周";
            login(2,"staff");
            rejected(() -> controller.week("2026-12-01",null));
            rejected(() -> controller.options(10000));
            var first = controller.save(new SaveRequest(now.toString(),((Number)((Map<?,?>)own.get("data")).get("revision")).longValue(),List.of(DELAY),List.of(DRAFT)));
            var http = tools.jackson.databind.json.JsonMapper.builder().build();
            for (AjaxResult result : List.of(first,controller.week(now.toString(),null))) {
                var root = http.readTree(http.writeValueAsString(result));
                assert root.path("code").asInt()==200;
                assert root.path("data").path("current").get(0).path("content").asString().equals(DELAY.content());
                assert root.path("data").path("current").get(0).path("startDate").asString().equals(DELAY.startDate());
                assert root.path("data").path("next").get(0).path("startDate").isNull() : "未选择结转的独立目标仍允许空日期";
                assert !root.path("data").path("next").get(0).path("submittable").asBoolean();
            }
            long revision = ((Number)((Map<?,?>)first.get("data")).get("revision")).longValue();
            String key = CrmShortGoalService.weekKey(now);
            assert !service.isSubmitted(2L,key);
            rejected(() -> service.submit(old.toString(),revision));
            rejected(() -> service.submit(now.toString(),revision-1));
            // 仅下周一条、可提交为否、日期为空，也允许提交。
            var nextOnly=controller.save(new SaveRequest(now.toString(),revision,List.of(),List.of(DRAFT)));
            long nextRevision=((Number)((Map<?,?>)nextOnly.get("data")).get("revision")).longValue();
            assert service.submit(now.toString(),nextRevision).get("submitted").equals(true);
            service.submit(now.toString(),nextRevision);
            assert service.isSubmitted(2L,key);
            assert jdbc.queryForObject("select count(*) from crm_weekly_update_log where user_id=2 and module_type='short_goal' and week_key=?",Integer.class,key)==1;
            monitor(service,jdbc,users,now,true);
            // 仅本周一条也允许；修改与提交回退必须原子提交/回滚。
            controller.save(new SaveRequest(now.toString(),nextRevision,List.of(DELAY),List.of()));
            assert !service.isSubmitted(2L,key);
            monitor(service,jdbc,users,now,false);
            service.submit(now.toString(),nextRevision+1);
            tx.executeWithoutResult(status -> { service.saveWeek(2L,new SaveRequest(now.toString(),nextRevision+1,List.of(),List.of()),now); status.setRollbackOnly(); });
            assert service.isSubmitted(2L,key) : "保存回滚时提交状态一并回滚";
            controller.save(new SaveRequest(now.toString(),nextRevision+1,List.of(),List.of()));
            rejected(() -> service.submit(now.toString(),nextRevision+2));
            assert !service.isSubmitted(2L,key) : "空目标不可提交";
            controller.save(new SaveRequest(now.toString(),nextRevision+2,List.of(DELAY),List.of()));
            SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(new LoginUser(2L,303L,actor,Set.of("system:shortGoal:list")),null,List.of()));
            rejected(() -> service.submit(now.toString(),null));
            login(2,"staff");
            login(4,"manager");
            assert service.options(null).get("owners").toString().contains("userId=2") : "领导筛选项应包含下属";
            assert ((Map<?,?>)controller.week(now.toString(),2L).get("data")).get("editable").equals(false);
            rejected(() -> controller.week(now.toString(),5L));
            assert !service.history(2L).isEmpty();
            rejected(() -> controller.history(5L));
            login(1,"admin");
            assert ((Map<?,?>)controller.week(now.toString(),2L).get("data")).get("editable").equals(false);
            assert ((Map<?,?>)controller.week(old.toString(),2L).get("data")).get("editable").equals(false);
            controller.week(now.toString(),null);
            controller.save(new SaveRequest(now.toString(),0L,List.of(NORMAL),List.of()));
            assert jdbc.queryForObject("select current_goals from crm_short_goal_week where owner_id=2 and week_start=?",String.class,java.sql.Date.valueOf(now)).contains("延期") : "管理员保存仍只能写本人";
            service.rollover(); service.rollover();
            SecurityContextHolder.clearContext();
        }
    }

    private static void monitor(CrmShortGoalService goals, JdbcTemplate jdbc, SysUserMapper users, LocalDate current, boolean submitted) throws Exception
    {
        String reportKey=CrmShortGoalService.weekKey(current.minusWeeks(1));
        // 模拟周一零点至首工作日20点之间：其余模块仍属上一报告周。
        var weekly=new CrmWeeklyReportServiceImpl() { @Override public String getCurrentWeekKey() { return reportKey; } };
        var logs=(CrmWeeklyUpdateLogMapper)Proxy.newProxyInstance(CrmWeeklyUpdateLogMapper.class.getClassLoader(),new Class<?>[]{CrmWeeklyUpdateLogMapper.class},(p,m,a) -> {
            if (!m.getName().equals("selectByWeekKey")) throw new UnsupportedOperationException(m.getName());
            return jdbc.query("select user_id,module_type,submitted from crm_weekly_update_log where week_key=?",(rs,n) -> {
                var row=new CrmWeeklyUpdateLog();row.setUserId(rs.getLong(1));row.setModuleType(rs.getString(2));row.setSubmitted(rs.getInt(3));return row;
            },a[0]);
        });
        var people=(ISysUserService)Proxy.newProxyInstance(ISysUserService.class.getClassLoader(),new Class<?>[]{ISysUserService.class},(p,m,a) -> List.of(user(2L,"staff")));
        var departments=(ISysDeptService)Proxy.newProxyInstance(ISysDeptService.class.getClassLoader(),new Class<?>[]{ISysDeptService.class},(p,m,a) -> List.of());
        inject(weekly,"updateLogMapper",logs);inject(weekly,"userService",people);inject(weekly,"deptService",departments);inject(weekly,"sysUserMapper",users);inject(weekly,"shortGoals",goals);
        var row=weekly.getMatrix(reportKey,303L).get(0);
        assert ((Map<?,?>)row.get("modules")).get("短目标").equals(submitted ? "submitted_changed" : "not_submitted") : "监控短目标必须按自然周取状态";
        assert ((Map<?,?>)weekly.getMatrix(CrmShortGoalService.weekKey(current.minusWeeks(2)),303L).get(0).get("modules")).get("短目标").equals("not_submitted") : "历史监控不可借用当前周状态";
        assert weekly.isWeekSubmitted(2L,"short_goal")==submitted;
        var api=new CrmWeeklyReportController();inject(api,"weeklyReportService",weekly);inject(api,"shortGoals",goals);
        Map<?,?> state=(Map<?,?>)api.getSubmitStatus("short_goal").get("data");
        assert state.get("weekKey").equals(CrmShortGoalService.weekKey(current));
        assert state.get("submitted").equals(submitted);
        if (submitted) assert ((Map<?,?>)api.submitWeek("short_goal",null,current.toString(),null).get("data")).get("submitted").equals(true);
    }

    private static void inject(Object target, String field, Object value) throws Exception
    {
        java.lang.reflect.Field found=target instanceof CrmWeeklyReportServiceImpl
            ? CrmWeeklyReportServiceImpl.class.getDeclaredField(field) : target.getClass().getDeclaredField(field);
        found.setAccessible(true);found.set(target,value);
    }

    private static Goal goal(String content, boolean complete, boolean delay, boolean submit)
    { return new Goal(content,delay ? "2026-11-23" : null,delay ? "2026-11-29" : null,complete,delay,submit); }
    private static SysUser user(long id, String role)
    {
        SysUser user=new SysUser(); user.setUserId(id);user.setUserName("check-"+id);user.setNickName("检查"+id);user.setDeptId(303L);user.setStatus("0");user.setDelFlag("0");
        SysRole r=new SysRole();r.setRoleKey(role);r.setStatus("0");user.setRoles(List.of(r));return user;
    }
    private static void login(long id, String role)
    {
        actor=user(id,role);
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(new LoginUser(id,303L,actor,Set.of("*:*:*")),null,List.of()));
    }
    private static void rejected(Runnable action)
    {
        try { action.run(); throw new AssertionError("应拒绝该操作"); }
        catch (ServiceException expected) { assert expected.getMessage()!=null; }
    }
}
