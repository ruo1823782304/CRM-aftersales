package com.ruoyi.system.controller;

import java.lang.reflect.*;
import java.nio.file.*;
import java.sql.*;
import java.util.*;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import com.alibaba.fastjson2.JSON;
import com.ruoyi.common.core.domain.entity.*;
import com.ruoyi.common.core.domain.model.LoginUser;
import com.ruoyi.common.core.redis.RedisCache;
import com.ruoyi.common.utils.spring.SpringUtils;
import com.ruoyi.system.domain.CrmMarketResearch.*;
import com.ruoyi.system.domain.CrmMarketResearch.Record;
import com.ruoyi.system.domain.CrmMarketResearch.Field;
import com.ruoyi.system.domain.CrmWeeklyUpdateLog;
import com.ruoyi.system.mapper.*;
import com.ruoyi.system.service.*;
import com.ruoyi.system.utils.*;
import org.apache.ibatis.builder.xml.XMLMapperBuilder;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.aop.framework.ProxyFactory;
import org.springframework.jdbc.datasource.SingleConnectionDataSource;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.transaction.annotation.AnnotationTransactionAttributeSource;
import org.springframework.transaction.interceptor.TransactionInterceptor;

/** Uses connection-local TEMPORARY tables; no production records or Redis writes. */
public class CrmMarketResearchIntegrationCheck
{
    private static SysUser current;
    private static final Map<Long,SysUser> PEOPLE=new LinkedHashMap<>();
    private static void check(boolean condition,String message){if(!condition)throw new AssertionError(message);}
    private static Object proxy(Class<?> type,InvocationHandler handler){return Proxy.newProxyInstance(type.getClassLoader(),new Class<?>[]{type},handler);}
    private static void inject(Object target,String name,Object value)throws Exception{java.lang.reflect.Field field=target.getClass().getDeclaredField(name);field.setAccessible(true);field.set(target,value);}
    private static Map<String,Object> brief(SysUser user){return Map.of("userId",user.getUserId(),"nickName",user.getNickName());}
    private static void login(long id){current=PEOPLE.get(id);org.springframework.security.core.context.SecurityContextHolder.getContext().setAuthentication(new org.springframework.security.authentication.UsernamePasswordAuthenticationToken(new LoginUser(id,current.getDeptId(),current,Set.of()),null));}
    private static void person(long id,String name,long dept,String roleKey)
    {
        SysUser user=new SysUser();user.setUserId(id);user.setUserName("user"+id);user.setNickName(name);user.setDeptId(dept);user.setStatus("0");user.setDelFlag("0");
        SysRole role=new SysRole();role.setRoleKey(roleKey);role.setStatus("0");role.setDataScope("5");user.setRoles(List.of(role));PEOPLE.put(id,user);
    }
    private static boolean inUnit(SysUser user,long dept){return user.getDeptId()==dept || dept==200 && Set.of(210L,211L).contains(user.getDeptId());}
    private static void equal(Object a,Object b){if(!Objects.equals(a,b))throw new AssertionError("Expected "+a+", got "+b);}
    private static void fails(Runnable action,String text){try{action.run();throw new AssertionError("Expected "+text);}catch(RuntimeException error){if(!Objects.toString(error.getMessage(),"").contains(text))throw new AssertionError(error);}}

