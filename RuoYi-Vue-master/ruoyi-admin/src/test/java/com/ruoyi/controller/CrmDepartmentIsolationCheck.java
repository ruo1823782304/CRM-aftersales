package com.ruoyi.system.controller;

import java.lang.reflect.*;
import java.util.*;
import org.springframework.beans.factory.support.DefaultListableBeanFactory;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import com.ruoyi.common.core.domain.BaseEntity;
import com.ruoyi.common.core.domain.entity.*;
import com.ruoyi.common.core.domain.model.LoginUser;
import com.ruoyi.common.exception.ServiceException;
import com.ruoyi.common.utils.spring.SpringUtils;
import com.ruoyi.system.domain.*;
import com.ruoyi.system.mapper.*;
import com.ruoyi.system.service.impl.*;
import com.ruoyi.system.utils.*;

/** Run scripts/check-department-isolation.ps1; no server, build or persistent database writes. */
public class CrmDepartmentIsolationCheck
{
    private static final Map<Long, SysUser> USERS = new LinkedHashMap<>();
    private static int checks;
    private static final SysUserMapper MAPPER = proxy(SysUserMapper.class, (p, m, a) -> switch (m.getName()) {
        case "selectUserById" -> USERS.get(a[0]);
        case "selectUserByUserName" -> USERS.values().stream().filter(u -> u.getUserName().equals(a[0])).findFirst().orElse(null);
        case "selectRetainedUserByNickName", "selectUserByNickName" -> USERS.values().stream().filter(u -> u.getNickName().equals(a[0])).findFirst().orElse(null);
        case "selectUserIdsByDeptIdAndChildren", "selectUserIdsByDeptId" -> USERS.values().stream()
            .filter(u -> inDept(u.getDeptId(), (Long)a[0])).map(SysUser::getUserId).toList();
        case "selectAllRetainedUserBriefs" -> USERS.values().stream().map(CrmDepartmentIsolationCheck::brief).toList();
        case "selectUserBriefsByUserIds" -> USERS.values().stream().filter(u -> ((Collection<?>)a[0]).contains(u.getUserId())).map(CrmDepartmentIsolationCheck::brief).toList();
        case "selectNickNamesByUserIds" -> USERS.values().stream().filter(u -> ((Collection<?>)a[0]).contains(u.getUserId())).map(SysUser::getNickName).toList();
        case "selectRetainedUserIdsByRoleKeys" -> USERS.values().stream().filter(u -> u.getRoles().stream().anyMatch(r -> ((Collection<?>)a[0]).contains(r.getRoleKey()))).map(SysUser::getUserId).toList();
        default -> throw new AssertionError(m.getName());
    });

