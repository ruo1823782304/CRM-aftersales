package com.ruoyi.system.service.impl;

import com.alibaba.fastjson2.JSON;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ruoyi.common.core.domain.entity.SysRole;
import com.ruoyi.common.core.domain.entity.SysUser;
import com.ruoyi.common.core.domain.model.LoginUser;
import com.ruoyi.common.core.redis.RedisCache;
import com.ruoyi.common.exception.ServiceException;
import com.ruoyi.common.utils.spring.SpringUtils;
import com.ruoyi.common.utils.poi.CrmExcelDates;
import com.ruoyi.system.domain.*;
import com.ruoyi.system.mapper.*;
import com.ruoyi.system.utils.*;
import java.lang.reflect.Proxy;
import java.math.BigDecimal;
import java.nio.file.*;
import java.time.LocalDate;
import java.util.*;
import java.util.concurrent.atomic.AtomicReference;
import org.apache.ibatis.builder.xml.XMLMapperBuilder;
import org.apache.ibatis.datasource.unpooled.UnpooledDataSource;
import org.apache.ibatis.mapping.Environment;
import org.apache.ibatis.session.*;
import org.apache.ibatis.transaction.jdbc.JdbcTransactionFactory;
import org.springframework.beans.factory.support.DefaultListableBeanFactory;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

/** 单独运行；可选 MySQL 连接只使用连接级临时表，不写入真实业务数据。 */
public class CrmDashboardBatch4Check
{
    public static void main(String[] args) throws Exception
    {
        summaries();
        if (args.length > 0 && "--summaries-only".equals(args[0])) {
            System.out.println("PASS: per-change lead history, ten-day windows, exclusions, versions and serialization");
            return;
        }
        submission();
        workbook();
        if (args.length > 0) database(args);
        System.out.println("PASS: batch 4 summaries, role filtering, serialization, contract validation, adjacent-week snapshots and manual confirmation" );
    }