    public static void main(String[] args)throws Exception
    {
        if(args.length!=1)throw new IllegalArgumentException("Pass JDBC URL and MYSQL_PWD; temporary tables only");
        person(1,"管理员",100,"admin");person(2,"员工甲",210,"staff");person(3,"员工乙",201,"staff");person(4,"部门管理员",200,"data_entry");
        person(108,"颜悦",210,"team_lead");person(115,"张瑶瑶",211,"manager");person(116,"经理下属",211,"staff");
        SysUserMapper users=(SysUserMapper)proxy(SysUserMapper.class,(p,m,a)->switch(m.getName()){
            case "selectUserByUserName" -> current;
            case "selectUserById" -> PEOPLE.get(a[0]);
            case "selectAllActiveUserBriefs","selectAllRetainedUserBriefs" -> PEOPLE.values().stream().map(CrmMarketResearchIntegrationCheck::brief).toList();
            case "selectUserBriefsByUserIds" -> PEOPLE.values().stream().filter(user->((Collection<?>)a[0]).contains(user.getUserId())).map(CrmMarketResearchIntegrationCheck::brief).toList();
            case "selectNickNamesByUserIds" -> PEOPLE.values().stream().filter(user->((Collection<?>)a[0]).contains(user.getUserId())).map(SysUser::getNickName).toList();
            case "selectUserIdsByDeptIdAndChildren" -> PEOPLE.values().stream().filter(user->inUnit(user,((Number)a[0]).longValue())).map(SysUser::getUserId).toList();
            default -> null;
        });
        SysDeptMapper departments=(SysDeptMapper)proxy(SysDeptMapper.class,(p,m,a)->{
            if(!m.getName().equals("selectDeptById"))return null;
            long id=((Number)a[0]).longValue();SysDept dept=new SysDept();dept.setDeptId(id);dept.setDeptName(id==200?"一部":id==201?"二部":"部门"+id);dept.setParentId(id==100?0L:id>=210?200L:100L);dept.setAncestors(id>=210?"0,100,200":"0,100");return dept;
        });
        var beans=new org.springframework.beans.factory.support.DefaultListableBeanFactory();beans.registerSingleton("userMapper",users);beans.registerSingleton("deptMapper",departments);new SpringUtils().postProcessBeanFactory(beans);
        try(var connection=DriverManager.getConnection(args[0],"root",System.getenv("MYSQL_PWD")))
        {
            String ddl=Files.readString(Path.of("02_crm_schema.sql")).split("-- 市场调研推广：规则下发后固定，三项业务键及确认凭据由数据库保护。",2)[1];
            ddl=ddl.replaceAll(",\\s*CONSTRAINT fk_market_research_task FOREIGN KEY\\(task_id\\) REFERENCES crm_market_research_task\\(id\\)","").replace("CREATE TABLE IF NOT EXISTS","CREATE TEMPORARY TABLE");
            try(var statement=connection.createStatement()){for(String sql:ddl.split(";"))if(!sql.isBlank())statement.execute(sql);}
            var dataSource=new SingleConnectionDataSource(connection,true);
            var config=new org.apache.ibatis.session.Configuration(new org.apache.ibatis.mapping.Environment("temporary",new org.mybatis.spring.transaction.SpringManagedTransactionFactory(),dataSource));
            String xml="RuoYi-Vue-master/ruoyi-system/src/main/resources/mapper/system/CrmMarketResearchMapper.xml";
            try(var stream=Files.newInputStream(Path.of(xml))){new XMLMapperBuilder(stream,config,xml,config.getSqlFragments()).parse();}
            try(var statement=connection.createStatement()) {
                String pivotDdl=Files.readString(Path.of("02_crm_schema.sql"));
                pivotDdl=pivotDdl.substring(pivotDdl.indexOf("CREATE TABLE IF NOT EXISTS `crm_pivot_config`"));
                statement.execute(pivotDdl.substring(0,pivotDdl.indexOf(';')).replace("CREATE TABLE IF NOT EXISTS","CREATE TEMPORARY TABLE"));
            }
            config.getTypeAliasRegistry().registerAlias("CrmPivotConfig",com.ruoyi.system.domain.CrmPivotConfig.class);
            String pivotXml="RuoYi-Vue-master/ruoyi-system/src/main/resources/mapper/system/CrmPivotConfigMapper.xml";
            try(var stream=Files.newInputStream(Path.of(pivotXml))){new XMLMapperBuilder(stream,config,pivotXml,config.getSqlFragments()).parse();}
            var template=new org.mybatis.spring.SqlSessionTemplate(new org.apache.ibatis.session.SqlSessionFactoryBuilder().build(config));
            CrmMarketResearchMapper mapper=template.getMapper(CrmMarketResearchMapper.class);
            AtomicInteger failInsert=new AtomicInteger(-1);
            CrmMarketResearchMapper guarded=(CrmMarketResearchMapper)proxy(CrmMarketResearchMapper.class,(p,m,a)->{
                if(m.getName().equals("insert")&&failInsert.get()>0&&failInsert.decrementAndGet()==0)throw new IllegalStateException("injected write failure");
                try{return m.invoke(mapper,a);}catch(InvocationTargetException error){throw error.getCause();}
            });
            var target=new CrmMarketResearchService();inject(target,"mapper",guarded);inject(target,"users",users);
            var pivotConfigs=new com.ruoyi.system.service.impl.CrmPivotConfigServiceImpl();
            inject(pivotConfigs,"pivotConfigMapper",template.getMapper(CrmPivotConfigMapper.class));inject(target,"pivotConfigs",pivotConfigs);
            Map<String,Object> cache=new HashMap<>();
            inject(target,"redis",new RedisCache(){@Override public <T> void setCacheObject(String key,T value,Integer timeout,TimeUnit unit){cache.put(key,value);}@Override @SuppressWarnings("unchecked") public <T>T getCacheObject(String key){return (T)cache.get(key);}});
            List<Long> changed=new ArrayList<>();
            inject(target,"weekly",proxy(ICrmWeeklyReportService.class,(p,m,a)->{if(m.getName().equals("getCurrentWeekKey"))return "2026-W51";if(m.getName().equals("recordUpdate")){equal("market_research",a[2]);changed.add((Long)a[0]);}return null;}));
            inject(target,"logs",proxy(CrmWeeklyUpdateLogMapper.class,(p,m,a)->m.getName().equals("ensureSubmissionLog")?1:m.getName().equals("selectSubmissionForUpdate")?new CrmWeeklyUpdateLog():null));
            var factory=new ProxyFactory(target);factory.setProxyTargetClass(true);factory.addAdvice(new TransactionInterceptor(new DataSourceTransactionManager(dataSource),new AnnotationTransactionAttributeSource()));
            var service=(CrmMarketResearchService)factory.getProxy();
            login(1);
            Preview parsed;
            try(var wb=workbook("任务A","员工甲","机构A","")){parsed=service.preview(wb,null);equal(0,mapper.tasks().size());equal(0,parsed.errors.size());}
            Task task=service.confirm(parsed.token);equal(1,mapper.tasks().size());equal(task.id,service.confirm(parsed.token).id);equal(1,mapper.records(task.id,null,false).size());
            login(2);equal(1,service.tasks(false).size());equal(1,service.weeklyErrors(2L).size());
            String pivotJson="{\"rows\":[{\"field\":\"f3\",\"title\":\"反馈内容\",\"type\":\"string\"}],\"cols\":[],\"values\":[],\"filters\":[]}";
            equal(null,service.pivotConfig(task.id));service.savePivotConfig(task.id,pivotJson);
            equal(JSON.parseObject(pivotJson),JSON.parseObject(service.pivotConfig(task.id)));
            service.savePivotConfig(task.id,"{\"rows\":[],\"cols\":[],\"values\":[],\"filters\":[]}");service.savePivotConfig(task.id,pivotJson);
            try(var statement=connection.createStatement();var result=statement.executeQuery("SELECT COUNT(*) FROM crm_pivot_config")){result.next();equal(1,result.getInt(1));}
            fails(()->service.savePivotConfig(task.id,"not json"),"格式无效");
            fails(()->service.savePivotConfig(task.id,"{}"),"必须包含");
            fails(()->service.savePivotConfig(task.id,"{\"rows\":[{}],\"cols\":[],\"values\":[],\"filters\":[]}"),"字段无效");
            equal(JSON.parseObject(pivotJson),JSON.parseObject(service.pivotConfig(task.id)));
            var pivotData=service.dashboardPivot(task.id,Map.of("period","all"));
            equal(1,((List<?>)pivotData.get("data")).size());
            check(((List<?>)pivotData.get("fields")).stream().anyMatch(value->((Map<?,?>)value).get("field").equals("f3")),"Dynamic field IDs available to pivot");
            var pivotHttp=tools.jackson.databind.json.JsonMapper.builder().build();
            check(pivotHttp.writeValueAsString(com.ruoyi.common.core.domain.AjaxResult.success(pivotData)).contains("反馈内容"),"Actual HTTP pivot serialization");
            login(1);equal(null,service.pivotConfig(task.id));service.savePivotConfig(task.id,"{\"rows\":[],\"cols\":[],\"values\":[],\"filters\":[]}");
            try(var scope=new CrmDashboardQueryScope("market_promotion",Map.of("dashboardUserId","3"))) {
                equal(0,((List<?>)service.dashboardPivot(task.id,Map.of()).get("data")).size());
            }
            login(2);equal(JSON.parseObject(pivotJson),JSON.parseObject(service.pivotConfig(task.id)));
            login(3);fails(()->service.pivotConfig(task.id),"无权访问");fails(()->service.savePivotConfig(task.id,pivotJson),"无权访问");fails(()->service.dashboardPivot(task.id,Map.of()),"无权访问");login(2);
            Record row=service.rows(task.id,Map.of()).get(0);
            Completion completion=new Completion();completion.ids=List.of(row.id);completion.status="completed";
            var missing=service.completion(completion);equal(false,missing.get("updated"));check(missing.get("missing").toString().contains("机构A"),"Missing fields identify institution");equal(false,mapper.record(row.id).completed);
            completion.force=true;service.completion(completion);equal(true,mapper.record(row.id).completed);equal("已结束",service.task(task.id,false).status);
            completion.force=false;completion.status="incomplete";service.completion(completion);completion.status="completed";
            // 历史空标记及旧结束字段不再推断完成；无需改写反馈或配置。
            row.completed=null;mapper.completion(row);mapper.status(task.id,"已结束");
            equal("未完成",service.rows(task.id,Map.of()).get(0).completionStatus);equal("进行中",service.task(task.id,false).status);
            Task numeric=mapper.task(task.id,false);var numericFields=JSON.parseArray(numeric.rulesJson,Field.class);numericFields.get(3).type="number";
            String originalRules=numeric.rulesJson;numeric.rulesJson=JSON.toJSONString(numericFields);mapper.rules(numeric);
            row.valuesJson="{\"f3\":\"不是数字\"}";mapper.update(row);completion.force=true;
            fails(()->service.completion(completion),"不是有效数值");equal(null,mapper.record(row.id).completed);
            login(3);fails(()->service.completion(completion),"无权访问");login(2);
            completion.force=false;numeric.rulesJson=originalRules;mapper.rules(numeric);
            row.values.put("f3","反馈");service.save(row,true);equal(List.of(),service.weeklyErrors(2L));
            login(1);Analysis analysisConfig=CrmMarketResearchAnalysis.recommend(service.task(task.id,false).fields);analysisConfig.version="legacy-v1";
            AnalysisMetric metric=new AnalysisMetric();metric.label="有反馈";metric.fieldId="f3";metric.values=List.of("反馈");analysisConfig.metrics.add(metric);
            task.analysisJson=JSON.toJSONString(analysisConfig);mapper.analysis(task); // 模拟既有配置，保留历史数据。
            login(2);service.completion(completion);equal(true,mapper.record(row.id).completed);
            equal("已完成",service.rows(task.id,Map.of()).get(0).completionStatus);equal("已结束",service.task(task.id,false).status);
            equal(List.of(),service.weeklyErrors(2L));fails(()->service.save(row,true),"只读");
            try(var wb=workbook("任务A","员工甲","机构A","不得覆盖")){fails(()->service.importData(wb,task.id),"只读");}
            equal(1,service.dashboardRows(Map.of("taskId",task.id.toString(),"taskAnalysis","true","analysisMetric","0")).size());
            equal(0,service.dashboardRows(Map.of("taskId",task.id.toString(),"taskAnalysis","true","completionStatus","未完成")).size());
            fails(()->service.dashboardRows(Map.of("taskId",task.id.toString(),"taskAnalysis","true","analysisVersion","old-version")),"已更新");
            check(!service.dashboardOverview().containsKey("taskAnalysis"),"Legacy department overview must remain unchanged");
            check(!service.dashboardRows(Map.of("taskId",task.id.toString())).get(0).containsKey("completionStatus"),"Legacy report details must remain unchanged");
            login(3);fails(()->service.completion(completion),"无权访问");login(2);
            java.util.Date first=mapper.task(task.id,false).createTime;
            completion.status="incomplete";service.completion(completion);
            equal("进行中",service.task(task.id,false).status);equal(first,mapper.task(task.id,false).createTime);equal("反馈",JSON.parseObject(mapper.record(row.id).valuesJson).getString("f3"));
            row.institutionName="篡改主键";fails(()->service.save(row,true),"主键只读");row.institutionName="机构A";
            try(var wb=workbook("任务A","员工甲","机构A","更新"))
            {wb.getSheetAt(0).createRow(2);for(int c=0;c<4;c++)wb.getSheetAt(0).getRow(2).createCell(c).setCellValue(new String[]{"任务A","员工乙","机构B","非法"}[c]);fails(()->service.importData(wb,task.id),"可维护范围");equal("反馈",JSON.parseObject(mapper.record(row.id).valuesJson).getString("f3"));}
            login(3);equal(0,service.tasks(false).size());fails(()->service.rows(task.id,Map.of()),"无权访问");
            login(4);try(var wb=workbook("跨部任务","员工乙","机构B","")){equal(1,service.preview(wb,null).errors.size());}
            login(1);try(var wb=workbook("追加失败","员工甲","机构A",""))
            {var second=wb.getSheetAt(0).createRow(2);for(int c=0;c<4;c++)second.createCell(c).setCellValue(new String[]{"追加失败","员工甲","机构B",""}[c]);var preview=service.preview(wb,null);failInsert.set(2);fails(()->service.confirm(preview.token),"injected write failure");equal(1,mapper.tasks().size());equal(1,mapper.records(null,null,false).size());failInsert.set(-1);}
            try(var wb=workbook("任务A","员工甲","机构B","")){var preview=service.preview(wb,task.id);service.confirm(preview.token);service.confirm(preview.token);equal(2,mapper.records(task.id,null,false).size());}
            Completion batch=new Completion();batch.ids=mapper.records(task.id,null,false).stream().map(r->r.id).toList();batch.status="completed";
            equal(false,service.completion(batch).get("updated"));check(mapper.records(task.id,null,false).stream().noneMatch(r->Boolean.TRUE.equals(r.completed)),"Batch validation changes no records on failure");
            completion.status="completed";service.completion(completion);equal("进行中",service.task(task.id,false).status);
            equal(1L,service.task(task.id,false).completedCount);equal(2,service.task(task.id,false).recordCount);equal(1,service.weeklyErrors(2L).size());
            fails(()->service.save(row,true),"记录已完成");
            try(var wb=workbook("任务A","员工甲","机构A","不得覆盖")){fails(()->service.importData(wb,task.id),"记录已完成");}
            try(var wb=workbook("代理任务","张瑶瑶","机构X","")){service.confirm(service.preview(wb,null).token);}
            Task otherPivotTask=service.tasks(false).stream().filter(t->t.name.equals("代理任务")).findFirst().orElseThrow();
            equal(null,service.pivotConfig(otherPivotTask.id));service.savePivotConfig(otherPivotTask.id,pivotJson);
            equal(List.of(),JSON.parseObject(service.pivotConfig(task.id)).getList("rows",Object.class));
            login(108);Task delegated=service.tasks(false).stream().filter(t->t.name.equals("代理任务")).findFirst().orElseThrow();Record delegatedRow=service.rows(delegated.id,Map.of()).get(0);delegatedRow.values.put("f3","代理反馈");service.save(delegatedRow,true);
            Completion delegatedDone=new Completion();delegatedDone.ids=List.of(delegatedRow.id);delegatedDone.status="completed";service.completion(delegatedDone);delegatedDone.status="incomplete";service.completion(delegatedDone);
            Record forbidden=new Record();forbidden.taskId=delegated.id;forbidden.taskName=delegated.name;forbidden.serviceManager="经理下属";forbidden.institutionName="不得代写";fails(()->service.save(forbidden,false),"可维护范围");
            login(1);
            var http=tools.jackson.databind.json.JsonMapper.builder().build();String json=http.writeValueAsString(com.ruoyi.common.core.domain.AjaxResult.success(service.confirm(parsed.token)));
            if(!json.contains("反馈内容")||!json.contains("fields"))throw new AssertionError(json);
            if(!changed.containsAll(List.of(2L,115L)))throw new AssertionError(changed);
            login(4);equal(true,service.tasks(true).stream().anyMatch(t->t.id.equals(task.id)));
            try(var wb=workbook("任务A","员工甲","机构A","不得覆盖"))
            {
                var second=wb.getSheetAt(0).createRow(2);for(int c=0;c<4;c++)second.createCell(c).setCellValue(new String[]{"任务A","员工甲","客户库外新机构","新增反馈"}[c]);
                var preview=service.preview(wb,task.id);equal(List.of(),preview.errors);service.confirm(preview.token);service.confirm(preview.token);
                equal(3,mapper.records(task.id,null,false).size());equal("反馈",JSON.parseObject(mapper.record(row.id).valuesJson).getString("f3"));equal(true,mapper.record(row.id).completed);
            }
            try(var wb=workbook("不同任务","员工甲","机构C",""))
            {var preview=service.preview(wb,task.id);if(preview.errors.stream().noneMatch(e->e.contains("任务名称与当前任务不一致"))||preview.token!=null)throw new AssertionError(preview.errors);fails(()->service.importData(wb,task.id),"任务名称与当前任务不一致");}
            login(1);Task shared;
            try(var wb=workbook("跨部门共同任务","员工甲","机构一","反馈一"))
            {var second=wb.getSheetAt(0).createRow(2);for(int c=0;c<4;c++)second.createCell(c).setCellValue(new String[]{"跨部门共同任务","员工乙","机构二","反馈二"}[c]);shared=service.confirm(service.preview(wb,null).token);}
            login(4);equal(1,service.rows(shared.id,Map.of()).size());equal(false,service.task(shared.id,false).canConfigureAnalysis);
            fails(()->service.rules(shared.id,rules(service.task(shared.id,false))),"可管理全部名单");
            Record local=mapper.records(shared.id,List.of(2L),false).get(0),foreign=mapper.records(shared.id,List.of(3L),false).get(0);
            Completion localDone=new Completion();localDone.ids=List.of(local.id);localDone.status="completed";service.completion(localDone);equal("进行中",service.task(shared.id,false).status);
            localDone.ids=List.of(foreign.id);fails(()->service.completion(localDone),"可维护范围");
            fails(()->service.delete(new Long[]{foreign.id}),"可维护范围");fails(()->service.deletionPreview(new Long[]{local.id,foreign.id}),"可维护范围");
            equal(false,service.deletionPreview(new Long[]{local.id}).get("wholeTask"));
            equal(1,service.delete(new Long[]{local.id}));equal(1,mapper.records(shared.id,null,false).size());
            if(mapper.task(shared.id,false)==null)throw new AssertionError("Shared rules must remain");
            if(service.tasks(true).stream().anyMatch(t->t.id.equals(shared.id)))throw new AssertionError("Deleted department must no longer see task name");
            fails(()->service.deletionPreview(new Long[]{foreign.id}),"无权访问");
            login(1);service.completion(localDone);equal("已结束",service.task(shared.id,false).status);
            equal(true,service.deletionPreview(new Long[]{foreign.id}).get("wholeTask"));equal(1,service.delete(new Long[]{foreign.id}));equal(null,mapper.task(shared.id,false));
            login(4);Long[] all=mapper.records(task.id,List.of(2L),false).stream().map(r->r.id).toArray(Long[]::new);
            equal(false,service.deletionPreview(new Long[]{all[0]}).get("wholeTask"));equal(true,service.deletionPreview(all).get("wholeTask"));
            fails(()->service.delete(new Long[]{all[0]},true),"任务名单已变化");equal(3,mapper.records(task.id,null,false).size());
            equal(3,service.delete(all));equal(null,mapper.task(task.id,false));
            login(1);
            try(var wb=workbook("新任务看板","员工甲","新机构","新反馈"))
            {
                Preview preview=service.preview(wb,null);equal(null,preview.analysis);
                Task fresh=service.confirm(preview.token,new Analysis());equal("manual",fresh.analysis.completionMode);equal(fresh.id,service.confirm(preview.token).id);
                Record freshRow=mapper.records(fresh.id,null,false).get(0);equal(false,freshRow.completed);
                Map<String,Object> freshSummary=service.dashboardTaskAnalysis().stream().filter(item->fresh.id.equals(item.get("taskId"))&&"all".equals(item.get("period"))).findFirst().orElseThrow();
                equal(1L,freshSummary.get("incompleteCount"));equal(0.0,freshSummary.get("completionRate"));
                Completion request=new Completion();request.ids=List.of(freshRow.id);request.status="completed";
                service.completion(request);equal(true,mapper.record(freshRow.id).completed);
                request.status="unknown";fails(()->service.completion(request),"有效完成状态");equal(true,mapper.record(freshRow.id).completed);
                request.status="incomplete";service.completion(request);equal(false,mapper.record(freshRow.id).completed);
                request.ids=Arrays.asList((Long)null);fails(()->service.completion(request),"有效记录");
            }
            // 原任务维护表样：稳定ID、插列、周提交属性、删列保留底层原值、旧表单及解析失效。
            Task editable;
            try(var wb=workbook("维护表样任务","员工甲","维护机构","原填写")){var preview=service.preview(wb,null);editable=service.confirm(preview.token,preview.analysis);}
            Record original=service.rows(editable.id,Map.of()).get(0);
            Completion done=new Completion();done.ids=List.of(original.id);done.status="completed";service.completion(done);done.status="incomplete";service.completion(done);
            Preview stalePreview;
            try(var wb=workbook("维护表样任务","员工甲","旧预览新机构","")){stalePreview=service.preview(wb,editable.id);}
            Rules staleRules=rules(service.task(editable.id,false)), updated=rules(service.task(editable.id,false));
            updated.fields.get(3).label="反馈说明";updated.fields.get(3).required=false;
            Field added=new Field();added.id="new_1";added.label="追加选项";added.options=List.of("是","否");added.required=true;updated.fields.add(2,added);
            login(2);fails(()->service.rules(editable.id,updated),"仅内置管理员");login(4);service.rules(editable.id,updated);
            Task current=service.task(editable.id,false);equal("反馈说明",current.fields.get(4).label);equal("f3",current.fields.get(4).id);
            equal(false,current.fields.get(4).required);check(current.fields.get(2).id.startsWith("f_"),"New IDs are independent of column positions");
            equal("原填写",service.rows(editable.id,Map.of()).get(0).values.get("f3"));equal(false,mapper.record(original.id).completed);equal(original.dispatchedAt,mapper.record(original.id).dispatchedAt);
            equal(1,service.weeklyErrors(2L).size());
            fails(()->service.rules(editable.id,staleRules),"表样已更新");fails(()->service.save(original,true),"表样已更新");login(1);fails(()->service.confirm(stalePreview.token),"表样已更新");login(4);
            Record fresh=service.rows(editable.id,Map.of()).get(0);fresh.values.put(current.fields.get(2).id,"是");service.save(fresh,true);equal(List.of(),service.weeklyErrors(2L));
            Record extra=new Record();extra.taskName=current.name;extra.serviceManager="员工甲";extra.institutionName="新增机构";extra.values.put("f3","新增反馈");
            try(var wb=CrmMarketResearchExcel.workbook(current,List.of(fresh,extra)))
            {
                wb.getSheetAt(0).getRow(1).getCell(4).setCellValue("");
                var preview=service.preview(wb,current.id);equal(List.of(),preview.errors);equal("新增反馈",preview.rows.get(1).values.get("f3"));service.confirm(preview.token);
                equal(2,mapper.records(current.id,null,false).size());equal("原填写",JSON.parseObject(mapper.record(original.id).valuesJson).getString("f3"));equal(false,mapper.record(original.id).completed);
            }
            Rules invalid=rules(current);invalid.fields.get(4).type="number";fails(()->service.rules(current.id,invalid),"已有填写不符合新规则");
            Rules missingKey=rules(current);missingKey.fields.remove(0);fails(()->service.rules(current.id,missingKey),"三项主键");
            Rules changedKey=rules(current);changedKey.fields.get(0).label="改主键";fails(()->service.rules(current.id,changedKey),"三项主键");
            Analysis linked=new Analysis();linked.version="old-reference";linked.completionMode="field";linked.completionField="f3";linked.completedValues=List.of("是");
            editable.analysisJson=JSON.toJSONString(linked);mapper.analysis(editable);
            Rules removed=rules(current);removed.fields.remove(4);service.rules(current.id,removed);
            Record retained=service.rows(current.id,Map.of()).stream().filter(r->r.id.equals(original.id)).findFirst().orElseThrow();check(!retained.values.containsKey("f3"),"Deleted fields are hidden");
            service.save(retained,true);equal("原填写",JSON.parseObject(mapper.record(original.id).valuesJson).getString("f3"));equal(false,mapper.record(original.id).completed);equal("未完成",service.rows(current.id,Map.of()).stream().filter(r->r.id.equals(original.id)).findFirst().orElseThrow().completionStatus);
            Completion finish=new Completion();finish.status="completed";finish.ids=mapper.records(current.id,null,false).stream().map(r->r.id).toList();
            for(Record pending:service.rows(current.id,Map.of())){pending.values.put(current.fields.get(2).id,"是");service.save(pending,true);}service.completion(finish);
            fails(()->service.rules(current.id,rules(service.task(current.id,false))),"只读");
            // 不同部门同名任务独立；同部门拒绝；显示名只在当前可见范围重名时加前缀。
            login(4);Task firstDepartmentTask;
            try(var wb=workbook("A","员工甲","同一机构","一部反馈")){firstDepartmentTask=service.confirm(service.preview(wb,null).token);}
            try(var wb=workbook("A","员工甲","其他机构","")){check(service.preview(wb,null).errors.stream().anyMatch(e->e.contains("本部门任务名称已存在")),"Same department duplicate rejected");}
            person(5,"二部管理员",201,"data_entry");login(5);Task second;
            try(var wb=workbook("A","员工乙","同一机构","二部反馈")){second=service.confirm(service.preview(wb,null).token);}
            check(!firstDepartmentTask.id.equals(second.id),"Same names have separate IDs");
            equal("A",service.tasks(true).stream().filter(t->t.id.equals(second.id)).findFirst().orElseThrow().displayName);
            fails(()->service.rules(firstDepartmentTask.id,rules(firstDepartmentTask)),"无权访问");
            login(1);List<Task> same=service.tasks(true).stream().filter(t->t.name.equals("A")).toList();equal(2,same.size());
            equal(Set.of("一部-A","二部-A"),same.stream().map(t->t.displayName).collect(java.util.stream.Collectors.toSet()));
            equal(1,service.dashboardRows(Map.of("taskName","一部-A")).size());equal(1,service.dashboardRows(Map.of("taskName","二部-A")).size());
            check(service.detailColumns(Map.of("taskName","一部-A")).containsValue("反馈内容"),"Displayed name drill-down resolves one task");
            System.out.println("PASS market research integration: required-field preview/forced completion, invalid-value and scope rejection, automatic finish/reopen, partial/all deletion with changed-scope protection, schema editing, stable field IDs, append mapping, no feedback/status loss, stale edits/previews, permissions, department-scoped names and drill-down isolation; existing transaction/import regressions");
        }
        finally{org.springframework.security.core.context.SecurityContextHolder.clearContext();}
    }

    private static XSSFWorkbook workbook(String task,String manager,String institution,String feedback)
    {
        var wb=new XSSFWorkbook();var sheet=wb.createSheet("业务名单");var header=sheet.createRow(0);var row=sheet.createRow(1);
        String[] labels={"任务名称","客户经理","机构名称","反馈内容"},values={task,manager,institution,feedback};
        for(int c=0;c<4;c++){header.createCell(c).setCellValue(labels[c]);row.createCell(c).setCellValue(values[c]);}return wb;
    }

    private static Rules rules(Task task)
    {
        Rules result=new Rules();result.version=task.rulesVersion;result.fields=JSON.parseArray(JSON.toJSONString(task.fields),Field.class);return result;
    }
}