    public static void main(String[] args) throws Exception
    {
        SysUser admin = user(1, 100, "admin");
        SysUser managerA = user(21, 200, "manager"), staffA = user(22, 300, "staff");
        SysUser deptAdminA = user(23, 300, "data_entry");
        SysUser retainedA = user(24, 301, "staff"); retainedA.setStatus("1");
        SysUser managerB = user(31, 201, "manager"), staffB = user(32, 304, "staff");
        SysUser deptAdminB = user(33, 304, "data_entry");
        SysUser unassigned = user(40, 100, "data_entry");
        // A second full-scope role cannot enlarge a department administrator's data boundary.
        deptAdminA.setRoles(new ArrayList<>(List.of(role("admin"), role("data_entry"))));
        managerA.getRoles().get(0).setDataScope("1");
        DefaultListableBeanFactory beans = new DefaultListableBeanFactory();
        beans.registerSingleton("userMapper", MAPPER);
        beans.registerSingleton("deptMapper", proxy(SysDeptMapper.class, (p,m,a) -> {
            SysDept dept = new SysDept(); long id = (Long)a[0]; dept.setDeptId(id);
            dept.setAncestors(id == 100 ? "0" : id < 300 ? "0,100" : "0,100," + (id <= 301 ? 200 : 201));
            return dept;
        }));
        new SpringUtils().postProcessBeanFactory(beans);
        var scopeController = new CrmScopeController();
        require("all".equals(call(scopeController, "getDefaultScope", new Class<?>[]{String.class}, "data_entry")), "department administrator UI default matches backend scope");
        require("self".equals(call(scopeController, "getDefaultScope", new Class<?>[]{String.class}, "staff")), "ordinary UI default unchanged");
        try
        {
            for (SysUser viewer : List.of(managerA, deptAdminA, managerB, deptAdminB))
            {
                login(viewer);
                long own = viewer.getDeptId() == 200 || viewer.getDeptId() <= 301 && viewer.getDeptId() >= 300 ? 22 : 32;
                long foreign = own == 22 ? 32 : 22;
                Set<Long> visible = CrmDataScopeUtils.getReadableUserIds(viewer);
                require(visible != null && visible.contains(own) && !visible.contains(foreign), "read boundary " + viewer.getUserId());
                require(scope("all").equals(visible), "all is bounded");
                BaseEntity defaults = new BaseEntity();
                CrmDataScopeUtils.setResponsibleScope(defaults, true);
                Set<?> defaultIds = new HashSet<>((Collection<?>) defaults.getParams().get("responsibleUserIdScope"));
                require(defaultIds.equals(CrmRoleLevelUtils.isDataEntry(viewer) ? visible : Set.of(viewer.getUserId())), "department admin defaults to whole department; others remain self scoped");
                checkBulkCompletion(viewer, visible);
                require(scope("user:" + foreign).equals(Set.of(-1L)), "foreign user filter");
                require(scope("dept:" + (own == 22 ? 201 : 200)).equals(Set.of(-1L)), "foreign department filter");
                require(scope("user:" + own + "," + foreign).equals(Set.of(own)), "mixed selection intersection");
                require(!CrmDataScopeUtils.canCurrentUserViewResponsible(foreign), "detail visibility");
                denied(() -> CrmNamedDataExemption.checkRead(foreign), "foreign detail denied");
                denied(() -> CrmNamedDataExemption.checkWrite(foreign), "foreign reassignment denied");
                CrmNamedDataExemption.checkWrite(own);
                require(CrmDataScopeUtils.getBidInfoTeamLeadUserIds().equals(visible), "bid list/detail/export/delete boundary");
                BaseEntity lead = new BaseEntity(); lead.getParams().put("dataScope", "all");
                CrmBusinessLeadPermissionUtils.applyReadScope(lead);
                require(new HashSet<>((Collection<?>)lead.getParams().get("responsibleUserIdScope")).equals(visible), "lead list/export/dashboard boundary");
                CrmForecastServiceImpl forecast = new CrmForecastServiceImpl();
                require(call(forecast, "baseReadableForecastUserIds", new Class<?>[]{Long.class}, viewer.getUserId()).equals(visible), "forecast statistics/report boundary");
                require(new HashSet<>((Collection<?>)call(forecast, "readableForecastUserIds", new Class<?>[]{Long.class,List.class,List.class}, viewer.getUserId(),List.of(foreign),null)).isEmpty(), "forecast crafted filter");
                CrmProjectForecastServiceImpl project = new CrmProjectForecastServiceImpl(); inject(project,"userMapper",MAPPER);
                require(new HashSet<>((Collection<?>)call(project,"visibleUserIds",new Class<?>[]{Long.class},viewer.getUserId())).equals(visible), "project forecast boundary");
                CrmBidInfoServiceImpl bids = new CrmBidInfoServiceImpl();
                int[] writes = {0};
                CrmBidInfo mine = bid(own), other = bid(foreign);
                inject(bids,"mapper",proxy(CrmBidInfoMapper.class,(p,m,a) -> switch(m.getName()) {
                    case "selectByIdsForUpdate" -> List.of(mine,other);
                    case "deleteByIds" -> { writes[0]++; yield 2; }
                    default -> throw new AssertionError(m.getName());
                }));
                denied(() -> bids.deleteByIds(new Long[]{own,foreign}), "mixed bid delete atomic validation");
                require(writes[0] == 0, "no mixed delete reached mapper");
            }
            login(deptAdminA);
            require(CrmRoleLevelUtils.canSystemSettings() && CrmRoleLevelUtils.canDelete() && CrmRoleLevelUtils.canImportCompleted(), "department admin functionality");
            require(CrmDataScopeUtils.getOperableUserIds().containsAll(Set.of(21L,22L,23L,24L)), "department admin includes retained owners and whole department");
            require(!CrmDataScopeUtils.getRoleTierWritableUserIds().contains(32L), "mixed role writes bounded");
            checkMapperSql();
            checkForecastImport(managerA);
            login(deptAdminA);
            checkCustomerWrites(22,32);
            SysUserServiceImpl users = new SysUserServiceImpl(); inject(users,"roleMapper",proxy(SysRoleMapper.class,(p,m,a) -> role("sysadmin")));
            denied(() -> call(users,"checkAssignableRoles",new Class<?>[]{Long[].class},(Object)new Long[]{14L}), "cannot assign global role");
            login(unassigned);
            require(CrmDataScopeUtils.getReadableUserIds(unassigned).isEmpty(), "unassigned department denied");
            denied(() -> CrmNamedDataExemption.checkWrite(22L), "unassigned cannot write");
            login(staffA); require(CrmDataScopeUtils.getReadableUserIds(staffA).equals(Set.of(22L)), "staff remains self scoped");
            require(CrmResponsibleUserUtils.resolveUserIds(List.of(Map.of("userId",22L,"nickName","same"),Map.of("userId",32L,"nickName","same")),"same").isEmpty(),"ambiguous legacy owner names must not pick another department");
            login(admin); require(CrmDataScopeUtils.getReadableUserIds(admin) == null, "admin retains global reads");
            checkBulkCompletion(admin, null);
            require(CrmDataScopeUtils.getRoleTierWritableUserIds() == null, "admin retains global writes");
            CrmNamedDataExemption.checkRead(32L);
            checkAiSql();
            System.out.println("PASS: " + checks + " department isolation checks (manager, department admin, staff, mixed roles, filters, reports, batch deletes, imports, AI SQL)");
        }
        finally { SecurityContextHolder.clearContext(); }
    }