    private static void summaries() throws Exception
    {
        SysUser manager = user(20, "经理甲", "manager");
        CrmBusinessLead before = new CrmBusinessLead(), after = new CrmBusinessLead();
        before.setOutputAmount(new BigDecimal("1.00")); after.setOutputAmount(new BigDecimal("1.0"));
        before.setStakeDate(java.sql.Date.valueOf("2026-11-20"));
        after.setStakeDate(com.ruoyi.common.utils.poi.CrmExcelDates.parse("2026/11/20 12:13:14", "日期"));
        after.setUpdateBy("ignored"); after.setSigningRemainingDays(1);
        check(CrmLeadModificationSummary.merge(before, after, "manager", manager) == null, "等价金额、业务日期及技术字段不覆盖总结");
        after.setCycleDays(28);
        check(CrmLeadModificationSummary.merge(before, after, "manager", manager, "cycleDays") == null,"周五导入自动重算不冒充人工修改");
        after.setCycleDays(null);
        before.setFollowUpDescription("旧进度"); after.setFollowUpDescription(null);
        String first = CrmLeadModificationSummary.merge(before, after, "manager", manager);
        var firstJson = JSON.parseObject(first);
        var summary = firstJson.getJSONObject(firstJson.keySet().iterator().next());
        check(summary.getJSONArray("changes").size() == 1, "只保存实际修改");
        check(summary.getJSONArray("changes").getJSONObject(0).getString("before").equals("旧进度"), "清空前值");
        check(summary.getJSONArray("changes").getJSONObject(0).get("after") == null, "清空后值");
        before.setLeaderSummaryJson(first); after.setFollowUpDescription("组长修改");
        String second = CrmLeadModificationSummary.merge(before, after, "team_lead", user(21, "组长甲", "team_lead"));
        before.setLeaderSummaryJson(second); after.setFollowUpDescription("总监修改");
        String third = CrmLeadModificationSummary.merge(before, after, "director", user(22, "总监甲", "director"));
        before.setLeaderSummaryJson(third); after.setFollowUpDescription("经理乙修改");
        String fourth = CrmLeadModificationSummary.merge(before, after, "manager", user(23, "经理乙", "manager"));
        check(JSON.parseObject(fourth).size() == 4, "同层级不同人的修改逐次保留");
        check(JSON.parseObject(fourth).values().stream().filter(value -> "manager".equals(((Map<?,?>)value).get("roleLevel"))).count() == 2, "经理甲乙均保留");
        for (var item : Map.of("staff",4,"team_lead",4,"manager",4,"director",4,"admin",4,"sysadmin",4,"data_entry",4,"other",0).entrySet())
            check(CrmLeadModificationSummary.visible(fourth, item.getKey()).size() == item.getValue(), "可见层级 " + item.getKey());
        check(CrmLeadModificationSummary.merge(before, after, "staff", user(24, "员工", "staff")) != null, "员工修改也记录");
        check(CrmLeadModificationSummary.merge(before, after, "sysadmin", user(27, "系统管理员", "sysadmin")) != null, "除明确排除账号外均记录");
        check(CrmLeadModificationSummary.merge(before, after, "admin", user(1,"管理员","admin")) == null, "admin不记录且不清空旧总结");
        var departments = new DefaultListableBeanFactory();
        departments.registerSingleton("sysDeptMapper", stub(SysDeptMapper.class, (method, values) -> {
            var dept = new com.ruoyi.common.core.domain.entity.SysDept(); dept.setDeptId((Long) values[0]);
            dept.setAncestors(Long.valueOf(303L).equals(values[0]) ? "0,100,201" : "0,100"); return dept;
        }));
        new SpringUtils().postProcessBeanFactory(departments);
        var departmentAdmin = user(28, "二部管理员", "data_entry"); departmentAdmin.setDeptId(201L);
        check(CrmLeadModificationSummary.level(departmentAdmin).equals("data_entry"), "部门管理员角色有效");
        check(CrmLeadModificationSummary.merge(before, after, "data_entry", departmentAdmin) == null, "二部管理员不记录");
        departmentAdmin.setDeptId(303L);
        check(CrmLeadModificationSummary.merge(before, after, "data_entry", departmentAdmin) == null, "二部子部门管理员不记录");
        departmentAdmin.setDeptId(200L);
        check(CrmLeadModificationSummary.merge(before, after, "data_entry", departmentAdmin) != null, "未被排除的一部管理员记录");
        check(CrmLeadModificationSummary.level(user(25, "其他", "other")).isEmpty(), "未知角色不当作员工");
        SysUser multi = user(26,"多角色","staff"); multi.getRoles().addAll(user(26,"多角色","manager").getRoles());
        check(CrmLeadModificationSummary.level(multi).equals("manager"), "最高有效角色");
        multi.getRoles().get(1).setStatus("1");
        check(CrmLeadModificationSummary.level(multi).equals("staff"), "停用角色不生效");
        ObjectMapper jackson = new ObjectMapper();
        CrmBusinessLead posted = jackson.readValue("{\"leaderSummaryJson\":\"forged\",\"leaderSummaries\":{\"director\":{}}}", CrmBusinessLead.class);
        check(posted.getLeaderSummaryJson() == null && posted.getLeaderSummaries().isEmpty(), "不能伪造总结");
        posted.setLeaderSummaryJson(fourth);
        posted.setLeaderSummaries(CrmLeadModificationSummary.visible(fourth, "manager"));
        String response = jackson.writeValueAsString(posted);
        check(!response.contains("leaderSummaryJson") && response.contains("经理乙") && response.contains("总监甲"), "接口返回同一线索的全部可见改动");

        var eleven = new LinkedHashMap<String,Object>(summary);
        eleven.put("modifiedAt", "2026-12-11 23:59:59"); eleven.put("revision", 1);
        var eighteen = new LinkedHashMap<String,Object>(eleven);
        eighteen.put("modifiedAt", "2026-12-18 00:00:00"); eighteen.put("revision", 2); eighteen.put("version", UUID.randomUUID().toString());
        String history = JSON.toJSONString(Map.of("eleven",eleven,"eighteen",eighteen));
        check(CrmLeadModificationSummary.visible(history, "staff", LocalDate.of(2026,12,11)).size() == 1, "当天可见，未来改动不返回");
        var onTwenty = CrmLeadModificationSummary.visible(history, "staff", LocalDate.of(2026,12,20));
        var onTwentyOne = CrmLeadModificationSummary.visible(history, "director", LocalDate.of(2026,12,21));
        check(onTwenty.size() == 2 && onTwentyOne.size() == 1 && onTwentyOne.containsKey("eighteen"), "11号到20号可见，21号仅保留18号");
        check(CrmLeadModificationSummary.version(onTwenty).equals(CrmLeadModificationSummary.version(onTwentyOne)), "旧记录到期不把已读的新记录重置成未读");
        check(CrmLeadModificationSummary.visible(history, "manager", LocalDate.of(2026,12,27)).size() == 1, "18号到27号可见");
        check(CrmLeadModificationSummary.visible(history, "manager", LocalDate.of(2026,12,28)).isEmpty(), "18号改动28号到期");
        eleven.put("modifiedAt", "2028-02-29 00:00:00");
        String leap = JSON.toJSONString(Map.of("legacy-manager", eleven));
        check(CrmLeadModificationSummary.visible(leap,"staff",LocalDate.of(2028,3,9)).size() == 1
            && CrmLeadModificationSummary.visible(leap,"staff",LocalDate.of(2028,3,10)).isEmpty(), "闰年跨月十天窗口兼容旧层级键");
        eleven.put("modifiedAt", "2026-12-28 23:59:59");
        String yearEnd = JSON.toJSONString(Map.of("manager", eleven));
        check(CrmLeadModificationSummary.visible(yearEnd,"staff",LocalDate.of(2027,1,6)).size() == 1
            && CrmLeadModificationSummary.visible(yearEnd,"staff",LocalDate.of(2027,1,7)).isEmpty(), "跨年窗口按日期到期");
    }

