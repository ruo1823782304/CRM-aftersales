package com.ruoyi.system.controller;

import java.lang.reflect.*;
import java.math.BigDecimal;
import java.nio.file.*;
import java.sql.*;
import java.time.*;
import java.util.*;
import com.ruoyi.common.core.domain.BaseEntity;
import com.ruoyi.common.core.domain.entity.*;
import com.ruoyi.common.core.domain.model.LoginUser;
import com.ruoyi.common.utils.spring.SpringUtils;
import com.ruoyi.system.domain.*;
import com.ruoyi.system.mapper.*;
import com.ruoyi.system.service.*;
import com.ruoyi.system.service.impl.*;
import com.ruoyi.system.utils.*;
import org.apache.ibatis.builder.xml.XMLMapperBuilder;
import org.apache.ibatis.session.Configuration;
import org.springframework.beans.factory.support.DefaultListableBeanFactory;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

/** 定向自检；只使用连接级临时表，不启动应用、不构建、不写业务表。 */
public class CrmContractWorkspaceCheck
{
    static SysUser actor;
    static final Map<Long, SysUser> USERS = new LinkedHashMap<>();
    static final Map<Long, List<Long>> DEPTS = Map.of(100L,List.of(1L,2L,3L,4L,5L,6L,7L,8L,108L,115L),
        200L,List.of(2L,3L,4L,5L,6L,108L,115L),201L,List.of(7L,8L),300L,List.of(3L,4L,5L,108L),301L,List.of(5L),302L,List.of(6L));
    @SuppressWarnings("unchecked") static <T> T proxy(Class<T> type, InvocationHandler handler) {
        return (T) Proxy.newProxyInstance(type.getClassLoader(),new Class<?>[]{type},handler);
    }
    static void set(Object target,String name,Object value) throws Exception {
        Field field=target.getClass().getDeclaredField(name); field.setAccessible(true); field.set(target,value);
    }
    static SysUser user(long id,String role,long dept) {
        SysUser user=new SysUser(); user.setUserId(id); user.setUserName("u"+id); user.setNickName("人员"+id);
        user.setDeptId(dept); user.setStatus("0"); user.setDelFlag("0");
        SysRole r=new SysRole(); r.setRoleKey(role); r.setStatus("0"); user.setRoles(List.of(r)); USERS.put(id,user); return user;
    }
    static void login(long id) {
        actor=USERS.get(id); LoginUser login=new LoginUser(id,actor.getDeptId(),actor,Set.of("*:*:*"));
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(login,"",List.of()));
    }
    static List<Map<String,Object>> briefs(Collection<Long> ids) {
        return ids.stream().filter(USERS::containsKey).map(id -> Map.<String,Object>of("userId",id,"nickName",USERS.get(id).getNickName())).toList();
    }
    static void require(boolean value,String label) { if(!value) throw new AssertionError(label); }
    static Map<String,Object> params(Object... pairs) {
        Map<String,Object> result=new LinkedHashMap<>(); for(int i=0;i<pairs.length;i+=2) result.put((String)pairs[i],pairs[i+1]); return result;
    }
    static BigDecimal amount(Object value) { return new BigDecimal(Objects.toString(value,"0")); }
    static void eq(Object value,Object expected,String label) { require(amount(value).compareTo(amount(expected))==0,label+": "+value+" != "+expected); }

    public static void main(String[] args) throws Exception {
        for (int day=16;day<=22;day++) {
            LocalDate today=LocalDate.of(2026,11,day);
            require(CrmDashboardServiceImpl.contractNextWeekStart(today).equals(LocalDate.of(2026,11,20)),"same natural week uses November 20 Friday");
            for (int date=19;date<=27;date++) {
                boolean inside=date>=20 && date<=26;
                require(CrmDashboardServiceImpl.forecastMatches(params("expectedDate",LocalDate.of(2026,11,date).toString()),"sign",Map.of("period","nextWeek"),today)==inside,
                    "Friday through following Thursday, both endpoints included");
            }
        }
        require(CrmDashboardServiceImpl.contractNextWeekStart(LocalDate.of(2026,12,2)).equals(LocalDate.of(2026,12,4)),"Wednesday uses upcoming Friday");
        require(CrmDashboardServiceImpl.forecastMatches(params("expectedDate","2026-12-02"),"bid",Map.of("period","nextWeek"),LocalDate.of(2026,12,2)),"bid period unchanged");
        user(1,"admin",100); user(2,"manager",200); user(3,"team_lead",300); user(4,"staff",300); user(5,"staff",301);
        user(6,"team_lead",302); user(7,"data_entry",201); user(8,"staff",201); user(108,"team_lead",300); user(115,"manager",200);
        var beans=new DefaultListableBeanFactory();
        SysUserMapper users=proxy(SysUserMapper.class,(p,m,a) -> switch(m.getName()) {
            case "selectUserByUserName" -> actor;
            case "selectUserById" -> USERS.get((Long)a[0]);
            case "selectUserIdsByDeptIdAndChildren" -> DEPTS.getOrDefault((Long)a[0],List.of());
            case "selectAllRetainedUserBriefs" -> briefs(USERS.keySet());
            case "selectUserBriefsByUserIds" -> briefs((Collection<Long>)a[0]);
            case "selectNickNamesByUserIds" -> ((Collection<Long>)a[0]).stream().filter(USERS::containsKey).map(id -> "人员"+id).toList();
            default -> List.of();
        });
        beans.registerSingleton("sysUserMapper",users);
        beans.registerSingleton("sysDeptMapper",proxy(SysDeptMapper.class,(p,m,a) -> {
            if(m.getName().equals("selectDeptList")) return DEPTS.keySet().stream().map(CrmContractWorkspaceCheck::dept).toList();
            return dept((Long)a[0]);
        }));
        new SpringUtils().postProcessBeanFactory(beans);
        login(3); require(CrmContractDashboardScope.maximum(actor).equals(Set.of(3L,4L,5L)),"team lead excludes peer and manager, includes indirect staff");
        login(2); require(CrmContractDashboardScope.maximum(actor).equals(Set.of(2L,3L,4L,5L,6L,108L)),"manager includes all descendant tiers, excludes peer manager");
        login(4); require(CrmContractDashboardScope.maximum(actor).equals(Set.of(4L)),"staff self");
        login(7); require(CrmContractDashboardScope.maximum(actor).equals(Set.of(7L,8L)),"department administrator authorized unit");
        login(108); require(CrmContractDashboardScope.maximum(actor).equals(Set.of(108L,4L,5L,115L)),"named delegate preserved without peer leads");
        login(3);
        Set<Long> originalScope = CrmDataScopeUtils.getReadableUserIds(actor);
        var options = CrmContractDashboardScope.options();
        require(((List<Map<String,Object>>)options.get("people")).stream().allMatch(row -> Set.of(3L,4L,5L).contains(row.get("userId"))),"options contain authorized people only");
        try(var scope=new CrmContractDashboardScope(Map.of("dashboardUserId","8"))) {
            BaseEntity query=new BaseEntity(); CrmDataScopeUtils.setResponsibleScope(query);
            require(query.getParams().get("responsibleUserIdScope").equals(List.of(-1L)),"forged owner fails closed");
        }
        try(var scope=new CrmContractDashboardScope(Map.of("dashboardDeptId","201"))) {
            require(CrmContractDashboardScope.userIds().isEmpty(),"forged department cannot expand");
        }
        try(var scope=new CrmContractDashboardScope(Map.of("dashboardKeyword","客户甲,100%"))) {
            require(CrmContractDashboardScope.matches("客户甲","100%合同"),"all search terms preserved literally");
            require(!CrmContractDashboardScope.matches("客户甲","1000合同"),"percent is not wildcard");
        }
        try { new CrmContractDashboardScope(Map.of("dashboardUserId","broken")); throw new AssertionError("invalid ID accepted"); }
        catch(com.ruoyi.common.exception.ServiceException expected) { require(!CrmContractDashboardScope.active(),"failed constructor leaves no scope"); }
        require(originalScope.equals(CrmDataScopeUtils.getReadableUserIds(actor)),"other modules retain their original scope after contract reads");
        USERS.get(4L).setNickName("重名人员"); USERS.get(8L).setNickName("重名人员");
        try(var scope=new CrmContractDashboardScope(Map.of("dashboardUserId","4"))) {
            BaseEntity query=new BaseEntity(); CrmDataScopeUtils.setResponsibleScope(query);
            require(!((List<?>)query.getParams().get("responsibleScope")).contains("重名人员"),"ambiguous historical names cannot cross departments");
        }
        USERS.get(4L).setNickName("人员4"); USERS.get(8L).setNickName("人员8");
        var legacy = new CrmDashboardController();
        set(legacy,"dashboardService",proxy(ICrmDashboardService.class,(p,m,a) -> Map.of("xinqian",Map.of("amount",CrmContractDashboardScope.active()?1:2),"kaipiao",Map.of("amount",999))));
        var legacyData = (Map<String,Object>)legacy.completedStats().get("data");
        eq(((Map<?,?>)legacyData.get("xinqian")).get("amount"),1,"legacy completed endpoint uses new contract scope");
        eq(((Map<?,?>)legacyData.get("kaipiao")).get("amount"),999,"legacy completed endpoint preserves invoice scope");
        login(1);
        try(var scope=new CrmContractDashboardScope(null)) { require(CrmContractDashboardScope.userIds()==null,"admin all includes unassigned business rows"); }
        try(var report=new CrmDepartmentReportScope(Set.of(4L,5L));var scope=new CrmContractDashboardScope(null)) {
            require(CrmContractDashboardScope.userIds().equals(Set.of(4L,5L)),"report token remains upper bound");
        }
        try(var scope=new CrmContractDashboardScope(Map.of("dashboardUserId","4"))) {
            CrmCompletedData row=new CrmCompletedData(); row.setResponsibleUserId(8L); row.setResponsible("人员8"); row.setSheetType("xinqian_standard");
            var completed=new CrmCompletedServiceImpl(); set(completed,"userMapper",users);
            set(completed,"uploadMapper",proxy(CrmCompletedUploadMapper.class,(p,m,a) -> null));
            set(completed,"dataMapper",proxy(CrmCompletedDataMapper.class,(p,m,a) -> List.of(row)));
            require(completed.getSheetData(1L,"xinqian_standard").isEmpty(),"admin fast path must respect selected owner");
        }
        var total=CrmDashboardController.contractClassificationTotal(List.of(params("customerName","A","contractNo","C1","amount",0),
            params("customerName","A","contractNo","C1","amount",25),params("customerName","B","contractNo","C2","amount",-5)));
        eq(total.get("amount"),20,"exact total"); eq(total.get("recordCount"),3,"zero/negative rows retained");
        eq(total.get("contractCount"),2,"contract dedup"); eq(total.get("customerCount"),2,"customer dedup");
        var http=tools.jackson.databind.json.JsonMapper.builder().build();
        String encoded=http.writeValueAsString(com.ruoyi.common.core.domain.AjaxResult.success(Map.of("rows",List.of(total))));
        require(http.readTree(encoded).get("data").get("rows").isArray(),"actual Jackson 3 response");
        require(http.readTree(http.writeValueAsString(http.readValue(encoded,Object.class))).get("data").get("rows").get(0).get("recordCount").asInt()==3,"cached plain-object response");
        if(args.length>0) database();
        SecurityContextHolder.clearContext();
        System.out.println("PASS: contract role descendants/delegation, forged filters, report scope, completed fast path, counts/amounts and Jackson 3"+(args.length>0?", temporary-table summary/classification/detail/export reconciliation":""));
    }
    static SysDept dept(Long id) {
        SysDept dept=new SysDept(); dept.setDeptId(id); dept.setDeptName("部门"+id);
        dept.setAncestors(id>=300?"0,100,200":"0,100"); return dept;
    }
    static Configuration configuration() throws Exception {
        Configuration config=new Configuration();
        for(String suffix:List.of("domain","domain/vo")) try(var files=Files.list(Path.of("RuoYi-Vue-master/ruoyi-system/src/main/java/com/ruoyi/system/"+suffix))) {
            for(var file:files.filter(p->p.toString().endsWith(".java")).toList()) config.getTypeAliasRegistry().registerAlias(Class.forName("com.ruoyi.system."+suffix.replace('/','.')+"."+file.getFileName().toString().replace(".java","")));
        }
        config.getTypeAliasRegistry().registerAliases("com.ruoyi.common.core.domain.entity");
        try(var files=Files.list(Path.of("RuoYi-Vue-master/ruoyi-system/src/main/resources/mapper/system"))) {
            for(var file:files.filter(p->p.toString().endsWith(".xml")).toList()) try(var input=Files.newInputStream(file)) { new XMLMapperBuilder(input,config,file.toString(),config.getSqlFragments()).parse(); }
        }
        return config;
    }
    static int copy;
    static List<Map<String,Object>> query(Configuration config,Connection connection,String name,Map<String,Object> p) throws Exception {
        var bound=config.getMappedStatement("com.ruoyi.system.mapper.CrmDashboardMapper."+name).getBoundSql(p);
        var seen=new HashSet<String>();
        var matches=java.util.regex.Pattern.compile("(?i)(FROM|JOIN)\\s+(crm_[a-z_]+)\\b").matcher(bound.getSql());
        var sql=new StringBuffer();
        while(matches.find()) {
            String table=matches.group(2);
            if(!seen.add(table)) {
                String alias="contract_fixture_"+(copy++);
                try(var statement=connection.createStatement()) { statement.execute("CREATE TEMPORARY TABLE "+alias+" LIKE "+table); statement.execute("INSERT INTO "+alias+" SELECT * FROM "+table); }
                matches.appendReplacement(sql,matches.group(1)+" "+alias);
            }
        }
        matches.appendTail(sql);
        try(var statement=connection.prepareStatement(sql.toString())) {
            var meta=config.newMetaObject(p);
            for(int i=0;i<bound.getParameterMappings().size();i++) { String key=bound.getParameterMappings().get(i).getProperty(); statement.setObject(i+1,bound.hasAdditionalParameter(key)?bound.getAdditionalParameter(key):meta.getValue(key)); }
            try(var result=statement.executeQuery()) {
                var rows=new ArrayList<Map<String,Object>>(); var columns=result.getMetaData();
                while(result.next()) { var row=new LinkedHashMap<String,Object>(); for(int i=1;i<=columns.getColumnCount();i++) row.put(columns.getColumnLabel(i),result.getObject(i)); rows.add(row); } return rows;
            }
        }
    }
    static void database() throws Exception {
        Configuration config=configuration();
        try(var connection=DriverManager.getConnection("jdbc:mysql://localhost:3306/crm_db?useSSL=false&serverTimezone=Asia/Shanghai&allowPublicKeyRetrieval=true","root",System.getenv("MYSQL_PWD"))) {
            try(var statement=connection.createStatement()) {
                for(String table:List.of("crm_contract","crm_contract_anomaly","crm_business_lead","crm_bid_info")) {
                    String ddl; try(var result=statement.executeQuery("SHOW CREATE TABLE "+table)) { result.next(); ddl=result.getString(2); }
                    statement.execute(ddl.replaceFirst("CREATE TABLE","CREATE TEMPORARY TABLE"));
                }
                statement.execute("INSERT INTO crm_contract(id,customer_name,product_mode,contract_no,responsible,responsible_user_id,focus,estimated_amount,actual_amount,maintain_start,sign_date,can_sign,amount_change_direction) VALUES "
                    +"(1,'客户甲','产品甲','100%合同','人员4',4,'2周',0,0,CURDATE(),CURDATE(),'是','相等'),"
                    +"(2,'客户甲','产品乙','C2','人员5',5,'已超期',25,10,CURDATE(),CURDATE(),'是','减少'),"
                    +"(3,'客户乙','产品甲','C3','人员8',8,'2周',900,900,CURDATE(),CURDATE(),'是','相等'),"
                    +"(4,'客户甲','产品甲','C4','人员4',4,'已完成',20,30,CURDATE(),CURDATE(),'是','增加')");
            }
            login(3);
            var details=new CrmDashboardDetailServiceImpl();
            set(details,"dashboardMapper",proxy(CrmDashboardMapper.class,(p,m,a) -> query(config,connection,m.getName(),(Map<String,Object>)a[0])));
            var controller=new CrmDashboardController(); set(controller,"dashboardDetailService",details);
            CrmDashboardMapper mapper = proxy(CrmDashboardMapper.class,(p,m,a) -> {
                var rows = query(config,connection,m.getName(),(Map<String,Object>)a[0]);
                return Map.class.isAssignableFrom(m.getReturnType()) ? rows.isEmpty()?Map.of():rows.get(0) : rows;
            });
            var dashboard = new CrmDashboardServiceImpl(); set(dashboard,"dashboardMapper",mapper);
            CrmCompletedUpload upload = new CrmCompletedUpload(); upload.setId(1L); upload.setStatus("共享快照"); upload.setCreateTime(new java.util.Date());
            List<CrmCompletedData> completedRows = new ArrayList<>();
            for (int i=1;i<=3;i++) {
                CrmCompletedData row = new CrmCompletedData(); row.setId((long)i); row.setSheetType("xinqian_standard");
                long owner = i==3?8L:4L; row.setResponsible("人员"+owner); row.setResponsibleUserId(owner);
                row.setDataJson(new com.fasterxml.jackson.databind.ObjectMapper().writeValueAsString(params("客户名称",i==3?"越权客户":"客户甲",
                    "产品名称","产品甲","合同编号","F"+i,"客服专员",i==2?"人员旧姓名":"人员"+owner,"维护金额",i==1?0:10,
                    "合同签署时间",LocalDate.now(ZoneId.of("Asia/Shanghai")).toString(),"新签性质","本周签署")));
                completedRows.add(row);
            }
            var completed = new CrmCompletedServiceImpl(); set(completed,"userMapper",SpringUtils.getBean(SysUserMapper.class));
            set(completed,"uploadMapper",proxy(CrmCompletedUploadMapper.class,(p,m,a) -> upload));
            set(completed,"dataMapper",proxy(CrmCompletedDataMapper.class,(p,m,a) -> completedRows.stream().filter(row -> a.length==1 || a[1]==null || row.getSheetType().equals(a[1])).toList()));
            var completedApi = proxy(ICrmCompletedService.class,(p,m,a) -> switch(m.getName()) {
                case "getLatestUpload", "getUploadForYear" -> upload;
                case "getUploadList" -> List.of();
                case "getSheetData" -> completed.getSheetData((Long)a[0],(String)a[1]);
                case "getYearData" -> completed.getSheetData(upload.getId(),(String)a[1]);
                default -> null;
            });
            set(dashboard,"completedService",completedApi); set(details,"completedService",completedApi); set(details,"dashboardService",dashboard);
            set(dashboard,"uploadMapper",proxy(CrmCompletedUploadMapper.class,(p,m,a) -> List.of(upload)));
            set(dashboard,"dataMapper",proxy(CrmCompletedDataMapper.class,(p,m,a) -> completedRows));
            set(controller,"dashboardService",dashboard);
            var overview=(Map<String,Object>)controller.contractOverview(Map.of("dashboardUserId","4")).get("data");
            eq(((Map<?,?>)((Map<?,?>)overview.get("completed")).get("xinqian")).get("totalThisYear"),10,"overview completed uses scoped snapshot including zero records");
            var completeDetail=details.getDetailRows("contract","contract_completed",Map.of("dashboardUserId","4"));
            eq(completeDetail.size(),2,"completed details retain zero rows and exclude other department");
            var categories=(Map<String,Object>)controller.contractClassification("contract_completed",Map.of("dashboardUserId","4")).get("data");
            eq(((Map<?,?>)categories.get("total")).get("amount"),10,"completed classification matches top metric");
            CrmCompletedData repeat=completedRows.get(0);
            set(details,"completedService",proxy(ICrmCompletedService.class,(p,m,a) -> switch(m.getName()) {
                case "getLatestUpload", "getUploadForYear" -> upload;
                case "getSheetData", "getYearData" -> "xinqian_standard".equals(a[1]) ? Collections.nCopies(5001,repeat) : List.of();
                default -> List.of();
            }));
            eq(details.getDetailRows("contract","contract_completed",Map.of("dashboardUserId","4")).size(),5001,"contract details do not silently truncate at 5000");
            set(details,"completedService",completedApi);
            for(String metric:List.of("contract_within90","contract_overdue","contract_growth","contract_forecast_dimension")) {
                var records=details.getDetailRows("contract",metric,Map.of("dashboardUserId","4"));
                require(records.stream().noneMatch(row -> "人员8".equals(row.get("responsible"))),"all chart metrics enforce selected owner");
                var classification=(Map<String,Object>)controller.contractClassification(metric,Map.of("dashboardUserId","4")).get("data");
                eq(((Map<?,?>)classification.get("total")).get("recordCount"),records.size(),"all metric classifications reconcile");
            }
            for(var filters:List.of(Map.<String,String>of(),Map.of("dashboardUserId","4"),Map.of("dashboardDeptId","201"),Map.of("dashboardKeyword","客户甲,100%"))) {
                Map<String,Object> sqlScope;
                try(var scope=new CrmContractDashboardScope(filters)) {
                    BaseEntity entity=new BaseEntity(); CrmDataScopeUtils.setResponsibleScope(entity);
                    sqlScope=params("userIds",entity.getParams().get("responsibleUserIdScope"),"names",entity.getParams().get("responsibleScope"),
                        "dashboardTerms",CrmContractDashboardScope.terms(),"focusRanges",List.of("2周","已超期"));
                    var summary=query(config,connection,"selectContractForecast",sqlScope).stream().filter(row->"合计".equals(row.get("focus"))).findFirst().orElseThrow();
                    Map<String,String> drill=new HashMap<>(filters); drill.put("focusRanges","2周,已超期");
                    var raw=details.getDetailRows("contract","contract_forecast",drill);
                    eq(summary.get("estimatedAmount"),raw.stream().map(row->amount(row.get("estimatedAmount"))).reduce(BigDecimal.ZERO,BigDecimal::add),"summary amount matches detail");
                    eq(summary.get("productCount"),raw.size(),"summary record count matches detail");
                }
                Map<String,String> drill=new HashMap<>(filters); drill.put("focusRanges","2周,已超期"); drill.put("groupBy","focus");
                var classified=(Map<String,Object>)controller.contractClassification("contract_forecast",drill).get("data");
                for(var group:(List<Map<String,Object>>)classified.get("rows")) {
                    var filtered=new HashMap<>(drill); filtered.put("drillField","focus"); filtered.put("drillValue",group.get("value").toString());
                    var records=details.getDetailRows("contract","contract_forecast",filtered);
                    eq(group.get("recordCount"),records.size(),"classification matches filtered detail");
                    eq(group.get("estimatedAmount"),records.stream().map(row->amount(row.get("estimatedAmount"))).reduce(BigDecimal.ZERO,BigDecimal::add),"classification amount matches detail");
                    var bytes=new java.io.StringWriter(); var writer=new java.io.PrintWriter(bytes);
                    var response=proxy(jakarta.servlet.http.HttpServletResponse.class,(p,m,a)->m.getName().equals("getWriter")?writer:null);
                    controller.exportDetail("contract","contract_forecast",new HashMap<>(filtered),response); writer.flush();
                    require(bytes.toString().lines().count()==records.size()+1,"CSV matches classification records including zero amount");
                }
            }
            try(var statement=connection.createStatement()) {
                statement.execute("UPDATE crm_contract SET sign_date='2026-11-20' WHERE id=1");
                statement.execute("UPDATE crm_contract SET sign_date='2026-11-26 23:59:59' WHERE id=2");
                statement.execute("UPDATE crm_contract SET sign_date='2026-11-27' WHERE id=3");
            }
            var periodScope=params("asOf",LocalDate.of(2026,11,18));
            var periodRows=query(config,connection,"selectContractPeriodForecast",periodScope);
            var next=periodRows.stream().filter(row->"下周".equals(row.get("focus"))).findFirst().orElseThrow();
            eq(next.get("productCount"),2,"SQL Friday/Thursday boundaries and next Friday exclusion");
            periodScope.put("moduleType","contract"); periodScope.put("metricKey","contract_next_week");
            var nextDetails=query(config,connection,"selectDashboardDetailRows",periodScope);
            eq(nextDetails.size(),2,"SQL statistics and detail period are identical");
            require(nextDetails.stream().allMatch(row->Set.of("100%合同","C2").contains(row.get("contractNo"))),"next week excludes next Friday");
        }
    }
}