    private static void checkBulkCompletion(SysUser viewer, Set<Long> visible) throws Exception
    {
        var service = new CrmMojiadiServiceImpl();
        inject(service, "userMapper", MAPPER);
        inject(service, "weeklyReportService", proxy(com.ruoyi.system.service.ICrmWeeklyReportService.class, (p,m,a) -> null));
        inject(service, "mojiadiMapper", proxy(CrmMojiadiMapper.class, (p,m,a) -> {
            if (viewer.isAdmin() || CrmRoleLevelUtils.isDataEntry(viewer))
            {
                require("completeScopedNewRecords".equals(m.getName()), "admin bulk uses managed scope");
                Object ids = ((CrmMojiadi)a[0]).getParams().get("responsibleUserIdScope");
                require(visible == null ? ids == null : new HashSet<>((Collection<?>)ids).equals(visible), "bulk department scope cannot include foreign department");
            }
            else
            {
                require("completeOwnNewRecords".equals(m.getName()), "ordinary account keeps self-only bulk");
                require(viewer.getUserId().equals(a[0]), "bulk uses authenticated user");
            }
            return 1;
        }));
        require(service.completeOwnNewRecords() == 1, "bulk result count");
    }

    private static void checkForecastImport(SysUser manager) throws Exception
    {
        login(manager);
        CrmForecastServiceImpl service = new CrmForecastServiceImpl();
        inject(service,"userMapper",MAPPER);
        inject(service,"deptMapper",SpringUtils.getBean(SysDeptMapper.class));
        inject(service,"customerMapper",proxy(CrmCustomerMapper.class,(p,m,a) -> List.of()));
        inject(service,"dataMapper",proxy(CrmForecastDataMapper.class,(p,m,a) -> { throw new AssertionError("Department import attempted global data mutation: " + m.getName()); }));
        inject(service,"uploadMapper",proxy(CrmForecastUploadMapper.class,(p,m,a) -> {
            if (m.getName().equals("selectLatestByMonth")) { CrmForecastUpload u=new CrmForecastUpload(); u.setId(1L); return u; }
            if (m.getName().equals("updateCrmForecastUpload")) return 1;
            throw new AssertionError("Department import attempted global upload mutation: " + m.getName());
        }));
        Field headers = CrmForecastServiceImpl.class.getDeclaredField("SHEET_HEADERS"); headers.setAccessible(true);
        byte[] content;
        try (var workbook=new org.apache.poi.xssf.usermodel.XSSFWorkbook(); var out=new java.io.ByteArrayOutputStream())
        {
            for (var entry : ((Map<?,?>)headers.get(null)).entrySet())
            {
                String type=entry.getKey().toString();
                var sheet=workbook.createSheet(type.equals("xinqian")?"预测新签":type.startsWith("kaipiao")?"预测存量开票":"预测存量回款");
                var row=sheet.createRow(0);
                Object value=entry.getValue(); List<?> columns=value instanceof List<?> l?l:Arrays.asList((Object[])value);
                for(int i=0;i<columns.size();i++) row.createCell(i).setCellValue(columns.get(i).toString());
            }
            workbook.write(out); content=out.toByteArray();
        }
        var file=proxy(org.springframework.web.multipart.MultipartFile.class,(p,m,a) -> switch(m.getName()) {
            case "getInputStream" -> new java.io.ByteArrayInputStream(content);
            case "getOriginalFilename" -> "department.xlsx";
            default -> throw new AssertionError(m.getName());
        });
        var result=service.importData(file,java.time.YearMonth.now(java.time.ZoneId.of("Asia/Shanghai")).toString(),manager.getUserId(),manager.getNickName(),manager.getDeptId());
        require("incremental".equals(result.get("mode")),"manager import never replaces all departments");
    }

