package com.ruoyi.system.service.impl;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import com.ruoyi.system.domain.CrmIssue;
import com.ruoyi.system.mapper.CrmIssueMapper;
import org.apache.ibatis.builder.xml.XMLMapperBuilder;
import org.apache.ibatis.session.Configuration;
import org.apache.ibatis.session.SqlSessionFactoryBuilder;

/** Only connection-local temporary tables are mutated; production tables are untouched. */
public class CrmIssueImportDatabaseCheck
{
    public static void main(String[] args) throws Exception
    {
        var config = new Configuration();
        String resource = "RuoYi-Vue-master/ruoyi-system/src/main/resources/mapper/system/CrmIssueMapper.xml";
        // MySQL cannot reopen one temporary table twice; an identical second fixture models the name-conflict subquery.
        String xml = Files.readString(Path.of(resource)).replace("from sys_user same_name", "from sys_user_names same_name");
        try (var input = new java.io.ByteArrayInputStream(xml.getBytes(java.nio.charset.StandardCharsets.UTF_8)))
        {
            new XMLMapperBuilder(input, config, resource, config.getSqlFragments()).parse();
        }
        config.setEnvironment(new org.apache.ibatis.mapping.Environment("check", new org.apache.ibatis.transaction.jdbc.JdbcTransactionFactory(),
            new org.apache.ibatis.datasource.unpooled.UnpooledDataSource("com.mysql.cj.jdbc.Driver", args[0], "root", System.getenv("MYSQL_PWD"))));
        try (var session = new SqlSessionFactoryBuilder().build(config).openSession())
        {
            var connection = session.getConnection();
            try (var sql = connection.createStatement())
            {
                String createIssue;
                try (var ddl = sql.executeQuery("SHOW CREATE TABLE crm_issue")) { ddl.next(); createIssue = ddl.getString(2); }
                sql.execute(createIssue.replaceFirst("CREATE TABLE", "CREATE TEMPORARY TABLE"));
                sql.execute("CREATE TEMPORARY TABLE sys_user (user_id bigint, dept_id bigint, nick_name varchar(200), del_flag char(1))");
                sql.execute("CREATE TEMPORARY TABLE sys_dept (dept_id bigint, ancestors varchar(200))");
                sql.execute("INSERT INTO sys_dept VALUES (200,'0,100'),(201,'0,100'),(202,'0,100,200'),(300,'0,100')");
                sql.execute("INSERT INTO sys_user VALUES (10,202,'own','0'),(11,201,'foreign','0'),(12,202,'deleted','2'),(13,202,'legacy','0'),(14,202,'duplicate','0'),(15,201,'duplicate','0'),(16,300,'third-dept','0')");
                sql.execute("CREATE TEMPORARY TABLE sys_user_names AS SELECT * FROM sys_user");
                sql.execute("INSERT INTO crm_issue (id,issue_no,primary_responsible_user_id,registrant_user_id,primary_responsible) VALUES "
                    + "(1,'own',10,null,null),(2,'registrant-only',null,10,null),(3,'foreign',11,null,null),"
                    + "(4,'deleted-owner',12,null,null),(5,'legacy-name',null,null,'legacy'),"
                    + "(6,'unknown-name',null,null,'unknown'),(7,'duplicate-name',null,null,'duplicate'),(8,'new-dept',16,null,null)");
                sql.execute("UPDATE crm_issue SET submit_status = NULL, anomaly_situation = NULL, close_time = NULL");
            }
            var mapper = session.getMapper(CrmIssueMapper.class);
            try (var sql = connection.createStatement()) { sql.execute("UPDATE crm_issue SET issue_status='关闭' WHERE id=2"); }
            var visible = new CrmIssue();
            equal(7, mapper.selectIssueList(visible).size());
            equal(7, mapper.selectAnomalyList(visible).size());
            visible.setIssueStatus("关闭");
            equal(List.of(2L), mapper.selectIssueList(visible).stream().map(CrmIssue::getId).toList());
            equal(List.of(2L), mapper.selectAnomalyList(visible).stream().map(CrmIssue::getId).toList());
            visible.setIssueStatus(null);
            visible.getParams().put("includeClosed", true);
            equal(8, mapper.selectIssueList(visible).size());
            try (var sql = connection.createStatement()) { sql.execute("UPDATE crm_issue SET issue_status=NULL WHERE id=2"); }
            try (var sql = connection.createStatement()) { sql.execute("UPDATE crm_issue SET issue_status='待分配' WHERE id=1"); }
            var manual = new CrmIssue(); manual.setId(1L); manual.setFollowResponsibility("产品");
            equal(1, mapper.updateIssue(manual));
            var saved = mapper.selectIssueById(1L);
            equal("待分配", saved.getIssueStatus());
            equal("产品", saved.getFollowResponsibility());
            var scope = new CrmIssue(); scope.getParams().put("issueImportDeptId", 200L);
            equal(List.of(1L, 2L, 4L, 5L), mapper.selectIssueList(scope).stream().map(CrmIssue::getId).sorted().toList());
            equal(4, mapper.generateAnomalies(null, scope.getParams()));
            try (var sql = connection.createStatement(); var rows = sql.executeQuery("select count(*) from crm_issue where id in (3,6,7,8) and submit_status='待提交'"))
            {
                rows.next(); equal(0, rows.getInt(1));
            }
            equal(4, mapper.deleteIssuesInScope(scope));
            equal(List.of(3L, 6L, 7L, 8L), mapper.selectIssueList(new CrmIssue()).stream().map(CrmIssue::getId).sorted().toList());
            scope.getParams().put("issueImportDeptId", 300L);
            equal(1, mapper.deleteIssuesInScope(scope));
            equal(3, mapper.deleteIssuesInScope(new CrmIssue()));
            equal(0, mapper.selectIssueList(new CrmIssue()).size());
            session.rollback();
        }
        System.out.println("Issue SQL checks passed: child departments, registrant-only ownership, deleted owners, legacy names, ambiguous names, new departments and scoped anomaly generation.");
    }

    private static void equal(Object expected, Object actual)
    {
        if (!expected.equals(actual)) throw new AssertionError("Expected " + expected + ", got " + actual);
    }
}
