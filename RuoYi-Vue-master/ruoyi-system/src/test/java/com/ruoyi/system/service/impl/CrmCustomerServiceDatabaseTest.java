package com.ruoyi.system.service.impl;

import java.nio.file.*;
import java.sql.*;
import java.util.*;
import org.apache.ibatis.builder.xml.XMLMapperBuilder;
import org.apache.ibatis.datasource.unpooled.UnpooledDataSource;
import org.apache.ibatis.mapping.Environment;
import org.apache.ibatis.session.*;
import org.apache.ibatis.transaction.jdbc.JdbcTransactionFactory;
import com.ruoyi.system.domain.CrmCustomerServiceDone;
import com.ruoyi.system.mapper.*;
import static com.ruoyi.system.service.impl.CrmCustomerServiceTaskServiceTest.*;

/** 在已执行迁移的独立 service_activation_test 库运行，禁止连接业务库。 */
public class CrmCustomerServiceDatabaseTest
{
    public static void main(String[] args) throws Exception
    {
        String url = "jdbc:mysql://127.0.0.1:13317/service_activation_test?useSSL=false&allowPublicKeyRetrieval=true&connectionTimeZone=Asia/Shanghai";
        UnpooledDataSource ds = new UnpooledDataSource("com.mysql.cj.jdbc.Driver", url, "root", "");
        Configuration config = new Configuration(new Environment("test", new JdbcTransactionFactory(), ds));
        config.getTypeAliasRegistry().registerAliases("com.ruoyi.system.domain");
        config.getTypeAliasRegistry().registerAliases("com.ruoyi.common.core.domain.entity");
        try (var files = Files.list(Path.of("RuoYi-Vue-master/ruoyi-system/src/main/resources/mapper/system")))
        {
            for (Path file : files.filter(p -> p.toString().endsWith(".xml")).toList())
                try (var input = Files.newInputStream(file))
                { new XMLMapperBuilder(input, config, file.toString(), config.getSqlFragments()).parse(); }
        }
        SqlSessionFactory factory = new SqlSessionFactoryBuilder().build(config);
        try (SqlSession session = factory.openSession())
        {
            // 独立测试库内重置测试数据，保留迁移检查生成的结构。
            try (Statement sql = session.getConnection().createStatement())
            {
                sql.executeUpdate("delete from crm_customer_service_done");
                sql.executeUpdate("delete from crm_customer_service");
            }
            Harness data = new Harness();
            CrmCustomerServiceMapper requirements = session.getMapper(CrmCustomerServiceMapper.class);
            CrmCustomerServiceDoneMapper mapper = session.getMapper(CrmCustomerServiceDoneMapper.class);
            requirements.insertService(data.requirement);
            requirements.confirmYear(YEAR, null, null);
            CrmCustomerServiceTaskService tasks = new CrmCustomerServiceTaskService();
            field(tasks, "doneMapper", mapper); field(tasks, "serviceMapper", requirements);
            CrmCustomerServiceDoneServiceImpl saves = new CrmCustomerServiceDoneServiceImpl() {
                @Override void assertWritable(CrmCustomerServiceDone row) {
                    if (!Long.valueOf(101).equals(row.getResponsibleUserId())) throw new IllegalArgumentException("无权修改");
                }
            };
            field(saves, "doneMapper", mapper); field(saves, "taskService", tasks);
            eq(4, tasks.generateDueTasks(TODAY), "数据库全年生成");
            CrmCustomerServiceDone query = new CrmCustomerServiceDone(); query.setPlanYear(YEAR);
            eq(0, mapper.selectList(query).size(), "未激活记录查询不可见");
            session.commit();

            Long firstId = mapper.selectAllPlannedForYear(YEAR).get(0).getId();
            try (PreparedStatement sql = session.getConnection().prepareStatement(
                "update crm_customer_service_done set dispatch_date=?, deadline_date=? where id=?"))
            { sql.setDate(1,java.sql.Date.valueOf(TODAY)); sql.setDate(2,java.sql.Date.valueOf(TODAY)); sql.setLong(3,firstId); sql.executeUpdate(); }
            session.clearCache();
            eq("待完成",mapper.selectList(query).get(0).getTaskStatus(),"下发与截止当天无需等待调度即可显示待完成");
            session.rollback(true);

            CrmCustomerServiceDone done = record(3, true);
            saves.importRow(done); session.commit();
            Long id = done.getId();
            saves.importRow(record(3,true)); session.commit();
            eq(4, mapper.selectAllPlannedForYear(YEAR).size(), "真实 SQL 重复导入幂等");
            eq(1, mapper.selectList(query).size(), "提前完成仅显示对应一条");
            eq(1, requirements.selectById(data.requirement.getId()).getInspectionDoneCount(), "总览完成数");

            CrmCustomerServiceDone expected = record(3,false); expected.setCompletionTime(date(TODAY));
            saves.importRow(expected); session.commit();
            eq(id, expected.getId(), "覆盖原 ID");
            eq("待完成", mapper.selectById(id).getTaskStatus(), "完成时间不覆盖关注标识语义");
            mapper.refreshCompletionFocus(date(TODAY.with(java.time.DayOfWeek.MONDAY)), date(TODAY), null, false);
            eq("预计本季完成", mapper.selectById(id).getFocus(), "周五刷新不误改预计类");
            eq(0, requirements.selectById(data.requirement.getId()).getInspectionDoneCount(), "完成统计随标识切换");
            session.commit();

            saves.importRow(record(3,true)); session.rollback();
            eq("待完成", mapper.selectById(id).getTaskStatus(), "事务回滚保留原记录");
            // 模拟跨日后尚未执行调度：查询应直接得到正确状态，并支持筛选。
            try (PreparedStatement sql = session.getConnection().prepareStatement(
                "update crm_customer_service_done set deadline_date=?, task_status='待完成' where id=?"))
            { sql.setDate(1, java.sql.Date.valueOf(TODAY.minusDays(1))); sql.setLong(2,id); sql.executeUpdate(); }
            session.commit(); session.clearCache();
            query.setTaskStatus("已超期"); eq(1,mapper.selectList(query).size(),"实时状态筛选");
            tasks.refreshTaskStatuses(TODAY); session.commit();

            Map<String,Object> metrics = new HashMap<>(); metrics.put("year",YEAR);
            Map<String,Object> manager = session.getMapper(CrmDashboardMapper.class)
                .selectServiceProgressByManager(metrics).get(0);
            eq(1L, ((Number)manager.get("expectedTaskCount")).longValue(), "看板不计未激活任务");
            eq(1L, ((Number)manager.get("overduePending")).longValue(), "看板按标识及截止日期统计");
            session.commit();

        }
        // 同主键并发插入只能有一条成功，唯一索引在数据库层保护所有写入入口。
        java.util.concurrent.ExecutorService pool = java.util.concurrent.Executors.newFixedThreadPool(2);
        try
        {
            var call = (java.util.concurrent.Callable<Integer>) () -> {
                try (Connection connection = ds.getConnection(); PreparedStatement sql = connection.prepareStatement(
                    "insert into crm_customer_service_done(customer_name,service_type,plan_year,plan_sequence,focus) values ('并发测试','巡检',2099,1,'历史完成')"))
                { return sql.executeUpdate(); }
                catch (SQLIntegrityConstraintViolationException expected) { return 0; }
            };
            var results = pool.invokeAll(List.of(call,call));
            eq(1,results.get(0).get()+results.get(1).get(),"并发主键唯一");
        }
        finally { pool.shutdownNow(); }
        System.out.println("Customer service MySQL checks passed");
    }
}