    private static void checkMapperSql() throws Exception
    {
        var config=new org.apache.ibatis.session.Configuration();
        for(String name:List.of("CrmForecastData","CrmBidInfo","CrmPatchTask","CrmPatchTaskDetail","CrmBusinessPromotionTask","CrmBusinessPromotionTaskDetail","CrmCustomerService","CrmCustomerServiceDone","CrmDispatchTask"))
        {
            config.getTypeAliasRegistry().registerAlias(name,Class.forName("com.ruoyi.system.domain."+name));
            String resource="RuoYi-Vue-master/ruoyi-system/src/main/resources/mapper/system/"+name+"Mapper.xml";
            try(var input=java.nio.file.Files.newInputStream(java.nio.file.Path.of(resource))) {
                new org.apache.ibatis.builder.xml.XMLMapperBuilder(input,config,resource,config.getSqlFragments()).parse();
            }
        }
        for(String type:List.of("SysUser","SysRole","SysDept")) config.getTypeAliasRegistry().registerAlias(type,Class.forName("com.ruoyi.common.core.domain.entity."+type));
        String userResource="RuoYi-Vue-master/ruoyi-system/src/main/resources/mapper/system/SysUserMapper.xml";
        try(var input=java.nio.file.Files.newInputStream(java.nio.file.Path.of(userResource))) {
            new org.apache.ibatis.builder.xml.XMLMapperBuilder(input,config,userResource,config.getSqlFragments()).parse();
        }
        for (List<Long> ids : Arrays.<List<Long>>asList(List.of(), null, List.of(22L), List.of(22L,24L)))
        {
            String sql = explain(config,"SysUserMapper.selectNickNamesByUserIds",Collections.singletonMap("userIds",ids));
            require(sql.contains("1=0") == (ids == null || ids.isEmpty()),"empty user IDs return no names; populated IDs keep their scope");
        }
        explain(config,"SysUserMapper.selectRetainedUserByNickName","same");
        if(System.getenv("MYSQL_PWD")!=null)
            try(var connection=java.sql.DriverManager.getConnection("jdbc:mysql://localhost:3306/crm_db?useSSL=false&allowPublicKeyRetrieval=true","root",System.getenv("MYSQL_PWD"));
                var setup=connection.createStatement())
            {
                setup.execute("CREATE TEMPORARY TABLE crm_scope_owner_check LIKE sys_user");
                setup.executeUpdate("INSERT INTO crm_scope_owner_check(user_id,user_name,nick_name,dept_id,status,del_flag) VALUES(22,'check22','same',200,'0','0'),(32,'check32','same',201,'0','0'),(24,'check24','unique',200,'0','0')");
                setup.execute("CREATE TEMPORARY TABLE crm_scope_owner_duplicates LIKE sys_user");
                setup.executeUpdate("INSERT INTO crm_scope_owner_duplicates SELECT * FROM crm_scope_owner_check");
                Object params=Map.of("userIds",List.of(22L,24L));
                var bound=config.getMappedStatement("com.ruoyi.system.mapper.SysUserMapper.selectNickNamesByUserIds").getBoundSql(params);
                String temporarySql=bound.getSql().replace("from sys_user same_name","from crm_scope_owner_duplicates same_name").replaceAll("\\bsys_user\\b","crm_scope_owner_check");
                try(var statement=connection.prepareStatement(temporarySql)) {
                    bind(config,bound,params,statement);
                    try(var rows=statement.executeQuery()) { require(rows.next() && "unique".equals(rows.getString(1)) && !rows.next(),"same-name owners from different departments cannot share legacy rows"); }
                }
            }
        CrmBidInfo bid=new CrmBidInfo(); CrmDataScopeUtils.setResponsibleScope(bid);
        explain(config,"CrmBidInfoMapper.selectList",bid);
        CrmPatchTask task=new CrmPatchTask(); CrmDataScopeUtils.setResponsibleScope(task);
        explain(config,"CrmPatchTaskMapper.selectCrmPatchTaskList",task);
        CrmPatchTaskDetail detail=new CrmPatchTaskDetail(); detail.setTaskId(1L); CrmDataScopeUtils.setResponsibleScope(detail);
        explain(config,"CrmPatchTaskDetailMapper.selectDetailsByServiceManager",detail);
        CrmBusinessPromotionTask promotion=new CrmBusinessPromotionTask(); CrmDataScopeUtils.setResponsibleScope(promotion);
        explain(config,"CrmBusinessPromotionTaskMapper.selectList",promotion);
        CrmBusinessPromotionTaskDetail pd=new CrmBusinessPromotionTaskDetail(); pd.setTaskId(1L); CrmDataScopeUtils.setResponsibleScope(pd);
        explain(config,"CrmBusinessPromotionTaskDetailMapper.selectMyTasks",pd);
        Map<String,Object> dates=new HashMap<>(); dates.put("today",java.sql.Date.valueOf("2026-11-24")); dates.put("weekStart",java.sql.Date.valueOf("2026-11-23"));
        dates.put("userIds",List.of(22L)); dates.put("completionYear",2026); dates.put("serviceYear",2026); dates.put("preserveHistorical",false);
        dates.put("confirmedBy",23L); dates.put("confirmedName","owner23");
        explain(config,"CrmCustomerServiceMapper.confirmYear",dates);
        explain(config,"CrmCustomerServiceDoneMapper.refreshCompletionFocus",dates);
        explain(config,"CrmDispatchTaskMapper.markDispatched",dates);
        Map<String,Object> empty=new HashMap<>(); empty.put("forecastMonth","2026-11"); empty.put("visibleUserIds",List.of());
        require(explain(config,"CrmForecastDataMapper.selectByMonth",empty).contains("1=0"),"empty scope is never unrestricted SQL");
        Map<String,Object> duplicates=new HashMap<>(); duplicates.put("forecastMonth","2026-11"); duplicates.put("sheetType","xinqian"); duplicates.put("businessKey","key"); duplicates.put("keepId",1L); duplicates.put("writableUserIds",List.of(22L));
        require(explain(config,"CrmForecastDataMapper.deleteDuplicatesByBusinessKey",duplicates).contains("responsible_user_id in"),"duplicate cleanup bounded");
        BaseEntity q=new BaseEntity(); com.github.pagehelper.Page<?> page=com.github.pagehelper.PageHelper.startPage(1,20);
        CrmDataScopeUtils.setResponsibleScope(q);
        require(com.github.pagehelper.PageHelper.getLocalPage()==page,"scope lookups preserve record pagination");
        com.github.pagehelper.PageHelper.clearPage();
    }