    private static void submission() throws Exception
    {
        SysUser actor = user(1,"管理员","admin");
        DefaultListableBeanFactory beans = new DefaultListableBeanFactory();
        beans.registerSingleton("userMapper", stub(SysUserMapper.class, (method,args) -> actor));
        new SpringUtils().postProcessBeanFactory(beans);
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(new LoginUser(1L,null,actor,Set.of()),null,List.of()));
        AtomicReference<String> week = new AtomicReference<>("2026-W46");
        CrmWeeklyReportServiceImpl service = new CrmWeeklyReportServiceImpl() { @Override public String getCurrentWeekKey() { return week.get(); } };
        Map<String,CrmWeeklyUpdateLog> logs = new HashMap<>();
        var mapper = stub(CrmWeeklyUpdateLogMapper.class, (method,args) -> {
            if (method.equals("selectByUserModuleWeek")) return logs.get(args[0]+":"+args[2]);
            CrmWeeklyUpdateLog row = (CrmWeeklyUpdateLog) args[0];
            String key = row.getUserId()+":"+row.getWeekKey();
            if (method.equals("ensureSubmissionLog")) { if (!logs.containsKey(key)) { row.setId((long)logs.size()+1); row.setSubmitted(0); logs.put(key,row); } return 1; }
            if (method.equals("selectSubmissionForUpdate")) return logs.get(key);
            if (method.equals("savePromotionSubmission")) { row.setSubmitted(1); return 1; }
            throw new AssertionError(method);
        });
        List<CrmBusinessPromotion> rows = new ArrayList<>(List.of(promotion(1,"客服跟进")));
        List<CrmMarketPromotion> marketRows = new ArrayList<>();
        Set<String> existingLeads = new HashSet<>();
        inject(service,"marketPromotionMapper",stub(CrmMarketPromotionMapper.class,(method,args) -> {
            CrmMarketPromotion query=(CrmMarketPromotion)args[0];
            check(query.getParams().get("responsibleUserIdScope").equals(List.of(1L)),"市场推广只核对当前提交人的记录");
            check(Boolean.TRUE.equals(query.getParams().get("submissionLock")),"市场推广确认数据读取时加锁");
            return marketRows;
        }));
        inject(service,"businessLeadMapper",stub(CrmBusinessLeadMapper.class,(method,args) -> existingLeads.contains(args[0]) ? new CrmBusinessLead() : null));
        inject(service,"updateLogMapper",mapper);
        inject(service,"businessPromotionMapper",stub(CrmBusinessPromotionMapper.class,(method,args) -> {
            CrmBusinessPromotion query=(CrmBusinessPromotion)args[0];
            check(query.getParams().get("responsibleUserIdScope").equals(List.of(1L)),"提交范围不受页面筛选影响");
            check(Boolean.TRUE.equals(query.getParams().get("submissionLock")),"提交读取任务时加锁");
            return rows;
        }));
        Map<String,Object> credentials = new HashMap<>();
        inject(service,"redisCache",new RedisCache() {
            @Override public <T> void setCacheObject(String key,T value,Integer timeout,java.util.concurrent.TimeUnit unit) { credentials.put(key,value); }
            @SuppressWarnings("unchecked") @Override public <T> T getCacheObject(String key) { return (T)credentials.get(key); }
        });
        try
        {
            check(Boolean.TRUE.equals(service.submitWeek(1L,"管理员","business_promotion",null).get("submitted")),"没有上周快照正常提交");
            week.set("2026-W47");
            Map<String,Object> warning = service.submitWeek(1L,"管理员","business_promotion",null);
            check(Boolean.TRUE.equals(warning.get("needsConfirmation")) && !Boolean.TRUE.equals(warning.get("submitted")),"同状态第一次提醒");
            check(logs.get("1:2026-W47").getSubmitted()==0 && logs.get("1:2026-W47").getPromotionSnapshot()==null,"提醒不置绿不保存快照");
            check(Boolean.TRUE.equals(service.submitWeek(1L,"管理员","business_promotion","forged").get("needsConfirmation")),"伪造凭据重新提醒");
            String token=warning.get("confirmationToken").toString();
            rows.get(0).setFollowStatus("已签署合同");
            for (int i=0;i<2;i++) expectFailure(() -> service.submitWeek(1L,"管理员","business_promotion",token),"合同校验不能二次绕过");
            rows.get(0).setIsContractSigned("是");
            expectFailure(() -> service.submitWeek(1L,"管理员","business_promotion",token),"合同编号必填");
            rows.get(0).setContractNo("HT-1");
            check(Boolean.TRUE.equals(service.submitWeek(1L,"管理员","business_promotion",null).get("submitted")),"已签署合同不提醒");
            rows.get(0).setFollowStatus("客服跟进"); rows.get(0).setContractNo(null); rows.get(0).setIsContractSigned(null);
            rows.get(0).setProgress("数据已变化");
            var changed=service.submitWeek(1L,"管理员","business_promotion",token);
            check(Boolean.TRUE.equals(changed.get("needsConfirmation")),"数据变化旧凭据失效");
            check(Boolean.TRUE.equals(service.submitWeek(1L,"管理员","business_promotion",changed.get("confirmationToken").toString()).get("submitted")),"再次手动确认成功");
            service.submitWeek(1L,"管理员","business_promotion",changed.get("confirmationToken").toString());
            check(logs.size()==2,"重复成功提交覆盖同周快照");
            week.set("2026-W48");
            check(Boolean.TRUE.equals(service.submitWeek(1L,"管理员","business_promotion",changed.get("confirmationToken").toString()).get("needsConfirmation")),"跨周凭据失效");
            week.set("2026-W50");
            check(Boolean.TRUE.equals(service.submitWeek(1L,"管理员","business_promotion",null).get("submitted")),"跨周缺报不提醒");
            check(CrmPromotionWeeklySubmission.previousWeek("2027-W01").equals("2026-W53"),"周标识跨年");
            check(CrmPromotionWeeklySubmission.reminders(List.of(promotion(9,"客服跟进")),"{\"1\":\"客服跟进\"}").isEmpty(),"新任务不提醒");
            rows.clear();
            CrmMarketPromotion market = new CrmMarketPromotion();
            market.setId(7L); market.setInstitutionName("测试机构"); market.setPromotionProduct("测试产品");
            marketRows.add(market);
            for (String number : Arrays.asList(null, "", "   ", "XS-EXISTS"))
            {
                existingLeads.add("XS-EXISTS"); market.setLeadNumber(number);
                check(Boolean.TRUE.equals(service.submitWeek(1L,"管理员","business_promotion",null).get("submitted")),"空白及已有线索不提醒");
            }
            market.setLeadNumber(" XS-MISSING ");
            logs.get("1:2026-W50").setSubmitted(0);
            var missing = service.submitWeek(1L,"管理员","business_promotion",null);
            check(Boolean.TRUE.equals(missing.get("needsConfirmation")) && Boolean.FALSE.equals(missing.get("submitted")),"缺失线索先提醒，不直接提交");
            check(logs.get("1:2026-W50").getSubmitted()==0,"缺失线索提醒不置绿");
            check(missing.get("reminders").toString().contains("XS-MISSING") && missing.get("reminders").toString().contains("测试机构"),"提醒定位机构和缺失编号");
            String marketToken=missing.get("confirmationToken").toString();
            check(Boolean.TRUE.equals(service.submitWeek(1L,"管理员","business_promotion","forged").get("needsConfirmation")),"市场推广拒绝伪造确认");
            market.setLeadNumber("XS-CHANGED");
            var marketChanged=service.submitWeek(1L,"管理员","business_promotion",marketToken);
            check(Boolean.TRUE.equals(marketChanged.get("needsConfirmation")),"线索编号变化后旧确认失效");
            check(Boolean.TRUE.equals(service.submitWeek(1L,"管理员","business_promotion",marketChanged.get("confirmationToken").toString()).get("submitted")),"缺失线索核对后仍可继续提交");
            existingLeads.add("XS-CHANGED");
            check(Boolean.TRUE.equals(service.submitWeek(1L,"管理员","business_promotion",null).get("submitted")),"补建对应线索后无需提醒");
            int[] lookups={0};
            check(CrmPromotionWeeklySubmission.marketReminders(List.of(market,market), number -> { lookups[0]++; return false; }).size()==2 && lookups[0]==1,"同编号只查询一次，但逐条提示受影响记录");
        }
        finally { SecurityContextHolder.clearContext(); }
    }

    private static void database(String[] args) throws Exception
    {
        var source = new UnpooledDataSource("com.mysql.cj.jdbc.Driver",args[0],args[1],System.getenv("MYSQL_PWD"));
        var config = new Configuration(new Environment("batch4",new JdbcTransactionFactory(),source));
        var aliases = new org.apache.ibatis.io.ResolverUtil<>().find(new org.apache.ibatis.io.ResolverUtil.IsA(Object.class),"com.ruoyi.system.domain");
        for(Class<?> type: aliases.getClasses()) if(!type.getName().contains("$")&&!type.isInterface()) config.getTypeAliasRegistry().registerAlias(type);
        config.getTypeAliasRegistry().registerAliases("com.ruoyi.common.core.domain.entity");
        try(var files=Files.list(Path.of("RuoYi-Vue-master/ruoyi-system/src/main/resources/mapper/system"))) {
            for(Path file:files.filter(p->p.toString().endsWith(".xml")).toList()) try(var input=Files.newInputStream(file)) {
                new XMLMapperBuilder(input,config,file.toString(),config.getSqlFragments()).parse();
            }
        }
        try(SqlSession session=new SqlSessionFactoryBuilder().build(config).openSession()) {
            try(var sql=session.getConnection().createStatement()) {
                String schema = Files.readString(Path.of("02_crm_schema.sql"));
                for(String table:List.of("crm_business_lead","crm_business_promotion","crm_weekly_update_log")) {
                    var definition = java.util.regex.Pattern.compile("(?s)CREATE TABLE IF NOT EXISTS `"+table+"` \\(.*?;").matcher(schema);
                    check(definition.find(),"主 SQL 建表定义 " + table);
                    sql.execute(definition.group().replace("CREATE TABLE IF NOT EXISTS","CREATE TEMPORARY TABLE"));
                }
                sql.execute("INSERT INTO crm_business_lead(lead_number,customer_name,customer_relation_owner) VALUES('L1','客户甲','经理甲')");
            }
            var leads=session.getMapper(CrmBusinessLeadMapper.class);
            var before=leads.selectByLeadNumberForUpdate("L1");
            var after=leads.selectById(before.getId()); after.setCustomerNature("新客户");
            leads.updateEditable(after);
            String summary=CrmLeadModificationSummary.merge(before,leads.selectById(before.getId()),"manager",user(20,"经理甲","manager"));
            leads.updateLeaderSummary(before.getId(),summary);
            check(leads.selectById(before.getId()).getLeaderSummaryJson().contains("经理甲"),"实际持久化前后生成总结");
            session.rollback();
            check(leads.selectByLeadNumber("L1")==null,"事务回滚不遗留总结");
            var promotions=session.getMapper(CrmBusinessPromotionMapper.class);
            for(var row:List.of(promotion(1,"客服跟进"),promotion(2,"商务跟进"),promotion(3,"停止跟进"))) {
                row.setContractNo("HT-"+row.getId());
                row.setResponsibleUserId(row.getId()==3?99L:1L); promotions.insert(row);
                if (row.getId()==2) session.getConnection().createStatement().executeUpdate("UPDATE crm_business_promotion SET promotion_type='市场推广' WHERE id=2");
            }
            var saved=promotions.selectList(new CrmBusinessPromotion());
            check(saved.stream().allMatch(r->r.getContractNo()!=null),"合同编号持久化及读取");
            var dashboard=session.getMapper(CrmDashboardMapper.class);
            for(String type:List.of("制度升级","市场推广")) {
                Map<String,Object> filter=new HashMap<>(Map.of("promotionType",type,"userIds",List.of(1L),"byPublication",true));
                var metrics=dashboard.selectBusinessPromotionKeyMetrics(filter);
                check(((Number)metrics.get("totalCount")).intValue()==1,"类型及人员筛选指标");
                filter.put("moduleType","business_promotion"); filter.put("metricKey","business_promotion_total");
                check(dashboard.selectDashboardDetailRows(filter).size()==1,"下钻沿用类型及人员权限");
            }
            var logs=session.getMapper(CrmWeeklyUpdateLogMapper.class);
            var log=new CrmWeeklyUpdateLog(); log.setUserId(1L);log.setUserName("客服甲");log.setModuleType("business_promotion");log.setWeekKey("2026-W47");
            logs.ensureSubmissionLog(log);logs.ensureSubmissionLog(log);log=logs.selectSubmissionForUpdate(log);
            log.setPromotionSnapshot(CrmPromotionWeeklySubmission.snapshot(saved));logs.savePromotionSubmission(log);
            var reread=logs.selectByUserModuleWeek(1L,"business_promotion","2026-W47");
            check(reread.getSubmitted()==1&&JSON.parseObject(reread.getPromotionSnapshot()).size()==3,"同周唯一成功快照");
            reread.setSubmitted(0);reread.setRecordCount(1);reread.setHasChange(1);logs.updateCrmWeeklyUpdateLog(reread);
            check(logs.selectByUserModuleWeek(1L,"business_promotion","2026-W47").getPromotionSnapshot()!=null,"后续编辑保留最近成功快照");
            session.rollback();
        }
        // 复杂 CTE 会多次引用同一表，MySQL 不支持重复打开临时表；用独立只读连接核对原查询。
        try(SqlSession read = new SqlSessionFactoryBuilder().build(config).openSession()) {
            read.getConnection().setReadOnly(true);
            var dashboard=read.getMapper(CrmDashboardMapper.class);
            for(String type:List.of("制度升级","市场推广")) {
                var filter=Map.<String,Object>of("promotionType",type,"byPublication",true);
                check(dashboard.selectBusinessPromotionSummary(filter).stream().allMatch(r->type.equals(r.get("promotionType"))),"真实只读汇总类型不串类");
            }
        }
        System.out.println("PASS: MySQL temporary tables, persisted diff/rollback, type/data scope statistics and snapshot upsert");
    }

    private static void workbook() throws Exception
    {
        java.io.ByteArrayOutputStream bytes = new java.io.ByteArrayOutputStream();
        var response = stub(jakarta.servlet.http.HttpServletResponse.class, (method,args) -> {
            if (method.equals("getOutputStream")) return new jakarta.servlet.ServletOutputStream() {
                @Override public boolean isReady() { return true; }
                @Override public void setWriteListener(jakarta.servlet.WriteListener listener) {}
                @Override public void write(int value) { bytes.write(value); }
            };
            return null;
        });
        var controller = Class.forName("com.ruoyi.system.controller.CrmBusinessPromotionController");
        var blankRow = controller.getDeclaredMethod("isBlankRow",CrmBusinessPromotion.class); blankRow.setAccessible(true);
        var onlyContract = new CrmBusinessPromotion(); onlyContract.setContractNo("HT-ONLY");
        check(Boolean.FALSE.equals(blankRow.invoke(controller.getConstructor().newInstance(),onlyContract)),"只填合同编号不能被当成空行跳过");
        controller.getMethod("importTemplate",jakarta.servlet.http.HttpServletResponse.class).invoke(controller.getConstructor().newInstance(),response);
        try(var wb=org.apache.poi.ss.usermodel.WorkbookFactory.create(new java.io.ByteArrayInputStream(bytes.toByteArray()))) {
            var header=wb.getSheetAt(0).getRow(0);
            List<String> labels=new ArrayList<>(); for(var cell:header) labels.add(cell.getStringCellValue());
            int contract=labels.indexOf("合同编号");
            check(contract>0 && labels.get(contract-1).equals("预计签署时间") && labels.get(contract+1).equals("进度"),"现行模板合同编号位置");
            check(wb.getSheetAt(0).getRow(1).getCell(labels.indexOf("通知时间")).getCellStyle().getDataFormatString().equals("yyyy-mm-dd"),"模板空日期格式保留");
        }
        bytes.reset();
        var row=promotion(1,"已签署合同");row.setContractNo("001-HT");row.setIsContractSigned("是");row.setNotificationDate(null);
        new com.ruoyi.common.utils.poi.ExcelUtil<>(CrmBusinessPromotion.class).exportExcel(response,List.of(row),"商务推广数据");
        try(var wb=org.apache.poi.ss.usermodel.WorkbookFactory.create(new java.io.ByteArrayInputStream(bytes.toByteArray()))) {
            var sheet=wb.getSheetAt(0);var header=sheet.getRow(0);int contract=-1,date=-1;
            for(var cell:header) { if(cell.getStringCellValue().equals("合同编号"))contract=cell.getColumnIndex(); if(cell.getStringCellValue().equals("通知时间"))date=cell.getColumnIndex(); }
            check(contract>=0&&date>=0,"导出字段登记");
            check(sheet.getRow(1).getCell(contract).getStringCellValue().equals("001-HT"),"合同编号原样导出");
            var dateCell=sheet.getRow(1).getCell(date);
            check(dateCell.getCellStyle().getDataFormatString().equalsIgnoreCase("yyyy-mm-dd"),"导出空日期格式："+dateCell.getCellStyle().getDataFormatString());
            dateCell.setCellFormula("DATE(2026,11,20)+TIME(12,13,0)");wb.getCreationHelper().createFormulaEvaluator().evaluateFormulaCell(dateCell);
            var edited=new java.io.ByteArrayOutputStream();wb.write(edited);
            var imported=new com.ruoyi.common.utils.poi.ExcelUtil<>(CrmBusinessPromotion.class).importExcel(new java.io.ByteArrayInputStream(edited.toByteArray())).get(0);
            check(imported.getContractNo().equals("001-HT")&&"是".equals(imported.getIsContractSigned()),"导出再导入合同信息不丢失");
            check(imported.getNotificationDate().getTime()==CrmExcelDates.parse("2026-11-20 12:13:00","通知时间").getTime(),"空日期补填带时分公式再导入");
        }
    }

    private static CrmBusinessPromotion promotion(long id,String status) {
        var row=new CrmBusinessPromotion();row.setId(id);row.setPublicationName("发文"+id);row.setCustomerName("客户甲");row.setProductName("产品甲");row.setServiceManager("管理员");row.setNotificationDate(java.sql.Date.valueOf("2026-11-20"));row.setExpectedSignDate(java.sql.Date.valueOf("2026-12-31"));row.setFollowStatus(status);row.setIsBusinessCustomer("是");row.setProgress("跟进进度");return row;
    }
    private static SysUser user(long id,String name,String key) {
        var user=new SysUser(id);user.setUserName("user"+id);user.setNickName(name);user.setStatus("0");user.setDelFlag("0");var role=new SysRole();role.setRoleKey(key);role.setStatus("0");user.setRoles(new ArrayList<>(List.of(role)));return user;
    }
    private interface Call { Object invoke(String method,Object[] args) throws Throwable; }
    @SuppressWarnings("unchecked") private static <T>T stub(Class<T> type,Call call) {return (T)Proxy.newProxyInstance(type.getClassLoader(),new Class<?>[]{type},(p,m,a)->call.invoke(m.getName(),a));}
    private static void inject(Object target,String name,Object value)throws Exception {var f=CrmWeeklyReportServiceImpl.class.getDeclaredField(name);f.setAccessible(true);f.set(target,value);}
    private static void check(boolean condition,String message) {if(!condition)throw new AssertionError(message);}
    private static void expectFailure(Runnable action,String message) {try{action.run();}catch(ServiceException expected){return;}throw new AssertionError(message);}
}
