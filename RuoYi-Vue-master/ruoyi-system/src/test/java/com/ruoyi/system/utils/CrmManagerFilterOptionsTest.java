package com.ruoyi.system.utils;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import org.apache.ibatis.builder.xml.XMLMapperBuilder;
import org.apache.ibatis.datasource.unpooled.UnpooledDataSource;
import org.apache.ibatis.mapping.Environment;
import org.apache.ibatis.session.Configuration;
import org.apache.ibatis.session.SqlSessionFactoryBuilder;
import org.apache.ibatis.transaction.jdbc.JdbcTransactionFactory;
import com.ruoyi.common.core.domain.entity.SysDept;
import com.ruoyi.common.core.domain.entity.SysRole;
import com.ruoyi.common.core.domain.entity.SysUser;
import com.ruoyi.common.utils.spring.SpringUtils;
import com.ruoyi.system.mapper.SysUserMapper;
import org.springframework.beans.factory.support.DefaultListableBeanFactory;

/** Connection-local temporary tables only; run scripts/check-unified-filters.ps1 -Database. */
public class CrmManagerFilterOptionsTest
{
    public static void main(String[] args) throws Exception
    {
        String password = System.getenv("MYSQL_PWD");
        if (password == null) throw new IllegalStateException("Set MYSQL_PWD for temporary-table checks");
        var source = new UnpooledDataSource("com.mysql.cj.jdbc.Driver",
            "jdbc:mysql://localhost:3306/crm_db?useSSL=false&serverTimezone=Asia/Shanghai&allowPublicKeyRetrieval=true", "root", password);
        var config = new Configuration(new Environment("check", new JdbcTransactionFactory(), source));
        config.getTypeAliasRegistry().registerAlias("SysUser", SysUser.class);
        config.getTypeAliasRegistry().registerAlias("SysRole", SysRole.class);
        config.getTypeAliasRegistry().registerAlias("SysDept", SysDept.class);
        String resource = "RuoYi-Vue-master/ruoyi-system/src/main/resources/mapper/system/SysUserMapper.xml";
        try (var input = Files.newInputStream(Path.of(resource))) {
            new XMLMapperBuilder(input, config, resource, config.getSqlFragments()).parse();
        }
        try (var session = new SqlSessionFactoryBuilder().build(config).openSession()) {
            try (var sql = session.getConnection().createStatement()) {
                // Same names shadow persistent tables on this connection; nothing is copied or changed in them.
                sql.execute("create temporary table sys_user (user_id bigint primary key, user_name varchar(100), nick_name varchar(100), dept_id bigint, status char(1) default '0', del_flag char(1) default '0')");
                sql.execute("create temporary table sys_dept (dept_id bigint primary key, dept_name varchar(100))");
                sql.execute("insert into sys_dept values (201, '一组'), (202, '二组')");
                sql.execute("create temporary table sys_role (role_id bigint primary key, role_key varchar(100), status char(1) default '0', del_flag char(1) default '0')");
                sql.execute("create temporary table sys_user_role (user_id bigint, role_id bigint)");
                sql.execute("insert into sys_role (role_id,role_key,status,del_flag) values (1,'manager','0','0'),(2,'team_lead','0','0'),(3,'staff','0','0'),(4,'admin','0','0'),(5,'sysadmin','0','0'),(6,'data_entry','0','0'),(7,'director','0','0'),(8,'manager','1','0'),(9,'staff','0','2')");
                sql.execute("insert into sys_user (user_id,user_name,nick_name) values (1,'admin','admin'),(2,'staff','员工'),(3,'lead','组长'),(4,'manager','经理'),(5,'mixed','兼任经理'),(6,'sysadmin','系统管理员'),(7,'dataentry','部门管理员'),(8,'director','总监'),(9,'no-role','无角色'),(10,'disabled-role','停用角色'),(11,'deleted-role','删除角色'),(12,'empty-name','  '),(13,'second-manager','第二经理'),(14,'staffadmin','兼任管理员'),(15,'other-dept','其他部员工'),(16,'old-user','历史员工'),(17,'deleted-user','删除员工'),(18,'role-admin','非默认管理员')");
                sql.execute("update sys_user set status='1' where user_id=16");
                sql.execute("update sys_user set dept_id=201 where user_id in (2,3,4)");
                sql.execute("update sys_user set dept_id=202 where user_id=15");
                sql.execute("update sys_user set del_flag='2' where user_id=17");
                sql.execute("insert into sys_user_role values (1,3),(2,3),(3,2),(4,1),(5,1),(5,2),(5,3),(6,5),(7,6),(8,7),(10,8),(11,9),(12,3),(13,1),(14,3),(14,6),(15,3),(16,3),(17,3),(18,4)");
            }
            var users = session.getMapper(SysUserMapper.class);
            equal(List.of(4L,5L,13L,3L,2L,15L), ids(users.selectManagerFilterOptions(null)), "Only active business roles, managers before leads before staff, no duplicate mixed roles");
            equal(List.of(4L,3L,2L), ids(users.selectManagerFilterOptions(List.of(2L,3L,4L,6L,7L,8L,14L,16L,17L,18L))), "Visible candidates cannot acquire another department's users");
            for (var option : users.selectManagerFilterOptions(List.of(2L,3L,4L))) {
                equal(201L, ((Number) option.get("deptId")).longValue(), "Group follows the visible person's department");
                equal("一组", option.get("deptName"), "Return the group name for completed filters");
            }
            equal(List.of(), users.selectManagerFilterOptions(List.of()), "Empty permission scope stays empty");
            equal(List.of(), users.selectManagerFilterOptions(List.of(999L)), "Unknown user stays absent");
            if (!ids(users.selectAllRetainedUserBriefs()).contains(16L)) throw new AssertionError("Historical owner resolution must retain disabled users");
            var beans = new DefaultListableBeanFactory();
            beans.registerSingleton("users", users);
            new SpringUtils().postProcessBeanFactory(beans);
            equal(List.of(4L,3L,2L), ids(CrmDataScopeUtils.filterManagerOptions(List.of(
                Map.of("userId",2L), Map.of("userId",3L), Map.of("userId",4L), Map.of("userId",7L), Map.of("userId",16L)))), "Shared filter retains the exact visible candidate boundary");
            equal(List.of(), CrmDataScopeUtils.filterManagerOptions(List.of()), "Empty candidates cannot become global");
        }
        System.out.println("PASS: manager role order, active accounts/roles, administrative and mixed roles, empty/department scopes, retained history; temporary tables only.");
    }

    private static List<Long> ids(List<Map<String, Object>> options) {
        return options.stream().map(option -> ((Number)option.get("userId")).longValue()).toList();
    }
    private static void equal(Object expected, Object actual, String message) {
        if (!expected.equals(actual)) throw new AssertionError(message + ": " + actual);
    }
}