    private static String explain(org.apache.ibatis.session.Configuration config,String name,Object parameter) throws Exception
    {
        var bound=config.getMappedStatement("com.ruoyi.system.mapper."+name).getBoundSql(parameter);
        if(System.getenv("MYSQL_PWD")!=null)
        {
            try(var connection=java.sql.DriverManager.getConnection("jdbc:mysql://localhost:3306/crm_db?useSSL=false&allowPublicKeyRetrieval=true","root",System.getenv("MYSQL_PWD"));
                var statement=connection.prepareStatement("EXPLAIN "+bound.getSql()))
            {
                // MySQL requires a writable transaction even for EXPLAIN UPDATE/DELETE; EXPLAIN never executes them.
                bind(config,bound,parameter,statement);
                statement.executeQuery().close();
            }
        }
        require(true,"mapped SQL "+name);
        return bound.getSql();
    }

    private static void bind(org.apache.ibatis.session.Configuration config,org.apache.ibatis.mapping.BoundSql bound,Object parameter,java.sql.PreparedStatement statement) throws Exception
    {
        var meta=config.newMetaObject(parameter);
        for(int i=0;i<bound.getParameterMappings().size();i++) {
            String property=bound.getParameterMappings().get(i).getProperty();
            statement.setObject(i+1,bound.hasAdditionalParameter(property)?bound.getAdditionalParameter(property)
                : config.getTypeHandlerRegistry().hasTypeHandler(parameter.getClass())?parameter:meta.getValue(property));
        }
    }

    private static void checkCustomerWrites(long own, long foreign) throws Exception
    {
        CrmCustomerServiceImpl customers = new CrmCustomerServiceImpl();
        CrmCustomer stored = new CrmCustomer(); stored.setId(90L); stored.setCustomerManager(USERS.get(foreign).getNickName());
        stored.setCustomerName("same customer"); stored.setProductModule("same product");
        int[] writes = {0};
        inject(customers,"crmCustomerMapper",proxy(CrmCustomerMapper.class,(p,m,a) -> switch(m.getName()) {
            case "selectCrmCustomerById" -> stored;
            case "selectCrmCustomerByIds", "selectCrmCustomerList" -> List.of(stored);
            case "batchUpsertCrmCustomer", "updateCrmCustomer", "deleteCrmCustomerByIds" -> { writes[0]++; yield 1; }
            default -> throw new AssertionError(m.getName());
        }));
        CrmCustomer incoming = new CrmCustomer(); incoming.setCustomerManager(USERS.get(own).getNickName());
        incoming.setCustomerName("same customer"); incoming.setProductModule("same product");
        denied(() -> customers.batchUpsertCrmCustomer(List.of(incoming)), "import cannot overwrite foreign business key");
        incoming.setId(90L);
        denied(() -> customers.updateCrmCustomer(incoming), "cannot steal foreign customer by owner change");
        denied(() -> customers.deleteCrmCustomerByIds(new Long[]{90L}), "customer delete boundary");
        require(writes[0] == 0,"foreign customer writes never reach mapper");
    }

    private static void checkAiSql() throws Exception
    {
        Class<?> data = Class.forName("com.ruoyi.agent.CrmAgentData"), scope = Class.forName("com.ruoyi.agent.CrmAgentData$Scope");
        Class<?> restriction = Class.forName("com.ruoyi.agent.CrmAgentData$Restriction");
        Constructor<?> rc = restriction.getDeclaredConstructors()[0]; rc.setAccessible(true);
        Object limit = rc.newInstance(List.of("22"),List.of("O'Brien"));
        Map<String,Object> restrictions = new HashMap<>();
        for (String table : List.of("contract","invoice","payment","completed_data","forecast_data","business_lead","bid_info","customer_service","customer_service_done","issue")) restrictions.put("crm_"+table,limit);
        Constructor<?> sc = scope.getDeclaredConstructors()[0]; sc.setAccessible(true);
        Object limited = sc.newInstance(false,restrictions,"test");
        Method owner = data.getDeclaredMethod("ownerSql",scope,String.class,String.class); owner.setAccessible(true);
        var constructor=data.getDeclaredConstructor(); constructor.setAccessible(true);
        Method makeScope=data.getDeclaredMethod("scope",boolean.class,Set.class,SysUser.class); makeScope.setAccessible(true);
        SecurityContextHolder.clearContext();
        Object workerScope=makeScope.invoke(constructor.newInstance(),false,Set.of("*:*:*"),USERS.get(23L));
        String workerPredicate=(String)owner.invoke(null,workerScope,"crm_forecast_data","f");
        require(workerPredicate.contains("responsible_user_id IN (21,22,23,24)"),"AI background worker uses explicit actor department without login thread context");
        Field tables=data.getDeclaredField("SCOPED_TABLES"); tables.setAccessible(true);
        for(Object name:((Map<?,?>)tables.get(null)).keySet())
        {
            String predicateForTable=(String)owner.invoke(null,workerScope,name.toString(),"");
            if(System.getenv("MYSQL_PWD")!=null)
                try(var connection=java.sql.DriverManager.getConnection("jdbc:mysql://localhost:3306/crm_db?useSSL=false&allowPublicKeyRetrieval=true","root",System.getenv("MYSQL_PWD"));
                    var statement=connection.prepareStatement("EXPLAIN SELECT * FROM "+name+" WHERE "+predicateForTable))
                { connection.setReadOnly(true); statement.executeQuery().close(); }
            require(!predicateForTable.equals("1=1"),"AI business table owner boundary "+name);
        }
        String predicate = (String)owner.invoke(null,limited,"crm_forecast_data","f");
        require(predicate.contains("f.responsible_user_id IN (22)") && predicate.contains("0x4f27427269656e") && !predicate.contains("O'Brien"),"AI SQL uses safe owner constants");
        Method wrap = data.getDeclaredMethod("scopedAuditSql",scope,String.class); wrap.setAccessible(true);
        Class<?> trade = Class.forName("com.ruoyi.agent.CrmAgentTradeAudit");
        Field cte = trade.getDeclaredField("CTE"); cte.setAccessible(true);
        Method candidates = trade.getDeclaredMethod("candidates",String.class); candidates.setAccessible(true);
        for (String rule : List.of("invoice_over_contract","payment_over_contract","won_without_contract","lead_without_contract","lead_outcome_conflict","bid_without_lead","overdue_invoice","overdue_payment","ledger_without_contract","service_task_overdue","issue_date_conflict","bid_date_consistency"))
        {
            String sql = cte.get(null) + candidates.invoke(null,rule).toString() + ") SELECT * FROM candidates";
            String bounded = (String)wrap.invoke(null,limited,sql);
            if (System.getenv("MYSQL_PWD") != null)
            {
                try (var connection = java.sql.DriverManager.getConnection(
                        "jdbc:mysql://localhost:3306/crm_db?useSSL=false&allowPublicKeyRetrieval=true", "root", System.getenv("MYSQL_PWD"));
                     var statement = connection.prepareStatement("EXPLAIN " + bounded))
                {
                    connection.setReadOnly(true);
                    statement.setObject(1,java.time.LocalDate.of(2026,11,24));
                    statement.executeQuery().close();
                }
            }
            require(bounded.contains("SELECT * FROM crm_contract WHERE (responsible_user_id IN (22)"),"AI trade audit scoped before aggregation " + rule);
        }
    }

    private static Set<?> scope(String value) { BaseEntity q=new BaseEntity(); q.getParams().put("dataScope",value); CrmDataScopeUtils.setResponsibleScope(q); return new HashSet<>((Collection<?>)q.getParams().get("responsibleUserIdScope")); }
    private static boolean inDept(Long actual,Long requested) { return Objects.equals(actual,requested) || requested==100 || requested==200 && (actual==300 || actual==301) || requested==201 && (actual==303 || actual==304); }
    private static Map<String,Object> brief(SysUser u) { return Map.of("userId",u.getUserId(),"nickName",u.getNickName()); }
    private static SysRole role(String key) { SysRole r=new SysRole(); r.setRoleId("admin".equals(key)?1L:14L); r.setRoleKey(key); r.setStatus("0"); r.setDataScope("4"); return r; }
    private static SysUser user(long id,long dept,String role) { SysUser u=new SysUser(); u.setUserId(id); u.setUserName("user"+id); u.setNickName("owner"+id); u.setDeptId(dept); u.setStatus("0"); u.setDelFlag("0"); u.setRoles(List.of(role(role))); USERS.put(id,u); return u; }
    private static CrmBidInfo bid(long owner) { CrmBidInfo b=new CrmBidInfo(); b.setId(owner); b.setResponsibleUserId(owner); return b; }
    private static void login(SysUser u) { LoginUser login=new LoginUser(u.getUserId(),u.getDeptId(),u,Set.of("*:*:*")); SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(login,null,List.of())); }
    private static <T>T proxy(Class<T> type,InvocationHandler handler) { return type.cast(Proxy.newProxyInstance(type.getClassLoader(),new Class<?>[]{type},handler)); }
    private static void inject(Object o,String name,Object value) throws Exception { Field f=o.getClass().getDeclaredField(name); f.setAccessible(true); f.set(o,value); }
    private static Object call(Object o,String name,Class<?>[] types,Object...args) throws Exception { Method m=o.getClass().getDeclaredMethod(name,types); m.setAccessible(true); try { return m.invoke(o,args); } catch(InvocationTargetException e) { if(e.getCause() instanceof RuntimeException r) throw r; throw e; } }
    private interface Action { void run() throws Exception; }
    private static void denied(Action action,String label) throws Exception { try { action.run(); } catch(ServiceException e) { checks++; return; } throw new AssertionError(label); }
    private static void require(boolean ok,String label) { if(!ok) throw new AssertionError(label); checks++; }
}
